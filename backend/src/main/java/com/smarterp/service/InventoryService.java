package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.entity.InventoryLog;
import com.smarterp.mapper.InventoryLogMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private final Db db;
    private final InventoryLogMapper logMapper;
    private final SettingService settings;
    private final NotificationService notifications;

    /** 已加行锁的库存行，仅在持锁事务内使用。 */
    public static final class Stock {
        final int id;
        final int warehouseId;
        final int productId;
        BigDecimal total;
        BigDecimal locked;
        Stock(Map<String, Object> r) {
            id = Db.i(r.get("id"));
            warehouseId = Db.i(r.get("warehouseId"));
            productId = Db.i(r.get("productId"));
            total = Db.d(r.get("totalStock"));
            locked = Db.d(r.get("lockedStock"));
        }
        public int warehouseId() { return warehouseId; }
        public int productId() { return productId; }
        public BigDecimal available() { return total.subtract(locked); }
        public BigDecimal total() { return total; }
        public BigDecimal locked() { return locked; }
    }

    /**
     * 按 productId 升序对单仓库存行加 FOR UPDATE 行锁。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Map<Integer, Stock> lockStocks(Integer warehouseId, Collection<Integer> productIds, boolean createMissing) {
        Map<Integer, Stock> out = new TreeMap<>();
        for (Integer pid : new TreeSet<>(productIds)) {
            if (createMissing) {
                db.update("INSERT INTO inventories (warehouse_id, product_id, total_stock, locked_stock) VALUES (?, ?, 0, 0) ON DUPLICATE KEY UPDATE id = id", warehouseId, pid);
            }
            Map<String, Object> r = db.one("SELECT id, warehouse_id, product_id, total_stock, locked_stock FROM inventories WHERE warehouse_id = ? AND product_id = ? FOR UPDATE", warehouseId, pid);
            if (r != null) out.put(pid, new Stock(r));
        }
        return out;
    }

    /**
     * 跨仓场景严格按 (warehouse_id, product_id) 升序加 FOR UPDATE 行锁，防止并发死锁。
     * 返回 key = warehouseId + ":" + productId。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Map<String, Stock> lockStocksMulti(Collection<int[]> warehouseProductPairs, boolean createMissing) {
        TreeSet<int[]> sorted = new TreeSet<>((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        sorted.addAll(warehouseProductPairs);
        Map<String, Stock> out = new LinkedHashMap<>();
        for (int[] pair : sorted) {
            int wid = pair[0], pid = pair[1];
            if (createMissing) {
                db.update("INSERT INTO inventories (warehouse_id, product_id, total_stock, locked_stock) VALUES (?, ?, 0, 0) ON DUPLICATE KEY UPDATE id = id", wid, pid);
            }
            Map<String, Object> r = db.one("SELECT id, warehouse_id, product_id, total_stock, locked_stock FROM inventories WHERE warehouse_id = ? AND product_id = ? FOR UPDATE", wid, pid);
            if (r != null) out.put(wid + ":" + pid, new Stock(r));
        }
        return out;
    }

    public BigDecimal effectiveThreshold(Integer productId) {
        Map<String, Object> p = db.one("SELECT low_stock_threshold FROM products WHERE id = ?", productId);
        if (p != null && p.get("lowStockThreshold") != null) return Db.d(p.get("lowStockThreshold"));
        return BigDecimal.valueOf(settings.threshold());
    }

    private void checkLowStockNotify(Stock s) {
        BigDecimal th = effectiveThreshold(s.productId);
        if (s.available().compareTo(th) <= 0) {
            notifications.notifyLowStock(s.warehouseId, s.productId, s.available(), th);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void changeTotal(Stock s, BigDecimal delta, String bizType, String refNo, String remark) {
        BigDecimal before = s.total;
        BigDecimal after = before.add(delta);
        if (after.compareTo(s.locked) < 0) throw BizException.stock("库存不足");
        int n = db.update("UPDATE inventories SET total_stock = total_stock + ? WHERE id = ? AND total_stock + ? >= locked_stock", delta, s.id, delta);
        if (n != 1) throw BizException.stock("库存不足");
        s.total = after;
        writeLog(s, delta, before, after, bizType, refNo, remark);
        if (delta.signum() < 0) checkLowStockNotify(s);
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void reserve(Stock s, BigDecimal qty) {
        int n = db.update("UPDATE inventories SET locked_stock = locked_stock + ? WHERE id = ? AND total_stock - locked_stock >= ?", qty, s.id, qty);
        if (n != 1) throw BizException.stock("可用库存不足");
        s.locked = s.locked.add(qty);
        checkLowStockNotify(s);
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void release(Stock s, BigDecimal qty) {
        int n = db.update("UPDATE inventories SET locked_stock = locked_stock - ? WHERE id = ? AND locked_stock >= ?", qty, s.id, qty);
        if (n != 1) throw BizException.state("锁定库存数据异常");
        s.locked = s.locked.subtract(qty);
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void shipReserved(Stock s, BigDecimal qty, String refNo) {
        BigDecimal before = s.total;
        int n = db.update("UPDATE inventories SET total_stock = total_stock - ?, locked_stock = locked_stock - ? WHERE id = ? AND total_stock >= ? AND locked_stock >= ?", qty, qty, s.id, qty, qty);
        if (n != 1) throw BizException.stock("库存不足，无法发货");
        s.total = before.subtract(qty);
        s.locked = s.locked.subtract(qty);
        writeLog(s, qty.negate(), before, s.total, "SALE", refNo, "销售出库");
        checkLowStockNotify(s);
    }

    private void writeLog(Stock s, BigDecimal delta, BigDecimal before, BigDecimal after, String bizType, String refNo, String remark) {
        InventoryLog l = new InventoryLog();
        l.setWarehouseId(s.warehouseId);
        l.setProductId(s.productId);
        l.setChangeQty(delta);
        l.setBeforeStock(before);
        l.setAfterStock(after);
        l.setBizType(bizType);
        l.setRefOrderNo(refNo);
        l.setRemark(remark);
        l.setOperatorId(CurrentUser.id());
        logMapper.insert(l);
    }

    private static final String SELECT = "SELECT i.id, i.warehouse_id, w.name AS warehouse_name, i.product_id, p.sku, p.name AS product_name, p.type AS product_type, p.unit,"
            + " p.low_stock_threshold, i.total_stock, i.locked_stock, (i.total_stock - i.locked_stock) AS available_stock, i.updated_at";
    private static final String FROM = "FROM inventories i JOIN warehouses w ON w.id = i.warehouse_id JOIN products p ON p.id = i.product_id";
    private static final Map<String, String> SORT = Map.of("totalStock", "i.total_stock", "lockedStock", "i.locked_stock",
            "availableStock", "available_stock", "updatedAt", "i.updated_at", "sku", "p.sku", "productName", "p.name");

    private Db.Where where(Integer warehouseId, String keyword) {
        return CurrentUser.scope(new Db.Where().likeAny(keyword, "p.name", "p.sku"), "i.warehouse_id", warehouseId);
    }

    private static boolean markLow(Map<String, Object> r, BigDecimal globalTh) {
        BigDecimal th = r.get("lowStockThreshold") != null ? Db.d(r.get("lowStockThreshold")) : globalTh;
        r.put("threshold", th);
        boolean low = Db.d(r.get("availableStock")).compareTo(th) <= 0;
        r.put("isLowStock", low);
        return low;
    }

    public PageResult<Map<String, Object>> list(Integer warehouseId, String keyword, PageQuery q) {
        q.normalize(10);
        int th = settings.threshold();
        BigDecimal globalTh = BigDecimal.valueOf(th);
        PageResult<Map<String, Object>> p = db.page(SELECT, FROM, where(warehouseId, keyword), q.orderBy(SORT, "i.id ASC"), q);
        int avail = 0, low = 0;
        for (Map<String, Object> r : p.list()) {
            if (markLow(r, globalTh)) low++;
            if (Db.d(r.get("availableStock")).signum() > 0) avail++;
        }
        return p.withSummary(M.of("matchedCount", p.total(), "pageAvailableCount", avail, "pageLowStockCount", low, "lowStockThreshold", th));
    }

    public ResponseEntity<byte[]> export(Integer warehouseId, String keyword, PageQuery q) {
        BigDecimal globalTh = BigDecimal.valueOf(settings.threshold());
        List<List<Object>> rows = new ArrayList<>();
        // MED-04：导出最多 20000 行
        for (Map<String, Object> r : db.all(SELECT, FROM, where(warehouseId, keyword), q.orderBy(SORT, "i.id ASC") + " LIMIT " + Excel.MAX_EXPORT_ROWS)) {
            boolean low = markLow(r, globalTh);
            rows.add(Arrays.asList(r.get("productName"), r.get("sku"), "PART".equals(r.get("productType")) ? "零件" : "成品", r.get("unit"),
                    r.get("warehouseName"), r.get("totalStock"), r.get("lockedStock"), r.get("availableStock"), low ? "低库存" : "正常", V.fmt(Db.t(r.get("updatedAt")))));
        }
        return Excel.download("inventory", "实时库存", List.of("商品名称", "SKU", "商品类型", "计量单位", "仓库", "总库存", "锁定库存", "可用库存", "库存状态", "最后更新时间"), rows);
    }

    public PageResult<Map<String, Object>> logs(Integer warehouseId, String keyword, String bizType, PageQuery q) {
        q.normalize(20);
        if (!V.blank(bizType)) V.oneOf(bizType, "bizType", "PURCHASE", "ASSEMBLE", "DISASSEMBLE", "SALE", "RETURN", "TRANSFER", "ADJUST", "PURCHASE_RETURN");
        Db.Where w = CurrentUser.scope(new Db.Where().likeAny(keyword, "p.name", "p.sku").eq("l.biz_type", bizType), "l.warehouse_id", warehouseId);
        PageResult<Map<String, Object>> p = db.page(
                "SELECT l.id, l.created_at, l.warehouse_id, w.name AS warehouse_name, l.product_id, p.sku, p.name AS product_name, p.unit,"
                        + " l.change_qty, l.before_stock, l.after_stock, l.biz_type, l.ref_order_no, l.remark, u.display_name AS operator_name",
                "FROM inventory_logs l JOIN warehouses w ON w.id = l.warehouse_id JOIN products p ON p.id = l.product_id LEFT JOIN sys_users u ON u.id = l.operator_id",
                w, q.orderBy(Map.of("createdAt", "l.created_at", "changeQty", "l.change_qty", "id", "l.id"), "l.created_at DESC, l.id DESC"), q);
        long in = p.list().stream().filter(r -> Db.d(r.get("changeQty")).signum() > 0).count();
        long out = p.list().stream().filter(r -> Db.d(r.get("changeQty")).signum() < 0).count();
        return p.withSummary(M.of("totalRecords", p.total(), "pageInboundCount", in, "pageOutboundCount", out));
    }
}
