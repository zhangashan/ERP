package com.smarterp.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class JwtService {
    public static final String ACCESS = "access";
    public static final String TEMP_2FA = "2fa";
    public static final long TEMP_TTL_MS = 300_000L;

    private final SecretKey key;
    private final long expirationMs;
    private final Map<String, Long> revoked = new ConcurrentHashMap<>();

    public JwtService(@Value("${app.jwt.secret}") String secret, @Value("${app.jwt.expiration-ms}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public long expiresInSeconds() { return expirationMs / 1000; }

    public String issueAccess(Integer userId, String username) { return issueAccess(userId, username, 1); }
    public String issueTemp(Integer userId, String username) { return issueTemp(userId, username, 1); }

    /** MED-01：签发时写入 token_version（claim 名 tv）。 */
    public String issueAccess(Integer userId, String username, Integer tokenVersion) { return issue(userId, username, ACCESS, expirationMs, tokenVersion); }
    public String issueTemp(Integer userId, String username, Integer tokenVersion) { return issue(userId, username, TEMP_2FA, TEMP_TTL_MS, tokenVersion); }

    /** 读取 token 中的 tv；旧 token 无 tv 时按 1 处理。 */
    public static int tokenVersion(Claims c) {
        Object v = c == null ? null : c.get("tv");
        if (v == null && c != null) v = c.get("ver");
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s) { try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return -1; } }
        return 1;
    }

    private String issue(Integer userId, String username, String type, long ttl, Integer tokenVersion) {
        long now = System.currentTimeMillis();
        return Jwts.builder().id(UUID.randomUUID().toString()).subject(String.valueOf(userId))
                .claim("username", username).claim("typ", type)
                .claim("tv", tokenVersion == null ? 1 : tokenVersion)
                .claim("ver", tokenVersion == null ? 1 : tokenVersion)
                .issuedAt(new Date(now)).expiration(new Date(now + ttl))
                .signWith(key, Jwts.SIG.HS256).compact();
    }

    public Claims parse(String token, String type) {
        if (token == null || token.isBlank()) return null;
        try {
            Claims c = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!type.equals(c.get("typ", String.class))) return null;
            if (c.getId() == null || revoked.containsKey(c.getId())) return null;
            return c;
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    public boolean revoke(String jti, long expMs) {
        long now = System.currentTimeMillis();
        revoked.entrySet().removeIf(e -> e.getValue() < now);
        return revoked.putIfAbsent(jti, expMs) == null;
    }
}
