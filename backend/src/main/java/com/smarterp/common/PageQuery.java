package com.smarterp.common;

import lombok.Data;
import java.util.Map;

@Data
public class PageQuery {
    private Integer page;
    private Integer pageSize;
    private String sortBy;
    private String sortOrder;

    public PageQuery normalize(int defaultSize) {
        if (page == null || page < 1) page = 1;
        if (page > 1_000_000) page = 1_000_000;
        if (pageSize == null || pageSize < 1) pageSize = defaultSize;
        if (pageSize > 200) pageSize = 200;
        return this;
    }

    public int offset() { return (page - 1) * pageSize; }

    public String orderBy(Map<String, String> allowed, String fallback) {
        String col = sortBy == null ? null : allowed.get(sortBy);
        if (col == null) return " ORDER BY " + fallback;
        String dir = "asc".equalsIgnoreCase(sortOrder) ? " ASC" : " DESC";
        return " ORDER BY " + col + dir + ", " + fallback;
    }
}
