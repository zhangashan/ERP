package com.smarterp.enhancement.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.entity.ErpSalesQuote;
import com.smarterp.enhancement.entity.ErpSalesQuoteItem;
import com.smarterp.enhancement.mapper.ErpSalesQuoteItemMapper;
import com.smarterp.enhancement.mapper.ErpSalesQuoteMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.service.SalesService;
import com.smarterp.service.WarehouseService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * ERP 销售报价单服务：支持成本与毛利试算、状态流转、一键转正式销售单。
 */
@Service
@RequiredArgsConstructor
public class SalesQuoteService {
    private final ErpSalesQuoteMapper quoteMapper;
    private final ErpSalesQuoteItemMapper itemMapper;
    private final SalesService salesService;
    private final WarehouseService warehouseService;
    private final Db db;

    private static final String SELECT =
            "SELECT q.id, q.quote_no, q.customer_id, q.customer_name, q.warehouse_id, w.name AS warehouse_name, " +
            "q.valid_until, q.total_amount, q.total_cost, q.gross_profit, q.gross_margin_pct, q.status, " +
            "q.converted_order_id, q.converted_order_no, q.remark, q.created_by, q.created_at, q.updated_at";
    private static final String FROM =
            "FROM erp_sales_quotes q JOIN warehouses w ON w.id = q.warehouse_id";
    private static final Map<String, String> SORT = Map.of(
            "createdAt", "q.created_at",
            "validUntil", "q.valid_until",
            "totalAmount", "q.total_amount",
            "grossMarginPct", "q.gross_margin_pct",
            "id", "q.id"
    );

    public PageResult<Map<String, Object>> list(String keyword, String status, Integer warehouseId, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) {
            V.oneOf(status, "status", "DRAFT", "SENT", "ACCEPTED", "CONVERTED", "EXPIRED");
        }
        // 自动标记已过期的未转单报价
        db.update("UPDATE erp_sales_quotes SET status = 'EXPIRED', updated_at = NOW(3) " +
                "WHERE status IN ('DRAFT','SENT') AND valid_until < CURDATE()");

        Db.Where w = CurrentUser.scope(new Db.Where().eq("q.status", status), "q.warehouse_id", warehouseId);
        if (!V.blank(keyword)) {
            String k = Db.Where.pattern(keyword);
            w.and("(q.quote_no LIKE ? OR q.customer_name LIKE ?)", k, k);
        }
        return db.page(SELECT, FROM, w, q.orderBy(SORT, "q.created_at DESC, q.id DESC"), q);
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> head = db.one(SELECT + " " + FROM + " WHERE q.id = ?", id);
        if (head == null) throw BizException.notFound("销售报价单不存在");
        CurrentUser.checkWarehouse(Db.i(head.get("warehouseId")));
        List<Map<String, Object>> items = db.list(
                "SELECT i.id, i.product_id, p.sku, p.name AS product_name, p.unit, i.quantity, " +
                "i.unit_price, i.cost_price, i.subtotal, i.cost_subtotal, i.gross_profit " +
                "FROM erp_sales_quote_items i JOIN products p ON p.id = i.product_id " +
                "WHERE i.quote_id = ? ORDER BY i.id", id);
        head.put("items", items);
        return head;
    }

    @AuditLog(module = "SALES_QUOTE", action = "CREATE", summary = "新建销售报价单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(EnhancementDtos.SalesQuoteReq req) {
        warehouseService.require(req.warehouseId());
        String custName = resolveCustomerName(req.customerId(), req.customerName());

        ErpSalesQuote q = new ErpSalesQuote();
        q.setQuoteNo(V.orderNo("SQ"));
        q.setCustomerId(req.customerId());
        q.setCustomerName(custName);
        q.setWarehouseId(req.warehouseId());
        q.setValidUntil(req.validUntil());
        q.setStatus(req.validUntil().isBefore(LocalDate.now()) ? "EXPIRED" : "DRAFT");
        q.setRemark(V.opt(req.remark(), "备注", 500));
        q.setCreatedBy(CurrentUser.id());

        List<ErpSalesQuoteItem> items = buildItems(req.items());
        applyTotals(q, items);
        quoteMapper.insert(q);
        for (ErpSalesQuoteItem it : items) {
            it.setQuoteId(q.getId());
            itemMapper.insert(it);
        }
        return detail(q.getId());
    }

    @AuditLog(module = "SALES_QUOTE", action = "UPDATE", summary = "更新销售报价单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, EnhancementDtos.SalesQuoteReq req) {
        ErpSalesQuote existing = requireMutableQuote(id);
        warehouseService.require(req.warehouseId());
        String custName = resolveCustomerName(req.customerId(), req.customerName());

        existing.setCustomerId(req.customerId());
        existing.setCustomerName(custName);
        existing.setWarehouseId(req.warehouseId());
        existing.setValidUntil(req.validUntil());
        existing.setRemark(V.opt(req.remark(), "备注", 500));
        if ("EXPIRED".equals(existing.getStatus()) && !req.validUntil().isBefore(LocalDate.now())) {
            existing.setStatus("DRAFT");
        }

        List<ErpSalesQuoteItem> items = buildItems(req.items());
        applyTotals(existing, items);
        quoteMapper.updateById(existing);

        db.update("DELETE FROM erp_sales_quote_items WHERE quote_id = ?", id);
        for (ErpSalesQuoteItem it : items) {
            it.setQuoteId(id);
            itemMapper.insert(it);
        }
        return detail(id);
    }

    @AuditLog(module = "SALES_QUOTE", action = "STATUS", summary = "更新销售报价单状态")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateStatus(Integer id, String targetStatus) {
        V.oneOf(targetStatus, "status", "DRAFT", "SENT", "ACCEPTED", "EXPIRED");
        ErpSalesQuote q = quoteMapper.selectById(id);
        if (q == null) throw BizException.notFound("销售报价单不存在");
        CurrentUser.checkWarehouse(q.getWarehouseId());
        if ("CONVERTED".equals(q.getStatus())) {
            throw BizException.state("报价单已转为正式销售单，不可更改状态");
        }
        q.setStatus(targetStatus);
        quoteMapper.updateById(q);
        return detail(id);
    }

    @AuditLog(module = "SALES_QUOTE", action = "DELETE", summary = "删除销售报价单")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        ErpSalesQuote q = quoteMapper.selectById(id);
        if (q == null) throw BizException.notFound("销售报价单不存在");
        CurrentUser.checkWarehouse(q.getWarehouseId());
        if ("CONVERTED".equals(q.getStatus())) {
            throw BizException.state("已转销售单的报价单禁止删除");
        }
        quoteMapper.deleteById(id);
    }

    @AuditLog(module = "SALES_QUOTE", action = "CONVERT_TO_SALES", summary = "报价单一键转正式销售单")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> convertToSalesOrder(Integer id) {
        ErpSalesQuote q = quoteMapper.lockById(id);
        if (q == null) throw BizException.notFound("销售报价单不存在");
        CurrentUser.checkWarehouse(q.getWarehouseId());
        if ("CONVERTED".equals(q.getStatus())) {
            throw BizException.state("该报价单已转为销售单：" + q.getConvertedOrderNo());
        }
        if ("EXPIRED".equals(q.getStatus())) {
            throw BizException.state("已过期报价单不可转单，请先延长有效期");
        }
        List<Map<String, Object>> itemRows = db.list(
                "SELECT product_id, quantity, unit_price FROM erp_sales_quote_items WHERE quote_id = ? ORDER BY id", id);
        if (itemRows.isEmpty()) throw BizException.bad("报价单明细为空，无法转单");

        List<Dtos.OrderItemReq> orderItems = new ArrayList<>();
        for (Map<String, Object> r : itemRows) {
            orderItems.add(new Dtos.OrderItemReq(
                    Db.i(r.get("productId")),
                    Db.d(r.get("quantity")),
                    Db.d(r.get("unitPrice"))
            ));
        }

        String remark = "由报价单 " + q.getQuoteNo() + " 一键转化" + (V.blank(q.getRemark()) ? "" : "；" + q.getRemark());
        if (remark.length() > 500) remark = remark.substring(0, 500);
        Dtos.SalesReq salesReq = new Dtos.SalesReq(
                q.getWarehouseId(), q.getCustomerName(), remark, orderItems, q.getCustomerId());
        Map<String, Object> createdOrder = salesService.create(salesReq);

        int updated = db.update(
                "UPDATE erp_sales_quotes SET status = 'CONVERTED', converted_order_id = ?, converted_order_no = ?, updated_at = NOW(3) WHERE id = ? AND status <> 'CONVERTED'",
                Db.i(createdOrder.get("id")), Db.s(createdOrder.get("orderNo")), id);
        if (updated != 1) {
            throw BizException.state("该报价单已转为销售单，请勿重复操作");
        }

        Map<String, Object> result = detail(id);
        result.put("salesOrder", createdOrder);
        return result;
    }

    private ErpSalesQuote requireMutableQuote(Integer id) {
        ErpSalesQuote q = quoteMapper.selectById(id);
        if (q == null) throw BizException.notFound("销售报价单不存在");
        CurrentUser.checkWarehouse(q.getWarehouseId());
        if ("CONVERTED".equals(q.getStatus())) {
            throw BizException.state("已转销售单的报价单不可修改");
        }
        return q;
    }

    private String resolveCustomerName(Integer customerId, String customerName) {
        String name = customerName;
        if (customerId != null) {
            Map<String, Object> c = db.one("SELECT id, name FROM customers WHERE id = ?", customerId);
            if (c == null) throw BizException.notFound("客户档案不存在");
            if (V.blank(name)) name = Db.s(c.get("name"));
        }
        return V.req(name, "客户名称", 128);
    }

    private List<ErpSalesQuoteItem> buildItems(List<EnhancementDtos.QuoteItemReq> reqItems) {
        List<ErpSalesQuoteItem> out = new ArrayList<>();
        for (EnhancementDtos.QuoteItemReq r : reqItems) {
            Map<String, Object> p = db.one("SELECT id, default_purchase_price FROM products WHERE id = ?", r.productId());
            if (p == null) throw BizException.notFound("商品不存在：" + r.productId());
            BigDecimal qty = r.quantity().setScale(3, RoundingMode.HALF_UP);
            BigDecimal unitPrice = r.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal costPrice = r.costPrice() != null
                    ? r.costPrice().setScale(2, RoundingMode.HALF_UP)
                    : Db.d(p.get("defaultPurchasePrice")).setScale(2, RoundingMode.HALF_UP);
            BigDecimal subtotal = qty.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
            BigDecimal costSub = qty.multiply(costPrice).setScale(2, RoundingMode.HALF_UP);
            BigDecimal gp = subtotal.subtract(costSub);

            ErpSalesQuoteItem item = new ErpSalesQuoteItem();
            item.setProductId(r.productId());
            item.setQuantity(qty);
            item.setUnitPrice(unitPrice);
            item.setCostPrice(costPrice);
            item.setSubtotal(subtotal);
            item.setCostSubtotal(costSub);
            item.setGrossProfit(gp);
            out.add(item);
        }
        return out;
    }

    private void applyTotals(ErpSalesQuote q, List<ErpSalesQuoteItem> items) {
        BigDecimal totalAmt = BigDecimal.ZERO;
        BigDecimal totalCost = BigDecimal.ZERO;
        for (ErpSalesQuoteItem it : items) {
            totalAmt = totalAmt.add(it.getSubtotal());
            totalCost = totalCost.add(it.getCostSubtotal());
        }
        BigDecimal gp = totalAmt.subtract(totalCost);
        BigDecimal margin = totalAmt.compareTo(BigDecimal.ZERO) > 0
                ? gp.multiply(new BigDecimal("100")).divide(totalAmt, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        q.setTotalAmount(totalAmt);
        q.setTotalCost(totalCost);
        q.setGrossProfit(gp);
        q.setGrossMarginPct(margin);
    }
}
