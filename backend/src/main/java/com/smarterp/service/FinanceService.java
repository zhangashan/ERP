package com.smarterp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.dto.Dtos.FinancePaymentReq;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
public class FinanceService {
    private final Db db;

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Map<String, String> STATUS_LABEL = Map.of("UNPAID", "未结清", "PARTIAL", "部分核销", "PAID", "已结清");

    private void checkListPerm(String billType) {
        String bt = V.oneOf(billType, "billType", "RECEIVABLE", "PAYABLE");
        CurrentUser.requirePerm("RECEIVABLE".equals(bt) ? "finance:ar:list" : "finance:ap:list");
    }

    private void checkPayPerm(String billType) {
        CurrentUser.requirePerm("RECEIVABLE".equals(billType) ? "finance:ar:pay" : "finance:ap:pay");
    }

    /**
     * MED-05：财务账单仓库数据范围隔离。账单通过 ref_order_type/ref_order_id 关联销售单或采购单，
     * 非超级管理员仅可见关联单据所属仓库在其授权范围内的账单。
     */
    public static final String BILL_WAREHOUSE_EXPR =
            "(CASE b.ref_order_type WHEN 'SALE' THEN (SELECT so.warehouse_id FROM sales_orders so WHERE so.id = b.ref_order_id)"
            + " WHEN 'PURCHASE' THEN (SELECT po.warehouse_id FROM purchase_orders po WHERE po.id = b.ref_order_id) END)";

    private static void scopeWarehouse(Db.Where w) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        if (u.warehouseIds().isEmpty()) { w.and("1 = 0"); return; }
        w.and(BILL_WAREHOUSE_EXPR + " IN (" + Db.in(u.warehouseIds()) + ")", u.warehouseIds().toArray());
    }

    private void checkBillWarehouse(Integer billId) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        Map<String, Object> r = db.one("SELECT " + BILL_WAREHOUSE_EXPR + " AS warehouse_id FROM finance_bills b WHERE b.id = ?", billId);
        Integer wh = r == null ? null : Db.intOrNull(r.get("warehouseId"));
        if (wh == null || !u.canAccess(wh)) throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该账单所属仓库的数据");
    }

    private Db.Where where(String billType, String status, String counterpartyName, String refOrderNo, Boolean overdueOnly, String startDate, String endDate) {
        String bt = V.oneOf(billType, "billType", "RECEIVABLE", "PAYABLE");
        if (!V.blank(status)) V.oneOf(status, "status", "UNPAID", "PARTIAL", "PAID");
        Db.Where w = new Db.Where()
                .eq("b.bill_type", bt)
                .eq("b.status", status)
                .like("b.counterparty_name", counterpartyName)
                .like("b.ref_order_no", refOrderNo)
                .range("b.created_at", startDate, endDate);
        if (Boolean.TRUE.equals(overdueOnly)) {
            w.and("b.status <> 'PAID' AND b.due_date IS NOT NULL AND b.due_date < CURDATE()");
        }
        return w;
    }

    public PageResult<Map<String, Object>> list(String billType, String status, String counterpartyName, String refOrderNo,
                                                Boolean overdueOnly, String startDate, String endDate, PageQuery q) {
        checkListPerm(billType);
        q.normalize(10);
        Db.Where w = where(billType, status, counterpartyName, refOrderNo, overdueOnly, startDate, endDate);
        scopeWarehouse(w);
        PageResult<Map<String, Object>> p = db.page(
                "SELECT b.id, b.bill_no, b.bill_type, b.ref_order_type, b.ref_order_id, b.ref_order_no, b.counterparty_name,"
                        + " b.total_amount, b.paid_amount, (b.total_amount - b.paid_amount) AS unpaid_amount, b.status, b.due_date, b.remark, b.created_at, b.updated_at",
                "FROM finance_bills b",
                w,
                q.orderBy(Map.of("createdAt", "b.created_at", "totalAmount", "b.total_amount", "dueDate", "b.due_date", "id", "b.id"), "b.created_at DESC, b.id DESC"),
                q);
        Map<String, Object> sum = db.one(
                "SELECT COALESCE(SUM(b.total_amount), 0) AS total_amount, COALESCE(SUM(b.paid_amount), 0) AS paid_amount,"
                        + " COALESCE(SUM(b.total_amount - b.paid_amount), 0) AS unpaid_amount,"
                        + " COALESCE(SUM(CASE WHEN b.status <> 'PAID' AND b.due_date IS NOT NULL AND b.due_date < CURDATE() THEN 1 ELSE 0 END), 0) AS overdue_count"
                        + " FROM finance_bills b" + w.sql(),
                w.args());
        return p.withSummary(M.of(
                "totalAmount", V.m2(Db.d(sum.get("totalAmount"))),
                "paidAmount", V.m2(Db.d(sum.get("paidAmount"))),
                "unpaidAmount", V.m2(Db.d(sum.get("unpaidAmount"))),
                "overdueCount", Db.l(sum.get("overdueCount"))));
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> b = db.one(
                "SELECT b.id, b.bill_no, b.bill_type, b.ref_order_type, b.ref_order_id, b.ref_order_no, b.counterparty_name,"
                        + " b.total_amount, b.paid_amount, (b.total_amount - b.paid_amount) AS unpaid_amount, b.status, b.due_date, b.remark, b.created_at, b.updated_at"
                        + " FROM finance_bills b WHERE b.id = ?", id);
        if (b == null) throw BizException.notFound("账单不存在");
        checkListPerm(Db.s(b.get("billType")));
        checkBillWarehouse(id);
        b.put("payments", db.list(
                "SELECT p.id, p.amount, p.payment_method, p.paid_at, p.remark, p.operator_id, u.display_name AS operator_name, p.created_at"
                        + " FROM finance_payments p LEFT JOIN sys_users u ON u.id = p.operator_id WHERE p.bill_id = ? ORDER BY p.paid_at DESC, p.id DESC", id));
        return b;
    }

    @AuditLog(module = "FINANCE", action = "PAYMENT", summary = "登记应收/应付收付款核销")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addPayment(Integer id, FinancePaymentReq r) {
        V.req(r, "请求体");
        Map<String, Object> b = db.one("SELECT id, bill_type, total_amount, paid_amount, status FROM finance_bills WHERE id = ? FOR UPDATE", id);
        if (b == null) throw BizException.notFound("账单不存在");
        checkPayPerm(Db.s(b.get("billType")));
        checkBillWarehouse(id);
        if (r.amount() == null || r.amount().signum() <= 0) throw BizException.of(ErrorCode.OVER_PAYMENT, "核销金额必须大于 0");
        BigDecimal amt = V.m2(r.amount());
        BigDecimal total = Db.d(b.get("totalAmount"));
        BigDecimal paid = Db.d(b.get("paidAmount"));
        BigDecimal remaining = total.subtract(paid);
        if (amt.compareTo(remaining) > 0) {
            throw BizException.of(ErrorCode.OVER_PAYMENT, "核销金额超额（待核销 " + remaining + "，本次 " + amt + "）");
        }
        String method = V.blank(r.paymentMethod()) ? "BANK" : V.oneOf(r.paymentMethod(), "paymentMethod", "BANK", "ALIPAY", "WECHAT", "CASH", "OTHER");
        LocalDateTime paidAt = LocalDateTime.now();
        if (!V.blank(r.paidAt())) {
            try {
                String s = r.paidAt().trim().replace("T", " ");
                if (s.length() == 10) s = s + " 00:00:00";
                paidAt = LocalDateTime.parse(s.substring(0, 19), DT_FMT);
            } catch (Exception e) {
                throw BizException.bad("paidAt 日期时间格式错误，应为 yyyy-MM-dd HH:mm:ss");
            }
        }
        db.update("INSERT INTO finance_payments (bill_id, amount, payment_method, paid_at, remark, operator_id) VALUES (?, ?, ?, ?, ?, ?)",
                id, amt, method, paidAt, V.opt(r.remark(), "备注", 500), CurrentUser.id());
        BigDecimal newPaid = V.m2(paid.add(amt));
        String newStatus = newPaid.compareTo(total) >= 0 ? "PAID" : (newPaid.signum() > 0 ? "PARTIAL" : "UNPAID");
        db.update("UPDATE finance_bills SET paid_amount = ?, status = ?, updated_at = NOW(3) WHERE id = ?", newPaid, newStatus, id);
        return detail(id);
    }

    public ResponseEntity<byte[]> export(String billType, String status, String counterpartyName, String refOrderNo,
                                         Boolean overdueOnly, String startDate, String endDate, PageQuery q) {
        checkListPerm(billType);
        Db.Where w = where(billType, status, counterpartyName, refOrderNo, overdueOnly, startDate, endDate);
        scopeWarehouse(w);
        // MED-04：导出最多 20000 行
        List<Map<String, Object>> list = db.all(
                "SELECT b.bill_no, b.ref_order_no, b.counterparty_name, b.total_amount, b.paid_amount, (b.total_amount - b.paid_amount) AS unpaid_amount, b.status, b.due_date, b.created_at, b.remark",
                "FROM finance_bills b",
                w,
                q.orderBy(Map.of("createdAt", "b.created_at", "totalAmount", "b.total_amount", "dueDate", "b.due_date", "id", "b.id"), "b.created_at DESC, b.id DESC") + " LIMIT " + Excel.MAX_EXPORT_ROWS);
        boolean isAr = "RECEIVABLE".equals(billType);
        List<List<Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : list) {
            rows.add(Arrays.asList(
                    r.get("billNo"), r.get("refOrderNo"), r.get("counterpartyName"),
                    r.get("totalAmount"), r.get("paidAmount"), r.get("unpaidAmount"),
                    STATUS_LABEL.getOrDefault(Db.s(r.get("status")), Db.s(r.get("status"))),
                    r.get("dueDate") == null ? "" : r.get("dueDate").toString(),
                    V.fmt(Db.t(r.get("createdAt"))),
                    r.get("remark") == null ? "" : r.get("remark")));
        }
        return Excel.download(isAr ? "receivables" : "payables", isAr ? "应收对账单" : "应付对账单",
                List.of("账单编号", "关联单号", isAr ? "客户名称" : "供应商名称", "账单总额(元)", "已核销(元)", "未核销(元)", "状态", "到期日", "创建时间", "备注"),
                rows);
    }

    /** 采购确认入库时同事务自动创建/更新应付账款。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void upsertPayableForPurchase(Integer purchaseOrderId, String orderNo, String supplierName, BigDecimal totalAmount) {
        Map<String, Object> ex = db.one("SELECT id, paid_amount FROM finance_bills WHERE bill_type = 'PAYABLE' AND ref_order_type = 'PURCHASE' AND ref_order_id = ? FOR UPDATE", purchaseOrderId);
        BigDecimal amt = V.m2(totalAmount);
        if (ex == null) {
            db.update("INSERT INTO finance_bills (bill_no, bill_type, ref_order_type, ref_order_id, ref_order_no, counterparty_name, total_amount, paid_amount, status, due_date, remark) VALUES (?, 'PAYABLE', 'PURCHASE', ?, ?, ?, ?, 0.00, ?, ?, ?)",
                    V.orderNo("AP"), purchaseOrderId, orderNo, supplierName, amt, amt.signum() == 0 ? "PAID" : "UNPAID", LocalDate.now().plusDays(30), "采购入库自动生成应付");
        } else {
            BigDecimal paid = Db.d(ex.get("paidAmount"));
            String st = paid.compareTo(amt) >= 0 ? "PAID" : (paid.signum() > 0 ? "PARTIAL" : "UNPAID");
            db.update("UPDATE finance_bills SET counterparty_name = ?, total_amount = ?, status = ?, updated_at = NOW(3) WHERE id = ?", supplierName, amt, st, Db.i(ex.get("id")));
        }
    }

    /** 销售付款或发货时同事务自动创建/更新应收账款。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void upsertReceivableForSale(Integer salesOrderId, String orderNo, String customerName, BigDecimal totalAmount, boolean markPaid) {
        Map<String, Object> ex = db.one("SELECT id, paid_amount FROM finance_bills WHERE bill_type = 'RECEIVABLE' AND ref_order_type = 'SALE' AND ref_order_id = ? FOR UPDATE", salesOrderId);
        BigDecimal amt = V.m2(totalAmount);
        if (ex == null) {
            BigDecimal paid = markPaid ? amt : BigDecimal.ZERO.setScale(2);
            String st = paid.compareTo(amt) >= 0 ? "PAID" : "UNPAID";
            int bid = db.insertId("INSERT INTO finance_bills (bill_no, bill_type, ref_order_type, ref_order_id, ref_order_no, counterparty_name, total_amount, paid_amount, status, due_date, remark) VALUES (?, 'RECEIVABLE', 'SALE', ?, ?, ?, ?, ?, ?, ?, ?)",
                    V.orderNo("AR"), salesOrderId, orderNo, customerName, amt, paid, st, LocalDate.now().plusDays(30), "销售订单自动生成应收");
            if (markPaid && amt.signum() > 0) {
                db.update("INSERT INTO finance_payments (bill_id, amount, payment_method, paid_at, remark, operator_id) VALUES (?, ?, 'BANK', NOW(3), '销售确认付款自动核销', ?)",
                        bid, amt, CurrentUser.id());
            }
        } else {
            BigDecimal paid = Db.d(ex.get("paidAmount"));
            String st = paid.compareTo(amt) >= 0 ? "PAID" : (paid.signum() > 0 ? "PARTIAL" : "UNPAID");
            db.update("UPDATE finance_bills SET counterparty_name = ?, total_amount = ?, status = ?, updated_at = NOW(3) WHERE id = ?", customerName, amt, st, Db.i(ex.get("id")));
        }
    }

    /** 采购退货同事务冲减对应应付账款（不低于 0）并重算状态。 */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void offsetPayableForPurchaseReturn(Integer purchaseOrderId, BigDecimal returnAmount) {
        Map<String, Object> ex = db.one("SELECT id, total_amount, paid_amount FROM finance_bills WHERE bill_type = 'PAYABLE' AND ref_order_type = 'PURCHASE' AND ref_order_id = ? FOR UPDATE", purchaseOrderId);
        if (ex == null) return;
        BigDecimal newTotal = Db.d(ex.get("totalAmount")).subtract(V.m2(returnAmount));
        if (newTotal.signum() < 0) newTotal = BigDecimal.ZERO.setScale(2);
        else newTotal = V.m2(newTotal);
        BigDecimal paid = Db.d(ex.get("paidAmount"));
        String st = newTotal.compareTo(paid) <= 0 ? "PAID" : (paid.signum() > 0 ? "PARTIAL" : "UNPAID");
        db.update("UPDATE finance_bills SET total_amount = ?, status = ?, updated_at = NOW(3) WHERE id = ?", newTotal, st, Db.i(ex.get("id")));
    }
}
