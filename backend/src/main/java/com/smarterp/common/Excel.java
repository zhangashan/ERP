package com.smarterp.common;

import com.alibaba.excel.EasyExcel;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

public final class Excel {
    private Excel() {}
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** MED-04：单次导出最大行数。 */
    public static final int MAX_EXPORT_ROWS = 20000;

    /**
     * HIGH-06：公式注入中和。字符串本身或以空白/控制字符开头后紧跟 = + - @ 时前置单引号；
     * 以 \t 或 \r 开头的字符串同样中和。非字符串（数字、日期等）保持原类型不变。
     */
    public static Object sanitizeCell(Object v) {
        if (!(v instanceof String s) || s.isEmpty()) return v;
        if (s.charAt(0) == '\'') return s;
        char first = s.charAt(0);
        if (first == '\t' || first == '\r') return "'" + s;
        int i = 0;
        while (i < s.length() && (Character.isWhitespace(s.charAt(i)) || Character.isISOControl(s.charAt(i)) || s.charAt(i) == '\uFEFF')) i++;
        if (i >= s.length()) return s;
        char c = s.charAt(i);
        if (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') return "'" + s;
        return s;
    }

    public static List<List<Object>> sanitizeRows(List<List<Object>> rows) {
        if (rows == null) return List.of();
        List<List<Object>> out = new ArrayList<>(rows.size());
        for (List<Object> r : rows) {
            if (r == null) { out.add(List.of()); continue; }
            List<Object> nr = new ArrayList<>(r.size());
            for (Object v : r) nr.add(sanitizeCell(v));
            out.add(nr);
        }
        return out;
    }

    public static ResponseEntity<byte[]> download(String prefix, String sheet, List<String> headers, List<List<Object>> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<List<String>> head = headers.stream().map(h -> List.of(String.valueOf(sanitizeCell(h)))).toList();
        EasyExcel.write(out).head(head).sheet(sheet).doWrite(sanitizeRows(rows));
        String name = prefix + "_" + LocalDateTime.now().format(TS) + ".xlsx";
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + name)
                .body(out.toByteArray());
    }
}
