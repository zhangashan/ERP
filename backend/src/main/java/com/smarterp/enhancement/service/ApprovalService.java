package com.smarterp.enhancement.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.entity.ErpApprovalLog;
import com.smarterp.enhancement.entity.ErpApprovalRequest;
import com.smarterp.enhancement.mapper.ErpApprovalLogMapper;
import com.smarterp.enhancement.mapper.ErpApprovalRequestMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

/**
 * ERP 通用单据审批中心：支持采购单、调拨单、报价单、报关单、采购申请单统一待办审核。
 * CRIT-01：修正 sys_users.display_name 列名；
 * HIGH-03：补齐仓库数据范围隔离、关联单据存在与归属校验、FOR UPDATE 并发锁及非超管禁自审。
 */
@Service
@RequiredArgsConstructor
public class ApprovalService {
    private final ErpApprovalRequestMapper requestMapper;
    private final ErpApprovalLogMapper logMapper;
    private final Db db;

    private static final String SELECT =
            "SELECT r.id, r.approval_no, r.biz_type, r.biz_id, r.biz_no, r.title, r.amount, r.applicant_id, r.applicant_name, " +
            "r.approver_id, r.approver_name, r.status, r.apply_reason, r.review_comment, r.reviewed_at, r.created_at, r.updated_at";
    private static final String FROM = "FROM erp_approval_requests r";
    private static final Map<String, String> SORT = Map.of(
            "createdAt", "r.created_at",
            "amount", "r.amount",
            "reviewedAt", "r.reviewed_at",
            "id", "r.id"
    );

    private static final String APPROVAL_WAREHOUSE_EXPR =
            "(CASE r.biz_type"
            + " WHEN 'PURCHASE_ORDER' THEN (SELECT po.warehouse_id FROM purchase_orders po WHERE po.id = r.biz_id)"
            + " WHEN 'TRANSFER_ORDER' THEN (SELECT wt.from_warehouse_id FROM warehouse_transfers wt WHERE wt.id = r.biz_id)"
            + " WHEN 'SALES_QUOTE' THEN (SELECT sq.warehouse_id FROM erp_sales_quotes sq WHERE sq.id = r.biz_id)"
            + " WHEN 'CUSTOMS_DECLARATION' THEN (SELECT cd.warehouse_id FROM customs_declarations cd WHERE cd.id = r.biz_id)"
            + " WHEN 'PURCHASE_REQUEST' THEN (SELECT pr.warehouse_id FROM erp_purchase_requests pr WHERE pr.id = r.biz_id)"
            + " END)";

    private static final String TRANSFER_TO_WAREHOUSE_EXPR =
            "(SELECT wt.to_warehouse_id FROM warehouse_transfers wt WHERE wt.id = r.biz_id)";

    private static void scopeApprovalWarehouse(Db.Where w) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        if (u.warehouseIds().isEmpty()) {
            w.and("(r.biz_id IS NULL AND r.applicant_id = ?)", u.id());
            return;
        }
        String in = Db.in(u.warehouseIds());
        List<Object> params = new ArrayList<>();
        params.addAll(u.warehouseIds());
        params.addAll(u.warehouseIds());
        params.add(u.id());
        w.and("((r.biz_id IS NOT NULL AND (" + APPROVAL_WAREHOUSE_EXPR + " IN (" + in + ")"
                + " OR (r.biz_type = 'TRANSFER_ORDER' AND " + TRANSFER_TO_WAREHOUSE_EXPR + " IN (" + in + "))))"
                + " OR (r.biz_id IS NULL AND r.applicant_id = ?))", params.toArray());
    }

    private void checkBizWarehouse(String bizType, Integer bizId, boolean requireExists) {
        if (bizId == null) return;
        LoginUser u = CurrentUser.get();
        if ("TRANSFER_ORDER".equals(bizType)) {
            Map<String, Object> row = db.one("SELECT from_warehouse_id, to_warehouse_id FROM warehouse_transfers WHERE id = ?", bizId);
            if (row == null) {
                if (requireExists) throw BizException.notFound("关联的调拨单不存在");
                if (!u.isAdmin()) throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该审批单");
                return;
            }
            if (u.isAdmin()) return;
            Integer fromWh = Db.intOrNull(row.get("fromWarehouseId"));
            Integer toWh = Db.intOrNull(row.get("toWarehouseId"));
            boolean allowed = (fromWh != null && u.canAccess(fromWh)) || (toWh != null && u.canAccess(toWh));
            if (!allowed) throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该调拨单所属仓库的数据");
            return;
        }

        String sql = switch (bizType) {
            case "PURCHASE_ORDER" -> "SELECT warehouse_id FROM purchase_orders WHERE id = ?";
            case "SALES_QUOTE" -> "SELECT warehouse_id FROM erp_sales_quotes WHERE id = ?";
            case "CUSTOMS_DECLARATION" -> "SELECT warehouse_id FROM customs_declarations WHERE id = ?";
            case "PURCHASE_REQUEST" -> "SELECT warehouse_id FROM erp_purchase_requests WHERE id = ?";
            default -> throw BizException.bad("不支持的审批业务类型：" + bizType);
        };
        Map<String, Object> row = db.one(sql, bizId);
        if (row == null) {
            if (requireExists) throw BizException.notFound("关联的业务单据不存在");
            if (!u.isAdmin()) throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该审批单");
            return;
        }
        Integer wh = Db.intOrNull(row.get("warehouseId"));
        if (!u.isAdmin()) {
            if (wh == null || !u.canAccess(wh)) {
                throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该单据所属仓库的数据");
            }
        }
    }

    private void checkApprovalAccess(String bizType, Integer bizId, Integer applicantId) {
        LoginUser u = CurrentUser.get();
        if (u.isAdmin()) return;
        if (bizId != null) {
            checkBizWarehouse(bizType, bizId, false);
        } else if (!Objects.equals(applicantId, u.id())) {
            throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问该审批单");
        }
    }

    public PageResult<Map<String, Object>> list(String scope, String bizType, String status, String keyword, PageQuery q) {
        q.normalize(10);
        if (!V.blank(bizType)) {
            V.oneOf(bizType, "bizType", "PURCHASE_ORDER", "TRANSFER_ORDER", "SALES_QUOTE", "CUSTOMS_DECLARATION", "PURCHASE_REQUEST");
        }
        if (!V.blank(status)) {
            V.oneOf(status, "status", "PENDING", "APPROVED", "REJECTED", "WITHDRAWN");
        }
        Db.Where w = new Db.Where().eq("r.biz_type", bizType).eq("r.status", status);
        if ("PENDING".equalsIgnoreCase(scope)) {
            w.and("r.status = 'PENDING'");
        } else if ("MINE".equalsIgnoreCase(scope)) {
            w.and("r.applicant_id = ?", CurrentUser.id());
        } else if ("REVIEWED".equalsIgnoreCase(scope)) {
            w.and("r.status IN ('APPROVED','REJECTED')");
        }
        if (!V.blank(keyword)) {
            String k = Db.Where.pattern(keyword);
            w.and("(r.approval_no LIKE ? OR r.biz_no LIKE ? OR r.title LIKE ? OR r.applicant_name LIKE ?)", k, k, k, k);
        }
        scopeApprovalWarehouse(w);

        PageResult<Map<String, Object>> page = db.page(SELECT, FROM, w, q.orderBy(SORT, "r.created_at DESC, r.id DESC"), q);

        Db.Where wP = new Db.Where().and("r.status = 'PENDING'");
        scopeApprovalWarehouse(wP);
        long pendingCount = db.count("SELECT COUNT(*) FROM erp_approval_requests r" + wP.sql(), wP.args());

        Db.Where wA = new Db.Where().and("r.status = 'APPROVED'");
        scopeApprovalWarehouse(wA);
        long approvedCount = db.count("SELECT COUNT(*) FROM erp_approval_requests r" + wA.sql(), wA.args());

        Db.Where wR = new Db.Where().and("r.status = 'REJECTED'");
        scopeApprovalWarehouse(wR);
        long rejectedCount = db.count("SELECT COUNT(*) FROM erp_approval_requests r" + wR.sql(), wR.args());

        return page.withSummary(M.of("pendingCount", pendingCount, "approvedCount", approvedCount, "rejectedCount", rejectedCount));
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> head = db.one(SELECT + " " + FROM + " WHERE r.id = ?", id);
        if (head == null) throw BizException.notFound("审批单不存在");
        checkApprovalAccess(Db.s(head.get("bizType")), Db.intOrNull(head.get("bizId")), Db.intOrNull(head.get("applicantId")));
        List<Map<String, Object>> logs = db.list(
                "SELECT id, request_id, action, operator_id, operator_name, comment, created_at " +
                "FROM erp_approval_logs WHERE request_id = ? ORDER BY created_at ASC, id ASC", id);
        head.put("logs", logs);
        return head;
    }

    @AuditLog(module = "APPROVAL_CENTER", action = "SUBMIT", summary = "发起单据审批")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submit(EnhancementDtos.ApprovalSubmitReq req) {
        V.oneOf(req.bizType(), "bizType", "PURCHASE_ORDER", "TRANSFER_ORDER", "SALES_QUOTE", "CUSTOMS_DECLARATION", "PURCHASE_REQUEST");
        if (req.bizId() != null) {
            checkBizWarehouse(req.bizType(), req.bizId(), true);
        }
        Integer uid = CurrentUser.id();
        String uname = resolveUserName(uid);

        ErpApprovalRequest ar = new ErpApprovalRequest();
        ar.setApprovalNo(V.orderNo("APV"));
        ar.setBizType(req.bizType());
        ar.setBizId(req.bizId());
        ar.setBizNo(req.bizNo().trim());
        ar.setTitle(req.title().trim());
        ar.setAmount(req.amount() != null ? req.amount() : BigDecimal.ZERO);
        ar.setApplicantId(uid);
        ar.setApplicantName(uname);
        ar.setStatus("PENDING");
        ar.setApplyReason(V.opt(req.applyReason(), "申请说明", 500));
        requestMapper.insert(ar);

        appendLog(ar.getId(), "SUBMIT", uid, uname, ar.getApplyReason());

        if ("PURCHASE_REQUEST".equals(req.bizType()) && req.bizId() != null) {
            db.update("UPDATE erp_purchase_requests SET status = 'PENDING_APPROVAL', updated_at = NOW(3) WHERE id = ? AND status IN ('DRAFT','REJECTED')", req.bizId());
        }
        return detail(ar.getId());
    }

    @AuditLog(module = "APPROVAL_CENTER", action = "APPROVE", summary = "审批通过单据")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> approve(Integer id, EnhancementDtos.ApprovalReviewReq req) {
        return doReview(id, "APPROVED", "APPROVE", req != null ? req.comment() : null);
    }

    @AuditLog(module = "APPROVAL_CENTER", action = "REJECT", summary = "审批驳回单据")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reject(Integer id, EnhancementDtos.ApprovalReviewReq req) {
        String comment = req != null ? req.comment() : null;
        if (V.blank(comment)) throw BizException.bad("驳回审批必须填写审批意见");
        return doReview(id, "REJECTED", "REJECT", comment);
    }

    @AuditLog(module = "APPROVAL_CENTER", action = "WITHDRAW", summary = "撤回审批申请")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> withdraw(Integer id) {
        ErpApprovalRequest ar = requestMapper.lockById(id);
        if (ar == null) throw BizException.notFound("审批单不存在");
        checkApprovalAccess(ar.getBizType(), ar.getBizId(), ar.getApplicantId());
        if (!"PENDING".equals(ar.getStatus())) throw BizException.state("仅待审批状态的申请可撤回");
        if (!Objects.equals(ar.getApplicantId(), CurrentUser.id()) && !CurrentUser.get().isAdmin()) {
            throw BizException.of(ErrorCode.FORBIDDEN, "仅申请人本人或管理员可撤回");
        }
        Integer uid = CurrentUser.id();
        String uname = resolveUserName(uid);
        int updated = db.update("UPDATE erp_approval_requests SET status = 'WITHDRAWN', updated_at = NOW(3) WHERE id = ? AND status = 'PENDING'", id);
        if (updated != 1) throw BizException.state("该审批单已被处理，无法撤回");
        appendLog(id, "WITHDRAW", uid, uname, "申请人撤回审批");

        if ("PURCHASE_REQUEST".equals(ar.getBizType()) && ar.getBizId() != null) {
            db.update("UPDATE erp_purchase_requests SET status = 'DRAFT', updated_at = NOW(3) WHERE id = ? AND status = 'PENDING_APPROVAL'", ar.getBizId());
        }
        return detail(id);
    }

    private Map<String, Object> doReview(Integer id, String targetStatus, String action, String comment) {
        ErpApprovalRequest ar = requestMapper.lockById(id);
        if (ar == null) throw BizException.notFound("审批单不存在");
        checkApprovalAccess(ar.getBizType(), ar.getBizId(), ar.getApplicantId());
        if (!"PENDING".equals(ar.getStatus())) throw BizException.state("该审批单已处理，当前状态：" + ar.getStatus());

        LoginUser me = CurrentUser.get();
        if (!me.isAdmin() && Objects.equals(ar.getApplicantId(), me.id())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "非超级管理员不能审批本人提交的单据");
        }

        Integer uid = me.id();
        String uname = resolveUserName(uid);
        String cleanComment = V.opt(comment, "审批意见", 500);
        int updated = db.update(
                "UPDATE erp_approval_requests SET status = ?, approver_id = ?, approver_name = ?, review_comment = ?, reviewed_at = NOW(3), updated_at = NOW(3) " +
                "WHERE id = ? AND status = 'PENDING'",
                targetStatus, uid, uname, cleanComment, id);
        if (updated != 1) throw BizException.state("该审批单已被处理，请刷新重试");

        appendLog(id, action, uid, uname, cleanComment);

        // 自动回调更新关联的采购申请或销售报价单状态
        if ("PURCHASE_REQUEST".equals(ar.getBizType()) && ar.getBizId() != null) {
            String prStatus = "APPROVED".equals(targetStatus) ? "APPROVED" : "REJECTED";
            db.update("UPDATE erp_purchase_requests SET status = ?, updated_at = NOW(3) WHERE id = ? AND status = 'PENDING_APPROVAL'", prStatus, ar.getBizId());
        } else if ("SALES_QUOTE".equals(ar.getBizType()) && ar.getBizId() != null && "APPROVED".equals(targetStatus)) {
            db.update("UPDATE erp_sales_quotes SET status = 'ACCEPTED', updated_at = NOW(3) WHERE id = ? AND status IN ('DRAFT','SENT')", ar.getBizId());
        }
        return detail(id);
    }

    private void appendLog(Integer requestId, String action, Integer operatorId, String operatorName, String comment) {
        ErpApprovalLog log = new ErpApprovalLog();
        log.setRequestId(requestId);
        log.setAction(action);
        log.setOperatorId(operatorId);
        log.setOperatorName(operatorName);
        log.setComment(comment);
        logMapper.insert(log);
    }

    private String resolveUserName(Integer userId) {
        Map<String, Object> u = db.one("SELECT display_name, username FROM sys_users WHERE id = ?", userId);
        if (u == null) return "用户#" + userId;
        String display = Db.s(u.get("displayName"));
        return !V.blank(display) ? display : Db.s(u.get("username"));
    }
}
