package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.TransferItemReq;
import com.smarterp.dto.Dtos.TransferReq;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TransferService {
    private final Db db;
    private final WarehouseService warehouses;
    private final ProductService products;
    private final InventoryService inventory;

    private static final String SELECT = "SELECT t.id, t.transfer_no, t.from_warehouse_id, wf.name AS from_warehouse_name,"
            + " t.to_warehouse_id, wt.name AS to_warehouse_name, t.status,"
            + " (SELECT COUNT(*) FROM warehouse_transfer_items i WHERE i.transfer_id = t.id) AS item_count,"
            + " COALESCE((SELECT SUM(i.qty) FROM warehouse_transfer_items i WHERE i.transfer_id = t.id), 0) AS total_qty,"
            + " t.remark, u.display_name AS operator_name, t.confirmed_at, t.created_at";
    private static final String FROM = "FROM warehouse_transfers t JOIN warehouses wf ON wf.id = t.from_warehouse_id"
            + " JOIN warehouses wt ON wt.id = t.to_warehouse_id LEFT JOIN sys_users u ON u.id = t.operator_id";

    public PageResult<Map<String, Object>> list(String transferNo, Integer fromWarehouseId, Integer toWarehouseId, String status, String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) V.oneOf(status, "status", "DRAFT", "COMPLETED", "CANCELLED");
        Db.Where w = new Db.Where().like("t.transfer_no", transferNo).eq("t.status", status).range("t.created_at", startDate, endDate);
        if (fromWarehouseId != null) { CurrentUser.checkWarehouse(fromWarehouseId); w.eq("t.from_warehouse_id", fromWarehouseId); }
        if (toWarehouseId != null) { CurrentUser.checkWarehouse(toWarehouseId); w.eq("t.to_warehouse_id", toWarehouseId); }
        LoginUser u = CurrentUser.get();
        if (!u.isAdmin() && fromWarehouseId == null && toWarehouseId == null) {
            if (u.warehouseIds().isEmpty()) w.and("1 = 0");
            else {
                String in = Db.in(u.warehouseIds());
                List<Object> params = new ArrayList<>();
                params.addAll(u.warehouseIds());
                params.addAll(u.warehouseIds());
                w.and("(t.from_warehouse_id IN (" + in + ") OR t.to_warehouse_id IN (" + in + "))", params.toArray());
            }
        }
        return db.page(SELECT, FROM, w, q.orderBy(Map.of("createdAt", "t.created_at", "confirmedAt", "t.confirmed_at", "id", "t.id"), "t.created_at DESC, t.id DESC"), q);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> t = db.one(SELECT + " " + FROM + " WHERE t.id = ?", id);
        if (t == null) throw BizException.notFound("调拨单不存在");
        Integer fromId = Db.i(t.get("fromWarehouseId"));
        Integer toId = Db.i(t.get("toWarehouseId"));
        LoginUser u = CurrentUser.get();
        if (!u.isAdmin() && !u.canAccess(fromId) && !u.canAccess(toId)) {
            throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该调拨单");
        }
        t.put("items", db.list(
                "SELECT x.id, x.product_id, p.sku, p.name AS product_name, p.unit, x.qty,"
                        + " COALESCE((SELECT i.total_stock - i.locked_stock FROM inventories i WHERE i.warehouse_id = ? AND i.product_id = x.product_id), 0) AS available_stock"
                        + " FROM warehouse_transfer_items x JOIN products p ON p.id = x.product_id WHERE x.transfer_id = ? ORDER BY x.id",
                fromId, id));
        // LOW-02：仅有调入仓权限而无调出仓权限的用户，不返回调出仓可用库存
        if (!u.isAdmin() && !u.canAccess(fromId)) {
            Object items = t.get("items");
            if (items instanceof List<?> list) {
                for (Object o : list) if (o instanceof Map<?, ?> m) ((Map<String, Object>) m).put("availableStock", null);
            }
            t.put("fromAvailableStockVisible", false);
        }
        return t;
    }

    @AuditLog(module = "TRANSFER", action = "CREATE", summary = "创建仓库调拨单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(TransferReq r) {
        V.req(r, "请求体");
        Integer fromId = V.req(r.fromWarehouseId(), "调出仓库");
        Integer toId = V.req(r.toWarehouseId(), "调入仓库");
        if (fromId.equals(toId)) throw BizException.of(ErrorCode.SAME_WAREHOUSE_TRANSFER, "调拨源仓与目标仓不能相同");
        warehouses.require(fromId);
        warehouses.require(toId);
        if (r.items() == null || r.items().isEmpty()) throw BizException.bad("调拨明细不能为空");
        Map<Integer, BigDecimal> merged = new LinkedHashMap<>();
        for (TransferItemReq it : r.items()) {
            V.req(it, "调拨明细");
            Integer pid = V.req(it.productId(), "商品");
            products.get(pid);
            BigDecimal qty = V.qty(it.qty(), "调拨数量");
            merged.merge(pid, qty, BigDecimal::add);
        }
        int id = db.insertId("INSERT INTO warehouse_transfers (transfer_no, from_warehouse_id, to_warehouse_id, status, remark, operator_id) VALUES (?, ?, ?, 'DRAFT', ?, ?)",
                V.orderNo("TRF"), fromId, toId, V.opt(r.remark(), "备注", 500), CurrentUser.id());
        for (var e : merged.entrySet()) {
            db.update("INSERT INTO warehouse_transfer_items (transfer_id, product_id, qty) VALUES (?, ?, ?)", id, e.getKey(), e.getValue());
        }
        return detail(id);
    }

    @AuditLog(module = "TRANSFER", action = "CONFIRM", summary = "确认执行仓库调拨")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirm(Integer id) {
        Map<String, Object> t = db.one("SELECT id, transfer_no, from_warehouse_id, to_warehouse_id, status FROM warehouse_transfers WHERE id = ? FOR UPDATE", id);
        if (t == null) throw BizException.notFound("调拨单不存在");
        int fromId = Db.i(t.get("fromWarehouseId"));
        int toId = Db.i(t.get("toWarehouseId"));
        CurrentUser.checkWarehouse(fromId);
        CurrentUser.checkWarehouse(toId);
        if (!"DRAFT".equals(t.get("status"))) throw BizException.state("仅草稿状态的调拨单可确认");
        List<Map<String, Object>> items = db.list("SELECT x.product_id, x.qty, p.name FROM warehouse_transfer_items x JOIN products p ON p.id = x.product_id WHERE x.transfer_id = ? ORDER BY x.id", id);
        if (items.isEmpty()) throw BizException.state("调拨单没有明细");

        List<int[]> pairs = new ArrayList<>();
        for (Map<String, Object> it : items) {
            int pid = Db.i(it.get("productId"));
            pairs.add(new int[]{fromId, pid});
            pairs.add(new int[]{toId, pid});
        }
        // 严格按 (warehouse_id, product_id) 升序加行锁，防止并发死锁
        Map<String, InventoryService.Stock> stocks = inventory.lockStocksMulti(pairs, true);
        String refNo = Db.s(t.get("transferNo"));
        for (Map<String, Object> it : items) {
            int pid = Db.i(it.get("productId"));
            BigDecimal qty = Db.d(it.get("qty"));
            InventoryService.Stock src = stocks.get(fromId + ":" + pid);
            InventoryService.Stock dst = stocks.get(toId + ":" + pid);
            if (src == null || src.available().compareTo(qty) < 0) {
                throw BizException.stock("源仓商品「" + it.get("name") + "」可用库存不足（需 " + qty + "，可用 " + (src == null ? "0" : src.available()) + "）");
            }
            inventory.changeTotal(src, qty.negate(), "TRANSFER", refNo, "调拨出库至仓库#" + toId);
            inventory.changeTotal(dst, qty, "TRANSFER", refNo, "调拨入库自仓库#" + fromId);
        }
        db.update("UPDATE warehouse_transfers SET status = 'COMPLETED', confirmed_at = NOW(3), updated_at = NOW(3) WHERE id = ?", id);
        return detail(id);
    }

    @AuditLog(module = "TRANSFER", action = "CANCEL", summary = "取消仓库调拨单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancel(Integer id) {
        Map<String, Object> t = db.one("SELECT id, from_warehouse_id, to_warehouse_id, status FROM warehouse_transfers WHERE id = ? FOR UPDATE", id);
        if (t == null) throw BizException.notFound("调拨单不存在");
        CurrentUser.checkWarehouse(Db.i(t.get("fromWarehouseId")));
        CurrentUser.checkWarehouse(Db.i(t.get("toWarehouseId")));
        if (!"DRAFT".equals(t.get("status"))) throw BizException.state("仅草稿状态的调拨单可取消");
        db.update("UPDATE warehouse_transfers SET status = 'CANCELLED', updated_at = NOW(3) WHERE id = ?", id);
        return detail(id);
    }
}
