package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.PurchaseReq;
import com.smarterp.entity.PurchaseOrder;
import com.smarterp.entity.PurchaseOrderItem;
import com.smarterp.mapper.PurchaseOrderItemMapper;
import com.smarterp.mapper.PurchaseOrderMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PurchaseService {
    private final PurchaseOrderMapper mapper;
    private final PurchaseOrderItemMapper itemMapper;
    private final WarehouseService warehouses;
    private final InventoryService inventory;
    private final FinanceService finance;
    private final OrderLines lines;
    private final Db db;

    private static final String SELECT = "SELECT o.id, o.order_no, o.supplier_id, o.supplier, o.warehouse_id, w.name AS warehouse_name, o.total_amount, o.status, o.remark,"
            + " (SELECT COUNT(*) FROM purchase_order_items x WHERE x.purchase_order_id = o.id) AS item_count, u.display_name AS created_by_name, o.inbound_at, o.created_at";
    private static final String FROM = "FROM purchase_orders o JOIN warehouses w ON w.id = o.warehouse_id LEFT JOIN sys_users u ON u.id = o.created_by";

    public PageResult<Map<String, Object>> list(String orderNo, String supplier, Integer warehouseId, String status, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) V.oneOf(status, "status", "DRAFT", "INBOUND", "CANCELLED");
        Db.Where w = CurrentUser.scope(new Db.Where().like("o.order_no", orderNo).like("o.supplier", supplier).eq("o.status", status), "o.warehouse_id", warehouseId);
        return db.page(SELECT, FROM, w, q.orderBy(Map.of("createdAt", "o.created_at", "totalAmount", "o.total_amount", "orderNo", "o.order_no", "inboundAt", "o.inbound_at", "id", "o.id"), "o.created_at DESC, o.id DESC"), q);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> o = db.one(SELECT + ", o.cancelled_at " + FROM + " WHERE o.id = ?", id);
        if (o == null) throw BizException.notFound("采购单不存在");
        CurrentUser.checkWarehouse(Db.i(o.get("warehouseId")));
        o.put("items", db.list("SELECT x.id, x.product_id, p.sku, p.name AS product_name, p.unit, x.quantity, x.unit_price, x.subtotal FROM purchase_order_items x JOIN products p ON p.id = x.product_id WHERE x.purchase_order_id = ? ORDER BY x.id", id));
        return o;
    }

    private String resolveSupplier(Integer supplierId, String supplier) {
        if (supplierId != null) {
            Map<String, Object> s = db.one("SELECT id, name FROM suppliers WHERE id = ?", supplierId);
            if (s == null) throw BizException.notFound("供应商档案不存在");
            if (V.blank(supplier)) return Db.s(s.get("name"));
        }
        return V.req(supplier, "供应商", 100);
    }

    private void saveItems(Integer orderId, List<OrderLines.Line> ls) {
        for (OrderLines.Line l : ls) {
            PurchaseOrderItem it = new PurchaseOrderItem();
            it.setPurchaseOrderId(orderId);
            it.setProductId(l.product().getId());
            it.setQuantity(l.quantity());
            it.setUnitPrice(l.unitPrice());
            it.setSubtotal(l.subtotal());
            itemMapper.insert(it);
        }
    }

    @AuditLog(module = "PURCHASE", action = "CREATE", summary = "创建采购单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(PurchaseReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        List<OrderLines.Line> ls = lines.build(r.items());
        String supName = resolveSupplier(r.supplierId(), r.supplier());
        PurchaseOrder o = new PurchaseOrder();
        o.setOrderNo(V.orderNo("PO"));
        o.setWarehouseId(r.warehouseId());
        o.setSupplierId(r.supplierId());
        o.setSupplier(supName);
        o.setRemark(V.opt(r.remark(), "备注", 500));
        o.setTotalAmount(OrderLines.total(ls));
        o.setStatus("DRAFT");
        o.setCreatedBy(CurrentUser.id());
        mapper.insert(o);
        saveItems(o.getId(), ls);
        return detail(o.getId());
    }

    private PurchaseOrder lockDraft(Integer id) {
        PurchaseOrder o = mapper.lockById(id);
        if (o == null) throw BizException.notFound("采购单不存在");
        CurrentUser.checkWarehouse(o.getWarehouseId());
        if (!"DRAFT".equals(o.getStatus())) throw BizException.state("仅草稿状态的采购单可执行该操作");
        return o;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, PurchaseReq r) {
        V.req(r, "请求体");
        lockDraft(id);
        warehouses.require(r.warehouseId());
        List<OrderLines.Line> ls = lines.build(r.items());
        String supName = resolveSupplier(r.supplierId(), r.supplier());
        db.update("UPDATE purchase_orders SET warehouse_id = ?, supplier_id = ?, supplier = ?, remark = ?, total_amount = ?, updated_at = NOW(3) WHERE id = ?",
                r.warehouseId(), r.supplierId(), supName, V.opt(r.remark(), "备注", 500), OrderLines.total(ls), id);
        db.update("DELETE FROM purchase_order_items WHERE purchase_order_id = ?", id);
        saveItems(id, ls);
        return detail(id);
    }

    @AuditLog(module = "PURCHASE", action = "INBOUND", summary = "采购确认入库")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> inbound(Integer id) {
        PurchaseOrder o = lockDraft(id);
        List<Map<String, Object>> items = db.list("SELECT product_id, quantity FROM purchase_order_items WHERE purchase_order_id = ? ORDER BY id", id);
        if (items.isEmpty()) throw BizException.state("采购单没有明细");
        Map<Integer, BigDecimal> sums = OrderLines.sumByProduct(items);
        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(o.getWarehouseId(), sums.keySet(), true);
        for (Map<String, Object> it : items) {
            inventory.changeTotal(stocks.get(Db.i(it.get("productId"))), Db.d(it.get("quantity")), "PURCHASE", o.getOrderNo(), "采购入库");
        }
        db.update("UPDATE purchase_orders SET status = 'INBOUND', inbound_at = NOW(3) WHERE id = ?", id);
        finance.upsertPayableForPurchase(o.getId(), o.getOrderNo(), o.getSupplier(), o.getTotalAmount());
        return detail(id);
    }

    @AuditLog(module = "PURCHASE", action = "CANCEL", summary = "取消采购单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancel(Integer id) {
        lockDraft(id);
        db.update("UPDATE purchase_orders SET status = 'CANCELLED', cancelled_at = NOW(3) WHERE id = ?", id);
        return detail(id);
    }
}
