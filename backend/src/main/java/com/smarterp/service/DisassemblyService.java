package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.DisassemblyReq;
import com.smarterp.entity.Product;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DisassemblyService {
    private final Db db;
    private final WarehouseService warehouses;
    private final ProductService products;
    private final InventoryService inventory;

    public PageResult<Map<String, Object>> list(String orderNo, Integer warehouseId, Integer finishedProductId, String startDate, String endDate, PageQuery q) {
        q.normalize(10);
        Db.Where w = CurrentUser.scope(new Db.Where().like("d.order_no", orderNo).eq("d.finished_product_id", finishedProductId).range("d.created_at", startDate, endDate), "d.warehouse_id", warehouseId);
        PageResult<Map<String, Object>> p = db.page(
                "SELECT d.id, d.order_no, d.warehouse_id, w.name AS warehouse_name, d.finished_product_id, fp.sku AS finished_sku,"
                        + " fp.name AS finished_name, fp.unit AS finished_unit, d.qty, d.status, d.remark, u.display_name AS operator_name, d.created_at",
                "FROM disassembly_orders d JOIN warehouses w ON w.id = d.warehouse_id JOIN products fp ON fp.id = d.finished_product_id LEFT JOIN sys_users u ON u.id = d.operator_id",
                w, q.orderBy(Map.of("createdAt", "d.created_at", "id", "d.id"), "d.created_at DESC, d.id DESC"), q);
        for (Map<String, Object> r : p.list()) {
            r.put("items", db.list("SELECT x.id, x.part_product_id, p.sku, p.name, p.unit, x.qty FROM disassembly_order_items x JOIN products p ON p.id = x.part_product_id WHERE x.order_id = ? ORDER BY x.id", Db.i(r.get("id"))));
        }
        return p;
    }

    public Map<String, Object> preview(DisassemblyReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        Product fp = products.get(r.finishedProductId());
        if (!"FINISHED".equals(fp.getType())) throw BizException.bad("仅成品可执行拆卸");
        BigDecimal qty = V.qty(r.qty(), "拆卸数量");
        List<Map<String, Object>> bom = products.bomItems(fp.getId());
        if (bom.isEmpty()) throw BizException.bad("该成品未配置 BOM，无法拆卸");
        BigDecimal avail = V.q3(db.decimal("SELECT COALESCE((SELECT total_stock - locked_stock FROM inventories WHERE warehouse_id = ? AND product_id = ?), 0)", r.warehouseId(), fp.getId()));
        List<Map<String, Object>> parts = new ArrayList<>();
        for (Map<String, Object> b : bom) {
            BigDecimal bomQty = Db.d(b.get("quantity"));
            BigDecimal returnQty = bomQty.multiply(qty).setScale(3, RoundingMode.HALF_UP);
            parts.add(M.of("partProductId", Db.i(b.get("partProductId")), "sku", b.get("sku"), "name", b.get("name"),
                    "unit", b.get("unit"), "bomQty", bomQty, "returnQty", returnQty));
        }
        return M.of("warehouseId", r.warehouseId(), "finishedProductId", fp.getId(), "finishedSku", fp.getSku(),
                "finishedName", fp.getName(), "qty", qty, "availableStock", avail, "sufficient", avail.compareTo(qty) >= 0, "parts", parts);
    }

    @AuditLog(module = "DISASSEMBLY", action = "EXECUTE", summary = "执行生产拆卸")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> execute(DisassemblyReq r) {
        V.req(r, "请求体");
        warehouses.require(r.warehouseId());
        Product fp = products.get(r.finishedProductId());
        if (!"FINISHED".equals(fp.getType())) throw BizException.bad("仅成品可执行拆卸");
        BigDecimal qty = V.qty(r.qty(), "拆卸数量");
        List<Map<String, Object>> bom = products.bomItems(fp.getId());
        if (bom.isEmpty()) throw BizException.bad("该成品未配置 BOM，无法拆卸");

        Set<Integer> lockIds = new TreeSet<>();
        lockIds.add(fp.getId());
        for (Map<String, Object> b : bom) lockIds.add(Db.i(b.get("partProductId")));
        Map<Integer, InventoryService.Stock> stocks = inventory.lockStocks(r.warehouseId(), lockIds, true);
        InventoryService.Stock finishedStock = stocks.get(fp.getId());
        if (finishedStock.available().compareTo(qty) < 0) {
            throw BizException.stock("成品「" + fp.getName() + "」可用库存不足（需 " + qty + "，可用 " + finishedStock.available() + "）");
        }
        String orderNo = V.orderNo("DSM");
        int orderId = db.insertId("INSERT INTO disassembly_orders (order_no, warehouse_id, finished_product_id, qty, status, remark, operator_id) VALUES (?, ?, ?, ?, 'COMPLETED', ?, ?)",
                orderNo, r.warehouseId(), fp.getId(), qty, V.opt(r.remark(), "备注", 500), CurrentUser.id());
        inventory.changeTotal(finishedStock, qty.negate(), "DISASSEMBLE", orderNo, "生产拆卸扣减成品");
        List<Map<String, Object>> returnedParts = new ArrayList<>();
        for (Map<String, Object> b : bom) {
            int partId = Db.i(b.get("partProductId"));
            BigDecimal returnQty = Db.d(b.get("quantity")).multiply(qty).setScale(3, RoundingMode.HALF_UP);
            db.update("INSERT INTO disassembly_order_items (order_id, part_product_id, qty) VALUES (?, ?, ?)", orderId, partId, returnQty);
            inventory.changeTotal(stocks.get(partId), returnQty, "DISASSEMBLE", orderNo, "生产拆卸退回零件");
            returnedParts.add(M.of("partProductId", partId, "sku", b.get("sku"), "name", b.get("name"), "unit", b.get("unit"), "qty", returnQty));
        }
        return M.of("id", orderId, "orderNo", orderNo, "warehouseId", r.warehouseId(), "finishedProductId", fp.getId(),
                "finishedName", fp.getName(), "qty", qty, "status", "COMPLETED", "items", returnedParts);
    }
}
