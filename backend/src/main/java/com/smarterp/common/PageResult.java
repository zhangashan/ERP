package com.smarterp.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

public record PageResult<T>(List<T> list, long total, int page, int pageSize,
                            @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> summary) {
    public static <T> PageResult<T> of(List<T> list, long total, PageQuery q) {
        return new PageResult<>(list, total, q.getPage(), q.getPageSize(), null);
    }
    public PageResult<T> withSummary(Map<String, Object> s) {
        return new PageResult<>(list, total, page, pageSize, s);
    }
}
