package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.CustomerReq;
import com.smarterp.dto.Dtos.SupplierReq;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class PartnerService {
    private final Db db;

    // ---------- Suppliers ----------
    public PageResult<Map<String, Object>> listSuppliers(String keyword, Integer status, PageQuery q) {
        q.normalize(10);
        Db.Where w = new Db.Where().likeAny(keyword, "code", "name", "contact_name", "phone").eq("status", status);
        return db.page(
                "SELECT id, code, name, contact_name, phone, email, address, payment_terms, status, remark, created_at, updated_at",
                "FROM suppliers", w,
                q.orderBy(Map.of("id", "id", "code", "code", "name", "name", "createdAt", "created_at"), "id DESC"), q);
    }

    public List<Map<String, Object>> supplierOptions() {
        return db.list("SELECT id, code, name, payment_terms FROM suppliers WHERE status = 1 ORDER BY id ASC");
    }

    @AuditLog(module = "SUPPLIER", action = "CREATE", summary = "新增供应商")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createSupplier(SupplierReq r) {
        V.req(r, "请求体");
        String code = V.req(r.code(), "供应商编码", 64);
        String name = V.req(r.name(), "供应商名称", 128);
        if (db.exists("SELECT COUNT(*) FROM suppliers WHERE code = ?", code)) throw BizException.dup("供应商编码已存在");
        int st = r.status() == null ? 1 : (r.status() == 0 ? 0 : 1);
        int id = db.insertId("INSERT INTO suppliers (code, name, contact_name, phone, email, address, payment_terms, status, remark) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                code, name, V.opt(r.contactName(), "联系人", 64), V.opt(r.phone(), "联系电话", 32), V.opt(r.email(), "邮箱", 128),
                V.opt(r.address(), "地址", 255), V.opt(r.paymentTerms(), "账期", 128), st, V.opt(r.remark(), "备注", 500));
        return db.one("SELECT id, code, name, contact_name, phone, email, address, payment_terms, status, remark, created_at, updated_at FROM suppliers WHERE id = ?", id);
    }

    @AuditLog(module = "SUPPLIER", action = "UPDATE", summary = "编辑供应商")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateSupplier(Integer id, SupplierReq r) {
        V.req(r, "请求体");
        if (!db.exists("SELECT COUNT(*) FROM suppliers WHERE id = ?", id)) throw BizException.notFound("供应商不存在");
        String code = V.req(r.code(), "供应商编码", 64);
        String name = V.req(r.name(), "供应商名称", 128);
        if (db.exists("SELECT COUNT(*) FROM suppliers WHERE code = ? AND id <> ?", code, id)) throw BizException.dup("供应商编码已存在");
        int st = r.status() == null ? 1 : (r.status() == 0 ? 0 : 1);
        db.update("UPDATE suppliers SET code=?, name=?, contact_name=?, phone=?, email=?, address=?, payment_terms=?, status=?, remark=?, updated_at=NOW(3) WHERE id=?",
                code, name, V.opt(r.contactName(), "联系人", 64), V.opt(r.phone(), "联系电话", 32), V.opt(r.email(), "邮箱", 128),
                V.opt(r.address(), "地址", 255), V.opt(r.paymentTerms(), "账期", 128), st, V.opt(r.remark(), "备注", 500), id);
        return db.one("SELECT id, code, name, contact_name, phone, email, address, payment_terms, status, remark, created_at, updated_at FROM suppliers WHERE id = ?", id);
    }

    @AuditLog(module = "SUPPLIER", action = "DELETE", summary = "删除供应商")
    @Transactional(rollbackFor = Exception.class)
    public void deleteSupplier(Integer id) {
        if (!db.exists("SELECT COUNT(*) FROM suppliers WHERE id = ?", id)) throw BizException.notFound("供应商不存在");
        if (db.exists("SELECT COUNT(*) FROM purchase_orders WHERE supplier_id = ? AND status <> 'CANCELLED'", id)) {
            throw BizException.of(ErrorCode.MASTER_REFERENCED, "该供应商存在未取消的采购单，禁止删除");
        }
        db.update("DELETE FROM suppliers WHERE id = ?", id);
    }

    // ---------- Customers ----------
    public PageResult<Map<String, Object>> listCustomers(String keyword, String level, Integer status, PageQuery q) {
        q.normalize(10);
        if (!V.blank(level)) V.oneOf(level, "level", "NORMAL", "VIP", "WHOLESALE");
        Db.Where w = new Db.Where().likeAny(keyword, "code", "name", "contact_name", "phone").eq("level", level).eq("status", status);
        return db.page(
                "SELECT id, code, name, level, contact_name, phone, email, shipping_address, payment_terms, status, remark, created_at, updated_at",
                "FROM customers", w,
                q.orderBy(Map.of("id", "id", "code", "code", "name", "name", "createdAt", "created_at"), "id DESC"), q);
    }

    public List<Map<String, Object>> customerOptions() {
        return db.list("SELECT id, code, name, level, shipping_address FROM customers WHERE status = 1 ORDER BY id ASC");
    }

    @AuditLog(module = "CUSTOMER", action = "CREATE", summary = "新增客户")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createCustomer(CustomerReq r) {
        V.req(r, "请求体");
        String code = V.req(r.code(), "客户编码", 64);
        String name = V.req(r.name(), "客户名称", 128);
        String level = V.blank(r.level()) ? "NORMAL" : V.oneOf(r.level(), "客户等级", "NORMAL", "VIP", "WHOLESALE");
        if (db.exists("SELECT COUNT(*) FROM customers WHERE code = ?", code)) throw BizException.dup("客户编码已存在");
        int st = r.status() == null ? 1 : (r.status() == 0 ? 0 : 1);
        int id = db.insertId("INSERT INTO customers (code, name, level, contact_name, phone, email, shipping_address, payment_terms, status, remark) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                code, name, level, V.opt(r.contactName(), "联系人", 64), V.opt(r.phone(), "联系电话", 32), V.opt(r.email(), "邮箱", 128),
                V.opt(r.shippingAddress(), "收货地址", 255), V.opt(r.paymentTerms(), "账期", 128), st, V.opt(r.remark(), "备注", 500));
        return db.one("SELECT id, code, name, level, contact_name, phone, email, shipping_address, payment_terms, status, remark, created_at, updated_at FROM customers WHERE id = ?", id);
    }

    @AuditLog(module = "CUSTOMER", action = "UPDATE", summary = "编辑客户")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateCustomer(Integer id, CustomerReq r) {
        V.req(r, "请求体");
        if (!db.exists("SELECT COUNT(*) FROM customers WHERE id = ?", id)) throw BizException.notFound("客户不存在");
        String code = V.req(r.code(), "客户编码", 64);
        String name = V.req(r.name(), "客户名称", 128);
        String level = V.blank(r.level()) ? "NORMAL" : V.oneOf(r.level(), "客户等级", "NORMAL", "VIP", "WHOLESALE");
        if (db.exists("SELECT COUNT(*) FROM customers WHERE code = ? AND id <> ?", code, id)) throw BizException.dup("客户编码已存在");
        int st = r.status() == null ? 1 : (r.status() == 0 ? 0 : 1);
        db.update("UPDATE customers SET code=?, name=?, level=?, contact_name=?, phone=?, email=?, shipping_address=?, payment_terms=?, status=?, remark=?, updated_at=NOW(3) WHERE id=?",
                code, name, level, V.opt(r.contactName(), "联系人", 64), V.opt(r.phone(), "联系电话", 32), V.opt(r.email(), "邮箱", 128),
                V.opt(r.shippingAddress(), "收货地址", 255), V.opt(r.paymentTerms(), "账期", 128), st, V.opt(r.remark(), "备注", 500), id);
        return db.one("SELECT id, code, name, level, contact_name, phone, email, shipping_address, payment_terms, status, remark, created_at, updated_at FROM customers WHERE id = ?", id);
    }

    @AuditLog(module = "CUSTOMER", action = "DELETE", summary = "删除客户")
    @Transactional(rollbackFor = Exception.class)
    public void deleteCustomer(Integer id) {
        if (!db.exists("SELECT COUNT(*) FROM customers WHERE id = ?", id)) throw BizException.notFound("客户不存在");
        if (db.exists("SELECT COUNT(*) FROM sales_orders WHERE customer_id = ? AND status <> 'CANCELLED'", id)) {
            throw BizException.of(ErrorCode.MASTER_REFERENCED, "该客户存在未取消的销售单，禁止删除");
        }
        db.update("DELETE FROM customers WHERE id = ?", id);
    }
}
