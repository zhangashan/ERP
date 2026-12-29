package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.CryptoService;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.UrlGuard;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.util.*;

@Slf4j
@Service
public class SettingService {
    private final Db db;
    private final CryptoService crypto;
    private final String fallbackKey;
    private final UrlGuard urlGuard;

    public SettingService(Db db, CryptoService crypto, @Value("${app.ai.fallback-api-key:}") String fallbackKey, UrlGuard urlGuard) {
        this.db = db;
        this.crypto = crypto;
        this.fallbackKey = fallbackKey == null ? "" : fallbackKey.trim();
        this.urlGuard = urlGuard;
    }

    public record AiConfig(boolean enabled, String protocol, String baseUrl, String model, int timeoutMs, String apiKey, String source,
                           Double temperature, Integer maxTokens, Double topP, String systemPrompt, Integer profileId, String profileName) {
        public AiConfig(boolean enabled, String protocol, String baseUrl, String model, int timeoutMs, String apiKey, String source) {
            this(enabled, protocol, baseUrl, model, timeoutMs, apiKey, source, null, null, null, "", null, "");
        }
    }

    private Map<String, String> all() {
        Map<String, String> m = new HashMap<>();
        for (Map<String, Object> r : db.list("SELECT setting_key, setting_value FROM system_settings")) {
            m.put(Db.s(r.get("settingKey")), r.get("settingValue") == null ? "" : Db.s(r.get("settingValue")));
        }
        return m;
    }

    private String get(String key, String def) {
        Map<String, Object> r = db.one("SELECT setting_value FROM system_settings WHERE setting_key = ?", key);
        return r == null || r.get("settingValue") == null ? def : Db.s(r.get("settingValue"));
    }

    private void set(String group, String key, String value, boolean encrypted) {
        db.update("INSERT INTO system_settings (group_key, setting_key, setting_value, is_encrypted, updated_by) VALUES (?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value), is_encrypted = VALUES(is_encrypted), updated_by = VALUES(updated_by)",
                group, key, value == null ? "" : value, encrypted ? 1 : 0, CurrentUser.id());
    }

    public boolean aiEnabled() { return "true".equalsIgnoreCase(get("ai_enabled", "false")); }

    public int threshold() {
        try { return Integer.parseInt(get("inventory_warning_threshold", "50").trim()); }
        catch (NumberFormatException e) { return 50; }
    }

    private Map<String, Object> site(Map<String, String> s) {
        String tags = s.getOrDefault("login_feature_tags", "");
        List<String> tagList = Arrays.stream(tags.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        return M.of("siteLogo", s.getOrDefault("site_logo", ""), "siteFavicon", s.getOrDefault("site_favicon", ""),
                "siteName", s.getOrDefault("site_name", ""), "siteShortName", s.getOrDefault("site_short_name", ""),
                "companyName", s.getOrDefault("company_name", ""), "contactEmail", s.getOrDefault("contact_email", ""),
                "siteDescription", s.getOrDefault("site_description", ""), "loginTitle", s.getOrDefault("login_title", ""),
                "loginFeatureTags", tagList, "loginDescription", s.getOrDefault("login_description", ""),
                "copyright", s.getOrDefault("copyright", ""));
    }

    public Map<String, Object> publicSettings() {
        Map<String, String> s = all();
        Map<String, Object> m = site(s);
        m.put("aiEnabled", "true".equalsIgnoreCase(s.getOrDefault("ai_enabled", "false")));
        return m;
    }

    public AiConfig aiConfig() { return aiConfig(all()); }

    public void setAiEnabled(boolean enabled) {
        set("ai", "ai_enabled", String.valueOf(enabled), false);
    }

    public void syncLegacyAiSettings(String protocol, String baseUrl, String model, int timeoutMs, String encryptedApiKey) {
        set("ai", "ai_protocol", protocol == null ? "chat_completions" : protocol, false);
        set("ai", "ai_base_url", baseUrl == null ? "" : baseUrl, false);
        set("ai", "ai_model", model == null ? "" : model, false);
        set("ai", "ai_timeout_ms", String.valueOf(timeoutMs), false);
        set("ai", "ai_api_key", encryptedApiKey == null ? "" : encryptedApiKey, true);
    }

    private static Double toDoubleOrNull(Object v) {
        if (v == null) return null;
        if (v instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(v.toString().trim()); } catch (NumberFormatException e) { return null; }
    }

    private static Integer toIntOrNull(Object v) {
        if (v == null) return null;
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(v.toString().trim()); } catch (NumberFormatException e) { return null; }
    }

    private AiConfig aiConfig(Map<String, String> s) {
        boolean enabled = "true".equalsIgnoreCase(s.getOrDefault("ai_enabled", "false"));
        // 优先读取 ai_api_profiles 中当前激活且启用的配置方案；单元测试或未迁移时平滑回退到 system_settings
        try {
            Map<String, Object> active = db.one(
                    "SELECT id, name, protocol, base_url, api_key_encrypted, model, temperature, max_tokens, top_p, timeout_ms, system_prompt "
                            + "FROM ai_api_profiles WHERE is_active = 1 AND is_enabled = 1 ORDER BY id DESC LIMIT 1");
            if (active != null && !active.isEmpty()) {
                String key = "";
                String source = "none";
                String enc = active.get("apiKeyEncrypted") == null ? "" : Db.s(active.get("apiKeyEncrypted"));
                if (!enc.isBlank()) {
                    try { key = crypto.decrypt(enc); source = "database"; }
                    catch (IllegalStateException e) { log.warn("AI Profile API Key 解密失败: {}", e.getMessage()); }
                }
                if (key.isEmpty() && !fallbackKey.isEmpty()) { key = fallbackKey; source = "env"; }
                Integer timeoutVal = toIntOrNull(active.get("timeoutMs"));
                int timeout = (timeoutVal != null && timeoutVal >= 1000 && timeoutVal <= 600_000) ? timeoutVal : 30000;
                String proto = active.get("protocol") == null ? "chat_completions" : Db.s(active.get("protocol"));
                String base = active.get("baseUrl") == null ? "" : Db.s(active.get("baseUrl"));
                String model = active.get("model") == null ? "" : Db.s(active.get("model"));
                String prompt = active.get("systemPrompt") == null ? "" : Db.s(active.get("systemPrompt"));
                Integer pid = toIntOrNull(active.get("id"));
                String pname = active.get("name") == null ? "" : Db.s(active.get("name"));
                return new AiConfig(enabled, proto, base, model, timeout, key, source,
                        toDoubleOrNull(active.get("temperature")), toIntOrNull(active.get("maxTokens")),
                        toDoubleOrNull(active.get("topP")), prompt, pid, pname);
            }
        } catch (RuntimeException e) {
            log.debug("读取 ai_api_profiles 激活配置跳过，回退 system_settings: {}", e.getMessage());
        }

        String key = "";
        String source = "none";
        String enc = s.getOrDefault("ai_api_key", "");
        if (!enc.isBlank()) {
            try { key = crypto.decrypt(enc); source = "database"; }
            catch (IllegalStateException e) { log.warn("AI API Key 解密失败: {}", e.getMessage()); }
        }
        if (key.isEmpty() && !fallbackKey.isEmpty()) { key = fallbackKey; source = "env"; }
        int timeout;
        try { timeout = Integer.parseInt(s.getOrDefault("ai_timeout_ms", "30000")); } catch (NumberFormatException e) { timeout = 30000; }
        return new AiConfig(enabled,
                s.getOrDefault("ai_protocol", "chat_completions"), s.getOrDefault("ai_base_url", ""),
                s.getOrDefault("ai_model", ""), timeout, key, source);
    }

    private Map<String, Object> aiView(AiConfig c) {
        return M.of("aiEnabled", c.enabled(), "aiProtocol", c.protocol(), "aiBaseUrl", c.baseUrl(), "aiModel", c.model(),
                "aiTimeoutMs", c.timeoutMs(), "apiKeyMasked", CryptoService.mask(c.apiKey()),
                "apiKeyConfigured", !c.apiKey().isEmpty(), "apiKeySource", c.source());
    }

    public Map<String, Object> settings() {
        Map<String, String> s = all();
        return M.of("site", site(s), "ai", aiView(aiConfig(s)), "params", M.of("inventoryWarningThreshold", threshold()));
    }

    private static String str(String v, String label, int max) { String r = V.opt(v, label, max); return r == null ? "" : r; }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveSite(SiteReq r) {
        V.req(r, "请求体");
        String email = str(r.contactEmail(), "联系邮箱", 128);
        if (!email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+$")) throw BizException.bad("联系邮箱格式错误");
        List<String> tags = r.loginFeatureTags() == null ? List.of() : r.loginFeatureTags().stream()
                .filter(t -> !V.blank(t)).map(t -> t.trim().replace(",", "，")).toList();
        String joined = str(String.join(",", tags), "登录页特色标签", 500);
        set("site", "site_logo", str(r.siteLogo(), "Logo", 512), false);
        set("site", "site_favicon", str(r.siteFavicon(), "Favicon", 512), false);
        set("site", "site_name", V.req(r.siteName(), "站点名称", 80), false);
        set("site", "site_short_name", str(r.siteShortName(), "站点短名称", 50), false);
        set("site", "company_name", str(r.companyName(), "公司名称", 128), false);
        set("site", "contact_email", email, false);
        set("site", "site_description", str(r.siteDescription(), "站点描述", 255), false);
        set("site", "login_title", str(r.loginTitle(), "登录页标题", 120), false);
        set("site", "login_feature_tags", joined, false);
        set("site", "login_description", str(r.loginDescription(), "登录页说明", 300), false);
        set("site", "copyright", str(r.copyright(), "版权信息", 255), false);
        return site(all());
    }

    public static String normalizeBaseUrl(String url) {
        String u = V.req(url, "Base URL", 512);
        try {
            URI uri = URI.create(u);
            String sc = uri.getScheme();
            if (sc == null || !(sc.equalsIgnoreCase("http") || sc.equalsIgnoreCase("https")) || uri.getHost() == null)
                throw BizException.bad("Base URL 必须是有效的 http/https 地址");
        } catch (IllegalArgumentException e) {
            throw BizException.bad("Base URL 格式错误");
        }
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    /** HIGH-01：标准化并执行 SSRF 安全校验。 */
    public String safeBaseUrl(String url) {
        return urlGuard.check(normalizeBaseUrl(url));
    }

    public record ModelsTarget(String baseUrl, String apiKey) {}

    /**
     * HIGH-01：解析「获取模型列表」请求的目标地址与 API Key。
     * 当请求地址与已保存地址（标准化比较）不一致且未重新填写 apiKey 时，严禁复用库中已保存的 Key。
     */
    public ModelsTarget resolveModelsTarget(ModelsReq r) {
        AiConfig c = aiConfig();
        String saved = c.baseUrl() == null ? "" : c.baseUrl().trim().replaceAll("/+$", "");
        boolean provided = r != null && !V.blank(r.aiBaseUrl());
        String reqBase = provided ? normalizeBaseUrl(r.aiBaseUrl()) : null;
        boolean changed = reqBase != null && !reqBase.equals(saved);
        String base = reqBase != null ? reqBase : saved;
        String key;
        if (r != null && !V.blank(r.apiKey())) {
            key = r.apiKey().trim();
        } else if (changed) {
            throw BizException.bad("更换 AI 接口地址时必须重新填写 API Key");
        } else {
            key = c.apiKey();
        }
        if (V.blank(base)) throw BizException.bad("请先填写 AI 接口地址");
        base = urlGuard.check(base);
        return new ModelsTarget(base, key);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveAi(AiSettingReq r) {
        V.req(r, "请求体");
        boolean enabled = V.req(r.aiEnabled(), "aiEnabled");
        String protocol = V.oneOf(r.aiProtocol(), "aiProtocol", "chat_completions", "responses");
        String base = safeBaseUrl(r.aiBaseUrl());
        String model = V.req(r.aiModel(), "模型名称", 128);
        int timeout = V.req(r.aiTimeoutMs(), "超时时间");
        if (timeout < 1000 || timeout > 600_000) throw BizException.bad("超时时间需在 1000~600000 毫秒之间");
        // HIGH-01：更换 AI 接口地址时，若未提供新 API Key 且未显式清空旧 Key，拒绝保存，防止旧 Key 被发往新地址
        String savedBase = get("ai_base_url", "").trim().replaceAll("/+$", "");
        boolean hasStoredKey = !V.blank(get("ai_api_key", ""));
        if (hasStoredKey && !base.equals(savedBase) && V.blank(r.apiKey()) && !Boolean.TRUE.equals(r.clearApiKey())) {
            throw BizException.bad("更换 AI 接口地址时必须重新填写 API Key");
        }
        set("ai", "ai_enabled", String.valueOf(enabled), false);
        set("ai", "ai_protocol", protocol, false);
        set("ai", "ai_base_url", base, false);
        set("ai", "ai_model", model, false);
        set("ai", "ai_timeout_ms", String.valueOf(timeout), false);
        String encryptedKey = null;
        if (Boolean.TRUE.equals(r.clearApiKey())) {
            encryptedKey = "";
            set("ai", "ai_api_key", "", true);
        } else if (!V.blank(r.apiKey())) {
            encryptedKey = crypto.encrypt(V.req(r.apiKey(), "API Key", 1024));
            set("ai", "ai_api_key", encryptedKey, true);
        }
        try {
            Map<String, Object> active = db.one("SELECT id FROM ai_api_profiles WHERE is_active = 1 ORDER BY id DESC LIMIT 1");
            if (active != null && active.get("id") != null) {
                if (encryptedKey != null) {
                    db.update("UPDATE ai_api_profiles SET protocol = ?, base_url = ?, model = ?, timeout_ms = ?, api_key_encrypted = ?, updated_by = ? WHERE id = ?",
                            protocol, base, model, timeout, encryptedKey, CurrentUser.id(), active.get("id"));
                } else {
                    db.update("UPDATE ai_api_profiles SET protocol = ?, base_url = ?, model = ?, timeout_ms = ?, updated_by = ? WHERE id = ?",
                            protocol, base, model, timeout, CurrentUser.id(), active.get("id"));
                }
            }
        } catch (RuntimeException e) {
            log.debug("同步旧版 AI 设置至 ai_api_profiles 跳过: {}", e.getMessage());
        }
        return aiView(aiConfig());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveParams(ParamsReq r) {
        BigDecimal v = V.req(V.req(r, "请求体").inventoryWarningThreshold(), "库存预警阈值");
        if (v.signum() <= 0 || v.stripTrailingZeros().scale() > 0 || v.compareTo(BigDecimal.valueOf(100_000_000)) > 0)
            throw BizException.bad("库存预警阈值必须为正整数");
        set("params", "inventory_warning_threshold", String.valueOf(v.intValue()), false);
        return M.of("inventoryWarningThreshold", v.intValue());
    }
}

