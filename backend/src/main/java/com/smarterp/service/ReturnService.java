package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.ReturnOrder;
import com.smarterp.entity.ReturnOrderItem;
import com.smarterp.entity.SalesOrder;
import com.smarterp.mapper.ReturnOrderItemMapper;
import com.smarterp.mapper.ReturnOrderMapper;
import com.smarterp.mapper.SalesOrderMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ReturnService {
    private final ReturnOrderMapper mapper;
    private final ReturnOrderItemMapper itemMapper;
    private final SalesOrderMapper salesMapper;
    private final InventoryService inventory;
    private final Db db;

    private static final String SELECT = "SELECT r.id, r.order_no, r.sales_order_id, s.order_no AS sales_order_no, r.warehouse_id, w.name AS warehouse_name, r.total_qty,"
            + " (SELECT COUNT(*) FROM return_order_items x WHERE x.return_order_id = r.id) AS item_count, r.status, r.remark, r.created_at";
    private static final String FROM = "FROM return_orders r JOIN sales_orders s ON s.id = r.sales_order_id JOIN warehouses w ON w.id = r.warehouse_id";

    public PageResult<Map<String, Object>> list(String orderNo, String salesOrderNo, Integer warehouseId, String status, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) V.oneOf(status, "status", "PENDING", "COMPLETED");
        Db.Where w = CurrentUser.scope(new Db.Where().like("r.order_no", orderNo).like("s.order_no", salesOrderNo).eq("r.status", status), "r.warehouse_id", warehouseId);
        return db.page(SELECT, FROM, w, q.orderBy(Map.of("createdAt", "r.created_at", "totalQty", "r.total_qty", "orderNo", "r.order_no", "id", "r.id"), "r.created_at DESC, r.id DESC"), q);
    }

    public List<Map<String, Object>> eligibleSales(String keyword) {
        Db.Where w = CurrentUser.scope(new Db.Where().and("o.status = 'SHIPPED'").likeAny(keyword, "o.order_no", "o.customer_name"), "o.warehouse_id", null);
        w.and("EXISTS (SELECT 1 FROM sales_order_items x WHERE x.sales_order_id = o.id AND x.quantity > " + SalesService.RETURNED + ")");
        List<Map<String, Object>> orders = db.all("SELECT o.id, o.id AS sales_order_id, o.order_no, o.order_no AS sales_order_no, o.customer_name, o.warehouse_id, wh.name AS warehouse_name, o.total_amount, o.shipped_at, o.created_at",
                "FROM sales_orders o JOIN warehouses wh ON wh.id = o.warehouse_id", w, " ORDER BY o.shipped_at DESC, o.id DESC LIMIT 100");
        if (orders.isEmpty()) return orders;
        List<Integer> ids = orders.stream().map(o -> Db.i(o.get("id"))).toList();
        Map<Integer, List<Map<String, Object>>> byOrder = new HashMap<>();
        for (Map<String, Object> it : db.list("SELECT x.sales_order_id, x.id AS sales_order_item_id, x.product_id, p.sku, p.name AS product_name, p.unit, x.quantity AS shipped_qty, " + SalesService.RETURNED + " AS returned_qty FROM sales_order_items x JOIN products p ON p.id = x.product_id WHERE x.sales_order_id IN (" + Db.in(ids) + ") ORDER BY x.id", ids.toArray())) {
            int oid = Db.i(it.remove("salesOrderId"));
            BigDecimal ret = V.q3(Db.d(it.get("returnedQty")));
            it.put("returnedQty", ret);
            it.put("returnableQty", Db.d(it.get("shippedQty")).subtract(ret).max(V.q3(BigDecimal.ZERO)));
            byOrder.computeIfAbsent(oid, k -> new ArrayList<>()).add(it);
        }
        orders.forEach(o -> o.put("items", byOrder.getOrDefault(Db.i(o.get("id")), List.of())));
        return orders;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(ReturnReq r) {
        V.req(r, "请求体");
        Integer soId = V.req(r.salesOrderId(), "原销售单");
        if (r.items() == null || r.items().isEmpty()) throw BizException.bad("退货明细至少需要 1 行");
        Map<Integer, BigDecimal> req = new LinkedHashMap<>();
        for (ReturnItemReq it : r.items()) {
            V.req(it, "退货明细");
            req.merge(V.req(it.salesOrderItemId(), "原销售明细"), V.qty(it.quantity(), "退货数量"), BigDecimal::add);
        }
        String remark = V.opt(r.remark(), "备注", 500);

        SalesOrder so = salesMapper.lockById(soId);
        if (so == null) throw BizException.notFound("原销售单不存在");
        CurrentUser.checkWarehouse(so.getWarehouseId());
        if (!"SHIPPED".equals(so.getStatus())) throw BizException.state("仅已发货的销售单可退货");

        Map<Integer, Map<String, Object>> soItems = new HashMap<>();
        for (Map<String, Object> it : db.list("SELECT id, product_id, quantity FROM sales_order_items WHERE sales_order_id = ? ORDER BY id FOR UPDATE", soId))
            soItems.put(Db.i(it.get("id")), it);

        BigDecimal total = BigDecimal.ZERO;
        Set<Integer> productIds = new TreeSet<>();
        for (var e : req.entrySet()) {
            Map<String, Object> si = soItems.get(e.getKey());
            if (si == null) throw BizException.bad("退货明细不属于该销售单：" + e.getKey());
            BigDecimal shipped = Db.d(si.get("quantity"));
            BigDecimal returned = db.decimal("SELECT COALESCE(SUM(ri.quantity), 0) FROM return_order_items ri JOIN return_orders ro ON ro.id = ri.return_order_id WHERE ri.sales_order_item_id = ? AND ro.status IN ('PENDING','COMPLETED')", e.getKey());
            if (returned.add(e.getValue()).compareTo(shipped) > 0)
                throw BizException.of(ErrorCode.OVER_RETURN, "超出可退数量：已发 " + shipped + "，已退 " + V.q3(returned) + "，本次 " + e.getValue());
            total = total.add(e.getValue());
            productIds.add(Db.i(si.get("productId")));
        }

        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(so.getWarehouseId(), productIds, true);
        ReturnOrder ro = new ReturnOrder();
        ro.setOrderNo(V.orderNo("RET-"));
        ro.setSalesOrderId(soId);
        ro.setWarehouseId(so.getWarehouseId());
        ro.setTotalQty(total);
        ro.setStatus("COMPLETED");
        ro.setRemark(remark);
        ro.setCreatedBy(CurrentUser.id());
        mapper.insert(ro);
        for (var e : req.entrySet()) {
            int pid = Db.i(soItems.get(e.getKey()).get("productId"));
            ReturnOrderItem ri = new ReturnOrderItem();
            ri.setReturnOrderId(ro.getId());
            ri.setSalesOrderItemId(e.getKey());
            ri.setProductId(pid);
            ri.setQuantity(e.getValue());
            itemMapper.insert(ri);
            inventory.changeTotal(stocks.get(pid), e.getValue(), "RETURN", ro.getOrderNo(), "销售退货入库");
        }
        Map<String, Object> res = db.one(SELECT + " " + FROM + " WHERE r.id = ?", ro.getId());
        res.put("items", db.list("SELECT x.id, x.sales_order_item_id, x.product_id, p.sku, p.name AS product_name, p.unit, x.quantity FROM return_order_items x JOIN products p ON p.id = x.product_id WHERE x.return_order_id = ? ORDER BY x.id", ro.getId()));
        return res;
    }
}
