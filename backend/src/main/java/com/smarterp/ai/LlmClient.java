package com.smarterp.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarterp.common.*;
import com.smarterp.security.UrlGuard;
import com.smarterp.service.SettingService.AiConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.*;

/** OpenAI 兼容协议客户端：Chat Completions 与 Responses API。 */
@Slf4j
@Component
public class LlmClient {
    /** MED-03：上游单次响应体最大字节数上限（4MB），防止异常超大响应导致 OOM。 */
    public static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private final ObjectMapper om;
    /** HIGH-01：禁止自动跟随重定向，避免 3xx 跳转到内网地址绕过校验。 */
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).version(HttpClient.Version.HTTP_1_1).build();
    private final UrlGuard urlGuard;

    public LlmClient(ObjectMapper om, UrlGuard urlGuard) { this.om = om; this.urlGuard = urlGuard; }

    public record Tool(String name, String description, Map<String, Object> parameters) {}
    public record ToolCall(String id, String name, String arguments) {}
    public record Reply(String content, List<ToolCall> calls) {}
    public record TestResult(boolean ok, long latencyMs, Integer httpStatus, String model, String message, String replyPreview) {}

    /** 协议无关的多轮对话上下文。 */
    public final class Conversation {
        private final AiConfig cfg;
        private final boolean responses;
        private final String system;
        private final List<Object> items = new ArrayList<>();
        private List<Tool> tools;

        Conversation(AiConfig cfg, String system, List<Tool> tools) {
            this.cfg = cfg;
            this.responses = "responses".equals(cfg.protocol());
            this.system = system;
            this.tools = tools;
            if (!responses) items.add(M.of("role", "system", "content", system));
        }

        public void add(String role, String content) { items.add(M.of("role", role, "content", content)); }

        public Reply next() {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", cfg.model());
            if (cfg.temperature() != null) body.put("temperature", cfg.temperature());
            if (cfg.topP() != null) body.put("top_p", cfg.topP());
            if (responses) {
                if (cfg.maxTokens() != null) body.put("max_output_tokens", cfg.maxTokens());
                body.put("instructions", system);
                body.put("input", items);
                if (!tools.isEmpty()) body.put("tools", tools.stream().map(t -> M.of("type", "function", "name", t.name(), "description", t.description(), "parameters", t.parameters())).toList());
                JsonNode res = send(cfg.baseUrl() + "/responses", cfg.apiKey(), body, cfg.timeoutMs());
                StringBuilder text = new StringBuilder();
                List<ToolCall> calls = new ArrayList<>();
                for (JsonNode o : res.path("output")) {
                    String type = o.path("type").asText();
                    if ("function_call".equals(type)) {
                        String cid = o.path("call_id").asText(o.path("id").asText());
                        calls.add(new ToolCall(cid, o.path("name").asText(), o.path("arguments").asText("{}")));
                        items.add(M.of("type", "function_call", "call_id", cid, "name", o.path("name").asText(), "arguments", o.path("arguments").asText("{}")));
                    } else if ("message".equals(type)) {
                        for (JsonNode c : o.path("content")) if (c.has("text")) text.append(c.path("text").asText());
                    }
                }
                if (text.isEmpty() && res.hasNonNull("output_text")) text.append(res.path("output_text").asText());
                if (calls.isEmpty() && !text.isEmpty()) items.add(M.of("role", "assistant", "content", text.toString()));
                return new Reply(text.toString(), calls);
            }
            if (cfg.maxTokens() != null) body.put("max_tokens", cfg.maxTokens());
            body.put("messages", items);
            if (!tools.isEmpty()) body.put("tools", tools.stream().map(t -> M.of("type", "function", "function", M.of("name", t.name(), "description", t.description(), "parameters", t.parameters()))).toList());
            JsonNode res = send(cfg.baseUrl() + "/chat/completions", cfg.apiKey(), body, cfg.timeoutMs());
            JsonNode msg = res.path("choices").path(0).path("message");
            if (msg.isMissingNode()) throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 上游返回格式异常");
            String content = msg.path("content").isTextual() ? msg.path("content").asText() : "";
            List<ToolCall> calls = new ArrayList<>();
            List<Object> echo = new ArrayList<>();
            for (JsonNode tc : msg.path("tool_calls")) {
                String id = tc.path("id").asText(UUID.randomUUID().toString());
                JsonNode fn = tc.path("function");
                String args = fn.path("arguments").isTextual() ? fn.path("arguments").asText() : fn.path("arguments").toString();
                calls.add(new ToolCall(id, fn.path("name").asText(), args));
                echo.add(M.of("id", id, "type", "function", "function", M.of("name", fn.path("name").asText(), "arguments", args)));
            }
            Map<String, Object> am = M.of("role", "assistant", "content", content);
            if (!echo.isEmpty()) am.put("tool_calls", echo);
            items.add(am);
            return new Reply(content, calls);
        }

        public void toolResult(ToolCall call, String result) {
            if (responses) items.add(M.of("type", "function_call_output", "call_id", call.id(), "output", result));
            else items.add(M.of("role", "tool", "tool_call_id", call.id(), "content", result));
        }

        public void disableTools() { tools = List.of(); }
    }

    public Conversation conversation(AiConfig cfg, String system, List<Tool> tools) {
        if (cfg.apiKey().isEmpty()) throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI API Key 未配置，请在系统设置中填写");
        if (V.blank(cfg.baseUrl()) || V.blank(cfg.model())) throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 接口地址或模型未配置");
        String base = cfg.baseUrl().replaceAll("/+$", "");
        return new Conversation(new AiConfig(cfg.enabled(), cfg.protocol(), base, cfg.model(), cfg.timeoutMs(), cfg.apiKey(), cfg.source(),
                cfg.temperature(), cfg.maxTokens(), cfg.topP(), cfg.systemPrompt(), cfg.profileId(), cfg.profileName()), system, tools);
    }

    public List<String> models(String baseUrl, String apiKey, int timeoutMs) {
        if (V.blank(apiKey)) throw BizException.of(ErrorCode.AI_UNAVAILABLE, "请先填写 API Key");
        JsonNode res = send(baseUrl + "/models", apiKey, null, timeoutMs);
        JsonNode arr = res.has("data") ? res.path("data") : res.path("models");
        List<String> out = new ArrayList<>();
        for (JsonNode n : arr) {
            String id = n.isTextual() ? n.asText() : n.path("id").asText(n.path("name").asText(""));
            if (!id.isEmpty()) out.add(id);
        }
        return out;
    }


    /** 一键测试连接：发送轻量探测请求并返回连通状态、延迟毫秒数与错误信息。 */
    public TestResult testConnection(String protocol, String baseUrl, String apiKey, String model, int timeoutMs) {
        if (V.blank(baseUrl)) return new TestResult(false, 0, null, model == null ? "" : model, "请先填写 API Base URL", "");
        if (V.blank(apiKey)) return new TestResult(false, 0, null, model == null ? "" : model, "请先填写 API Key", "");
        String base = baseUrl.trim().replaceAll("/+$", "");
        boolean responses = "responses".equals(protocol);
        boolean hasModel = !V.blank(model);
        String url = hasModel ? (responses ? base + "/responses" : base + "/chat/completions") : (base + "/models");
        try {
            urlGuard.check(url);
        } catch (BizException e) {
            return new TestResult(false, 0, null, model == null ? "" : model, "AI 接口地址未通过安全校验：" + e.getMessage(), "");
        }
        int effectiveTimeout = Math.min(Math.max(timeoutMs, 3000), 20000);
        long start = System.nanoTime();
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(effectiveTimeout))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json");
            if (!hasModel) {
                b.GET();
            } else {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("model", model.trim());
                if (responses) {
                    body.put("input", "ping");
                    body.put("max_output_tokens", 16);
                } else {
                    body.put("messages", List.of(M.of("role", "user", "content", "ping")));
                    body.put("max_tokens", 8);
                    body.put("temperature", 0);
                }
                b.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(om.writeValueAsString(body)));
            }
            BoundedResponse resp = sendBounded(b.build(), MAX_RESPONSE_BYTES);
            long latencyMs = Math.max(1L, (System.nanoTime() - start) / 1_000_000L);
            if (resp.statusCode() / 100 != 2) {
                String detail = extractUpstreamError(resp.body());
                String hint = resp.statusCode() == 401 || resp.statusCode() == 403
                        ? "API Key 鉴权失败"
                        : resp.statusCode() == 404
                        ? "接口路径或模型不存在"
                        : "上游接口返回异常";
                String msg = hint + "（HTTP " + resp.statusCode() + "）" + (detail.isEmpty() ? "" : "：" + detail);
                return new TestResult(false, latencyMs, resp.statusCode(), model == null ? "" : model, msg, "");
            }
            String preview = "";
            String resolvedModel = model == null ? "" : model.trim();
            try {
                JsonNode root = om.readTree(resp.body());
                if (root.hasNonNull("model") && !root.path("model").asText().isBlank()) {
                    resolvedModel = root.path("model").asText();
                }
                if (hasModel) {
                    if (responses) {
                        if (root.hasNonNull("output_text")) preview = root.path("output_text").asText();
                    } else {
                        preview = root.path("choices").path(0).path("message").path("content").asText("");
                    }
                } else {
                    JsonNode arr = root.has("data") ? root.path("data") : root.path("models");
                    preview = "可用模型数：" + arr.size();
                }
            } catch (Exception ignored) { /* keep ok */ }
            return new TestResult(true, latencyMs, resp.statusCode(), resolvedModel, "连接成功", V.cut(preview == null ? "" : preview.trim(), 120));
        } catch (HttpTimeoutException e) {
            long latencyMs = Math.max(1L, (System.nanoTime() - start) / 1_000_000L);
            return new TestResult(false, latencyMs, null, model == null ? "" : model, "连接超时（>" + effectiveTimeout + " ms）", "");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            long latencyMs = Math.max(1L, (System.nanoTime() - start) / 1_000_000L);
            return new TestResult(false, latencyMs, null, model == null ? "" : model, "连接测试被中断", "");
        } catch (IOException | IllegalArgumentException e) {
            long latencyMs = Math.max(1L, (System.nanoTime() - start) / 1_000_000L);
            return new TestResult(false, latencyMs, null, model == null ? "" : model, "无法连接上游服务：" + e.getMessage(), "");
        }
    }

    private String extractUpstreamError(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) return "";
        try {
            JsonNode n = om.readTree(rawBody);
            String msg = n.path("error").path("message").asText("");
            if (msg.isBlank()) msg = n.path("message").asText("");
            return V.cut(msg.trim(), 180);
        } catch (Exception e) {
            return "";
        }
    }

    private JsonNode send(String url, String key, Object body, int timeoutMs) {
        // HIGH-01：所有上游请求前统一执行 SSRF 校验
        try {
            urlGuard.check(url);
        } catch (BizException e) {
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 接口地址未通过安全校验：" + e.getMessage());
        }
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(Math.max(1000, timeoutMs)))
                    .header("Authorization", "Bearer " + key)
                    .header("Accept", "application/json");
            if (body == null) b.GET();
            else b.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(om.writeValueAsString(body)));
            BoundedResponse resp = sendBounded(b.build(), MAX_RESPONSE_BYTES);
            if (resp.statusCode() / 100 != 2) {
                log.warn("LLM upstream {} status {}", url, resp.statusCode());
                String hint = resp.statusCode() == 401 || resp.statusCode() == 403 ? "AI API Key 鉴权失败" : "AI 上游网关异常";
                throw BizException.of(ErrorCode.AI_UNAVAILABLE, hint + "（HTTP " + resp.statusCode() + "）");
            }
            return om.readTree(resp.body());
        } catch (HttpTimeoutException e) {
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 上游请求超时");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 请求被中断");
        } catch (IOException | IllegalArgumentException e) {
            log.warn("LLM request failed: {}", e.toString());
            throw BizException.of(ErrorCode.AI_UNAVAILABLE, "无法连接 AI 上游服务或响应无效");
        }
    }

    private record BoundedResponse(int statusCode, String body) {}

    private BoundedResponse sendBounded(HttpRequest request, int maxBytes) throws IOException, InterruptedException {
        HttpResponse<InputStream> resp = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        OptionalLong cl = resp.headers().firstValueAsLong("content-length");
        if (cl.isPresent() && cl.getAsLong() > maxBytes) {
            try (InputStream is = resp.body()) { /* close */ }
            throw new IOException("上游响应体超过大小上限（" + (maxBytes / (1024 * 1024)) + "MB）");
        }
        try (InputStream is = resp.body()) {
            String text = readBounded(is, maxBytes);
            return new BoundedResponse(resp.statusCode(), text);
        }
    }

    public static String readBounded(InputStream is, int maxBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = is.read(buf)) != -1) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("上游响应体超过大小上限（" + (maxBytes / (1024 * 1024)) + "MB）");
            }
            baos.write(buf, 0, n);
        }
        return baos.toString(StandardCharsets.UTF_8);
    }
}