package com.smarterp.security;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.smarterp.common.Db;

/** RFC 6238 TOTP（HmacSHA1，6 位，30 秒，±1 窗口）。 */
@Service
@Slf4j
public class TotpService {
    private static final String B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private final SecureRandom random = new SecureRandom();
    private final Map<Integer, Long> lastStep = new ConcurrentHashMap<>();
    private final String issuer;
    /** LOW-03：可选的数据库访问；为空（如纯单元测试）时降级为内存防重放。 */
    private Db db;

    public TotpService(@Value("${app.security.totp-issuer}") String issuer) { this.issuer = issuer; }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDb(Db db) { this.db = db; }

    public String newSecret() {
        byte[] b = new byte[20];
        random.nextBytes(b);
        return encode(b);
    }

    public String otpauthUrl(String username, String secret) {
        return "otpauth://totp/" + enc(issuer) + ":" + enc(username) + "?secret=" + secret + "&issuer=" + enc(issuer);
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20"); }

    public String qrDataUrl(String content) {
        try {
            BitMatrix m = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 240, 240,
                    Map.of(EncodeHintType.CHARACTER_SET, "UTF-8", EncodeHintType.MARGIN, 1));
            BufferedImage img = new BufferedImage(m.getWidth(), m.getHeight(), BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < m.getWidth(); x++)
                for (int y = 0; y < m.getHeight(); y++)
                    img.setRGB(x, y, m.get(x, y) ? 0x000000 : 0xFFFFFF);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("二维码生成失败", e);
        }
    }

    /** 校验动态码，同一用户同一步长的动态码只允许使用一次。 */
    public boolean verify(String secret, String code) { return verify(null, secret, code); }

    public boolean verify(Integer userId, String secret, String code) {
        if (secret == null || code == null || !code.matches("\\d{6}")) return false;
        byte[] key = decode(secret);
        long now = System.currentTimeMillis() / 1000 / 30;
        for (long step = now - 1; step <= now + 1; step++) {
            String expected = generate(key, step);
            if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII), code.getBytes(StandardCharsets.US_ASCII))) {
                if (userId == null) return true;
                return consumeStep(userId, step);
            }
        }
        return false;
    }

    /**
     * LOW-03：登记已使用的时间片。持久化到 sys_totp_used_codes（唯一键 user_id + time_step），
     * 且只接受比该用户已使用最大时间片更大的步长，重启后依然防重放。仅在未注入 Db（纯单测）时使用内存记录；数据库异常时故障关闭。
     */
    private boolean consumeStep(Integer userId, long step) {
        boolean[] ok = {false};
        lastStep.compute(userId, (k, prev) -> {
            if (prev != null && prev >= step) return prev;
            ok[0] = true;
            return step;
        });
        if (!ok[0]) return false;
        Db d = db;
        if (d == null) return true;
        try {
            Long max = d.list("SELECT MAX(time_step) AS m FROM sys_totp_used_codes WHERE user_id = ?", userId).stream()
                    .findFirst().map(r -> r.get("m")).filter(java.util.Objects::nonNull).map(v -> ((Number) v).longValue()).orElse(null);
            if (max != null && max >= step) {
                lastStep.put(userId, max);
                return false;
            }
            d.update("INSERT INTO sys_totp_used_codes (user_id, time_step, created_at) VALUES (?, ?, NOW())", userId, step);
            // 清理过期时间片，避免无限增长
            d.update("DELETE FROM sys_totp_used_codes WHERE user_id = ? AND time_step < ?", userId, step - 20);
            return true;
        } catch (org.springframework.dao.DuplicateKeyException e) {
            return false;
        } catch (RuntimeException e) {
            // LOW-03：数据库异常时故障关闭，拒绝本次验证码
            log.error("TOTP 已用时间片持久化失败，按故障关闭拒绝本次验证: {}", e.getMessage());
            return false;
        }
    }

    public void reset(Integer userId) {
        lastStep.remove(userId);
        Db d = db;
        if (d != null && userId != null) {
            try { d.update("DELETE FROM sys_totp_used_codes WHERE user_id = ?", userId); }
            catch (RuntimeException e) { log.debug("清理 TOTP 已用时间片失败: {}", e.getMessage()); }
        }
    }

    public static String generate(byte[] key, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] h = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int o = h[h.length - 1] & 0x0f;
            int bin = ((h[o] & 0x7f) << 24) | ((h[o + 1] & 0xff) << 16) | ((h[o + 2] & 0xff) << 8) | (h[o + 3] & 0xff);
            return String.format("%06d", bin % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String encode(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte b : data) {
            buf = (buf << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) { sb.append(B32.charAt((buf >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) sb.append(B32.charAt((buf << (5 - bits)) & 31));
        return sb.toString();
    }

    public static byte[] decode(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buf = 0, bits = 0;
        for (char c : s.toUpperCase().toCharArray()) {
            int v = B32.indexOf(c);
            if (v < 0) continue;
            buf = (buf << 5) | v;
            bits += 5;
            if (bits >= 8) { out.write((buf >> (bits - 8)) & 0xff); bits -= 8; }
        }
        return out.toByteArray();
    }
}
