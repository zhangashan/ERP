package com.smarterp.common;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import java.sql.PreparedStatement;
import java.sql.Statement;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** 只读联表查询与原子 SQL 辅助，结果列名自动转为 camelCase。 */
@Component
@RequiredArgsConstructor
public class Db {
    private final JdbcTemplate jdbc;

    private static final RowMapper<Map<String, Object>> ROW = (rs, n) -> {
        ResultSetMetaData md = rs.getMetaData();
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 1; i <= md.getColumnCount(); i++) {
            Object v = rs.getObject(i);
            if (v instanceof Timestamp t) v = t.toLocalDateTime();
            else if (v instanceof java.sql.Date d) v = d.toLocalDate();
            else if (v instanceof byte[] b) v = new String(b, java.nio.charset.StandardCharsets.UTF_8);
            m.put(camel(md.getColumnLabel(i)), v);
        }
        return m;
    };

    static String camel(String s) {
        if (s.indexOf('_') < 0) return s;
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char c : s.toCharArray()) {
            if (c == '_') { up = true; continue; }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return sb.toString();
    }

    public List<Map<String, Object>> list(String sql, Object... args) { return jdbc.query(sql, ROW, args); }

    public Map<String, Object> one(String sql, Object... args) {
        List<Map<String, Object>> l = list(sql, args);
        return l.isEmpty() ? null : l.get(0);
    }

    public long count(String sql, Object... args) {
        Long v = jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0 : v;
    }

    public boolean exists(String sql, Object... args) { return count(sql, args) > 0; }

    public BigDecimal decimal(String sql, Object... args) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class, args);
        return v == null ? BigDecimal.ZERO : v;
    }

    public List<Integer> ints(String sql, Object... args) { return jdbc.queryForList(sql, Integer.class, args); }

    public List<String> strings(String sql, Object... args) { return jdbc.queryForList(sql, String.class, args); }

    public int update(String sql, Object... args) { return jdbc.update(sql, args); }

    public int insertId(String sql, Object... args) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, kh);
        Number k = kh.getKey();
        return k == null ? 0 : k.intValue();
    }

    public long insertLongId(String sql, Object... args) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            return ps;
        }, kh);
        Number k = kh.getKey();
        return k == null ? 0L : k.longValue();
    }

    public PageResult<Map<String, Object>> page(String select, String from, Where w, String orderBy, PageQuery q) {
        long total = count("SELECT COUNT(*) " + from + w.sql(), w.args());
        List<Object> args = new ArrayList<>(w.params());
        args.add(q.getPageSize());
        args.add(q.offset());
        List<Map<String, Object>> list = list(select + " " + from + w.sql() + orderBy + " LIMIT ? OFFSET ?", args.toArray());
        return PageResult.of(list, total, q);
    }

    public List<Map<String, Object>> all(String select, String from, Where w, String orderBy) {
        return list(select + " " + from + w.sql() + orderBy, w.args());
    }

    public static String in(Collection<?> ids) {
        return String.join(",", Collections.nCopies(ids.size(), "?"));
    }

    public static int i(Object o) { return o == null ? 0 : ((Number) o).intValue(); }
    public static Integer intOrNull(Object o) { return o == null ? null : ((Number) o).intValue(); }
    public static BigDecimal d(Object o) {
        if (o == null) return BigDecimal.ZERO;
        return o instanceof BigDecimal b ? b : new BigDecimal(o.toString());
    }
    public static boolean b(Object o) {
        if (o == null) return false;
        if (o instanceof Boolean x) return x;
        return ((Number) o).intValue() != 0;
    }
    public static String s(Object o) { return o == null ? null : o.toString(); }
    public static LocalDateTime t(Object o) { return (LocalDateTime) o; }
    public static LocalDate day(Object o) { if (o == null) return null; return o instanceof LocalDate x ? x : LocalDate.parse(o.toString().substring(0, 10)); }
    public static long l(Object o) { return o == null ? 0L : ((Number) o).longValue(); }

    public static class Where {
        private final List<String> clauses = new ArrayList<>();
        private final List<Object> params = new ArrayList<>();

        public Where and(String clause, Object... args) {
            clauses.add(clause);
            params.addAll(Arrays.asList(args));
            return this;
        }
        public Where eq(String col, Object v) {
            if (v != null && !(v instanceof String s && s.isBlank())) and(col + " = ?", v instanceof String s ? s.trim() : v);
            return this;
        }
        public Where like(String col, String v) {
            if (!V.blank(v)) and(col + " LIKE ?", pattern(v));
            return this;
        }
        public Where likeAny(String v, String... cols) {
            if (V.blank(v)) return this;
            String p = pattern(v);
            List<String> parts = new ArrayList<>();
            for (String c : cols) { parts.add(c + " LIKE ?"); params.add(p); }
            clauses.add("(" + String.join(" OR ", parts) + ")");
            return this;
        }
        public Where range(String col, String start, String end) {
            LocalDate s = V.date(start, "startDate");
            LocalDate e = V.date(end, "endDate");
            if (s != null && e != null && s.isAfter(e)) throw BizException.bad("startDate 不能晚于 endDate");
            if (s != null) and(col + " >= ?", s.atStartOfDay());
            if (e != null) and(col + " < ?", e.plusDays(1).atStartOfDay());
            return this;
        }
        public Where in(String col, Collection<?> ids) {
            if (ids.isEmpty()) return and("1 = 0");
            return and(col + " IN (" + Db.in(ids) + ")", ids.toArray());
        }
        public static String pattern(String v) {
            return "%" + v.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        }
        public String sql() { return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses); }
        public List<Object> params() { return params; }
        public Object[] args() { return params.toArray(); }
    }
}
