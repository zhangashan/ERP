package com.smarterp.enhancement.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.entity.ErpInvoice;
import com.smarterp.enhancement.mapper.ErpInvoiceMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import com.smarterp.service.FinanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * ERP 发票台账与应收/应付账龄分析（0-30 / 31-60 / 61-90 / 90+ 天）服务。
 * HIGH-01：复用 FinanceService.BILL_WAREHOUSE_EXPR 实现仓库级数据隔离与应收/应付权限校验。
 */
@Service
@RequiredArgsConstructor
public class InvoiceAgingService {
    private final ErpInvoiceMapper invoiceMapper;
    private final Db db;

    private static final String SELECT =
            "SELECT i.id, i.invoice_no, i.invoice_type, i.bill_id, i.bill_no, i.counterparty_name, i.tax_no, " +
            "i.amount_excl_tax, i.tax_rate, i.tax_amount, i.total_amount, i.issue_date, i.status, i.remark, i.created_at";
    private static final String FROM = "FROM erp_invoices i";
    private static final Map<String, String> SORT = Map.of(
            "issueDate", "i.issue_date",
            "totalAmount", "i.total_amount",
            "createdAt", "i.created_at",
            "id", "i.id"
    );

    private static void scopeBillWarehouse(Db.Where w) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        if (u.warehouseIds().isEmpty()) {
            w.and("1 = 0");
            return;
        }
        w.and(FinanceService.BILL_WAREHOUSE_EXPR + " IN (" + Db.in(u.warehouseIds()) + ")", u.warehouseIds().toArray());
    }

    private static void scopeInvoiceWarehouse(Db.Where w) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        if (u.warehouseIds().isEmpty()) {
            w.and("1 = 0");
            return;
        }
        List<Object> params = new ArrayList<>(u.warehouseIds());
        params.add(u.id());
        w.and("((i.bill_id IS NOT NULL AND EXISTS (SELECT 1 FROM finance_bills b WHERE b.id = i.bill_id AND "
                + FinanceService.BILL_WAREHOUSE_EXPR + " IN (" + Db.in(u.warehouseIds()) + ")))"
                + " OR (i.bill_id IS NULL AND i.created_by = ?))", params.toArray());
    }

    private static String invoicePerm(String invoiceType) {
        if ("OUTPUT".equals(invoiceType)) return "finance:ar:list";
        if ("INPUT".equals(invoiceType)) return "finance:ap:list";
        throw BizException.of(ErrorCode.FORBIDDEN, "无权访问该类型的发票");
    }

    private static void checkInvoiceTypePerm(String invoiceType) {
        if (!CurrentUser.get().has(invoicePerm(invoiceType))) {
            throw BizException.of(ErrorCode.FORBIDDEN, "缺少权限：" + invoicePerm(invoiceType));
        }
    }

    private static String visibleInvoiceCondition(String invoiceType, String billType) {
        return "(i.invoice_type = '" + invoiceType + "' AND (i.bill_id IS NULL OR EXISTS "
                + "(SELECT 1 FROM finance_bills ib WHERE ib.id = i.bill_id AND ib.bill_type = '" + billType + "')))";
    }

    private static void scopeInvoiceTypes(Db.Where w) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        List<String> allowed = new ArrayList<>();
        if (u.has("finance:ar:list")) allowed.add(visibleInvoiceCondition("OUTPUT", "RECEIVABLE"));
        if (u.has("finance:ap:list")) allowed.add(visibleInvoiceCondition("INPUT", "PAYABLE"));
        w.and(allowed.isEmpty() ? "1 = 0" : "(" + String.join(" OR ", allowed) + ")");
    }

    private Map<String, Object> checkBillAccess(Integer billId) {
        LoginUser u = CurrentUser.get();
        Map<String, Object> bill = db.one("SELECT b.id, b.bill_no, b.bill_type, " + FinanceService.BILL_WAREHOUSE_EXPR
                + " AS warehouse_id FROM finance_bills b WHERE b.id = ?", billId);
        if (bill == null) throw BizException.notFound("关联的应收/应付账单不存在");
        String billType = Db.s(bill.get("billType"));
        if (!"RECEIVABLE".equals(billType) && !"PAYABLE".equals(billType)) {
            throw BizException.of(ErrorCode.FORBIDDEN, "无权访问该类型的账单");
        }
        checkBillTypePerm(billType);
        if (!u.isAdmin()) {
            Integer wh = Db.intOrNull(bill.get("warehouseId"));
            if (wh == null || !u.canAccess(wh)) {
                throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该账单所属仓库的数据");
            }
        }
        return bill;
    }

    private void checkInvoiceBillMatch(String invoiceType, Integer billId) {
        if (billId == null) return;
        Map<String, Object> bill = checkBillAccess(billId);
        String expected = "OUTPUT".equals(invoiceType) ? "RECEIVABLE" : "PAYABLE";
        if (!expected.equals(Db.s(bill.get("billType")))) {
            throw BizException.bad("发票类型与关联账单类型不匹配：销项发票只能关联应收账单，进项发票只能关联应付账单");
        }
    }

    private void checkInvoiceAccess(ErpInvoice inv) {
        LoginUser u = CurrentUser.get();
        checkInvoiceTypePerm(inv.getInvoiceType());
        if (inv.getBillId() != null) {
            checkBillAccess(inv.getBillId());
        } else if (!u.isAdmin() && !Objects.equals(inv.getCreatedBy(), u.id())) {
            throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该发票记录");
        }
    }

    private static void checkBillTypePerm(String billType) {
        String perm = "RECEIVABLE".equals(billType) ? "finance:ar:list" : "finance:ap:list";
        if (!CurrentUser.get().has(perm)) {
            throw BizException.of(ErrorCode.FORBIDDEN, "缺少权限：" + perm);
        }
    }

    public PageResult<Map<String, Object>> listInvoices(String invoiceType, String status, String keyword, PageQuery q) {
        q.normalize(10);
        if (!V.blank(invoiceType)) V.oneOf(invoiceType, "invoiceType", "OUTPUT", "INPUT");
        if (!V.blank(status)) V.oneOf(status, "status", "DRAFT", "ISSUED", "VOIDED");

        LoginUser u = CurrentUser.get();
        if (!V.blank(invoiceType)) checkInvoiceTypePerm(invoiceType);
        if (!u.isAdmin() && !u.has("finance:ar:list") && !u.has("finance:ap:list")) {
            throw BizException.of(ErrorCode.FORBIDDEN, "缺少应收或应付查看权限");
        }

        Db.Where w = new Db.Where().eq("i.invoice_type", invoiceType).eq("i.status", status);
        if (!V.blank(keyword)) {
            String k = Db.Where.pattern(keyword);
            w.and("(i.invoice_no LIKE ? OR i.counterparty_name LIKE ? OR i.bill_no LIKE ?)", k, k, k);
        }
        scopeInvoiceTypes(w);
        scopeInvoiceWarehouse(w);
        PageResult<Map<String, Object>> page = db.page(SELECT, FROM, w, q.orderBy(SORT, "i.issue_date DESC, i.id DESC"), q);

        BigDecimal outputTotal = BigDecimal.ZERO;
        BigDecimal inputTotal = BigDecimal.ZERO;
        if (u.has("finance:ar:list")) {
            Db.Where wOut = new Db.Where().and("i.invoice_type = 'OUTPUT'").and("i.status = 'ISSUED'");
            scopeInvoiceTypes(wOut);
            scopeInvoiceWarehouse(wOut);
            outputTotal = db.decimal("SELECT COALESCE(SUM(i.total_amount),0) FROM erp_invoices i" + wOut.sql(), wOut.args());
        }
        if (u.has("finance:ap:list")) {
            Db.Where wIn = new Db.Where().and("i.invoice_type = 'INPUT'").and("i.status = 'ISSUED'");
            scopeInvoiceTypes(wIn);
            scopeInvoiceWarehouse(wIn);
            inputTotal = db.decimal("SELECT COALESCE(SUM(i.total_amount),0) FROM erp_invoices i" + wIn.sql(), wIn.args());
        }

        Db.Where wTax = new Db.Where().and("i.status = 'ISSUED'");
        scopeInvoiceTypes(wTax);
        scopeInvoiceWarehouse(wTax);
        BigDecimal taxTotal = db.decimal("SELECT COALESCE(SUM(i.tax_amount),0) FROM erp_invoices i" + wTax.sql(), wTax.args());

        return page.withSummary(M.of("outputTotal", outputTotal, "inputTotal", inputTotal, "taxTotal", taxTotal));
    }

    public List<Map<String, Object>> listBillOptions(String billType) {
        LoginUser u = CurrentUser.get();
        Db.Where w = new Db.Where();
        if (!V.blank(billType)) {
            String bt = V.oneOf(billType, "billType", "RECEIVABLE", "PAYABLE");
            checkBillTypePerm(bt);
            w.eq("b.bill_type", bt);
        } else if (!u.isAdmin()) {
            boolean canAr = u.has("finance:ar:list");
            boolean canAp = u.has("finance:ap:list");
            if (canAr && !canAp) w.eq("b.bill_type", "RECEIVABLE");
            else if (!canAr && canAp) w.eq("b.bill_type", "PAYABLE");
            else if (!canAr) w.and("1 = 0");
        }
        scopeBillWarehouse(w);
        String sql = "SELECT b.id, b.bill_no, b.bill_type, b.ref_order_no, b.counterparty_name, b.total_amount, b.paid_amount, b.status, b.due_date " +
                "FROM finance_bills b" + w.sql() + " ORDER BY b.created_at DESC LIMIT 200";
        return db.list(sql, w.args());
    }

    @AuditLog(module = "INVOICE_AGING", action = "CREATE_INVOICE", summary = "新增发票台账")
    @Transactional(rollbackFor = Exception.class)
    public ErpInvoice createInvoice(EnhancementDtos.InvoiceReq req) {
        V.oneOf(req.invoiceType(), "invoiceType", "OUTPUT", "INPUT");
        checkInvoiceTypePerm(req.invoiceType());
        String status = V.blank(req.status()) ? "ISSUED" : V.oneOf(req.status(), "status", "DRAFT", "ISSUED", "VOIDED");
        checkInvoiceBillMatch(req.invoiceType(), req.billId());
        if (db.exists("SELECT COUNT(*) FROM erp_invoices WHERE invoice_no = ?", req.invoiceNo().trim())) {
            throw BizException.of(ErrorCode.DUPLICATE, "发票号码已存在：" + req.invoiceNo());
        }
        ErpInvoice inv = new ErpInvoice();
        fillInvoice(inv, req, status);
        inv.setCreatedBy(CurrentUser.id());
        invoiceMapper.insert(inv);
        return inv;
    }

    @AuditLog(module = "INVOICE_AGING", action = "UPDATE_INVOICE", summary = "更新发票台账")
    @Transactional(rollbackFor = Exception.class)
    public ErpInvoice updateInvoice(Integer id, EnhancementDtos.InvoiceReq req) {
        ErpInvoice inv = invoiceMapper.selectById(id);
        if (inv == null) throw BizException.notFound("发票记录不存在");
        checkInvoiceAccess(inv);
        V.oneOf(req.invoiceType(), "invoiceType", "OUTPUT", "INPUT");
        checkInvoiceTypePerm(req.invoiceType());
        checkInvoiceBillMatch(req.invoiceType(), req.billId());
        String status = V.blank(req.status()) ? inv.getStatus() : V.oneOf(req.status(), "status", "DRAFT", "ISSUED", "VOIDED");
        if (db.exists("SELECT COUNT(*) FROM erp_invoices WHERE invoice_no = ? AND id <> ?", req.invoiceNo().trim(), id)) {
            throw BizException.of(ErrorCode.DUPLICATE, "发票号码已存在：" + req.invoiceNo());
        }
        fillInvoice(inv, req, status);
        invoiceMapper.updateById(inv);
        return inv;
    }

    @AuditLog(module = "INVOICE_AGING", action = "VOID_INVOICE", summary = "作废发票")
    @Transactional(rollbackFor = Exception.class)
    public ErpInvoice voidInvoice(Integer id) {
        ErpInvoice inv = invoiceMapper.selectById(id);
        if (inv == null) throw BizException.notFound("发票记录不存在");
        checkInvoiceAccess(inv);
        checkInvoiceBillMatch(inv.getInvoiceType(), inv.getBillId());
        inv.setStatus("VOIDED");
        invoiceMapper.updateById(inv);
        return inv;
    }

    @AuditLog(module = "INVOICE_AGING", action = "DELETE_INVOICE", summary = "删除发票")
    @Transactional(rollbackFor = Exception.class)
    public void deleteInvoice(Integer id) {
        ErpInvoice inv = invoiceMapper.selectById(id);
        if (inv == null) throw BizException.notFound("发票记录不存在");
        checkInvoiceAccess(inv);
        checkInvoiceBillMatch(inv.getInvoiceType(), inv.getBillId());
        invoiceMapper.deleteById(id);
    }

    /**
     * 应收/应付账龄汇总分析（0-30天、31-60天、61-90天、90天以上）。
     */
    public Map<String, Object> agingAnalysis(String billType) {
        String type = V.blank(billType) ? "RECEIVABLE" : V.oneOf(billType, "billType", "RECEIVABLE", "PAYABLE");
        checkBillTypePerm(type);
        String invType = "RECEIVABLE".equals(type) ? "OUTPUT" : "INPUT";

        Db.Where w = new Db.Where()
                .eq("b.bill_type", type)
                .and("b.status IN ('UNPAID','PARTIAL')")
                .and("(b.total_amount - b.paid_amount) > 0");
        scopeBillWarehouse(w);

        List<Object> params = new ArrayList<>();
        params.add(invType);
        params.addAll(w.params());

        List<Map<String, Object>> bills = db.list(
                "SELECT b.id, b.bill_no, b.ref_order_no, b.counterparty_name, b.total_amount, b.paid_amount, " +
                "(b.total_amount - b.paid_amount) AS unpaid_amount, b.due_date, b.created_at, b.status, " +
                "GREATEST(DATEDIFF(CURDATE(), COALESCE(b.due_date, DATE(b.created_at))), 0) AS aging_days, " +
                "COALESCE((SELECT SUM(i.total_amount) FROM erp_invoices i WHERE i.bill_id = b.id AND i.status = 'ISSUED' AND i.invoice_type = ?), 0) AS invoiced_amount " +
                "FROM finance_bills b" + w.sql() +
                " ORDER BY aging_days DESC, unpaid_amount DESC", params.toArray());

        BigDecimal b0_30 = BigDecimal.ZERO;
        BigDecimal b31_60 = BigDecimal.ZERO;
        BigDecimal b61_90 = BigDecimal.ZERO;
        BigDecimal b90Plus = BigDecimal.ZERO;
        BigDecimal totalUnpaid = BigDecimal.ZERO;
        BigDecimal totalInvoiced = BigDecimal.ZERO;

        Map<String, Map<String, Object>> partyMap = new LinkedHashMap<>();

        for (Map<String, Object> row : bills) {
            int days = Db.i(row.get("agingDays"));
            BigDecimal unpaid = Db.d(row.get("unpaidAmount"));
            BigDecimal invoiced = Db.d(row.get("invoicedAmount"));
            totalUnpaid = totalUnpaid.add(unpaid);
            totalInvoiced = totalInvoiced.add(invoiced);

            String bucket;
            if (days <= 30) { bucket = "0-30天"; b0_30 = b0_30.add(unpaid); }
            else if (days <= 60) { bucket = "31-60天"; b31_60 = b31_60.add(unpaid); }
            else if (days <= 90) { bucket = "61-90天"; b61_90 = b61_90.add(unpaid); }
            else { bucket = "90天以上"; b90Plus = b90Plus.add(unpaid); }
            row.put("bucket", bucket);

            String party = Db.s(row.get("counterpartyName"));
            Map<String, Object> pm = partyMap.computeIfAbsent(party, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("counterpartyName", k);
                m.put("billCount", 0);
                m.put("bucket0_30", BigDecimal.ZERO);
                m.put("bucket31_60", BigDecimal.ZERO);
                m.put("bucket61_90", BigDecimal.ZERO);
                m.put("bucket90Plus", BigDecimal.ZERO);
                m.put("totalUnpaid", BigDecimal.ZERO);
                m.put("invoicedAmount", BigDecimal.ZERO);
                return m;
            });
            pm.put("billCount", ((Integer) pm.get("billCount")) + 1);
            if (days <= 30) pm.put("bucket0_30", ((BigDecimal) pm.get("bucket0_30")).add(unpaid));
            else if (days <= 60) pm.put("bucket31_60", ((BigDecimal) pm.get("bucket31_60")).add(unpaid));
            else if (days <= 90) pm.put("bucket61_90", ((BigDecimal) pm.get("bucket61_90")).add(unpaid));
            else pm.put("bucket90Plus", ((BigDecimal) pm.get("bucket90Plus")).add(unpaid));
            pm.put("totalUnpaid", ((BigDecimal) pm.get("totalUnpaid")).add(unpaid));
            pm.put("invoicedAmount", ((BigDecimal) pm.get("invoicedAmount")).add(invoiced));
        }

        List<Map<String, Object>> buckets = List.of(
                M.of("label", "0-30天",   "key", "0_30",    "amount", b0_30,   "ratio", ratio(b0_30, totalUnpaid)),
                M.of("label", "31-60天",  "key", "31_60",   "amount", b31_60,  "ratio", ratio(b31_60, totalUnpaid)),
                M.of("label", "61-90天",  "key", "61_90",   "amount", b61_90,  "ratio", ratio(b61_90, totalUnpaid)),
                M.of("label", "90天以上", "key", "90_plus", "amount", b90Plus, "ratio", ratio(b90Plus, totalUnpaid))
        );

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("billType", type);
        res.put("totalUnpaid", totalUnpaid);
        res.put("totalInvoiced", totalInvoiced);
        res.put("billCount", bills.size());
        res.put("overdueOver60", b61_90.add(b90Plus));
        res.put("buckets", buckets);
        res.put("byCounterparty", new ArrayList<>(partyMap.values()));
        res.put("bills", bills);
        return res;
    }

    private BigDecimal ratio(BigDecimal part, BigDecimal total) {
        if (total.compareTo(BigDecimal.ZERO) <= 0) return BigDecimal.ZERO;
        return part.multiply(new BigDecimal("100")).divide(total, 2, RoundingMode.HALF_UP);
    }

    private void fillInvoice(ErpInvoice inv, EnhancementDtos.InvoiceReq req, String status) {
        String billNo = req.billNo();
        if (req.billId() != null) {
            Map<String, Object> b = db.one("SELECT id, bill_no FROM finance_bills WHERE id = ?", req.billId());
            if (b == null) throw BizException.notFound("关联的应收/应付账单不存在");
            if (V.blank(billNo)) billNo = Db.s(b.get("billNo"));
        }
        BigDecimal total = req.totalAmount().setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = req.taxRate().setScale(2, RoundingMode.HALF_UP);
        BigDecimal divisor = BigDecimal.ONE.add(rate.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP));
        BigDecimal excl = total.divide(divisor, 2, RoundingMode.HALF_UP);
        BigDecimal tax = total.subtract(excl);

        inv.setInvoiceNo(req.invoiceNo().trim());
        inv.setInvoiceType(req.invoiceType());
        inv.setBillId(req.billId());
        inv.setBillNo(V.opt(billNo, "关联账单号", 64));
        inv.setCounterpartyName(req.counterpartyName().trim());
        inv.setTaxNo(V.opt(req.taxNo(), "税号", 64));
        inv.setTaxRate(rate);
        inv.setAmountExclTax(excl);
        inv.setTaxAmount(tax);
        inv.setTotalAmount(total);
        inv.setIssueDate(req.issueDate());
        inv.setStatus(status);
        inv.setRemark(V.opt(req.remark(), "备注", 500));
    }
}
