package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.AssembleReq;
import com.smarterp.entity.AssemblyOrder;
import com.smarterp.entity.AssemblyOrderItem;
import com.smarterp.entity.Product;
import com.smarterp.mapper.AssemblyOrderItemMapper;
import com.smarterp.mapper.AssemblyOrderMapper;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@RequiredArgsConstructor
public class AssemblyService {
    private final AssemblyOrderMapper mapper;
    private final AssemblyOrderItemMapper itemMapper;
    private final WarehouseService warehouses;
    private final ProductService products;
    private final InventoryService inventory;
    private final Db db;

    private static final String SELECT = "SELECT o.id, o.order_no, o.warehouse_id, w.name AS warehouse_name, o.finished_product_id, p.sku, p.name AS product_name, p.unit, o.quantity, o.status, o.remark, o.created_at";
    private static final String FROM = "FROM assembly_orders o JOIN warehouses w ON w.id = o.warehouse_id JOIN products p ON p.id = o.finished_product_id";

    public static BigDecimal requiredQty(BigDecimal unitQty, BigDecimal qty) {
        return unitQty.multiply(qty).setScale(3, RoundingMode.CEILING);
    }

    public PageResult<Map<String, Object>> list(Integer warehouseId, String productName, String orderNo, String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        Db.Where w = CurrentUser.scope(new Db.Where().like("p.name", productName).like("o.order_no", orderNo).range("o.created_at", startDate, endDate), "o.warehouse_id", warehouseId);
        PageResult<Map<String, Object>> p = db.page(SELECT, FROM, w, q.orderBy(Map.of("createdAt", "o.created_at", "quantity", "o.quantity", "orderNo", "o.order_no", "id", "o.id"), "o.created_at DESC, o.id DESC"), q);
        long done = p.list().stream().filter(m -> "COMPLETED".equals(m.get("status"))).count();
        return p.withSummary(M.of("totalCount", p.total(), "pageCompletedCount", done));
    }

    private Product finished(Integer id) {
        Product p = products.get(V.req(id, "成品"));
        if (!"FINISHED".equals(p.getType())) throw BizException.bad("所选商品不是成品");
        return p;
    }

    private List<Map<String, Object>> bom(Integer finishedId) {
        List<Map<String, Object>> rows = db.list("SELECT b.part_product_id, b.quantity, p.sku, p.name, p.unit, p.default_supplier, p.default_purchase_price FROM product_boms b JOIN products p ON p.id = b.part_product_id WHERE b.finished_product_id = ? ORDER BY b.id", finishedId);
        if (rows.isEmpty()) throw BizException.state("该成品尚未配置 BOM");
        return rows;
    }

    public Map<String, Object> preview(AssembleReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        Product f = finished(r.finishedProductId());
        BigDecimal qty = V.qty(r.quantity(), "组装数量");
        List<Map<String, Object>> bom = bom(f.getId());
        Map<Integer, BigDecimal> avail = new HashMap<>();
        for (Map<String, Object> s : db.list("SELECT product_id, total_stock - locked_stock AS available FROM inventories WHERE warehouse_id = ?", r.warehouseId()))
            avail.put(Db.i(s.get("productId")), Db.d(s.get("available")));
        boolean can = true;
        List<Map<String, Object>> parts = new ArrayList<>();
        for (Map<String, Object> b : bom) {
            int pid = Db.i(b.get("partProductId"));
            BigDecimal unitQty = Db.d(b.get("quantity"));
            BigDecimal need = requiredQty(unitQty, qty);
            BigDecimal have = V.q3(avail.get(pid));
            boolean ok = have.compareTo(need) >= 0;
            can &= ok;
            parts.add(M.of("partProductId", pid, "sku", b.get("sku"), "name", b.get("name"), "unit", b.get("unit"),
                    "bomUnitQty", unitQty, "requiredQty", need, "availableStock", have,
                    "shortageQty", ok ? V.q3(BigDecimal.ZERO) : need.subtract(have), "sufficient", ok,
                    "defaultSupplier", b.get("defaultSupplier"), "defaultPurchasePrice", b.get("defaultPurchasePrice")));
        }
        return M.of("warehouseId", r.warehouseId(), "finishedProductId", f.getId(), "finishedSku", f.getSku(), "finishedName", f.getName(),
                "quantity", qty, "canAssemble", can, "parts", parts);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> execute(AssembleReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        Product f = finished(r.finishedProductId());
        BigDecimal qty = V.qty(r.quantity(), "组装数量");
        String remark = V.opt(r.remark(), "备注", 255);
        // 共享锁读取成品行，保证组装期间 BOM 不被替换
        db.one("SELECT id FROM products WHERE id = ? LOCK IN SHARE MODE", f.getId());
        List<Map<String, Object>> bom = bom(f.getId());

        Map<Integer, BigDecimal> needs = new TreeMap<>();
        for (Map<String, Object> b : bom) needs.put(Db.i(b.get("partProductId")), requiredQty(Db.d(b.get("quantity")), qty));

        // 按 productId 升序统一加锁，避免死锁
        TreeSet<Integer> ids = new TreeSet<>(needs.keySet());
        ids.add(f.getId());
        Map<Integer, InventoryService.Stock> stocks = new HashMap<>();
        for (Integer pid : ids) stocks.putAll(inventory.lockStocks(r.warehouseId(), List.of(pid), pid.equals(f.getId())));

        List<String> shortages = new ArrayList<>();
        for (Map<String, Object> b : bom) {
            int pid = Db.i(b.get("partProductId"));
            InventoryService.Stock s = stocks.get(pid);
            BigDecimal have = s == null ? V.q3(BigDecimal.ZERO) : s.available();
            if (have.compareTo(needs.get(pid)) < 0) shortages.add(b.get("name") + "(需 " + needs.get(pid) + "，可用 " + have + ")");
        }
        if (!shortages.isEmpty()) throw BizException.stock("零件库存不足：" + String.join("；", shortages));

        AssemblyOrder o = new AssemblyOrder();
        o.setOrderNo(V.orderNo("ASM"));
        o.setWarehouseId(r.warehouseId());
        o.setFinishedProductId(f.getId());
        o.setQuantity(qty);
        o.setStatus("COMPLETED");
        o.setRemark(remark);
        o.setCreatedBy(CurrentUser.id());
        mapper.insert(o);
        for (Map<String, Object> b : bom) {
            int pid = Db.i(b.get("partProductId"));
            AssemblyOrderItem it = new AssemblyOrderItem();
            it.setAssemblyOrderId(o.getId());
            it.setPartProductId(pid);
            it.setUnitQty(Db.d(b.get("quantity")));
            it.setConsumedQty(needs.get(pid));
            itemMapper.insert(it);
            inventory.changeTotal(stocks.get(pid), needs.get(pid).negate(), "ASSEMBLE", o.getOrderNo(), "组装扣减零件");
        }
        inventory.changeTotal(stocks.get(f.getId()), qty, "ASSEMBLE", o.getOrderNo(), "组装成品入库");
        Map<String, Object> res = db.one(SELECT + " " + FROM + " WHERE o.id = ?", o.getId());
        res.put("items", db.list("SELECT x.id, x.part_product_id, p.sku, p.name, p.unit, x.unit_qty, x.consumed_qty FROM assembly_order_items x JOIN products p ON p.id = x.part_product_id WHERE x.assembly_order_id = ? ORDER BY x.id", o.getId()));
        return res;
    }
}
