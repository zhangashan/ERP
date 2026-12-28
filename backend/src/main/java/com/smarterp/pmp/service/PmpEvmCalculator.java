package com.smarterp.pmp.service;

import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpCostEntry;
import com.smarterp.pmp.entity.PmpEvmSnapshot;
import com.smarterp.pmp.entity.PmpTask;
import com.smarterp.pmp.entity.PmpTimesheet;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * EVM 挣值管理实时计算引擎：
 * - PV：按截止日期对任务计划价值线性分摊求和
 * - EV：SUM(task.plannedValuePv * task.progressPct / 100)
 * - AC：人工工时成本 + pmp_cost_entries + 已入库关联 ERP 采购单（按 ref_order_no 去重防双算）
 * - 计算 SV, CV, SPI, CPI, EAC, ETC, VAC, TCPI 及红黄绿状态灯号
 * - 聚合成本构成与时间轴 S 曲线
 */
@Component
public class PmpEvmCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public record InboundPurchaseLink(String refOrderNo, BigDecimal amount) {}

    public PmpDtos.EvmResult calculate(
            BigDecimal bac,
            LocalDate asOfDate,
            List<PmpTask> tasks,
            List<PmpTimesheet> timesheets,
            List<PmpCostEntry> costEntries,
            List<InboundPurchaseLink> inboundPurchases,
            List<PmpEvmSnapshot> snapshots
    ) {
        LocalDate today = asOfDate == null ? LocalDate.now() : asOfDate;
        BigDecimal safeBac = nz(bac).setScale(2, RoundingMode.HALF_UP);

        // 1. 计算 PV 与 EV
        BigDecimal pv = BigDecimal.ZERO;
        BigDecimal ev = BigDecimal.ZERO;
        if (tasks != null) {
            for (PmpTask t : tasks) {
                BigDecimal taskPv = nz(t.getPlannedValuePv());
                if (taskPv.signum() <= 0) continue;

                // EV = task.planned_value_pv * progress_pct / 100
                BigDecimal pct = nz(t.getProgressPct());
                ev = ev.add(taskPv.multiply(pct).divide(HUNDRED, 6, RoundingMode.HALF_UP));

                // PV 按时间线性分摊
                pv = pv.add(calcEarnedSchedulePv(taskPv, t.getPlannedStart(), t.getPlannedEnd(), today));
            }
        }
        pv = pv.setScale(2, RoundingMode.HALF_UP);
        ev = ev.setScale(2, RoundingMode.HALF_UP);

        // 2. 成本构成 & AC 计算（防双算核心逻辑）
        BigDecimal laborFromTimesheets = BigDecimal.ZERO;
        if (timesheets != null) {
            for (PmpTimesheet ts : timesheets) {
                laborFromTimesheets = laborFromTimesheets.add(nz(ts.getHours()).multiply(nz(ts.getHourlyRate())));
            }
        }

        Map<String, BigDecimal> breakdownMap = new LinkedHashMap<>();
        breakdownMap.put("LABOR", laborFromTimesheets);
        breakdownMap.put("MATERIAL", BigDecimal.ZERO);
        breakdownMap.put("OUTSOURCE", BigDecimal.ZERO);
        breakdownMap.put("OTHER", BigDecimal.ZERO);

        Set<String> recordedRefNos = new HashSet<>();
        if (costEntries != null) {
            for (PmpCostEntry ce : costEntries) {
                String type = ce.getCostType() == null ? "OTHER" : ce.getCostType().toUpperCase(Locale.ROOT);
                breakdownMap.merge(type, nz(ce.getAmount()), BigDecimal::add);
                if (ce.getRefOrderNo() != null && !ce.getRefOrderNo().isBlank()) {
                    recordedRefNos.add(normalizeRefNo(ce.getRefOrderNo()));
                }
            }
        }

        // 已入库 ERP 采购单按 ref_order_no 去重（与 pmp_cost_entries 去重，也防止采购列表内部重复）
        Set<String> countedPurchaseRefs = new HashSet<>();
        if (inboundPurchases != null) {
            for (InboundPurchaseLink link : inboundPurchases) {
                String key = link.refOrderNo() == null ? "" : normalizeRefNo(link.refOrderNo());
                if (!key.isEmpty()) {
                    if (recordedRefNos.contains(key) || !countedPurchaseRefs.add(key)) {
                        continue; // 已在 pmp_cost_entries 中计入或已累加过，防止双算
                    }
                }
                breakdownMap.merge("MATERIAL", nz(link.amount()), BigDecimal::add);
            }
        }

        List<PmpDtos.CostBreakdownItem> costBreakdown = new ArrayList<>();
        BigDecimal ac = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> e : breakdownMap.entrySet()) {
            BigDecimal amt = e.getValue().setScale(2, RoundingMode.HALF_UP);
            ac = ac.add(amt);
            costBreakdown.add(new PmpDtos.CostBreakdownItem(e.getKey(), amt));
        }
        ac = ac.setScale(2, RoundingMode.HALF_UP);

        // 3. 偏差与绩效指数
        BigDecimal sv = ev.subtract(pv).setScale(2, RoundingMode.HALF_UP);
        BigDecimal cv = ev.subtract(ac).setScale(2, RoundingMode.HALF_UP);
        BigDecimal spi = pv.signum() > 0
                ? ev.divide(pv, 2, RoundingMode.HALF_UP)
                : BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);
        BigDecimal cpi = ac.signum() > 0
                ? ev.divide(ac, 2, RoundingMode.HALF_UP)
                : BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);

        // 使用高精度 CPI 算 EAC，避免舍入放大误差
        BigDecimal eac;
        if (ac.signum() > 0 && ev.signum() > 0) {
            BigDecimal exactCpi = ev.divide(ac, 8, RoundingMode.HALF_UP);
            eac = safeBac.divide(exactCpi, 2, RoundingMode.HALF_UP);
        } else {
            eac = safeBac;
        }
        BigDecimal etc = eac.subtract(ac).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal vac = safeBac.subtract(eac).setScale(2, RoundingMode.HALF_UP);

        // TCPI = (BAC - EV) / (BAC - AC)
        BigDecimal remainingFunds = safeBac.subtract(ac);
        BigDecimal tcpi = remainingFunds.signum() > 0
                ? safeBac.subtract(ev).divide(remainingFunds, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        String scheduleStatus = statusLight(spi);
        String costStatus = statusLight(cpi);

        // 4. S 曲线按时间轴升序聚合
        TreeMap<LocalDate, PmpDtos.SCurvePoint> curveMap = new TreeMap<>();
        if (snapshots != null) {
            for (PmpEvmSnapshot s : snapshots) {
                if (s.getSnapshotDate() == null) continue;
                curveMap.put(s.getSnapshotDate(), new PmpDtos.SCurvePoint(
                        s.getSnapshotDate(),
                        nz(s.getPv()).setScale(2, RoundingMode.HALF_UP),
                        nz(s.getEv()).setScale(2, RoundingMode.HALF_UP),
                        nz(s.getAc()).setScale(2, RoundingMode.HALF_UP),
                        nz(s.getBac()).setScale(2, RoundingMode.HALF_UP)
                ));
            }
        }
        // 用实时计算值补齐/刷新当日点位，确保 S 曲线最新节点与实时 EVM 一致
        curveMap.put(today, new PmpDtos.SCurvePoint(today, pv, ev, ac, safeBac));

        return new PmpDtos.EvmResult(
                safeBac, pv, ev, ac, sv, cv, spi, cpi, eac, etc, vac, tcpi,
                scheduleStatus, costStatus, costBreakdown, new ArrayList<>(curveMap.values())
        );
    }

    private BigDecimal calcEarnedSchedulePv(BigDecimal taskPv, LocalDate start, LocalDate end, LocalDate today) {
        if (start == null && end == null) {
            return taskPv;
        }
        if (end != null && !today.isBefore(end)) {
            return taskPv;
        }
        if (start != null && today.isBefore(start)) {
            return BigDecimal.ZERO;
        }
        if (start != null && end != null) {
            long totalDays = ChronoUnit.DAYS.between(start, end) + 1;
            if (totalDays <= 1) return taskPv;
            long elapsedDays = ChronoUnit.DAYS.between(start, today) + 1;
            if (elapsedDays <= 0) return BigDecimal.ZERO;
            if (elapsedDays >= totalDays) return taskPv;
            return taskPv.multiply(BigDecimal.valueOf(elapsedDays))
                    .divide(BigDecimal.valueOf(totalDays), 6, RoundingMode.HALF_UP);
        }
        return taskPv;
    }

    private String statusLight(BigDecimal index) {
        if (index.compareTo(new BigDecimal("0.95")) >= 0) return "GREEN";
        if (index.compareTo(new BigDecimal("0.85")) >= 0) return "YELLOW";
        return "RED";
    }

    private String normalizeRefNo(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
