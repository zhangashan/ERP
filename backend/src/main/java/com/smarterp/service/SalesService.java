package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.audit.AuditLog;
import com.smarterp.dto.Dtos.SalesReq;
import com.smarterp.dto.Dtos.ShipReq;
import com.smarterp.entity.SalesOrder;
import com.smarterp.entity.SalesOrderItem;
import com.smarterp.mapper.SalesOrderItemMapper;
import com.smarterp.mapper.SalesOrderMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SalesService {
    private final SalesOrderMapper mapper;
    private final SalesOrderItemMapper itemMapper;
    private final WarehouseService warehouses;
    private final InventoryService inventory;
    private final FinanceService finance;
    private final OrderLines lines;
    private final Db db;

    private static final String SELECT = "SELECT o.id, o.order_no, o.customer_id, o.customer_name, o.warehouse_id, w.name AS warehouse_name, o.total_amount, o.status, o.remark, o.carrier, o.tracking_no, o.paid_at, o.shipped_at, o.created_at";
    private static final String FROM = "FROM sales_orders o JOIN warehouses w ON w.id = o.warehouse_id";
    private static final Map<String, String> SORT = Map.of("createdAt", "o.created_at", "totalAmount", "o.total_amount", "orderNo", "o.order_no", "paidAt", "o.paid_at", "shippedAt", "o.shipped_at", "id", "o.id");
    private static final Map<String, String> STATUS_LABEL = Map.of("UNPAID", "待付款", "PAID", "待发货", "SHIPPED", "已发货", "CANCELLED", "已取消");

    public record Filter(String keyword, String sku, Integer warehouseId, String status, String startDate, String endDate) {}

    private Db.Where where(Filter f) {
        if (!V.blank(f.status())) V.oneOf(f.status(), "status", "UNPAID", "PAID", "SHIPPED", "CANCELLED");
        Db.Where w = CurrentUser.scope(new Db.Where().eq("o.status", f.status()).range("o.created_at", f.startDate(), f.endDate()), "o.warehouse_id", f.warehouseId());
        String itemExists = "EXISTS (SELECT 1 FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id = o.id AND ";
        if (!V.blank(f.keyword())) {
            String k = Db.Where.pattern(f.keyword());
            w.and("(o.customer_name LIKE ? OR " + itemExists + "p.name LIKE ?))", k, k);
        }
        if (!V.blank(f.sku())) w.and(itemExists + "p.sku LIKE ?)", Db.Where.pattern(f.sku()));
        return w;
    }

    public PageResult<Map<String, Object>> list(Filter f, PageQuery q) {
        q.normalize(10);
        return db.page(SELECT, FROM, where(f), q.orderBy(SORT, "o.created_at DESC, o.id DESC"), q);
    }

    public static final String RETURNED = "COALESCE((SELECT SUM(ri.quantity) FROM return_order_items ri JOIN return_orders ro ON ro.id = ri.return_order_id WHERE ri.sales_order_item_id = x.id AND ro.status IN ('PENDING','COMPLETED')), 0)";

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> o = db.one(SELECT + ", o.cancelled_at " + FROM + " WHERE o.id = ?", id);
        if (o == null) throw BizException.notFound("销售单不存在");
        CurrentUser.checkWarehouse(Db.i(o.get("warehouseId")));
        boolean shipped = "SHIPPED".equals(o.get("status"));
        List<Map<String, Object>> items = db.list("SELECT x.id, x.product_id, p.sku, p.name AS product_name, p.type AS product_type, p.unit, x.quantity, x.unit_price, x.subtotal, " + RETURNED + " AS returned_qty FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id = ? ORDER BY x.id", id);
        for (Map<String, Object> it : items) {
            BigDecimal ret = V.q3(Db.d(it.get("returnedQty")));
            it.put("returnedQty", ret);
            it.put("returnableQty", shipped ? Db.d(it.get("quantity")).subtract(ret).max(V.q3(BigDecimal.ZERO)) : V.q3(BigDecimal.ZERO));
        }
        o.put("items", items);
        return o;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(SalesReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        List<OrderLines.Line> ls = lines.build(r.items());
        SalesOrder o = new SalesOrder();
        o.setOrderNo(V.orderNo("SO"));
        String custName = r.customerName();
        if (r.customerId() != null) {
            Map<String, Object> c = db.one("SELECT id, name FROM customers WHERE id = ?", r.customerId());
            if (c == null) throw BizException.notFound("客户档案不存在");
            if (V.blank(custName)) custName = Db.s(c.get("name"));
        }
        o.setWarehouseId(r.warehouseId());
        o.setCustomerId(r.customerId());
        o.setCustomerName(V.req(custName, "客户名称", 100));
        o.setRemark(V.opt(r.remark(), "备注", 500));
        o.setTotalAmount(OrderLines.total(ls));
        o.setStatus("UNPAID");
        o.setCreatedBy(CurrentUser.id());
        mapper.insert(o);
        for (OrderLines.Line l : ls) {
            SalesOrderItem it = new SalesOrderItem();
            it.setSalesOrderId(o.getId());
            it.setProductId(l.product().getId());
            it.setQuantity(l.quantity());
            it.setUnitPrice(l.unitPrice());
            it.setSubtotal(l.subtotal());
            itemMapper.insert(it);
        }
        return detail(o.getId());
    }

    private SalesOrder lock(Integer id) {
        SalesOrder o = mapper.lockById(id);
        if (o == null) throw BizException.notFound("销售单不存在");
        CurrentUser.checkWarehouse(o.getWarehouseId());
        return o;
    }

    private List<Map<String, Object>> items(Integer id) {
        return db.list("SELECT x.product_id, x.quantity, p.name FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id = ? ORDER BY x.id", id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pay(Integer id) {
        SalesOrder o = lock(id);
        if (!"UNPAID".equals(o.getStatus())) throw BizException.state("仅待付款销售单可确认付款");
        List<Map<String, Object>> items = items(id);
        Map<Integer, BigDecimal> sums = OrderLines.sumByProduct(items);
        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(o.getWarehouseId(), sums.keySet(), false);
        Map<Integer, Object> names = new HashMap<>();
        items.forEach(i -> names.put(Db.i(i.get("productId")), i.get("name")));
        for (var e : sums.entrySet()) {
            InventoryService.Stock s = stocks.get(e.getKey());
            BigDecimal have = s == null ? V.q3(BigDecimal.ZERO) : s.available();
            if (have.compareTo(e.getValue()) < 0) throw BizException.stock("「" + names.get(e.getKey()) + "」可用库存不足（需 " + e.getValue() + "，可用 " + have + "）");
            inventory.reserve(s, e.getValue());
        }
        db.update("UPDATE sales_orders SET status = 'PAID', paid_at = NOW(3) WHERE id = ?", id);
        finance.upsertReceivableForSale(o.getId(), o.getOrderNo(), o.getCustomerName(), o.getTotalAmount(), false);
        return detail(id);
    }

    @AuditLog(module = "SALES", action = "SHIP", summary = "销售确认发货")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> ship(Integer id, ShipReq req) {
        SalesOrder o = lock(id);
        if (!"PAID".equals(o.getStatus())) throw BizException.state("仅已付款销售单可确认发货");
        List<Map<String, Object>> items = items(id);
        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(o.getWarehouseId(), OrderLines.sumByProduct(items).keySet(), false);
        for (Map<String, Object> it : items) {
            InventoryService.Stock s = stocks.get(Db.i(it.get("productId")));
            if (s == null) throw BizException.stock("「" + it.get("name") + "」库存不足");
            inventory.shipReserved(s, Db.d(it.get("quantity")), o.getOrderNo());
        }
        String carrier = req == null ? null : V.opt(req.carrier(), "物流公司", 64);
        String trackingNo = req == null ? null : V.opt(req.trackingNo(), "物流单号", 100);
        db.update("UPDATE sales_orders SET status = 'SHIPPED', shipped_at = NOW(3), carrier = COALESCE(?, carrier), tracking_no = COALESCE(?, tracking_no) WHERE id = ?", carrier, trackingNo, id);
        finance.upsertReceivableForSale(o.getId(), o.getOrderNo(), o.getCustomerName(), o.getTotalAmount(), false);
        return detail(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> cancel(Integer id) {
        SalesOrder o = lock(id);
        if (!"UNPAID".equals(o.getStatus()) && !"PAID".equals(o.getStatus())) throw BizException.state("当前状态的销售单不可取消");
        if ("PAID".equals(o.getStatus())) {
            Map<Integer, BigDecimal> sums = OrderLines.sumByProduct(items(id));
            Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(o.getWarehouseId(), sums.keySet(), false);
            for (var e : sums.entrySet()) {
                InventoryService.Stock s = stocks.get(e.getKey());
                if (s == null) throw BizException.state("锁定库存数据异常");
                inventory.release(s, e.getValue());
            }
        }
        db.update("UPDATE sales_orders SET status = 'CANCELLED', cancelled_at = NOW(3) WHERE id = ?", id);
        return detail(id);
    }

    public ResponseEntity<byte[]> export(Filter f, PageQuery q) {
        // MED-04：导出最多 20000 行
        List<Map<String, Object>> orders = db.all(SELECT, FROM, where(f), q.orderBy(SORT, "o.created_at DESC, o.id DESC") + " LIMIT " + Excel.MAX_EXPORT_ROWS);
        Map<Integer, List<String>> summary = new HashMap<>();
        List<Integer> ids = orders.stream().map(o -> Db.i(o.get("id"))).toList();
        for (int i = 0; i < ids.size(); i += 500) {
            List<Integer> chunk = ids.subList(i, Math.min(ids.size(), i + 500));
            for (Map<String, Object> it : db.list("SELECT x.sales_order_id, p.name, p.sku, x.quantity, p.unit FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id IN (" + Db.in(chunk) + ") ORDER BY x.id", chunk.toArray())) {
                summary.computeIfAbsent(Db.i(it.get("salesOrderId")), k -> new ArrayList<>())
                        .add(it.get("name") + "(" + it.get("sku") + ")×" + it.get("quantity") + it.get("unit"));
            }
        }
        List<List<Object>> rows = orders.stream().map(o -> Arrays.<Object>asList(o.get("orderNo"), o.get("customerName"), o.get("warehouseName"), o.get("totalAmount"),
                STATUS_LABEL.getOrDefault(Db.s(o.get("status")), Db.s(o.get("status"))),
                String.join("；", summary.getOrDefault(Db.i(o.get("id")), List.of())),
                V.fmt(Db.t(o.get("paidAt"))), V.fmt(Db.t(o.get("shippedAt"))), V.fmt(Db.t(o.get("createdAt"))),
                o.get("remark") == null ? "" : o.get("remark"))).collect(Collectors.toList());
        return Excel.download("sales", "销售单", List.of("销售单号", "客户名称", "仓库", "订单金额(元)", "状态", "商品明细摘要", "付款时间", "发货时间", "创建时间", "备注"), rows);
    }
}
