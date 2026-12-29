package com.smarterp.enhancement.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.entity.ErpPurchaseRequest;
import com.smarterp.enhancement.entity.ErpPurchaseRequestItem;
import com.smarterp.enhancement.mapper.ErpPurchaseRequestItemMapper;
import com.smarterp.enhancement.mapper.ErpPurchaseRequestMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.service.PurchaseService;
import com.smarterp.service.WarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * ERP 采购申请与库存预警一键补货服务。
 */
@Service
@RequiredArgsConstructor
public class PurchaseRequestService {
    private final ErpPurchaseRequestMapper prMapper;
    private final ErpPurchaseRequestItemMapper itemMapper;
    private final PurchaseService purchaseService;
    private final WarehouseService warehouseService;
    private final Db db;

    private static final String SELECT =
            "SELECT r.id, r.request_no, r.warehouse_id, w.name AS warehouse_name, r.supplier_id, r.supplier_name, " +
            "r.source_type, r.urgency, r.total_amount, r.status, r.converted_po_id, r.converted_po_no, " +
            "r.remark, r.created_by, r.created_at, r.updated_at";
    private static final String FROM =
            "FROM erp_purchase_requests r JOIN warehouses w ON w.id = r.warehouse_id";
    private static final Map<String, String> SORT = Map.of(
            "createdAt", "r.created_at",
            "totalAmount", "r.total_amount",
            "id", "r.id"
    );

    /**
     * 汇总当前可用库存低于安全预警阈值的商品及建议补货量（建议补货量 = max(安全阈值*2 - 可用库存, 安全阈值 - 可用库存, 10)）。
     */
    public List<Map<String, Object>> listLowStockAlerts(Integer warehouseId, String keyword) {
        Map<String, Object> setting = db.one("SELECT setting_value FROM system_settings WHERE setting_key = 'inventory_warning_threshold'");
        BigDecimal globalThreshold = setting != null && !V.blank(Db.s(setting.get("settingValue")))
                ? new BigDecimal(Db.s(setting.get("settingValue")))
                : new BigDecimal("10");

        Db.Where w = CurrentUser.scope(new Db.Where(), "inv.warehouse_id", warehouseId);
        if (!V.blank(keyword)) {
            String k = Db.Where.pattern(keyword);
            w.and("(p.sku LIKE ? OR p.name LIKE ? OR p.default_supplier LIKE ?)", k, k, k);
        }

        String sql = "SELECT inv.warehouse_id, wh.name AS warehouse_name, p.id AS product_id, p.sku, p.name AS product_name, " +
                "p.unit, p.default_supplier, COALESCE(p.default_purchase_price, 0) AS default_purchase_price, " +
                "inv.total_stock, inv.locked_stock, (inv.total_stock - inv.locked_stock) AS available_stock, " +
                "COALESCE(p.low_stock_threshold, ?) AS safety_stock " +
                "FROM inventories inv " +
                "JOIN warehouses wh ON wh.id = inv.warehouse_id " +
                "JOIN products p ON p.id = inv.product_id " +
                w.sql() +
                (w.sql().isEmpty() ? " WHERE " : " AND ") +
                "(inv.total_stock - inv.locked_stock) < COALESCE(p.low_stock_threshold, ?) " +
                "ORDER BY (COALESCE(p.low_stock_threshold, ?) - (inv.total_stock - inv.locked_stock)) DESC, p.id ASC";

        List<Object> params = new ArrayList<>();
        params.add(globalThreshold);
        params.addAll(Arrays.asList(w.args()));
        params.add(globalThreshold);
        params.add(globalThreshold);

        List<Map<String, Object>> rows = db.list(sql, params.toArray());
        for (Map<String, Object> row : rows) {
            BigDecimal avail = Db.d(row.get("availableStock"));
            BigDecimal safety = Db.d(row.get("safetyStock"));
            BigDecimal deficit = safety.subtract(avail);
            // 建议补货量：补足至 2 倍安全库存，至少补足缺口且不少于 1
            BigDecimal target = safety.multiply(new BigDecimal("2")).subtract(avail);
            if (target.compareTo(deficit) < 0) target = deficit;
            if (target.compareTo(BigDecimal.ONE) < 0) target = BigDecimal.ONE;
            target = target.setScale(0, RoundingMode.CEILING);
            row.put("deficitQty", deficit.max(BigDecimal.ZERO));
            row.put("suggestedQty", target);
            row.put("estimatedAmount", target.multiply(Db.d(row.get("defaultPurchasePrice"))).setScale(2, RoundingMode.HALF_UP));
        }
        return rows;
    }

    public PageResult<Map<String, Object>> list(String keyword, String status, Integer warehouseId, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) {
            V.oneOf(status, "status", "DRAFT", "PENDING_APPROVAL", "APPROVED", "REJECTED", "CONVERTED");
        }
        Db.Where w = CurrentUser.scope(new Db.Where().eq("r.status", status), "r.warehouse_id", warehouseId);
        if (!V.blank(keyword)) {
            String k = Db.Where.pattern(keyword);
            w.and("(r.request_no LIKE ? OR r.supplier_name LIKE ? OR r.remark LIKE ?)", k, k, k);
        }
        return db.page(SELECT, FROM, w, q.orderBy(SORT, "r.created_at DESC, r.id DESC"), q);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> head = db.one(SELECT + " " + FROM + " WHERE r.id = ?", id);
        if (head == null) throw BizException.notFound("采购申请单不存在");
        CurrentUser.checkWarehouse(Db.i(head.get("warehouseId")));
        List<Map<String, Object>> items = db.list(
                "SELECT i.id, i.product_id, p.sku, p.name AS product_name, p.unit, i.current_stock, " +
                "i.safety_stock, i.suggested_qty, i.request_qty, i.estimated_price, i.subtotal " +
                "FROM erp_purchase_request_items i JOIN products p ON p.id = i.product_id " +
                "WHERE i.request_id = ? ORDER BY i.id", id);
        head.put("items", items);
        return head;
    }

    @AuditLog(module = "PURCHASE_REQUEST", action = "CREATE", summary = "新建采购申请单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(EnhancementDtos.PurchaseRequestReq req) {
        warehouseService.require(req.warehouseId());
        String supName = resolveSupplierName(req.supplierId(), req.supplierName());
        String src = V.blank(req.sourceType()) ? "MANUAL" : V.oneOf(req.sourceType(), "sourceType", "MANUAL", "INVENTORY_ALERT");
        String urg = V.blank(req.urgency()) ? "NORMAL" : V.oneOf(req.urgency(), "urgency", "LOW", "NORMAL", "HIGH", "URGENT");

        ErpPurchaseRequest pr = new ErpPurchaseRequest();
        pr.setRequestNo(V.orderNo("PR"));
        pr.setWarehouseId(req.warehouseId());
        pr.setSupplierId(req.supplierId());
        pr.setSupplierName(supName);
        pr.setSourceType(src);
        pr.setUrgency(urg);
        pr.setStatus("DRAFT");
        pr.setRemark(V.opt(req.remark(), "备注", 500));
        pr.setCreatedBy(CurrentUser.id());

        List<ErpPurchaseRequestItem> items = buildItems(req.items());
        BigDecimal total = items.stream().map(ErpPurchaseRequestItem::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        pr.setTotalAmount(total);
        prMapper.insert(pr);
        for (ErpPurchaseRequestItem it : items) {
            it.setRequestId(pr.getId());
            itemMapper.insert(it);
        }
        return detail(pr.getId());
    }

    @AuditLog(module = "PURCHASE_REQUEST", action = "DELETE", summary = "删除采购申请单")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        ErpPurchaseRequest pr = prMapper.selectById(id);
        if (pr == null) throw BizException.notFound("采购申请单不存在");
        CurrentUser.checkWarehouse(pr.getWarehouseId());
        if ("CONVERTED".equals(pr.getStatus())) {
            throw BizException.state("已转采购单的申请禁止删除");
        }
        prMapper.deleteById(id);
    }

    @AuditLog(module = "PURCHASE_REQUEST", action = "CONVERT_TO_PO", summary = "采购申请一键转为采购草稿单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> convertToPurchaseOrder(Integer id) {
        ErpPurchaseRequest pr = prMapper.lockById(id);
        if (pr == null) throw BizException.notFound("采购申请单不存在");
        CurrentUser.checkWarehouse(pr.getWarehouseId());
        if ("CONVERTED".equals(pr.getStatus())) {
            throw BizException.state("该采购申请已转为采购单：" + pr.getConvertedPoNo());
        }
        if ("REJECTED".equals(pr.getStatus())) {
            throw BizException.state("已驳回的采购申请不可转单");
        }
        List<Map<String, Object>> rows = db.list(
                "SELECT product_id, request_qty, estimated_price FROM erp_purchase_request_items WHERE request_id = ? ORDER BY id", id);
        if (rows.isEmpty()) throw BizException.bad("采购申请明细为空");

        List<Dtos.OrderItemReq> poItems = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            poItems.add(new Dtos.OrderItemReq(
                    Db.i(r.get("productId")),
                    Db.d(r.get("requestQty")),
                    Db.d(r.get("estimatedPrice"))
            ));
        }

        String supplierName = V.blank(pr.getSupplierName()) ? "默认供应商" : pr.getSupplierName();
        String remark = "由采购申请 " + pr.getRequestNo() + " 一键生成" + (V.blank(pr.getRemark()) ? "" : "；" + pr.getRemark());
        if (remark.length() > 500) remark = remark.substring(0, 500);

        Dtos.PurchaseReq poReq = new Dtos.PurchaseReq(
                pr.getWarehouseId(), supplierName, remark, poItems, pr.getSupplierId());
        Map<String, Object> createdPo = purchaseService.create(poReq);

        int updated = db.update(
                "UPDATE erp_purchase_requests SET status = 'CONVERTED', converted_po_id = ?, converted_po_no = ?, updated_at = NOW(3) WHERE id = ? AND status <> 'CONVERTED'",
                Db.i(createdPo.get("id")), Db.s(createdPo.get("orderNo")), id);
        if (updated != 1) {
            throw BizException.state("该采购申请已转为采购单，请勿重复操作");
        }

        Map<String, Object> result = detail(id);
        result.put("purchaseOrder", createdPo);
        return result;
    }

    /**
     * 勾选预警商品直接一键生成 purchase_orders 采购草稿单。
     */
    @AuditLog(module = "PURCHASE_REQUEST", action = "DIRECT_PO", summary = "库存预警直接生成采购草稿单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createDirectPoFromAlerts(EnhancementDtos.DirectPoFromAlertReq req) {
        warehouseService.require(req.warehouseId());
        String supName = resolveSupplierName(req.supplierId(), req.supplierName());
        if (V.blank(supName)) supName = "待确认供应商";
        List<Dtos.OrderItemReq> poItems = new ArrayList<>();
        for (EnhancementDtos.PurchaseRequestItemReq it : req.items()) {
            BigDecimal price = it.estimatedPrice();
            if (price == null) {
                Map<String, Object> p = db.one("SELECT default_purchase_price FROM products WHERE id = ?", it.productId());
                price = p != null ? Db.d(p.get("defaultPurchasePrice")) : BigDecimal.ZERO;
            }
            poItems.add(new Dtos.OrderItemReq(it.productId(), it.requestQty(), price));
        }
        String remark = V.blank(req.remark()) ? "库存预警一键补货生成" : req.remark();
        return purchaseService.create(new Dtos.PurchaseReq(req.warehouseId(), supName, remark, poItems, req.supplierId()));
    }

    private String resolveSupplierName(Integer supplierId, String supplierName) {
        if (supplierId != null) {
            Map<String, Object> s = db.one("SELECT id, name FROM suppliers WHERE id = ?", supplierId);
            if (s == null) throw BizException.notFound("供应商档案不存在");
            if (V.blank(supplierName)) return Db.s(s.get("name"));
        }
        return V.opt(supplierName, "供应商名称", 128);
    }

    private List<ErpPurchaseRequestItem> buildItems(List<EnhancementDtos.PurchaseRequestItemReq> reqItems) {
        List<ErpPurchaseRequestItem> out = new ArrayList<>();
        for (EnhancementDtos.PurchaseRequestItemReq r : reqItems) {
            Map<String, Object> p = db.one("SELECT id, default_purchase_price FROM products WHERE id = ?", r.productId());
            if (p == null) throw BizException.notFound("商品不存在：" + r.productId());
            BigDecimal qty = r.requestQty().setScale(3, RoundingMode.HALF_UP);
            BigDecimal price = r.estimatedPrice() != null
                    ? r.estimatedPrice().setScale(2, RoundingMode.HALF_UP)
                    : Db.d(p.get("defaultPurchasePrice")).setScale(2, RoundingMode.HALF_UP);
            ErpPurchaseRequestItem item = new ErpPurchaseRequestItem();
            item.setProductId(r.productId());
            item.setCurrentStock(r.currentStock() != null ? r.currentStock() : BigDecimal.ZERO);
            item.setSafetyStock(r.safetyStock() != null ? r.safetyStock() : BigDecimal.ZERO);
            item.setSuggestedQty(r.suggestedQty() != null ? r.suggestedQty() : qty);
            item.setRequestQty(qty);
            item.setEstimatedPrice(price);
            item.setSubtotal(qty.multiply(price).setScale(2, RoundingMode.HALF_UP));
            out.add(item);
        }
        return out;
    }
}
