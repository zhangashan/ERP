package com.smarterp.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarterp.ai.LlmClient;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.AiApiProfile;
import com.smarterp.mapper.AiApiProfileMapper;
import com.smarterp.security.CryptoService;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.UrlGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiProfileService {
    private static final BigDecimal MAX_TEMPERATURE = new BigDecimal("2.00");
    private static final BigDecimal MAX_TOP_P = new BigDecimal("1.00");

    private final AiApiProfileMapper profileMapper;
    private final Db db;
    private final CryptoService crypto;
    private final UrlGuard urlGuard;
    private final SettingService settings;
    private final LlmClient llm;

    public List<Map<String, Object>> presets() {
        return List.of(
                preset("openai", "OpenAI", "chat_completions", "https://api.openai.com/v1", "gpt-4o-mini",
                        List.of("gpt-4o", "gpt-4o-mini", "gpt-4.1", "gpt-4.1-mini", "o3-mini"),
                        "官方 OpenAI 接口，支持 Chat Completions 与 Responses API"),
                preset("deepseek", "DeepSeek", "chat_completions", "https://api.deepseek.com/v1", "deepseek-chat",
                        List.of("deepseek-chat", "deepseek-reasoner"),
                        "DeepSeek 官方接口，高性价比中文与工具调用"),
                preset("dashscope", "阿里云百炼", "chat_completions", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus",
                        List.of("qwen-plus", "qwen-max", "qwen-turbo", "qwen-long", "qwq-plus"),
                        "阿里云百炼通义千问 OpenAI 兼容模式"),
                preset("zhipu", "智谱 AI", "chat_completions", "https://open.bigmodel.cn/api/paas/v4", "glm-4-plus",
                        List.of("glm-4-plus", "glm-4-air", "glm-4-flash", "glm-4-long"),
                        "智谱 GLM 大模型开放平台接口"),
                preset("siliconflow", "硅基流动", "chat_completions", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3",
                        List.of("deepseek-ai/DeepSeek-V3", "deepseek-ai/DeepSeek-R1", "Qwen/Qwen2.5-72B-Instruct", "Qwen/Qwen2.5-32B-Instruct"),
                        "硅基流动 SiliconFlow 聚合推理平台"),
                preset("moonshot", "Moonshot (Kimi)", "chat_completions", "https://api.moonshot.cn/v1", "moonshot-v1-32k",
                        List.of("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k"),
                        "月之暗面 Kimi 长上下文接口"),
                preset("openai_compatible", "自定义 OpenAI 兼容", "chat_completions", "", "",
                        List.of(),
                        "兼容 OpenAI 协议的私有网关、OneAPI、vLLM 或其他第三方服务")
        );
    }

    private static Map<String, Object> preset(String id, String label, String protocol, String baseUrl,
                                              String defaultModel, List<String> models, String description) {
        return M.of(
                "id", id,
                "label", label,
                "protocol", protocol,
                "baseUrl", baseUrl,
                "defaultModel", defaultModel,
                "models", models,
                "description", description
        );
    }

    public Map<String, Object> listBundle() {
        List<AiApiProfile> rows = profileMapper.selectList(
                new QueryWrapper<AiApiProfile>().orderByDesc("is_active").orderByDesc("updated_at").orderByDesc("id")
        );
        List<Map<String, Object>> list = rows.stream().map(this::toView).toList();
        Integer activeId = rows.stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive()) && Boolean.TRUE.equals(p.getIsEnabled()))
                .map(AiApiProfile::getId)
                .findFirst()
                .orElse(null);
        return M.of(
                "aiEnabled", settings.aiEnabled(),
                "activeProfileId", activeId,
                "profiles", list,
                "presets", presets()
        );
    }

    public Map<String, Object> setAiEnabled(boolean enabled) {
        settings.setAiEnabled(enabled);
        return M.of("aiEnabled", settings.aiEnabled());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(AiProfileReq r) {
        V.req(r, "请求体");
        AiApiProfile p = new AiApiProfile();
        applyFields(p, r, null);

        boolean hasAny = profileMapper.selectCount(new QueryWrapper<>()) > 0;
        boolean activate = Boolean.TRUE.equals(r.isActive()) || !hasAny;
        if (activate) {
            db.update("UPDATE ai_api_profiles SET is_active = 0 WHERE is_active = 1");
            p.setIsActive(true);
            p.setIsEnabled(true);
        } else {
            p.setIsActive(false);
        }
        p.setCreatedBy(CurrentUser.id());
        p.setUpdatedBy(CurrentUser.id());
        profileMapper.insert(p);

        if (Boolean.TRUE.equals(p.getIsActive())) {
            syncToLegacySettings(p);
        }
        return toView(profileMapper.selectById(p.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, AiProfileReq r) {
        V.req(r, "请求体");
        AiApiProfile existing = requireProfile(id);
        applyFields(existing, r, existing);

        boolean activate = Boolean.TRUE.equals(r.isActive());
        if (activate) {
            db.update("UPDATE ai_api_profiles SET is_active = 0 WHERE is_active = 1 AND id <> ?", id);
            existing.setIsActive(true);
            existing.setIsEnabled(true);
        } else if (Boolean.FALSE.equals(existing.getIsEnabled()) && Boolean.TRUE.equals(existing.getIsActive())) {
            existing.setIsActive(false);
        }
        existing.setUpdatedBy(CurrentUser.id());
        profileMapper.updateById(existing);

        if (Boolean.TRUE.equals(existing.getIsActive())) {
            syncToLegacySettings(existing);
        }
        return toView(profileMapper.selectById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> activate(Integer id) {
        AiApiProfile p = requireProfile(id);
        db.update("UPDATE ai_api_profiles SET is_active = 0 WHERE is_active = 1");
        p.setIsActive(true);
        p.setIsEnabled(true);
        p.setUpdatedBy(CurrentUser.id());
        profileMapper.updateById(p);
        syncToLegacySettings(p);
        return toView(profileMapper.selectById(id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        AiApiProfile existing = requireProfile(id);
        boolean wasActive = Boolean.TRUE.equals(existing.getIsActive());
        profileMapper.deleteById(id);
        if (wasActive) {
            AiApiProfile fallback = profileMapper.selectOne(
                    new QueryWrapper<AiApiProfile>()
                            .eq("is_enabled", 1)
                            .orderByDesc("updated_at")
                            .orderByDesc("id")
                            .last("LIMIT 1")
            );
            if (fallback != null) {
                fallback.setIsActive(true);
                fallback.setUpdatedBy(CurrentUser.id());
                profileMapper.updateById(fallback);
                syncToLegacySettings(fallback);
            }
        }
    }

    public Map<String, Object> testById(Integer id) {
        AiApiProfile p = requireProfile(id);
        String key = decryptQuietly(p.getApiKeyEncrypted());
        if (key.isEmpty()) {
            return testResultMap(new LlmClient.TestResult(false, 0, null, p.getModel(), "该配置方案尚未填写 API Key", ""));
        }
        String base = settings.safeBaseUrl(p.getBaseUrl());
        int timeout = p.getTimeoutMs() == null ? 30000 : p.getTimeoutMs();
        return testResultMap(llm.testConnection(p.getProtocol(), base, key, p.getModel(), timeout));
    }

    public Map<String, Object> testAdHoc(AiProfileTestReq r) {
        V.req(r, "请求体");
        ResolvedTarget target = resolveTarget(r.profileId(), r.protocol(), r.baseUrl(), r.apiKey(), r.model(), r.timeoutMs());
        if (V.blank(target.apiKey())) {
            return testResultMap(new LlmClient.TestResult(false, 0, null, target.model(), "请先填写 API Key", ""));
        }
        return testResultMap(llm.testConnection(target.protocol(), target.baseUrl(), target.apiKey(), target.model(), target.timeoutMs()));
    }

    public List<String> fetchModels(AiProfileModelsReq r) {
        ResolvedTarget target = resolveTarget(
                r == null ? null : r.profileId(),
                "chat_completions",
                r == null ? null : r.baseUrl(),
                r == null ? null : r.apiKey(),
                "",
                r == null ? null : r.timeoutMs()
        );
        return llm.models(target.baseUrl(), target.apiKey(), target.timeoutMs());
    }

    private record ResolvedTarget(String protocol, String baseUrl, String apiKey, String model, int timeoutMs) {}

    private ResolvedTarget resolveTarget(Integer profileId, String protocol, String reqBaseUrl,
                                         String reqApiKey, String reqModel, Integer reqTimeoutMs) {
        AiApiProfile saved = profileId != null ? profileMapper.selectById(profileId) : null;
        String savedBase = saved != null && saved.getBaseUrl() != null ? saved.getBaseUrl().trim().replaceAll("/+$", "") : "";
        String savedKey = saved != null ? decryptQuietly(saved.getApiKeyEncrypted()) : "";
        if (saved == null && profileId == null) {
            SettingService.AiConfig active = settings.aiConfig();
            savedBase = active.baseUrl() == null ? "" : active.baseUrl().trim().replaceAll("/+$", "");
            savedKey = active.apiKey();
        }

        boolean baseProvided = !V.blank(reqBaseUrl);
        String normalizedBase = baseProvided ? SettingService.normalizeBaseUrl(reqBaseUrl) : savedBase;
        if (V.blank(normalizedBase)) throw BizException.bad("请先填写 API Base URL");
        boolean baseChanged = baseProvided && !savedBase.isEmpty() && !normalizedBase.equals(savedBase);

        String plainKey;
        if (!V.blank(reqApiKey) && !isMaskedPlaceholder(reqApiKey)) {
            plainKey = reqApiKey.trim();
        } else if (baseChanged && !savedKey.isEmpty()) {
            throw BizException.bad("更换 AI 接口地址时必须重新填写 API Key");
        } else {
            plainKey = savedKey;
        }

        String safeBase = urlGuard.check(normalizedBase);
        String proto = V.blank(protocol)
                ? (saved != null && !V.blank(saved.getProtocol()) ? saved.getProtocol() : "chat_completions")
                : V.oneOf(protocol, "protocol", "chat_completions", "responses");
        String model = !V.blank(reqModel) ? reqModel.trim() : (saved != null ? Objects.toString(saved.getModel(), "") : "");
        int timeout = reqTimeoutMs != null ? reqTimeoutMs : (saved != null && saved.getTimeoutMs() != null ? saved.getTimeoutMs() : 30000);
        if (timeout < 1000 || timeout > 600_000) timeout = 30000;
        return new ResolvedTarget(proto, safeBase, plainKey, model, timeout);
    }

    private void applyFields(AiApiProfile target, AiProfileReq r, AiApiProfile existing) {
        String name = V.req(r.name(), "配置名称", 80);
        String provider = V.blank(r.provider()) ? "openai_compatible" : V.opt(r.provider(), "服务商", 32);
        String protocol = V.blank(r.protocol()) ? "chat_completions" : V.oneOf(r.protocol(), "protocol", "chat_completions", "responses");
        String baseUrl = settings.safeBaseUrl(r.baseUrl());
        String model = V.req(r.model(), "模型名称", 128);

        int timeout = r.timeoutMs() == null ? 30000 : r.timeoutMs();
        if (timeout < 1000 || timeout > 600_000) {
            throw BizException.bad("超时时间需在 1000~600000 毫秒之间");
        }

        BigDecimal temp = r.temperature();
        if (temp != null && (temp.compareTo(BigDecimal.ZERO) < 0 || temp.compareTo(MAX_TEMPERATURE) > 0)) {
            throw BizException.bad("Temperature 需在 0.00~2.00 之间");
        }

        BigDecimal topP = r.topP();
        if (topP != null && (topP.compareTo(BigDecimal.ZERO) < 0 || topP.compareTo(MAX_TOP_P) > 0)) {
            throw BizException.bad("Top P 需在 0.00~1.00 之间");
        }

        Integer maxTokens = r.maxTokens();
        if (maxTokens != null && (maxTokens < 1 || maxTokens > 1_000_000)) {
            throw BizException.bad("Max Tokens 需在 1~1000000 之间");
        }

        String systemPrompt = V.opt(r.systemPrompt(), "系统提示词", 4000);
        String remark = V.opt(r.remark(), "备注", 255);

        // HIGH-01：编辑已有配置并更换 Base URL 时，若未提供新 Key 且未显式清空旧 Key，拒绝保存
        if (existing != null) {
            String prevBase = existing.getBaseUrl() == null ? "" : existing.getBaseUrl().trim().replaceAll("/+$", "");
            boolean hasStoredKey = !V.blank(existing.getApiKeyEncrypted());
            boolean providedPlainKey = !V.blank(r.apiKey()) && !isMaskedPlaceholder(r.apiKey());
            if (hasStoredKey && !baseUrl.equals(prevBase) && !providedPlainKey && !Boolean.TRUE.equals(r.clearApiKey())) {
                throw BizException.bad("更换 AI 接口地址时必须重新填写 API Key");
            }
        }

        target.setName(name);
        target.setProvider(provider);
        target.setProtocol(protocol);
        target.setBaseUrl(baseUrl);
        target.setModel(model);
        target.setTemperature(temp);
        target.setMaxTokens(maxTokens);
        target.setTopP(topP);
        target.setTimeoutMs(timeout);
        target.setSystemPrompt(systemPrompt);
        target.setIsEnabled(r.isEnabled() == null ? Boolean.TRUE : r.isEnabled());
        target.setRemark(remark);

        if (Boolean.TRUE.equals(r.clearApiKey())) {
            target.setApiKeyEncrypted("");
        } else if (!V.blank(r.apiKey()) && !isMaskedPlaceholder(r.apiKey())) {
            target.setApiKeyEncrypted(crypto.encrypt(V.req(r.apiKey(), "API Key", 1024)));
        }
    }

    private void syncToLegacySettings(AiApiProfile p) {
        settings.syncLegacyAiSettings(p.getProtocol(), p.getBaseUrl(), p.getModel(),
                p.getTimeoutMs() == null ? 30000 : p.getTimeoutMs(), p.getApiKeyEncrypted());
    }

    private AiApiProfile requireProfile(Integer id) {
        AiApiProfile p = profileMapper.selectById(id);
        if (p == null) throw BizException.notFound("AI 配置方案不存在");
        return p;
    }

    private String decryptQuietly(String encrypted) {
        if (V.blank(encrypted)) return "";
        try {
            return crypto.decrypt(encrypted);
        } catch (IllegalStateException e) {
            log.warn("AI Profile API Key 解密失败: {}", e.getMessage());
            return "";
        }
    }

    private static boolean isMaskedPlaceholder(String raw) {
        return raw != null && raw.contains("****");
    }

    private Map<String, Object> toView(AiApiProfile p) {
        String plain = decryptQuietly(p.getApiKeyEncrypted());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("name", p.getName());
        m.put("provider", p.getProvider());
        m.put("protocol", p.getProtocol());
        m.put("baseUrl", p.getBaseUrl());
        m.put("apiKeyMasked", CryptoService.mask(plain));
        m.put("apiKeyConfigured", !plain.isEmpty());
        m.put("model", p.getModel());
        m.put("temperature", p.getTemperature());
        m.put("maxTokens", p.getMaxTokens());
        m.put("topP", p.getTopP());
        m.put("timeoutMs", p.getTimeoutMs());
        m.put("systemPrompt", p.getSystemPrompt() == null ? "" : p.getSystemPrompt());
        m.put("isActive", Boolean.TRUE.equals(p.getIsActive()));
        m.put("isEnabled", Boolean.TRUE.equals(p.getIsEnabled()));
        m.put("remark", p.getRemark() == null ? "" : p.getRemark());
        m.put("createdAt", p.getCreatedAt());
        m.put("updatedAt", p.getUpdatedAt());
        return m;
    }

    private static Map<String, Object> testResultMap(LlmClient.TestResult tr) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", tr.ok());
        m.put("latencyMs", tr.latencyMs());
        m.put("httpStatus", tr.httpStatus());
        m.put("model", tr.model());
        m.put("message", tr.message());
        m.put("replyPreview", tr.replyPreview());
        return m;
    }
}
