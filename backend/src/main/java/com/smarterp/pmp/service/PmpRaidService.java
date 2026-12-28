package com.smarterp.pmp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smarterp.common.*;
import com.smarterp.entity.SysUser;
import com.smarterp.mapper.SysUserMapper;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import com.smarterp.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * RAID（风险登记册 & 5×5 热力矩阵、问题日志、CCB 变更控制）服务（接口 29~41）。
 */
@Service
@RequiredArgsConstructor
public class PmpRaidService {

    private static final Set<String> RISK_CATEGORIES = Set.of("TECHNICAL", "SCHEDULE", "COST", "SUPPLY_CHAIN", "RESOURCE", "EXTERNAL");
    private static final Set<String> RISK_STRATEGIES = Set.of("AVOID", "TRANSFER", "MITIGATE", "ACCEPT");
    private static final Set<String> RISK_STATUSES = Set.of("OPEN", "MITIGATING", "CLOSED", "OCCURRED");
    private static final Set<String> ISSUE_SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH", "BLOCKER");
    private static final Set<String> ISSUE_STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");

    private final PmpProjectMapper projectMapper;
    private final PmpRiskMapper riskMapper;
    private final PmpIssueMapper issueMapper;
    private final PmpChangeRequestMapper changeRequestMapper;
    private final SysUserMapper userMapper;
    private final AuditLogService auditLogService;
    private final PmpAccessGuard accessGuard;

    // ==================== 29~33 风险登记册 & 5×5 矩阵 ====================

    public PageResult<Map<String, Object>> listRisks(
            Integer projectId, String category, String status, Integer probability, Integer impact, Integer minScore, PageQuery q) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        q.normalize(20);
        LambdaQueryWrapper<PmpRisk> w = new LambdaQueryWrapper<PmpRisk>()
                .eq(PmpRisk::getProjectId, projectId)
                .eq(!V.blank(category), PmpRisk::getCategory, category)
                .eq(!V.blank(status), PmpRisk::getStatus, status)
                .eq(probability != null, PmpRisk::getProbability, probability)
                .eq(impact != null, PmpRisk::getImpact, impact)
                .ge(minScore != null, PmpRisk::getScore, minScore)
                .orderByDesc(PmpRisk::getScore)
                .orderByDesc(PmpRisk::getId);

        Page<PmpRisk> page = riskMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        Map<Integer, String> userNames = loadUserNames(page.getRecords().stream().map(PmpRisk::getOwnerId).collect(Collectors.toSet()));
        List<Map<String, Object>> list = page.getRecords().stream()
                .map(r -> toRiskMap(r, PmpMaps.get(userNames, r.getOwnerId())))
                .toList();
        return PageResult.of(list, page.getTotal(), q);
    }

    public Map<String, Object> getRiskMatrix(Integer projectId) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        List<PmpRisk> risks = riskMapper.selectList(
                new LambdaQueryWrapper<PmpRisk>()
                        .eq(PmpRisk::getProjectId, projectId)
                        .orderByDesc(PmpRisk::getScore));
        return buildRiskMatrix(projectId, risks);
    }

    /**
     * 5×5 风险概率-影响热力矩阵聚合（纯方法，便于单元测试直接验证）。
     */
    public Map<String, Object> buildRiskMatrix(Integer projectId, List<PmpRisk> risks) {
        Map<String, List<PmpRisk>> grouped = new HashMap<>();
        int highCount = 0, mediumCount = 0, lowCount = 0;
        for (PmpRisk r : risks) {
            int p = r.getProbability() == null ? 1 : r.getProbability();
            int i = r.getImpact() == null ? 1 : r.getImpact();
            int s = p * i;
            if (s >= 15) highCount++;
            else if (s >= 6) mediumCount++;
            else lowCount++;
            grouped.computeIfAbsent(p + ":" + i, k -> new ArrayList<>()).add(r);
        }

        List<PmpDtos.RiskMatrixCell> cells = new ArrayList<>(25);
        for (int p = 1; p <= 5; p++) {
            for (int i = 1; i <= 5; i++) {
                int score = p * i;
                String level = riskLevel(score);
                List<PmpRisk> cellRisks = grouped.getOrDefault(p + ":" + i, List.of());
                List<Integer> riskIds = cellRisks.stream().map(PmpRisk::getId).toList();
                List<Map<String, Object>> items = cellRisks.stream().map(r -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", r.getId());
                    m.put("code", r.getCode());
                    m.put("title", r.getTitle());
                    m.put("category", r.getCategory());
                    m.put("status", r.getStatus());
                    m.put("score", score);
                    return m;
                }).toList();
                cells.add(new PmpDtos.RiskMatrixCell(p, i, score, cellRisks.size(), level, riskIds, items));
            }
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("projectId", projectId);
        res.put("totalRisks", risks.size());
        res.put("highCount", highCount);
        res.put("mediumCount", mediumCount);
        res.put("lowCount", lowCount);
        res.put("cells", cells);
        return res;
    }

    @Transactional
    public PmpRisk createRisk(Integer projectId, PmpDtos.RiskReq req) {
        requireProject(projectId);
        accessGuard.requireProjectWriteAccess(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        String code = V.blank(req.code()) ? V.orderNo("RSK") : V.req(req.code(), "风险编号", 32);
        String title = V.req(req.title(), "风险标题", 160);
        int prob = validateProbImpact(req.probability(), "发生概率");
        int impact = validateProbImpact(req.impact(), "影响程度");

        Long dup = riskMapper.selectCount(new LambdaQueryWrapper<PmpRisk>()
                .eq(PmpRisk::getProjectId, projectId).eq(PmpRisk::getCode, code));
        if (dup != null && dup > 0) throw BizException.dup("同项目下风险编号已存在：" + code);

        String category = V.blank(req.category()) ? "TECHNICAL" : req.category().toUpperCase(Locale.ROOT);
        if (!RISK_CATEGORIES.contains(category)) throw BizException.bad("无效的风险类别：" + category);
        String strategy = V.blank(req.responseStrategy()) ? "MITIGATE" : req.responseStrategy().toUpperCase(Locale.ROOT);
        if (!RISK_STRATEGIES.contains(strategy)) throw BizException.bad("无效的应对策略：" + strategy);
        String status = V.blank(req.status()) ? "OPEN" : req.status().toUpperCase(Locale.ROOT);
        if (!RISK_STATUSES.contains(status)) throw BizException.bad("无效的风险状态：" + status);

        PmpRisk r = new PmpRisk();
        r.setProjectId(projectId);
        r.setCode(code);
        r.setTitle(title);
        r.setCategory(category);
        r.setProbability(prob);
        r.setImpact(impact);
        r.setScore(prob * impact);
        r.setResponseStrategy(strategy);
        r.setMitigationPlan(req.mitigationPlan());
        r.setContingencyPlan(req.contingencyPlan());
        r.setOwnerId(req.ownerId());
        r.setStatus(status);
        riskMapper.insert(r);
        return r;
    }

    @Transactional
    public PmpRisk updateRisk(Integer id, PmpDtos.RiskReq req) {
        PmpRisk r = riskMapper.selectById(id);
        if (r == null) throw BizException.notFound("风险记录不存在");
        accessGuard.requireOwnerOrProjectManager(
                r.getProjectId(), r.getOwnerId(), "仅风险责任人、项目经理或管理员可修改该风险");
        if (req == null) throw BizException.bad("请求体不能为空");
        if (!V.blank(req.code()) && !req.code().trim().equals(r.getCode())) {
            String newCode = V.req(req.code(), "风险编号", 32);
            Long dup = riskMapper.selectCount(new LambdaQueryWrapper<PmpRisk>()
                    .eq(PmpRisk::getProjectId, r.getProjectId()).eq(PmpRisk::getCode, newCode).ne(PmpRisk::getId, id));
            if (dup != null && dup > 0) throw BizException.dup("同项目下风险编号已存在：" + newCode);
            r.setCode(newCode);
        }
        if (!V.blank(req.title())) r.setTitle(V.req(req.title(), "风险标题", 160));
        if (!V.blank(req.category())) {
            String c = req.category().toUpperCase(Locale.ROOT);
            if (!RISK_CATEGORIES.contains(c)) throw BizException.bad("无效的风险类别：" + c);
            r.setCategory(c);
        }
        if (req.probability() != null) r.setProbability(validateProbImpact(req.probability(), "发生概率"));
        if (req.impact() != null) r.setImpact(validateProbImpact(req.impact(), "影响程度"));
        r.setScore(r.getProbability() * r.getImpact());
        if (!V.blank(req.responseStrategy())) {
            String s = req.responseStrategy().toUpperCase(Locale.ROOT);
            if (!RISK_STRATEGIES.contains(s)) throw BizException.bad("无效的应对策略：" + s);
            r.setResponseStrategy(s);
        }
        if (req.mitigationPlan() != null) r.setMitigationPlan(req.mitigationPlan());
        if (req.contingencyPlan() != null) r.setContingencyPlan(req.contingencyPlan());
        if (req.ownerId() != null) r.setOwnerId(req.ownerId());
        if (!V.blank(req.status())) {
            String st = req.status().toUpperCase(Locale.ROOT);
            if (!RISK_STATUSES.contains(st)) throw BizException.bad("无效的风险状态：" + st);
            r.setStatus(st);
        }
        riskMapper.updateById(r);
        return r;
    }

    @Transactional
    public void deleteRisk(Integer id) {
        PmpRisk r = riskMapper.selectById(id);
        if (r == null) throw BizException.notFound("风险记录不存在");
        accessGuard.requireOwnerOrProjectManager(
                r.getProjectId(), r.getOwnerId(), "仅风险责任人、项目经理或管理员可删除该风险");
        riskMapper.deleteById(id);
    }

    // ==================== 34~37 问题日志 ====================

    public PageResult<Map<String, Object>> listIssues(
            Integer projectId, String severity, String status, Integer ownerId, PageQuery q) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        q.normalize(20);
        LambdaQueryWrapper<PmpIssue> w = new LambdaQueryWrapper<PmpIssue>()
                .eq(PmpIssue::getProjectId, projectId)
                .eq(!V.blank(severity), PmpIssue::getSeverity, severity)
                .eq(!V.blank(status), PmpIssue::getStatus, status)
                .eq(ownerId != null, PmpIssue::getOwnerId, ownerId)
                .orderByDesc(PmpIssue::getId);

        Page<PmpIssue> page = issueMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        Map<Integer, String> userNames = loadUserNames(page.getRecords().stream().map(PmpIssue::getOwnerId).collect(Collectors.toSet()));
        List<Map<String, Object>> list = page.getRecords().stream().map(is -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", is.getId());
            m.put("projectId", is.getProjectId());
            m.put("taskId", is.getTaskId());
            m.put("code", is.getCode());
            m.put("title", is.getTitle());
            m.put("severity", is.getSeverity());
            m.put("ownerId", is.getOwnerId());
            m.put("ownerName", PmpMaps.get(userNames, is.getOwnerId()));
            m.put("dueDate", is.getDueDate());
            m.put("rootCause", is.getRootCause());
            m.put("resolution", is.getResolution());
            m.put("status", is.getStatus());
            m.put("createdAt", is.getCreatedAt());
            m.put("updatedAt", is.getUpdatedAt());
            return m;
        }).toList();
        return PageResult.of(list, page.getTotal(), q);
    }

    @Transactional
    public PmpIssue createIssue(Integer projectId, PmpDtos.IssueReq req) {
        requireProject(projectId);
        accessGuard.requireProjectWriteAccess(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        String code = V.blank(req.code()) ? V.orderNo("ISS") : V.req(req.code(), "问题编号", 32);
        String title = V.req(req.title(), "问题标题", 160);

        Long dup = issueMapper.selectCount(new LambdaQueryWrapper<PmpIssue>()
                .eq(PmpIssue::getProjectId, projectId).eq(PmpIssue::getCode, code));
        if (dup != null && dup > 0) throw BizException.dup("同项目下问题编号已存在：" + code);

        String severity = V.blank(req.severity()) ? "MEDIUM" : req.severity().toUpperCase(Locale.ROOT);
        if (!ISSUE_SEVERITIES.contains(severity)) throw BizException.bad("无效的严重程度：" + severity);
        String status = V.blank(req.status()) ? "OPEN" : req.status().toUpperCase(Locale.ROOT);
        if (!ISSUE_STATUSES.contains(status)) throw BizException.bad("无效的问题状态：" + status);

        PmpIssue is = new PmpIssue();
        is.setProjectId(projectId);
        is.setTaskId(req.taskId());
        is.setCode(code);
        is.setTitle(title);
        is.setSeverity(severity);
        is.setOwnerId(req.ownerId());
        is.setDueDate(req.dueDate());
        is.setRootCause(req.rootCause());
        is.setResolution(req.resolution());
        is.setStatus(status);
        issueMapper.insert(is);
        return is;
    }

    @Transactional
    public PmpIssue updateIssue(Integer id, PmpDtos.IssueReq req) {
        PmpIssue is = issueMapper.selectById(id);
        if (is == null) throw BizException.notFound("问题记录不存在");
        accessGuard.requireOwnerOrProjectManager(
                is.getProjectId(), is.getOwnerId(), "仅问题责任人、项目经理或管理员可修改该问题");
        if (req == null) throw BizException.bad("请求体不能为空");
        if (req.taskId() != null) is.setTaskId(req.taskId());
        if (!V.blank(req.title())) is.setTitle(V.req(req.title(), "问题标题", 160));
        if (!V.blank(req.severity())) {
            String sv = req.severity().toUpperCase(Locale.ROOT);
            if (!ISSUE_SEVERITIES.contains(sv)) throw BizException.bad("无效的严重程度：" + sv);
            is.setSeverity(sv);
        }
        if (req.ownerId() != null) is.setOwnerId(req.ownerId());
        if (req.dueDate() != null) is.setDueDate(req.dueDate());
        if (req.rootCause() != null) is.setRootCause(req.rootCause());
        if (req.resolution() != null) is.setResolution(req.resolution());
        if (!V.blank(req.status())) {
            String st = req.status().toUpperCase(Locale.ROOT);
            if (!ISSUE_STATUSES.contains(st)) throw BizException.bad("无效的问题状态：" + st);
            is.setStatus(st);
        }
        issueMapper.updateById(is);
        return is;
    }

    @Transactional
    public void deleteIssue(Integer id) {
        PmpIssue is = issueMapper.selectById(id);
        if (is == null) throw BizException.notFound("问题记录不存在");
        accessGuard.requireOwnerOrProjectManager(
                is.getProjectId(), is.getOwnerId(), "仅问题责任人、项目经理或管理员可删除该问题");
        issueMapper.deleteById(id);
    }

    // ==================== 38~41 CCB 变更控制 ====================

    public PageResult<Map<String, Object>> listChanges(Integer projectId, String status, PageQuery q) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        q.normalize(20);
        LambdaQueryWrapper<PmpChangeRequest> w = new LambdaQueryWrapper<PmpChangeRequest>()
                .eq(PmpChangeRequest::getProjectId, projectId)
                .eq(!V.blank(status), PmpChangeRequest::getStatus, status)
                .orderByDesc(PmpChangeRequest::getId);

        Page<PmpChangeRequest> page = changeRequestMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        Set<Integer> uIds = new HashSet<>();
        for (PmpChangeRequest cr : page.getRecords()) {
            if (cr.getRequesterId() != null) uIds.add(cr.getRequesterId());
            if (cr.getApproverId() != null) uIds.add(cr.getApproverId());
        }
        Map<Integer, String> userNames = loadUserNames(uIds);

        List<Map<String, Object>> list = page.getRecords().stream().map(cr -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", cr.getId());
            m.put("projectId", cr.getProjectId());
            m.put("crNo", cr.getCrNo());
            m.put("title", cr.getTitle());
            m.put("reason", cr.getReason());
            m.put("scopeImpact", cr.getScopeImpact());
            m.put("scheduleImpactDays", cr.getScheduleImpactDays());
            m.put("costImpactAmount", cr.getCostImpactAmount());
            m.put("status", cr.getStatus());
            m.put("requesterId", cr.getRequesterId());
            m.put("requesterName", PmpMaps.get(userNames, cr.getRequesterId()));
            m.put("approverId", cr.getApproverId());
            m.put("approverName", PmpMaps.get(userNames, cr.getApproverId()));
            m.put("approvalComment", cr.getApprovalComment());
            m.put("approvedAt", cr.getApprovedAt());
            m.put("createdAt", cr.getCreatedAt());
            m.put("updatedAt", cr.getUpdatedAt());
            return m;
        }).toList();
        return PageResult.of(list, page.getTotal(), q);
    }

    @Transactional
    public PmpChangeRequest createChangeRequest(Integer projectId, PmpDtos.ChangeRequestReq req) {
        requireProject(projectId);
        accessGuard.requireProjectWriteAccess(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        String title = V.req(req.title(), "变更标题", 160);

        PmpChangeRequest cr = new PmpChangeRequest();
        cr.setProjectId(projectId);
        cr.setCrNo(V.orderNo("CR-"));
        cr.setTitle(title);
        cr.setReason(req.reason());
        cr.setScopeImpact(req.scopeImpact());
        cr.setScheduleImpactDays(req.scheduleImpactDays() == null ? 0 : req.scheduleImpactDays());
        cr.setCostImpactAmount((req.costImpactAmount() == null ? BigDecimal.ZERO : req.costImpactAmount())
                .setScale(2, RoundingMode.HALF_UP));
        cr.setStatus(Boolean.TRUE.equals(req.submitNow()) ? "SUBMITTED" : "DRAFT");
        cr.setRequesterId(CurrentUser.id());
        changeRequestMapper.insert(cr);
        return cr;
    }

    @Transactional
    public PmpChangeRequest updateChangeRequest(Integer id, PmpDtos.ChangeRequestReq req) {
        PmpChangeRequest cr = changeRequestMapper.selectByIdForUpdate(id);
        if (cr == null) throw BizException.notFound("变更请求不存在");
        accessGuard.requireOwnerOrProjectManager(
                cr.getProjectId(), cr.getRequesterId(), "仅变更申请人、项目经理或管理员可修改该变更单");
        if (!"DRAFT".equals(cr.getStatus())) {
            throw BizException.of(ErrorCode.PMP_CCB_INVALID_STATE, "仅草稿（DRAFT）状态的变更单允许编辑或提交");
        }
        if (req == null) throw BizException.bad("请求体不能为空");
        if (!V.blank(req.title())) cr.setTitle(V.req(req.title(), "变更标题", 160));
        if (req.reason() != null) cr.setReason(req.reason());
        if (req.scopeImpact() != null) cr.setScopeImpact(req.scopeImpact());
        if (req.scheduleImpactDays() != null) cr.setScheduleImpactDays(req.scheduleImpactDays());
        if (req.costImpactAmount() != null) {
            cr.setCostImpactAmount(req.costImpactAmount().setScale(2, RoundingMode.HALF_UP));
        }
        if (Boolean.TRUE.equals(req.submitNow()) || "SUBMITTED".equalsIgnoreCase(req.status())) {
            cr.setStatus("SUBMITTED");
        }
        changeRequestMapper.updateById(cr);
        return cr;
    }

    /**
     * CCB 审批核心事务：
     * 1. 仅 SUBMITTED 状态允许审批，否则抛出 40923；
     * 2. decision='APPROVED' 且 applyCostToBac=true 时，同事务叠加 cost_impact_amount 到项目 budget_bac；
     * 3. 若 applyScheduleToBaseline=true 且 scheduleImpactDays != 0，同事务顺延 planned_end_date；
     * 4. 同事务写入 audit_logs（module='PMP', action='CCB_APPROVE' / 'CCB_REJECT'）。
     */
    @Transactional
    public Map<String, Object> reviewChangeRequest(Integer id, PmpDtos.ChangeReviewReq req) {
        // MED-02: lock change request row, then project row, and re-check SUBMITTED under the lock.
        PmpChangeRequest cr = changeRequestMapper.selectByIdForUpdate(id);
        if (cr == null) throw BizException.notFound("变更请求不存在");
        if (!"SUBMITTED".equals(cr.getStatus())) {
            throw BizException.of(ErrorCode.PMP_CCB_INVALID_STATE, "仅已提交（SUBMITTED）状态的变更单允许 CCB 审批");
        }
        if (req == null) throw BizException.bad("审批请求体不能为空");
        String decision = V.req(req.decision(), "审批结论", 32).toUpperCase(Locale.ROOT);
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw BizException.bad("审批结论必须为 APPROVED 或 REJECTED");
        }

        // HIGH-05: audit report exempts admin from the self-approval ban.
        LoginUser me = accessGuard.me();
        if (!me.isAdmin() && cr.getRequesterId() != null && Objects.equals(cr.getRequesterId(), me.id())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "变更申请人不能审批自己提交的变更请求");
        }

        PmpProject project = projectMapper.selectByIdForUpdate(cr.getProjectId());
        if (project == null) throw BizException.notFound("项目不存在");
        if (!me.isAdmin() && !Objects.equals(project.getPmUserId(), me.id())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "仅该项目的项目经理或管理员可审批变更单");
        }

        cr.setStatus(decision);
        cr.setApproverId(me.id());
        cr.setApprovalComment(V.opt(req.approvalComment(), "审批意见", 500));
        cr.setApprovedAt(LocalDateTime.now());
        changeRequestMapper.updateById(cr);

        BigDecimal beforeBac = project.getBudgetBac() == null ? BigDecimal.ZERO : project.getBudgetBac();
        BigDecimal afterBac = beforeBac;
        boolean bacAdjusted = false;
        boolean scheduleAdjusted = false;

        if ("APPROVED".equals(decision)) {
            boolean shouldApplyCost = Boolean.TRUE.equals(req.applyCostToBac());
            if (shouldApplyCost && cr.getCostImpactAmount() != null && cr.getCostImpactAmount().signum() != 0) {
                afterBac = beforeBac.add(cr.getCostImpactAmount()).setScale(2, RoundingMode.HALF_UP);
                if (afterBac.signum() < 0) {
                    throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "变更后完工预算 BAC 不能为负数");
                }
                project.setBudgetBac(afterBac);
                bacAdjusted = true;
            }
            if (Boolean.TRUE.equals(req.applyScheduleToBaseline())
                    && cr.getScheduleImpactDays() != null && cr.getScheduleImpactDays() != 0
                    && project.getPlannedEndDate() != null) {
                project.setPlannedEndDate(project.getPlannedEndDate().plusDays(cr.getScheduleImpactDays()));
                scheduleAdjusted = true;
            }
            if (bacAdjusted || scheduleAdjusted) {
                projectMapper.updateById(project);
            }
            String summary = String.format("CCB批准变更 %s（%s），BAC: %s -> %s",
                    cr.getCrNo(), cr.getTitle(), beforeBac.toPlainString(), afterBac.toPlainString());
            auditLogService.record("PMP", "CCB_APPROVE", String.valueOf(cr.getId()), summary);
        } else {
            String summary = String.format("CCB驳回变更 %s（%s），原因：%s",
                    cr.getCrNo(), cr.getTitle(), Objects.toString(cr.getApprovalComment(), ""));
            auditLogService.record("PMP", "CCB_REJECT", String.valueOf(cr.getId()), summary);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("changeRequest", cr);
        result.put("bacAdjusted", bacAdjusted);
        result.put("beforeBac", beforeBac);
        result.put("afterBac", afterBac);
        result.put("scheduleAdjusted", scheduleAdjusted);
        result.put("plannedEndDate", project.getPlannedEndDate());
        return result;
    }

    // ==================== 辅助方法 ====================

    private int validateProbImpact(Integer val, String label) {
        if (val == null || val < 1 || val > 5) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, label + "必须在 1~5 之间");
        }
        return val;
    }

    private String riskLevel(int score) {
        if (score >= 15) return "HIGH";
        if (score >= 6) return "MEDIUM";
        return "LOW";
    }

    private PmpProject requireProject(Integer projectId) {
        PmpProject p = projectMapper.selectById(projectId);
        if (p == null) throw BizException.notFound("项目不存在");
        return p;
    }

    private Map<Integer, String> loadUserNames(Set<Integer> ids) {
        Set<Integer> valid = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (valid.isEmpty()) return Map.of();
        return userMapper.selectBatchIds(valid).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getDisplayName, (a, b) -> a));
    }

    private Map<String, Object> toRiskMap(PmpRisk r, String ownerName) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("projectId", r.getProjectId());
        m.put("code", r.getCode());
        m.put("title", r.getTitle());
        m.put("category", r.getCategory());
        m.put("probability", r.getProbability());
        m.put("impact", r.getImpact());
        m.put("score", r.getScore());
        m.put("level", riskLevel(r.getScore() == null ? 1 : r.getScore()));
        m.put("responseStrategy", r.getResponseStrategy());
        m.put("mitigationPlan", r.getMitigationPlan());
        m.put("contingencyPlan", r.getContingencyPlan());
        m.put("ownerId", r.getOwnerId());
        m.put("ownerName", ownerName);
        m.put("status", r.getStatus());
        m.put("createdAt", r.getCreatedAt());
        m.put("updatedAt", r.getUpdatedAt());
        return m;
    }
}
