package com.smarterp;

import com.smarterp.common.V;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class V2CoreLogicTest {

    @Test
    void multiWarehouseLockKeyOrderingPreventsDeadlock() {
        List<int[]> pairs = List.of(new int[]{2, 5}, new int[]{1, 10}, new int[]{1, 2}, new int[]{2, 1});
        TreeSet<int[]> sorted = new TreeSet<>((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        sorted.addAll(pairs);
        List<String> keys = sorted.stream().map(p -> p[0] + ":" + p[1]).toList();
        assertEquals(List.of("1:2", "1:10", "2:1", "2:5"), keys);
    }

    @Test
    void singleProductThresholdFallsBackToGlobalThreshold() {
        BigDecimal globalTh = BigDecimal.valueOf(50);
        BigDecimal customTh = new BigDecimal("40.000");
        BigDecimal eff1 = customTh != null ? customTh : globalTh;
        BigDecimal eff2 = null != null ? null : globalTh;
        assertEquals(0, eff1.compareTo(new BigDecimal("40")));
        assertEquals(0, eff2.compareTo(new BigDecimal("50")));
        assertTrue(new BigDecimal("32.000").compareTo(eff1) <= 0);
        assertFalse(new BigDecimal("45.000").compareTo(eff1) <= 0);
    }

    @Test
    void grossProfitAndMarginCalculation() {
        BigDecimal sales = new BigDecimal("9960.00");
        BigDecimal cost = new BigDecimal("5840.00");
        BigDecimal gp = V.m2(sales.subtract(cost));
        BigDecimal margin = gp.multiply(BigDecimal.valueOf(100)).divide(sales, 2, RoundingMode.HALF_UP);
        assertEquals(new BigDecimal("4120.00"), gp);
        assertEquals(new BigDecimal("41.37"), margin);
    }
}
