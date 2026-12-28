package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.PurchaseReturnItemReq;
import com.smarterp.dto.Dtos.PurchaseReturnReq;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PurchaseReturnService {
    private final Db db;
    private final InventoryService inventory;
    private final FinanceService finance;

    public PageResult<Map<String, Object>> list(String returnNo, String purchaseOrderNo, Integer warehouseId, String supplierName, String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        Db.Where w = CurrentUser.scope(
                new Db.Where().like("pr.return_no", returnNo).like("po.order_no", purchaseOrderNo).like("pr.supplier_name", supplierName).range("pr.created_at", startDate, endDate),
                "pr.warehouse_id", warehouseId);
        PageResult<Map<String, Object>> p = db.page(
                "SELECT pr.id, pr.return_no, pr.purchase_order_id, po.order_no AS purchase_order_no, pr.warehouse_id, w.name AS warehouse_name,"
                        + " pr.supplier_name, pr.total_amount, pr.status, pr.remark, u.display_name AS operator_name, pr.created_at",
                "FROM purchase_returns pr JOIN purchase_orders po ON po.id = pr.purchase_order_id JOIN warehouses w ON w.id = pr.warehouse_id LEFT JOIN sys_users u ON u.id = pr.operator_id",
                w, q.orderBy(Map.of("createdAt", "pr.created_at", "totalAmount", "pr.total_amount", "id", "pr.id"), "pr.created_at DESC, pr.id DESC"), q);
        for (Map<String, Object> r : p.list()) {
            r.put("items", db.list("SELECT x.id, x.product_id, p.sku, p.name AS product_name, p.unit, x.qty, x.unit_price, x.subtotal FROM purchase_return_items x JOIN products p ON p.id = x.product_id WHERE x.purchase_return_id = ? ORDER BY x.id", Db.i(r.get("id"))));
        }
        return p;
    }

    public Map<String, Object> returnable(Integer purchaseOrderId) {
        Map<String, Object> po = db.one("SELECT po.id, po.order_no, po.warehouse_id, w.name AS warehouse_name, po.supplier, po.status, po.total_amount FROM purchase_orders po JOIN warehouses w ON w.id = po.warehouse_id WHERE po.id = ?", purchaseOrderId);
        if (po == null) throw BizException.notFound("采购单不存在");
        int wid = Db.i(po.get("warehouseId"));
        CurrentUser.checkWarehouse(wid);
        if (!"INBOUND".equals(po.get("status"))) {
            throw BizException.of(ErrorCode.PURCHASE_RETURN_INVALID, "仅已入库采购单可办理采购退货");
        }
        List<Map<String, Object>> poItems = db.list(
                "SELECT x.product_id, p.sku, p.name, p.unit, SUM(x.quantity) AS inbound_qty, MAX(x.unit_price) AS unit_price,"
                        + " COALESCE((SELECT SUM(pri.qty) FROM purchase_return_items pri JOIN purchase_returns pr ON pr.id = pri.purchase_return_id WHERE pr.purchase_order_id = ? AND pri.product_id = x.product_id), 0) AS returned_qty,"
                        + " COALESCE((SELECT i.total_stock - i.locked_stock FROM inventories i WHERE i.warehouse_id = ? AND i.product_id = x.product_id), 0) AS current_available_stock"
                        + " FROM purchase_order_items x JOIN products p ON p.id = x.product_id WHERE x.purchase_order_id = ? GROUP BY x.product_id, p.sku, p.name, p.unit ORDER BY MIN(x.id)",
                purchaseOrderId, wid, purchaseOrderId);
        for (Map<String, Object> it : poItems) {
            BigDecimal rem = V.q3(Db.d(it.get("inboundQty")).subtract(Db.d(it.get("returnedQty")))).max(V.q3(BigDecimal.ZERO));
            it.put("remainingQty", rem);
        }
        po.put("items", poItems);
        return po;
    }

    @AuditLog(module = "PURCHASE_RETURN", action = "CREATE", summary = "创建采购退货单并冲减应付")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(PurchaseReturnReq r) {
        V.req(r, "请求体");
        Integer poId = V.req(r.purchaseOrderId(), "采购单");
        if (r.items() == null || r.items().isEmpty()) throw BizException.bad("退货明细不能为空");
        Map<String, Object> po = db.one("SELECT id, order_no, warehouse_id, supplier, status FROM purchase_orders WHERE id = ? FOR UPDATE", poId);
        if (po == null) throw BizException.notFound("采购单不存在");
        int wid = Db.i(po.get("warehouseId"));
        CurrentUser.checkWarehouse(wid);
        if (!"INBOUND".equals(po.get("status"))) {
            throw BizException.of(ErrorCode.PURCHASE_RETURN_INVALID, "仅已入库采购单可办理采购退货");
        }
        Map<Integer, BigDecimal> reqQty = new LinkedHashMap<>();
        for (PurchaseReturnItemReq it : r.items()) {
            V.req(it, "退货明细");
            Integer pid = V.req(it.productId(), "商品");
            BigDecimal q = V.qty(it.qty(), "退货数量");
            reqQty.merge(pid, q, BigDecimal::add);
        }
        // 校验原采购入库量与历史已退量
        Map<Integer, Map<String, Object>> poLineMap = new HashMap<>();
        for (Map<String, Object> row : db.list(
                "SELECT x.product_id, p.name, SUM(x.quantity) AS inbound_qty, MAX(x.unit_price) AS unit_price,"
                        + " COALESCE((SELECT SUM(pri.qty) FROM purchase_return_items pri JOIN purchase_returns pr ON pr.id = pri.purchase_return_id WHERE pr.purchase_order_id = ? AND pri.product_id = x.product_id), 0) AS returned_qty"
                        + " FROM purchase_order_items x JOIN products p ON p.id = x.product_id WHERE x.purchase_order_id = ? GROUP BY x.product_id, p.name",
                poId, poId)) {
            poLineMap.put(Db.i(row.get("productId")), row);
        }
        for (var e : reqQty.entrySet()) {
            Map<String, Object> line = poLineMap.get(e.getKey());
            if (line == null) throw BizException.of(ErrorCode.PURCHASE_RETURN_INVALID, "商品不在原采购单明细中");
            BigDecimal remaining = Db.d(line.get("inboundQty")).subtract(Db.d(line.get("returnedQty")));
            if (e.getValue().compareTo(remaining) > 0) {
                throw BizException.of(ErrorCode.PURCHASE_RETURN_INVALID, "商品「" + line.get("name") + "」超退（剩余可退 " + remaining + "，本次 " + e.getValue() + "）");
            }
        }
        // 锁定库存并校验可用库存
        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(wid, reqQty.keySet(), false);
        BigDecimal totalReturnAmount = BigDecimal.ZERO;
        String returnNo = V.orderNo("PR");
        for (var e : reqQty.entrySet()) {
            InventoryService.Stock st = stocks.get(e.getKey());
            Map<String, Object> line = poLineMap.get(e.getKey());
            if (st == null || st.available().compareTo(e.getValue()) < 0) {
                throw BizException.stock("商品「" + line.get("name") + "」可用库存不足，无法退货");
            }
            BigDecimal sub = V.m2(e.getValue().multiply(Db.d(line.get("unitPrice"))));
            totalReturnAmount = totalReturnAmount.add(sub);
        }
        totalReturnAmount = V.m2(totalReturnAmount);
        int prId = db.insertId("INSERT INTO purchase_returns (return_no, purchase_order_id, warehouse_id, supplier_name, total_amount, status, remark, operator_id) VALUES (?, ?, ?, ?, ?, 'COMPLETED', ?, ?)",
                returnNo, poId, wid, Db.s(po.get("supplier")), totalReturnAmount, V.opt(r.remark(), "备注", 500), CurrentUser.id());
        for (var e : reqQty.entrySet()) {
            Map<String, Object> line = poLineMap.get(e.getKey());
            BigDecimal unitPrice = Db.d(line.get("unitPrice"));
            BigDecimal sub = V.m2(e.getValue().multiply(unitPrice));
            db.update("INSERT INTO purchase_return_items (purchase_return_id, product_id, qty, unit_price, subtotal) VALUES (?, ?, ?, ?, ?)",
                    prId, e.getKey(), e.getValue(), unitPrice, sub);
            inventory.changeTotal(stocks.get(e.getKey()), e.getValue().negate(), "PURCHASE_RETURN", returnNo, "采购退货出库");
        }
        // 同事务冲减对应应付账款
        finance.offsetPayableForPurchaseReturn(poId, totalReturnAmount);
        return db.one("SELECT id, return_no, purchase_order_id, warehouse_id, supplier_name, total_amount, status, remark, created_at FROM purchase_returns WHERE id = ?", prId);
    }
}
