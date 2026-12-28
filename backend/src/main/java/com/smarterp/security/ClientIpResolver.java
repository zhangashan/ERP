package com.smarterp.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 客户端 IP 解析（LOW-01）：仅当直接连接方 remoteAddr 属于受信任代理白名单时才采信 X-Forwarded-For。
 * 白名单通过 app.security.trusted-proxies 配置（逗号分隔），默认 127.0.0.1、::1、0:0:0:0:0:0:0:1。
 */
@Component
public class ClientIpResolver {
    private static volatile ClientIpResolver instance;
    private final Set<String> trusted;

    public ClientIpResolver(@Value("${app.security.trusted-proxies:127.0.0.1,::1,0:0:0:0:0:0:0:1}") String proxies) {
        Set<String> s = new HashSet<>();
        if (proxies != null) for (String p : proxies.split(",")) if (!p.isBlank()) s.add(normalize(p));
        this.trusted = s;
        instance = this;
    }

    private static String normalize(String ip) {
        if (ip == null) return "";
        String s = ip.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("[") && s.contains("]")) s = s.substring(1, s.indexOf(']'));
        if (s.startsWith("::ffff:") && s.indexOf('.') > 0) s = s.substring(7);
        return s;
    }

    public boolean isTrustedProxy(String remoteAddr) {
        return remoteAddr != null && trusted.contains(normalize(remoteAddr));
    }

    public String resolve(HttpServletRequest req) {
        if (req == null) return null;
        String remote = req.getRemoteAddr();
        if (isTrustedProxy(remote)) {
            String xff = req.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                // LOW-01：从右向左跳过受信任代理，取第一个非受信任 IP；客户端伪造的左侧地址不会被采信
                String[] parts = xff.split(",");
                for (int i = parts.length - 1; i >= 0; i--) {
                    String candidate = parts[i].trim();
                    if (candidate.isEmpty() || candidate.length() > 64) continue;
                    if (!isTrustedProxy(candidate)) return candidate;
                }
            }
        }
        return remote;
    }

    /** 供非 Spring 管理的静态调用；容器未初始化时退化为 remoteAddr。 */
    public static String current() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) return null;
        HttpServletRequest req = attrs.getRequest();
        ClientIpResolver r = instance;
        return r != null ? r.resolve(req) : req.getRemoteAddr();
    }
}
