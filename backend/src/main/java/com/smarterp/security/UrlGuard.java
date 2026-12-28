package com.smarterp.security;

import com.smarterp.common.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.IDN;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * AI 上游地址统一安全校验器（HIGH-01 SSRF 防护）。
 * 仅允许 http/https；拒绝 userinfo；解析主机全部 IP，拦截回环、私网、链路本地、未指定、组播、
 * IPv6 ULA 以及 IPv4-mapped / NAT64 / 6to4 中内嵌的受限 IPv4。
 * 仅当 app.ai.allow-private-url=true 时放行内网/回环地址。
 */
@Component
public class UrlGuard {
    private final boolean allowPrivate;
    /** HIGH-01：精准放行的内网主机（主机名或 IP，小写）。 */
    private final Set<String> allowedPrivateHosts;

    public UrlGuard(@Value("${app.ai.allow-private-url:false}") boolean allowPrivate) {
        this(allowPrivate, "");
    }

    @org.springframework.beans.factory.annotation.Autowired
    public UrlGuard(@Value("${app.ai.allow-private-url:false}") boolean allowPrivate,
                    @Value("${app.ai.allowed-private-hosts:}") String allowedPrivateHosts) {
        this.allowPrivate = allowPrivate;
        Set<String> set = new HashSet<>();
        if (allowedPrivateHosts != null) {
            for (String h : allowedPrivateHosts.split(",")) {
                String n = normalizeHost(h);
                if (!n.isEmpty()) set.add(n);
            }
        }
        this.allowedPrivateHosts = set;
    }

    private static String normalizeHost(String h) {
        if (h == null) return "";
        String s = h.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("[") && s.endsWith("]")) s = s.substring(1, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        if (s.startsWith("::ffff:") && s.indexOf('.') > 0) s = s.substring(7);
        return s;
    }

    public Set<String> allowedPrivateHosts() { return Collections.unmodifiableSet(allowedPrivateHosts); }

    public boolean isAllowPrivate() { return allowPrivate; }

    /** 校验并返回去除尾部斜杠的 URL。 */
    public String check(String url) {
        if (url == null || url.isBlank()) throw BizException.bad("Base URL 不能为空");
        String u = url.trim();
        if (u.length() > 512) throw BizException.bad("Base URL 长度不能超过 512");
        URI uri;
        try {
            uri = new URI(u);
        } catch (Exception e) {
            throw BizException.bad("Base URL 格式错误");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")))
            throw BizException.bad("Base URL 必须是有效的 http/https 地址");
        if (uri.getRawUserInfo() != null || uri.getRawAuthority() == null || uri.getRawAuthority().contains("@"))
            throw BizException.bad("Base URL 不允许包含用户认证信息");
        String host = uri.getHost();
        if (host == null || host.isBlank()) throw BizException.bad("Base URL 必须是有效的 http/https 地址");
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        int zone = host.indexOf('%');
        if (zone > 0) host = host.substring(0, zone);
        checkHost(host);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public void checkHost(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        InetAddress[] addrs;
        try {
            if (isIpLiteral(h)) {
                addrs = new InetAddress[]{InetAddress.getByName(h)};
            } else {
                addrs = InetAddress.getAllByName(IDN.toASCII(h));
            }
        } catch (UnknownHostException | IllegalArgumentException e) {
            throw BizException.bad("无法解析 Base URL 主机名");
        }
        if (addrs.length == 0) throw BizException.bad("无法解析 Base URL 主机名");
        if (allowPrivate) return;
        // 主机名本身在白名单中：精准放行
        if (allowedPrivateHosts.contains(h)) return;
        for (InetAddress a : addrs) {
            if (isBlocked(a) && !hostListed(a))
                throw BizException.bad("出于安全策略，禁止将内网、回环、链路本地或保留地址作为 AI Base URL");
        }
    }

    private boolean hostListed(InetAddress a) {
        if (allowedPrivateHosts.isEmpty()) return false;
        String ip = normalizeHost(a.getHostAddress());
        if (allowedPrivateHosts.contains(ip)) return true;
        // 白名单写的是主机名时，比对其解析结果
        for (String allowed : allowedPrivateHosts) {
            if (isIpLiteral(allowed)) continue;
            try {
                for (InetAddress x : InetAddress.getAllByName(IDN.toASCII(allowed))) {
                    if (normalizeHost(x.getHostAddress()).equals(ip)) return true;
                }
            } catch (UnknownHostException ignored) {
                // 白名单主机无法解析则跳过
            }
        }
        return false;
    }

    private static boolean isIpLiteral(String h) {
        if (h.indexOf(':') >= 0) return true;
        return h.matches("[0-9.]+") || h.matches("0x[0-9a-f]+");
    }

    /** 判断地址是否属于受限范围。 */
    public static boolean isBlocked(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress() || addr.isMulticastAddress()) return true;
        byte[] b = addr.getAddress();
        if (addr instanceof Inet4Address || b.length == 4) return blockedV4(b, 0);
        if (b.length != 16) return true;
        int b0 = b[0] & 0xff;
        // fc00::/7 unique local
        if ((b0 & 0xfe) == 0xfc) return true;
        // fe80::/10 link local (covered by isLinkLocalAddress, kept for clarity)
        if (b0 == 0xfe && ((b[1] & 0xc0) == 0x80)) return true;
        boolean prefixZero = true;
        for (int i = 0; i < 10; i++) if (b[i] != 0) { prefixZero = false; break; }
        // IPv4-mapped ::ffff:a.b.c.d and IPv4-compatible ::a.b.c.d
        if (prefixZero && (((b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) || (b[10] == 0 && b[11] == 0))) {
            if (blockedV4(b, 12)) return true;
        }
        // NAT64 well-known prefix 64:ff9b::/96
        if ((b[0] & 0xff) == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) {
            boolean mid = true;
            for (int i = 4; i < 12; i++) if (b[i] != 0) { mid = false; break; }
            if (mid && blockedV4(b, 12)) return true;
        }
        // 6to4 2002:V4::/16
        if ((b[0] & 0xff) == 0x20 && (b[1] & 0xff) == 0x02 && blockedV4(b, 2)) return true;
        return addr instanceof Inet6Address && false;
    }

    private static boolean blockedV4(byte[] b, int off) {
        int a = b[off] & 0xff, c = b[off + 1] & 0xff;
        if (a == 0) return true;                       // 0.0.0.0/8
        if (a == 10) return true;                      // 10.0.0.0/8
        if (a == 127) return true;                     // 127.0.0.0/8
        if (a == 169 && c == 254) return true;         // 169.254.0.0/16 (含云元数据)
        if (a == 172 && c >= 16 && c <= 31) return true; // 172.16.0.0/12
        if (a == 192 && c == 168) return true;         // 192.168.0.0/16
        if (a == 100 && c >= 64 && c <= 127) return true; // 100.64.0.0/10 CGNAT
        if (a >= 224) return true;                     // 组播与保留 224.0.0.0/3
        return false;
    }
}
