package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ReportService {
    private final Db db;

    /** 39. 进销存月度汇总报表（基于 inventory_logs 精确反推期初/期末）。 */
    public Map<String, Object> inventorySummary(String month, Integer warehouseId, Integer categoryId, String keyword) {
        YearMonth ym;
        if (V.blank(month)) ym = YearMonth.now();
        else {
            try { ym = YearMonth.parse(month.trim()); }
            catch (Exception e) { throw BizException.bad("month 格式须为 yyyy-MM"); }
        }
        LocalDateTime start = ym.atDay(1).atStartOfDay();
        LocalDateTime end = ym.plusMonths(1).atDay(1).atStartOfDay();

        Db.Where pw = new Db.Where().eq("p.category_id", categoryId).likeAny(keyword, "p.name", "p.sku");
        List<Map<String, Object>> prods = db.all("SELECT p.id, p.sku, p.name, p.unit", "FROM products p", pw, " ORDER BY p.sku ASC");
        if (prods.isEmpty()) return M.of("month", ym.toString(), "list", List.of());

        List<Integer> pids = prods.stream().map(r -> Db.i(r.get("id"))).toList();
        Db.Where curW = CurrentUser.scope(new Db.Where().in("i.product_id", pids), "i.warehouse_id", warehouseId);
        Map<Integer, BigDecimal> curStock = new HashMap<>();
        for (Map<String, Object> r : db.list("SELECT i.product_id, COALESCE(SUM(i.total_stock), 0) AS qty FROM inventories i" + curW.sql() + " GROUP BY i.product_id", curW.args())) {
            curStock.put(Db.i(r.get("productId")), Db.d(r.get("qty")));
        }

        // 月末之后的净变动，用于从当前库存反推该月期末库存
        Db.Where afterW = CurrentUser.scope(new Db.Where().in("l.product_id", pids).and("l.created_at >= ?", end), "l.warehouse_id", warehouseId);
        Map<Integer, BigDecimal> afterNet = new HashMap<>();
        for (Map<String, Object> r : db.list("SELECT l.product_id, COALESCE(SUM(l.change_qty), 0) AS net FROM inventory_logs l" + afterW.sql() + " GROUP BY l.product_id", afterW.args())) {
            afterNet.put(Db.i(r.get("productId")), Db.d(r.get("net")));
        }

        // 本月入库/出库合计
        Db.Where monthW = CurrentUser.scope(new Db.Where().in("l.product_id", pids).and("l.created_at >= ? AND l.created_at < ?", start, end), "l.warehouse_id", warehouseId);
        Map<Integer, BigDecimal[]> monthInOut = new HashMap<>();
        for (Map<String, Object> r : db.list(
                "SELECT l.product_id,"
                        + " COALESCE(SUM(CASE WHEN l.change_qty > 0 THEN l.change_qty ELSE 0 END), 0) AS in_qty,"
                        + " COALESCE(SUM(CASE WHEN l.change_qty < 0 THEN -l.change_qty ELSE 0 END), 0) AS out_qty"
                        + " FROM inventory_logs l" + monthW.sql() + " GROUP BY l.product_id", monthW.args())) {
            monthInOut.put(Db.i(r.get("productId")), new BigDecimal[]{Db.d(r.get("inQty")), Db.d(r.get("outQty"))});
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> p : prods) {
            int pid = Db.i(p.get("id"));
            BigDecimal cur = curStock.getOrDefault(pid, BigDecimal.ZERO);
            BigDecimal netAfter = afterNet.getOrDefault(pid, BigDecimal.ZERO);
            BigDecimal closing = V.q3(cur.subtract(netAfter));
            BigDecimal[] io = monthInOut.getOrDefault(pid, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal inQty = V.q3(io[0]);
            BigDecimal outQty = V.q3(io[1]);
            BigDecimal opening = V.q3(closing.subtract(inQty).add(outQty));
            list.add(M.of("productId", pid, "sku", p.get("sku"), "name", p.get("name"), "unit", p.get("unit"),
                    "openingQty", opening, "inboundQty", inQty, "outboundQty", outQty, "closingQty", closing));
        }
        return M.of("month", ym.toString(), "list", list);
    }

    /** 计算商品参考单位成本：优先 default_purchase_price，成品为 NULL 或 0 时按 BOM 零件成本合计。 */
    public Map<Integer, BigDecimal> productUnitCosts() {
        Map<Integer, BigDecimal> direct = new HashMap<>();
        for (Map<String, Object> p : db.list("SELECT id, type, default_purchase_price FROM products")) {
            BigDecimal price = p.get("defaultPurchasePrice") == null ? null : Db.d(p.get("defaultPurchasePrice"));
            direct.put(Db.i(p.get("id")), price);
        }
        Map<Integer, BigDecimal> bomCost = new HashMap<>();
        for (Map<String, Object> b : db.list("SELECT b.finished_product_id, b.quantity, COALESCE(p.default_purchase_price, 0) AS part_price FROM product_boms b JOIN products p ON p.id = b.part_product_id")) {
            int fid = Db.i(b.get("finishedProductId"));
            BigDecimal c = Db.d(b.get("quantity")).multiply(Db.d(b.get("partPrice")));
            bomCost.merge(fid, c, BigDecimal::add);
        }
        Map<Integer, BigDecimal> out = new HashMap<>();
        for (var e : direct.entrySet()) {
            BigDecimal d = e.getValue();
            if (d != null && d.signum() > 0) out.put(e.getKey(), d);
            else out.put(e.getKey(), bomCost.getOrDefault(e.getKey(), BigDecimal.ZERO));
        }
        return out;
    }

    /** 40. 销售毛利分析报表（支持 PRODUCT | CUSTOMER | MONTH 维度）。 */
    public Map<String, Object> grossProfit(String dimension, String startDate, String endDate, Integer warehouseId) {
        String dim = V.blank(dimension) ? "PRODUCT" : V.oneOf(dimension, "dimension", "PRODUCT", "CUSTOMER", "MONTH");
        LocalDate sDate = V.date(startDate, "startDate");
        LocalDate eDate = V.date(endDate, "endDate");
        if (sDate == null && eDate == null) {
            eDate = LocalDate.now();
            sDate = eDate.withDayOfMonth(1);
        } else if (sDate != null && eDate != null && sDate.isAfter(eDate)) {
            throw BizException.bad("startDate 不能晚于 endDate");
        }
        Db.Where w = CurrentUser.scope(new Db.Where().and("o.status IN ('PAID','SHIPPED')"), "o.warehouse_id", warehouseId);
        if (sDate != null) w.and("o.created_at >= ?", sDate.atStartOfDay());
        if (eDate != null) w.and("o.created_at < ?", eDate.plusDays(1).atStartOfDay());

        List<Map<String, Object>> rows = db.list(
                "SELECT o.id AS order_id, o.customer_name, DATE_FORMAT(o.created_at, '%Y-%m') AS ym,"
                        + " x.product_id, p.sku, p.name AS product_name, p.unit, x.quantity, x.subtotal"
                        + " FROM sales_orders o JOIN sales_order_items x ON x.sales_order_id = o.id JOIN products p ON p.id = x.product_id"
                        + w.sql() + " ORDER BY o.created_at ASC", w.args());

        Map<Integer, BigDecimal> costs = productUnitCosts();
        BigDecimal totalSales = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        Map<String, Map<String, Object>> buckets = new LinkedHashMap<>();
        Map<String, BigDecimal[]> monthTrend = new TreeMap<>();

        for (Map<String, Object> r : rows) {
            int pid = Db.i(r.get("productId"));
            BigDecimal qty = Db.d(r.get("quantity"));
            BigDecimal sales = Db.d(r.get("subtotal"));
            BigDecimal cost = V.m2(qty.multiply(costs.getOrDefault(pid, BigDecimal.ZERO)));
            totalSales = totalSales.add(sales);
            totalCost = totalCost.add(cost);

            String ym = Db.s(r.get("ym"));
            BigDecimal[] mt = monthTrend.computeIfAbsent(ym, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            mt[0] = mt[0].add(sales);
            mt[1] = mt[1].add(cost);

            String key;
            if ("CUSTOMER".equals(dim)) key = Db.s(r.get("customerName"));
            else if ("MONTH".equals(dim)) key = ym;
            else key = String.valueOf(pid);

            Map<String, Object> b = buckets.computeIfAbsent(key, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                if ("PRODUCT".equals(dim)) {
                    m.put("productId", pid);
                    m.put("sku", r.get("sku"));
                    m.put("name", r.get("productName"));
                    m.put("unit", r.get("unit"));
                    m.put("salesQty", BigDecimal.ZERO);
                } else if ("CUSTOMER".equals(dim)) {
                    m.put("customerName", r.get("customerName"));
                    m.put("salesQty", BigDecimal.ZERO);
                } else {
                    m.put("month", ym);
                    m.put("salesQty", BigDecimal.ZERO);
                }
                m.put("salesAmount", BigDecimal.ZERO);
                m.put("estCostAmount", BigDecimal.ZERO);
                return m;
            });
            b.put("salesQty", V.q3(Db.d(b.get("salesQty")).add(qty)));
            b.put("salesAmount", V.m2(Db.d(b.get("salesAmount")).add(sales)));
            b.put("estCostAmount", V.m2(Db.d(b.get("estCostAmount")).add(cost)));
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> b : buckets.values()) {
            BigDecimal s = Db.d(b.get("salesAmount"));
            BigDecimal c = Db.d(b.get("estCostAmount"));
            BigDecimal gp = V.m2(s.subtract(c));
            BigDecimal margin = s.signum() > 0 ? gp.multiply(BigDecimal.valueOf(100)).divide(s, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2);
            b.put("grossProfit", gp);
            b.put("grossMarginPct", margin);
            list.add(b);
        }
        list.sort((a, b) -> Db.d(b.get("salesAmount")).compareTo(Db.d(a.get("salesAmount"))));

        List<Map<String, Object>> trend = new ArrayList<>();
        for (var e : monthTrend.entrySet()) {
            BigDecimal s = V.m2(e.getValue()[0]);
            BigDecimal c = V.m2(e.getValue()[1]);
            trend.add(M.of("month", e.getKey(), "salesAmount", s, "estCostAmount", c, "grossProfit", V.m2(s.subtract(c))));
        }

        totalSales = V.m2(totalSales);
        totalCost = V.m2(totalCost);
        BigDecimal totalGp = V.m2(totalSales.subtract(totalCost));
        BigDecimal totalMargin = totalSales.signum() > 0
                ? totalGp.multiply(BigDecimal.valueOf(100)).divide(totalSales, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2);

        return M.of(
                "dimension", dim,
                "summary", M.of("salesAmount", totalSales, "estCostAmount", totalCost, "grossProfit", totalGp, "grossMarginPct", totalMargin),
                "list", list,
                "trend", trend);
    }

    @SuppressWarnings("unchecked")
    public ResponseEntity<byte[]> export(String reportType, String month, String dimension, String startDate, String endDate, Integer warehouseId, Integer categoryId, String keyword) {
        String rt = V.oneOf(reportType, "reportType", "INVENTORY_SUMMARY", "GROSS_PROFIT");
        if ("INVENTORY_SUMMARY".equals(rt)) {
            Map<String, Object> data = inventorySummary(month, warehouseId, categoryId, keyword);
            List<Map<String, Object>> list = (List<Map<String, Object>>) data.get("list");
            List<List<Object>> rows = new ArrayList<>();
            for (Map<String, Object> r : list) {
                rows.add(Arrays.asList(r.get("sku"), r.get("name"), r.get("unit"), r.get("openingQty"), r.get("inboundQty"), r.get("outboundQty"), r.get("closingQty")));
            }
            return Excel.download("inventory-summary-" + data.get("month"), "进销存月报",
                    List.of("SKU", "商品名称", "单位", "期初库存", "本月入库", "本月出库", "期末库存"), rows);
        } else {
            Map<String, Object> data = grossProfit(dimension, startDate, endDate, warehouseId);
            String dim = Db.s(data.get("dimension"));
            List<Map<String, Object>> list = (List<Map<String, Object>>) data.get("list");
            List<List<Object>> rows = new ArrayList<>();
            List<String> headers;
            if ("CUSTOMER".equals(dim)) {
                headers = List.of("客户名称", "销售数量", "销售额(元)", "参考成本(元)", "预估毛利(元)", "毛利率(%)");
                for (Map<String, Object> r : list) rows.add(Arrays.asList(r.get("customerName"), r.get("salesQty"), r.get("salesAmount"), r.get("estCostAmount"), r.get("grossProfit"), r.get("grossMarginPct")));
            } else if ("MONTH".equals(dim)) {
                headers = List.of("月份", "销售数量", "销售额(元)", "参考成本(元)", "预估毛利(元)", "毛利率(%)");
                for (Map<String, Object> r : list) rows.add(Arrays.asList(r.get("month"), r.get("salesQty"), r.get("salesAmount"), r.get("estCostAmount"), r.get("grossProfit"), r.get("grossMarginPct")));
            } else {
                headers = List.of("SKU", "商品名称", "单位", "销售数量", "销售额(元)", "参考成本(元)", "预估毛利(元)", "毛利率(%)");
                for (Map<String, Object> r : list) rows.add(Arrays.asList(r.get("sku"), r.get("name"), r.get("unit"), r.get("salesQty"), r.get("salesAmount"), r.get("estCostAmount"), r.get("grossProfit"), r.get("grossMarginPct")));
            }
            return Excel.download("gross-profit-" + dim.toLowerCase(), "毛利分析报表", headers, rows);
        }
    }
}
