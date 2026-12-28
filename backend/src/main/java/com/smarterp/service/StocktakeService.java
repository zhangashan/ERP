package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.StocktakeItemReq;
import com.smarterp.dto.Dtos.StocktakeReq;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class StocktakeService {
    private final Db db;
    private final WarehouseService warehouses;
    private final ProductService products;
    private final InventoryService inventory;

    private static final String SELECT = "SELECT s.id, s.stocktake_no, s.warehouse_id, w.name AS warehouse_name, s.status, s.remark,"
            + " (SELECT COUNT(*) FROM stocktake_items i WHERE i.stocktake_id = s.id) AS item_count,"
            + " (SELECT COUNT(*) FROM stocktake_items i WHERE i.stocktake_id = s.id AND i.diff_qty <> 0) AS diff_item_count,"
            + " u1.display_name AS operator_name, u2.display_name AS audited_by_name, s.audited_at, s.created_at";
    private static final String FROM = "FROM stocktakes s JOIN warehouses w ON w.id = s.warehouse_id"
            + " LEFT JOIN sys_users u1 ON u1.id = s.operator_id LEFT JOIN sys_users u2 ON u2.id = s.audited_by";

    public PageResult<Map<String, Object>> list(String stocktakeNo, Integer warehouseId, String status, String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) V.oneOf(status, "status", "DRAFT", "AUDITED", "CANCELLED");
        Db.Where w = CurrentUser.scope(new Db.Where().like("s.stocktake_no", stocktakeNo).eq("s.status", status).range("s.created_at", startDate, endDate), "s.warehouse_id", warehouseId);
        return db.page(SELECT, FROM, w, q.orderBy(Map.of("createdAt", "s.created_at", "auditedAt", "s.audited_at", "id", "s.id"), "s.created_at DESC, s.id DESC"), q);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> s = db.one(SELECT + " " + FROM + " WHERE s.id = ?", id);
        if (s == null) throw BizException.notFound("盘点单不存在");
        int wid = Db.i(s.get("warehouseId"));
        CurrentUser.checkWarehouse(wid);
        s.put("items", db.list(
                "SELECT x.id, x.product_id, p.sku, p.name AS product_name, p.unit, x.book_qty, x.actual_qty, x.diff_qty,"
                        + " COALESCE((SELECT i.locked_stock FROM inventories i WHERE i.warehouse_id = ? AND i.product_id = x.product_id), 0) AS locked_stock"
                        + " FROM stocktake_items x JOIN products p ON p.id = x.product_id WHERE x.stocktake_id = ? ORDER BY x.id",
                wid, id));
        return s;
    }

    public List<Map<String, Object>> warehouseItems(Integer warehouseId) {
        warehouses.require(warehouseId);
        return db.list(
                "SELECT i.product_id, p.sku, p.name AS product_name, p.type AS product_type, p.unit, i.total_stock, i.locked_stock, (i.total_stock - i.locked_stock) AS available_stock"
                        + " FROM inventories i JOIN products p ON p.id = i.product_id WHERE i.warehouse_id = ? ORDER BY p.sku ASC",
                warehouseId);
    }

    @AuditLog(module = "STOCKTAKE", action = "CREATE", summary = "创建库存盘点单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(StocktakeReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        if (r.items() == null || r.items().isEmpty()) throw BizException.bad("盘点明细不能为空");
        Map<Integer, BigDecimal> actuals = new LinkedHashMap<>();
        for (StocktakeItemReq it : r.items()) {
            V.req(it, "盘点明细");
            Integer pid = V.req(it.productId(), "商品");
            products.get(pid);
            if (it.actualQty() == null || it.actualQty().signum() < 0) throw BizException.bad("实盘数量不能为负数");
            if (actuals.put(pid, V.q3(it.actualQty())) != null) throw BizException.bad("盘点明细商品不能重复");
        }
        int id = db.insertId("INSERT INTO stocktakes (stocktake_no, warehouse_id, status, remark, operator_id) VALUES (?, ?, 'DRAFT', ?, ?)",
                V.orderNo("STK"), r.warehouseId(), V.opt(r.remark(), "备注", 500), CurrentUser.id());
        for (var e : actuals.entrySet()) {
            BigDecimal book = V.q3(db.decimal("SELECT COALESCE((SELECT total_stock FROM inventories WHERE warehouse_id = ? AND product_id = ?), 0)", r.warehouseId(), e.getKey()));
            BigDecimal diff = V.q3(e.getValue().subtract(book));
            db.update("INSERT INTO stocktake_items (stocktake_id, product_id, book_qty, actual_qty, diff_qty) VALUES (?, ?, ?, ?, ?)",
                    id, e.getKey(), book, e.getValue(), diff);
        }
        return detail(id);
    }

    @AuditLog(module = "STOCKTAKE", action = "AUDIT", summary = "审核盘点单过账")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> audit(Integer id) {
        Map<String, Object> s = db.one("SELECT id, stocktake_no, warehouse_id, status FROM stocktakes WHERE id = ? FOR UPDATE", id);
        if (s == null) throw BizException.notFound("盘点单不存在");
        int wid = Db.i(s.get("warehouseId"));
        CurrentUser.checkWarehouse(wid);
        if (!"DRAFT".equals(s.get("status"))) throw BizException.state("仅草稿状态的盘点单可审核");
        List<Map<String, Object>> items = db.list("SELECT x.id, x.product_id, x.book_qty, x.actual_qty, x.diff_qty, p.name FROM stocktake_items x JOIN products p ON p.id = x.product_id WHERE x.stocktake_id = ? ORDER BY x.id", id);
        if (items.isEmpty()) throw BizException.state("盘点单没有明细");

        List<Integer> pids = items.stream().map(x -> Db.i(x.get("productId"))).toList();
        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(wid, pids, true);
        String refNo = Db.s(s.get("stocktakeNo"));
        for (Map<String, Object> it : items) {
            int pid = Db.i(it.get("productId"));
            BigDecimal actualQty = V.q3(Db.d(it.get("actualQty")));
            InventoryService.Stock st = stocks.get(pid);
            // 校验实盘后总库存不得低于当前锁定库存
            if (actualQty.compareTo(st.locked()) < 0) {
                throw BizException.of(ErrorCode.STOCKTAKE_BELOW_LOCKED,
                        "商品「" + it.get("name") + "」实盘数量(" + actualQty + ")低于锁定库存(" + st.locked() + ")，无法过账");
            }
            BigDecimal delta = V.q3(actualQty.subtract(st.total()));
            if (delta.signum() != 0) {
                inventory.changeTotal(st, delta, "ADJUST", refNo, delta.signum() > 0 ? "盘盈调整" : "盘亏调整");
            }
        }
        db.update("UPDATE stocktakes SET status = 'AUDITED', audited_by = ?, audited_at = NOW(3), updated_at = NOW(3) WHERE id = ?", CurrentUser.id(), id);
        return detail(id);
    }

    @AuditLog(module = "STOCKTAKE", action = "CANCEL", summary = "取消库存盘点单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancel(Integer id) {
        Map<String, Object> s = db.one("SELECT id, warehouse_id, status FROM stocktakes WHERE id = ? FOR UPDATE", id);
        if (s == null) throw BizException.notFound("盘点单不存在");
        CurrentUser.checkWarehouse(Db.i(s.get("warehouseId")));
        if (!"DRAFT".equals(s.get("status"))) throw BizException.state("仅草稿状态的盘点单可取消");
        db.update("UPDATE stocktakes SET status = 'CANCELLED', updated_at = NOW(3) WHERE id = ?", id);
        return detail(id);
    }
}
