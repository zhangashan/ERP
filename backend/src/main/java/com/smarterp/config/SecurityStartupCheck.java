package com.smarterp.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 密钥与配置启动校验（CRIT-02）。
 * - dev profile：允许 application-dev.yml 中的本地开发兜底密钥，并打印醒目 WARN。
 * - 非 dev（生产）：JWT_SECRET、APP_ENCRYPTION_KEY、数据库密码必须通过环境变量/命令行注入，且不得使用开发默认值或过短密钥，否则 fail-fast。
 * 通过 META-INF/spring.factories 注册，在配置文件加载完成后、Bean 创建前执行。
 */
@Slf4j
public class SecurityStartupCheck implements EnvironmentPostProcessor, Ordered {
    public static final String DEV_JWT_SECRET = "smart-erp-dev-jwt-secret-change-in-production-2026-must-be-at-least-32-bytes";
    public static final String DEV_ENCRYPTION_KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    public static final String DEV_DB_PASSWORD = "SmartErp@2026";

    @Override
    public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        boolean dev = Arrays.stream(env.getActiveProfiles()).anyMatch(p -> p.equalsIgnoreCase("dev"))
                || (env.getActiveProfiles().length == 0 && Arrays.stream(env.getDefaultProfiles()).anyMatch(p -> p.equalsIgnoreCase("dev")));
        String jwt = env.getProperty("app.jwt.secret", "");
        String enc = env.getProperty("app.security.encryption-key", "");
        String dbPwd = env.getProperty("spring.datasource.password", "");
        List<String> problems = new ArrayList<>();
        if (jwt == null || jwt.isBlank()) problems.add("JWT_SECRET（app.jwt.secret）未配置");
        else if (jwt.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) problems.add("JWT_SECRET 长度不足 32 字节");
        else if (DEV_JWT_SECRET.equals(jwt) || jwt.toLowerCase(Locale.ROOT).startsWith("smart-erp-dev")) problems.add("JWT_SECRET 使用了开发默认值");
        if (enc == null || enc.isBlank()) problems.add("APP_ENCRYPTION_KEY（app.security.encryption-key）未配置");
        else if (!enc.trim().matches("(?i)[0-9a-f]{64}")) problems.add("APP_ENCRYPTION_KEY 必须为 64 位十六进制");
        else if (DEV_ENCRYPTION_KEY.equalsIgnoreCase(enc.trim())) problems.add("APP_ENCRYPTION_KEY 使用了开发默认值");
        if (dbPwd == null || dbPwd.isBlank()) problems.add("DB_PASSWORD（spring.datasource.password）未配置");
        else if (DEV_DB_PASSWORD.equals(dbPwd)) problems.add("DB_PASSWORD 使用了开发默认值");

        if (dev) {
            log.warn("\n==================== 安全提醒 ====================\n"
                    + "当前以 dev profile 运行，允许使用本地开发兜底密钥/数据库密码，仅限开发与联调环境！\n"
                    + "生产部署请设置 SPRING_PROFILES_ACTIVE=prod，并通过环境变量 JWT_SECRET、APP_ENCRYPTION_KEY、DB_PASSWORD 注入高熵密钥。\n"
                    + (problems.isEmpty() ? "" : "当前检测到：" + String.join("；", problems) + "\n")
                    + "==================================================");
            return;
        }
        if (!problems.isEmpty()) {
            String msg = "生产环境安全配置校验失败：" + String.join("；", problems)
                    + "。请通过环境变量 JWT_SECRET、APP_ENCRYPTION_KEY、DB_PASSWORD 注入合法密钥后重启。";
            log.error(msg);
            throw new IllegalStateException(msg);
        }
    }
}
