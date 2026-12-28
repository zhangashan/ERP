package com.smarterp.pmp.service;

import java.util.Map;

/**
 * 不可变 Map（{@code Map.of()} / {@code Map.copyOf()}）在 {@code get(null)} / {@code containsKey(null)} 时会抛出 NPE。
 * PMP 中 customerId、assigneeId、ownerId、requesterId、approverId 等外键可为空，统一经此方法做 null-safe 查询。
 */
final class PmpMaps {
    private PmpMaps() {}

    static <K, V> V get(Map<K, V> map, K key) {
        if (map == null || key == null) return null;
        return map.get(key);
    }
}
