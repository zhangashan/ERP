package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private final Db db;
    private final SettingService settings;
    private final ReportService reports;

    public Map<String, Object> summary() {
        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(6);
        Db.Where w = CurrentUser.scope(new Db.Where(), "o.warehouse_id", null)
                .and("o.created_at >= ? AND o.created_at < ?", start.atStartOfDay(), today.plusDays(1).atStartOfDay());
        Map<LocalDate, Map<String, Object>> byDay = new HashMap<>();
        for (Map<String, Object> r : db.list("SELECT DATE(o.created_at) AS d,"
                + " COALESCE(SUM(CASE WHEN o.status IN ('PAID','SHIPPED') THEN o.total_amount ELSE 0 END), 0) AS amount,"
                + " COALESCE(SUM(CASE WHEN o.status <> 'CANCELLED' THEN 1 ELSE 0 END), 0) AS order_count"
                + " FROM sales_orders o" + w.sql() + " GROUP BY DATE(o.created_at)", w.args())) {
            byDay.put(Db.day(r.get("d")), r);
        }
        List<Map<String, Object>> trend = new ArrayList<>();
        BigDecimal week = BigDecimal.ZERO;
        BigDecimal todayAmount = BigDecimal.ZERO;
        long todayCount = 0;
        for (LocalDate d = start; !d.isAfter(today); d = d.plusDays(1)) {
            Map<String, Object> r = byDay.get(d);
            BigDecimal amt = V.m2(r == null ? null : Db.d(r.get("amount")));
            long cnt = r == null ? 0 : ((Number) r.get("orderCount")).longValue();
            week = week.add(amt);
            if (d.equals(today)) { todayAmount = amt; todayCount = cnt; }
            trend.add(M.of("date", d, "amount", amt, "orderCount", cnt));
        }
        int th = settings.threshold();
        Db.Where iw = CurrentUser.scope(new Db.Where(), "i.warehouse_id", null)
                .and("(i.total_stock - i.locked_stock) <= COALESCE(p.low_stock_threshold, ?)", th);
        return M.of("todayDate", today, "todaySalesAmount", V.m2(todayAmount), "todayOrderCount", todayCount,
                "lowStockProductCount", db.count("SELECT COUNT(*) FROM inventories i JOIN products p ON p.id = i.product_id" + iw.sql(), iw.args()),
                "lowStockThreshold", th, "totalProductCount", db.count("SELECT COUNT(*) FROM products"),
                "sevenDaysSalesTotal", V.m2(week), "salesTrend", trend);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> v2Overview() {
        LocalDate today = LocalDate.now();
        LocalDate monthStart = today.withDayOfMonth(1);
        Map<String, Object> gp = reports.grossProfit("PRODUCT", monthStart.toString(), today.toString(), null);
        Map<String, Object> gpSum = (Map<String, Object>) gp.get("summary");

        Db.Where pw = CurrentUser.scope(new Db.Where().eq("status", "DRAFT"), "warehouse_id", null);
        long draftPurchases = db.count("SELECT COUNT(*) FROM purchase_orders" + pw.sql(), pw.args());
        Db.Where sw = CurrentUser.scope(new Db.Where().eq("status", "PAID"), "warehouse_id", null);
        long pendingShipSales = db.count("SELECT COUNT(*) FROM sales_orders" + sw.sql(), sw.args());
        long unpaidReceivables = db.count("SELECT COUNT(*) FROM finance_bills WHERE bill_type = 'RECEIVABLE' AND status <> 'PAID'");
        long unpaidPayables = db.count("SELECT COUNT(*) FROM finance_bills WHERE bill_type = 'PAYABLE' AND status <> 'PAID'");

        Db.Where topW = CurrentUser.scope(new Db.Where().and("o.status IN ('PAID','SHIPPED')").and("o.created_at >= ?", monthStart.atStartOfDay()), "o.warehouse_id", null);
        List<Map<String, Object>> topSelling = db.list(
                "SELECT x.product_id, p.sku, p.name, SUM(x.quantity) AS sales_qty, SUM(x.subtotal) AS sales_amount"
                        + " FROM sales_orders o JOIN sales_order_items x ON x.sales_order_id = o.id JOIN products p ON p.id = x.product_id"
                        + topW.sql() + " GROUP BY x.product_id, p.sku, p.name ORDER BY sales_amount DESC LIMIT 10", topW.args());

        int globalTh = settings.threshold();
        Db.Where lowW = CurrentUser.scope(new Db.Where(), "i.warehouse_id", null)
                .and("(i.total_stock - i.locked_stock) <= COALESCE(p.low_stock_threshold, ?)", globalTh);
        List<Map<String, Object>> lowStockItems = db.list(
                "SELECT i.warehouse_id, w.name AS warehouse_name, i.product_id, p.sku, p.name,"
                        + " (i.total_stock - i.locked_stock) AS available_stock, COALESCE(p.low_stock_threshold, ?) AS threshold"
                        + " FROM inventories i JOIN warehouses w ON w.id = i.warehouse_id JOIN products p ON p.id = i.product_id"
                        + lowW.sql() + " ORDER BY available_stock ASC LIMIT 20",
                prepend(globalTh, lowW.args()));

        return M.of(
                "monthSalesAmount", gpSum.get("salesAmount"),
                "monthEstGrossProfit", gpSum.get("grossProfit"),
                "monthGrossMarginPct", gpSum.get("grossMarginPct"),
                "todoCounts", M.of(
                        "draftPurchases", draftPurchases,
                        "pendingShipSales", pendingShipSales,
                        "unpaidReceivables", unpaidReceivables,
                        "unpaidPayables", unpaidPayables),
                "topSellingProducts", topSelling,
                "lowStockItems", lowStockItems);
    }

    private static Object[] prepend(Object first, Object[] rest) {
        Object[] out = new Object[rest.length + 1];
        out[0] = first;
        System.arraycopy(rest, 0, out, 1, rest.length);
        return out;
    }
}
