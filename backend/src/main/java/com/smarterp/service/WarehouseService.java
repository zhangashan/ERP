package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.WarehouseReq;
import com.smarterp.entity.Warehouse;
import com.smarterp.mapper.WarehouseMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class WarehouseService {
    private final WarehouseMapper mapper;
    private final Db db;

    private static final String SELECT = "SELECT w.id, w.name, w.address, w.created_at, w.updated_at,"
            + " (SELECT COUNT(*) FROM inventories i WHERE i.warehouse_id = w.id AND i.total_stock > 0) AS in_stock_sku_count";

    public PageResult<Map<String, Object>> list(String keyword, PageQuery q) {
        q.normalize(10);
        Db.Where w = CurrentUser.scope(new Db.Where().likeAny(keyword, "w.name", "w.address"), "w.id", null);
        PageResult<Map<String, Object>> p = db.page(SELECT, "FROM warehouses w", w,
                q.orderBy(Map.of("id", "w.id", "name", "w.name", "createdAt", "w.created_at", "inStockSkuCount", "in_stock_sku_count"), "w.id ASC"), q);
        long sum = p.list().stream().mapToLong(m -> ((Number) m.get("inStockSkuCount")).longValue()).sum();
        return p.withSummary(M.of("totalWarehouses", p.total(), "pageInStockSkuCount", sum));
    }

    private Map<String, Object> view(Integer id) { return db.one(SELECT + " FROM warehouses w WHERE w.id = ?", id); }

    /** 校验仓库存在且当前用户有权访问。 */
    public Warehouse require(Integer id) {
        V.req(id, "仓库");
        CurrentUser.checkWarehouse(id);
        Warehouse w = mapper.selectById(id);
        if (w == null) throw BizException.notFound("仓库不存在");
        return w;
    }

    private void unique(String name, Integer self) {
        if (db.exists("SELECT COUNT(*) FROM warehouses WHERE name = ? AND id <> ?", name, self == null ? 0 : self)) throw BizException.dup("仓库名称已存在");
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(WarehouseReq r) {
        V.req(r, "请求体");
        Warehouse w = new Warehouse();
        w.setName(V.req(r.name(), "仓库名称", 80));
        w.setAddress(V.opt(r.address(), "仓库地址", 255));
        unique(w.getName(), null);
        mapper.insert(w);
        LoginUser me = CurrentUser.get();
        if (!me.isAdmin()) db.update("INSERT INTO sys_user_warehouses (user_id, warehouse_id) VALUES (?, ?)", me.id(), w.getId());
        return view(w.getId());
    }

    private Warehouse lock(Integer id) {
        CurrentUser.checkWarehouse(id);
        Warehouse w = mapper.lockById(id);
        if (w == null) throw BizException.notFound("仓库不存在");
        return w;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, WarehouseReq r) {
        V.req(r, "请求体");
        lock(id);
        String name = V.req(r.name(), "仓库名称", 80);
        unique(name, id);
        db.update("UPDATE warehouses SET name = ?, address = ? WHERE id = ?", name, V.opt(r.address(), "仓库地址", 255), id);
        return view(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        lock(id);
        for (String t : new String[]{"inventories", "inventory_logs", "purchase_orders", "assembly_orders", "sales_orders", "return_orders"}) {
            if (db.exists("SELECT COUNT(*) FROM " + t + " WHERE warehouse_id = ?", id)) throw BizException.ref("该仓库存在库存或业务单据引用，禁止删除");
        }
        mapper.deleteById(id);
    }
}
