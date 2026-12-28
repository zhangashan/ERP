package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.CategoryReq;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class CategoryService {
    private final Db db;

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> tree() {
        List<Map<String, Object>> all = db.list(
                "SELECT c.id, c.parent_id, c.name, c.sort_order,"
                        + " (SELECT COUNT(*) FROM products p WHERE p.category_id = c.id) AS product_count"
                        + " FROM product_categories c ORDER BY c.sort_order ASC, c.id ASC");
        Map<Integer, Map<String, Object>> byId = new LinkedHashMap<>();
        for (Map<String, Object> r : all) {
            r.put("children", new ArrayList<Map<String, Object>>());
            byId.put(Db.i(r.get("id")), r);
        }
        List<Map<String, Object>> roots = new ArrayList<>();
        for (Map<String, Object> r : all) {
            Integer pid = Db.intOrNull(r.get("parentId"));
            if (pid == null || !byId.containsKey(pid)) roots.add(r);
            else ((List<Map<String, Object>>) byId.get(pid).get("children")).add(r);
        }
        return roots;
    }

    @AuditLog(module = "PRODUCT_CATEGORY", action = "CREATE", summary = "新增商品分类")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(CategoryReq r) {
        V.req(r, "请求体");
        String name = V.req(r.name(), "分类名称", 64);
        if (r.parentId() != null && !db.exists("SELECT COUNT(*) FROM product_categories WHERE id = ?", r.parentId())) {
            throw BizException.notFound("上级分类不存在");
        }
        int sort = r.sortOrder() == null ? 0 : r.sortOrder();
        int id = db.insertId("INSERT INTO product_categories (parent_id, name, sort_order) VALUES (?, ?, ?)", r.parentId(), name, sort);
        return db.one("SELECT id, parent_id, name, sort_order, created_at FROM product_categories WHERE id = ?", id);
    }

    @AuditLog(module = "PRODUCT_CATEGORY", action = "UPDATE", summary = "编辑商品分类")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, CategoryReq r) {
        V.req(r, "请求体");
        if (!db.exists("SELECT COUNT(*) FROM product_categories WHERE id = ?", id)) throw BizException.notFound("商品分类不存在");
        if (r.parentId() != null) {
            if (r.parentId().equals(id)) throw BizException.bad("上级分类不能为自身");
            if (!db.exists("SELECT COUNT(*) FROM product_categories WHERE id = ?", r.parentId())) throw BizException.notFound("上级分类不存在");
        }
        String name = V.req(r.name(), "分类名称", 64);
        int sort = r.sortOrder() == null ? 0 : r.sortOrder();
        db.update("UPDATE product_categories SET parent_id = ?, name = ?, sort_order = ?, updated_at = NOW(3) WHERE id = ?", r.parentId(), name, sort, id);
        return db.one("SELECT id, parent_id, name, sort_order, created_at FROM product_categories WHERE id = ?", id);
    }

    @AuditLog(module = "PRODUCT_CATEGORY", action = "DELETE", summary = "删除商品分类")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        if (!db.exists("SELECT COUNT(*) FROM product_categories WHERE id = ?", id)) throw BizException.notFound("商品分类不存在");
        if (db.exists("SELECT COUNT(*) FROM product_categories WHERE parent_id = ?", id)) {
            throw BizException.of(ErrorCode.MASTER_REFERENCED, "该分类下存在子分类，禁止删除");
        }
        if (db.exists("SELECT COUNT(*) FROM products WHERE category_id = ?", id)) {
            throw BizException.of(ErrorCode.MASTER_REFERENCED, "该分类已被商品引用，禁止删除");
        }
        db.update("DELETE FROM product_categories WHERE id = ?", id);
    }
}
