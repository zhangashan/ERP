package com.smarterp.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public final class V {
    private V() {}
    public static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter NO = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final AtomicInteger SEQ = new AtomicInteger((int) (System.nanoTime() % 1000));

    public static boolean blank(String s) { return s == null || s.isBlank(); }

    public static String req(String s, String label, int max) {
        if (blank(s)) throw BizException.bad(label + "不能为空");
        String t = s.trim();
        if (t.length() > max) throw BizException.bad(label + "长度不能超过 " + max);
        return t;
    }

    public static String opt(String s, String label, int max) {
        if (blank(s)) return null;
        String t = s.trim();
        if (t.length() > max) throw BizException.bad(label + "长度不能超过 " + max);
        return t;
    }

    public static <T> T req(T v, String label) {
        if (v == null) throw BizException.bad(label + "不能为空");
        return v;
    }

    public static String oneOf(String s, String label, String... allowed) {
        if (s == null || !Set.of(allowed).contains(s)) throw BizException.bad(label + "取值无效，可选：" + String.join("/", allowed));
        return s;
    }

    public static BigDecimal qty(BigDecimal q, String label) {
        req(q, label);
        if (q.signum() <= 0) throw BizException.bad(label + "必须大于 0");
        if (q.stripTrailingZeros().scale() > 3) throw BizException.bad(label + "最多保留 3 位小数");
        if (q.compareTo(new BigDecimal("999999999")) > 0) throw BizException.bad(label + "超出允许范围");
        return q.setScale(3, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal money(BigDecimal p, String label) {
        req(p, label);
        if (p.signum() < 0) throw BizException.bad(label + "不能为负数");
        if (p.stripTrailingZeros().scale() > 2) throw BizException.bad(label + "最多保留 2 位小数");
        if (p.compareTo(new BigDecimal("9999999999.99")) > 0) throw BizException.bad(label + "超出允许范围");
        return p.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal subtotal(BigDecimal q, BigDecimal p) {
        BigDecimal s = q.multiply(p).setScale(2, RoundingMode.HALF_UP);
        if (s.compareTo(new BigDecimal("999999999999.99")) > 0) throw BizException.bad("金额超出允许范围");
        return s;
    }

    public static BigDecimal q3(BigDecimal v) { return (v == null ? BigDecimal.ZERO : v).setScale(3, RoundingMode.HALF_UP); }
    public static BigDecimal m2(BigDecimal v) { return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP); }

    public static LocalDate date(String s, String label) {
        if (blank(s)) return null;
        try { return LocalDate.parse(s.trim()); }
        catch (DateTimeParseException e) { throw BizException.bad(label + "格式应为 yyyy-MM-dd"); }
    }

    public static String orderNo(String prefix) {
        int n = Math.floorMod(SEQ.incrementAndGet(), 1000);
        return prefix + LocalDateTime.now().format(NO) + String.format("%03d", n);
    }

    public static String fmt(LocalDateTime t) { return t == null ? "" : t.format(DT); }

    public static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
