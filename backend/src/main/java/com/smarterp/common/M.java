package com.smarterp.common;

import java.util.LinkedHashMap;
import java.util.Map;

public final class M {
    private M() {}
    public static Map<String, Object> of(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
}
