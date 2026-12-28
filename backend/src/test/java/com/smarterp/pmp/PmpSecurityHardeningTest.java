package com.smarterp.pmp;

import com.smarterp.common.BizException;
import com.smarterp.common.Db;
import com.smarterp.common.ErrorCode;
import com.smarterp.entity.AssemblyOrder;
import com.smarterp.entity.PurchaseOrder;
import com.smarterp.entity.SalesOrder;
import com.smarterp.mapper.*;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.pmp.service.*;
import com.smarterp.security.LoginUser;
import com.smarterp.service.AuditLogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smarterp.pmp.controller.*;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * HIGH-03 跨仓隔离、HIGH-05 记录级权限与 CCB 防自审、MED-02 行锁与工时原子重算。
 */
@ExtendWith(MockitoExtension.class)
class PmpSecurityHardeningTest {

    @Mock private PmpProjectMapper projectMapper;
    @Mock private PmpStakeholderMapper stakeholderMapper;
    @Mock private PmpErpLinkMapper erpLinkMapper;
    @Mock private PurchaseOrderMapper purchaseOrderMapper;
    @Mock private AssemblyOrderMapper assemblyOrderMapper;
    @Mock private SalesOrderMapper salesOrderMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private Db db;
    @Mock private PmpEvmService evmService;
    @Mock private AuditLogService auditLogService;

    @Mock private PmpTaskMapper taskMapper;
    @Mock private PmpTaskDependencyMapper depMapper;
    @Mock private PmpTimesheetMapper timesheetMapper;
    @Mock private PmpCostEntryMapper costEntryMapper;
    @Mock private PmpEvmSnapshotMapper snapshotMapper;
    @Mock private PmpEvmCalculator evmCalculator;

    @Mock private PmpRiskMapper riskMapper;
    @Mock private PmpIssueMapper issueMapper;
    @Mock private PmpChangeRequestMapper changeRequestMapper;
    @Mock private PmpLessonLearnedMapper lessonMapper;

    private PmpAccessGuard guard;
    private PmpProjectService projectService;
    private PmpTaskService taskService;
    private PmpEvmService costService;
    private PmpRaidService raidService;
    private PmpLessonService lessonService;

    @BeforeEach
    void setUp() {
        guard = new PmpAccessGuard(projectMapper, taskMapper, riskMapper, issueMapper, changeRequestMapper, timesheetMapper, lessonMapper, stakeholderMapper);
        projectService = new PmpProjectService(
                projectMapper, stakeholderMapper, erpLinkMapper,
                purchaseOrderMapper, assemblyOrderMapper, salesOrderMapper,
                userMapper, db, evmService, auditLogService, guard);
        taskService = new PmpTaskService(
                projectMapper, taskMapper, depMapper, timesheetMapper, userMapper, new PmpCpmCalculator(), guard);
        costService = new PmpEvmService(
                projectMapper, taskMapper, timesheetMapper, costEntryMapper, erpLinkMapper, snapshotMapper,
                purchaseOrderMapper, userMapper, evmCalculator, guard);
        raidService = new PmpRaidService(
                projectMapper, riskMapper, issueMapper, changeRequestMapper, userMapper, auditLogService, guard);
        lessonService = new PmpLessonService(lessonMapper, projectMapper, userMapper, guard);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void high03RejectsCrossWarehouseErpLinksAndAllowsAuthorizedWarehouseAndAdmin() {
        login(30, "staff", Set.of(1));
        PmpProject project = project(1, 10);
        when(projectMapper.selectById(1)).thenReturn(project);

        PurchaseOrder po = new PurchaseOrder();
        po.setId(5);
        po.setOrderNo("PO-WH2");
        po.setWarehouseId(2);
        po.setTotalAmount(new BigDecimal("100.00"));
        when(purchaseOrderMapper.selectById(5)).thenReturn(po);

        AssemblyOrder ao = new AssemblyOrder();
        ao.setId(6);
        ao.setOrderNo("ASM-WH2");
        ao.setWarehouseId(2);
        when(assemblyOrderMapper.selectById(6)).thenReturn(ao);

        SalesOrder so = new SalesOrder();
        so.setId(7);
        so.setOrderNo("SO-WH2");
        so.setWarehouseId(2);
        so.setTotalAmount(new BigDecimal("80.00"));
        when(salesOrderMapper.selectById(7)).thenReturn(so);

        // 普通用户不是该项目经理时，项目级写权限先拦截；这里把当前用户设为项目经理，专门验证仓库隔离。
        login(10, "pm", Set.of(1));

        BizException poDenied = assertThrows(BizException.class,
                () -> projectService.createErpLink(1, new PmpDtos.ErpLinkReq("PURCHASE", 5, null)));
        assertEquals(403, poDenied.getErrorCode().getHttpStatus());

        BizException aoDenied = assertThrows(BizException.class,
                () -> projectService.createErpLink(1, new PmpDtos.ErpLinkReq("ASSEMBLY", 6, null)));
        assertEquals(403, aoDenied.getErrorCode().getHttpStatus());

        BizException soDenied = assertThrows(BizException.class,
                () -> projectService.createErpLink(1, new PmpDtos.ErpLinkReq("SALE", 7, null)));
        assertEquals(403, soDenied.getErrorCode().getHttpStatus());

        PurchaseOrder allowed = new PurchaseOrder();
        allowed.setId(8);
        allowed.setOrderNo("PO-WH1");
        allowed.setWarehouseId(1);
        allowed.setTotalAmount(new BigDecimal("20.00"));
        when(purchaseOrderMapper.selectById(8)).thenReturn(allowed);
        when(erpLinkMapper.selectCount(any())).thenReturn(0L);
        PmpErpLink created = projectService.createErpLink(1, new PmpDtos.ErpLinkReq("PURCHASE", 8, "ok"));
        assertEquals("PO-WH1", created.getRefOrderNo());

        loginAdmin();
        when(erpLinkMapper.selectCount(any())).thenReturn(0L);
        PmpErpLink adminLink = projectService.createErpLink(1, new PmpDtos.ErpLinkReq("PURCHASE", 5, "admin"));
        assertEquals("PO-WH2", adminLink.getRefOrderNo());
    }

    @Test
    void high03ListErpLinksHidesUnauthorizedWarehouseOrdersFromNonAdmin() {
        login(10, "pm", Set.of(1));
        when(projectMapper.selectById(1)).thenReturn(project(1, 10));

        PmpErpLink visible = link(1, "PURCHASE", 8, "PO-WH1");
        PmpErpLink hidden = link(2, "PURCHASE", 5, "PO-WH2");
        PmpErpLink hiddenAsm = link(3, "ASSEMBLY", 6, "ASM-WH2");
        PmpErpLink hiddenSale = link(4, "SALE", 7, "SO-WH2");
        when(erpLinkMapper.selectList(any())).thenReturn(List.of(visible, hidden, hiddenAsm, hiddenSale));

        PurchaseOrder ok = new PurchaseOrder();
        ok.setId(8);
        ok.setWarehouseId(1);
        ok.setStatus("INBOUND");
        ok.setTotalAmount(new BigDecimal("20.00"));
        PurchaseOrder denied = new PurchaseOrder();
        denied.setId(5);
        denied.setWarehouseId(2);
        denied.setStatus("INBOUND");
        denied.setTotalAmount(new BigDecimal("100.00"));
        when(purchaseOrderMapper.selectBatchIds(any())).thenReturn(List.of(ok, denied));

        AssemblyOrder ao = new AssemblyOrder();
        ao.setId(6);
        ao.setWarehouseId(2);
        when(assemblyOrderMapper.selectBatchIds(any())).thenReturn(List.of(ao));
        SalesOrder so = new SalesOrder();
        so.setId(7);
        so.setWarehouseId(2);
        when(salesOrderMapper.selectBatchIds(any())).thenReturn(List.of(so));

        Map<String, Object> filtered = projectService.listErpLinks(1, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) filtered.get("list");
        assertEquals(1, rows.size());
        assertEquals("PO-WH1", rows.get(0).get("refOrderNo"));
        assertEquals(new BigDecimal("20.00"), filtered.get("inboundPurchaseTotal"));

        loginAdmin();
        Map<String, Object> all = projectService.listErpLinks(1, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> adminRows = (List<Map<String, Object>>) all.get("list");
        assertEquals(4, adminRows.size());
    }

    @Test
    void high05TimesheetAndCostDeleteRestrictedToCreatorPmOrAdmin() {
        PmpProject project = project(1, 10);
        when(projectMapper.selectById(1)).thenReturn(project);

        PmpTimesheet ts = new PmpTimesheet();
        ts.setId(100L);
        ts.setProjectId(1);
        ts.setTaskId(21);
        ts.setUserId(20);
        ts.setHours(new BigDecimal("2.00"));
        when(timesheetMapper.selectById(100L)).thenReturn(ts);

        login(30, "other", Set.of(1));
        BizException tsDenied = assertThrows(BizException.class, () -> taskService.deleteTimesheet(100L));
        assertEquals(ErrorCode.FORBIDDEN, tsDenied.getErrorCode());
        verify(timesheetMapper, never()).deleteById(100L);

        PmpTask locked = new PmpTask();
        locked.setId(21);
        when(taskMapper.selectByIdForUpdate(21)).thenReturn(locked);

        login(20, "owner", Set.of(1));
        taskService.deleteTimesheet(100L);
        verify(timesheetMapper, times(1)).deleteById(100L);

        login(10, "pm", Set.of(1));
        taskService.deleteTimesheet(100L);
        loginAdmin();
        taskService.deleteTimesheet(100L);
        verify(timesheetMapper, times(3)).deleteById(100L);

        PmpCostEntry cost = new PmpCostEntry();
        cost.setId(200L);
        cost.setProjectId(1);
        cost.setOperatorId(20);
        when(costEntryMapper.selectById(200L)).thenReturn(cost);

        login(30, "other", Set.of(1));
        BizException costDenied = assertThrows(BizException.class, () -> costService.deleteCost(200L));
        assertEquals(ErrorCode.FORBIDDEN, costDenied.getErrorCode());
        verify(costEntryMapper, never()).deleteById(200L);

        login(20, "owner", Set.of(1));
        costService.deleteCost(200L);
        login(10, "pm", Set.of(1));
        costService.deleteCost(200L);
        loginAdmin();
        costService.deleteCost(200L);
        verify(costEntryMapper, times(3)).deleteById(200L);
    }

    @Test
    void high05SelfApprovalRejectedForNonAdminAndAllowedForAdminPerAuditReport() {
        PmpChangeRequest cr = submittedChange(10, 1, 30);
        when(changeRequestMapper.selectByIdForUpdate(10)).thenReturn(cr);

        login(30, "requester", Set.of(1));
        BizException denied = assertThrows(BizException.class,
                () -> raidService.reviewChangeRequest(10, new PmpDtos.ChangeReviewReq("APPROVED", "自审", true, false)));
        assertEquals(ErrorCode.FORBIDDEN, denied.getErrorCode());
        assertEquals("变更申请人不能审批自己提交的变更请求", denied.getMessage());
        verify(projectMapper, never()).selectByIdForUpdate(any());

        PmpProject project = project(1, 10);
        project.setBudgetBac(new BigDecimal("1000.00"));
        when(projectMapper.selectByIdForUpdate(1)).thenReturn(project);

        login(10, "pm", Set.of(1));
        Map<String, Object> approved = raidService.reviewChangeRequest(
                10, new PmpDtos.ChangeReviewReq("APPROVED", "同意", true, false));
        assertEquals("APPROVED", cr.getStatus());
        assertEquals(new BigDecimal("1120.00"), approved.get("afterBac"));

        PmpChangeRequest own = submittedChange(11, 1, 1);
        when(changeRequestMapper.selectByIdForUpdate(11)).thenReturn(own);
        loginAdmin();
        Map<String, Object> adminSelf = raidService.reviewChangeRequest(
                11, new PmpDtos.ChangeReviewReq("REJECTED", "管理员自审按审计报告放行", false, false));
        assertEquals("REJECTED", ((PmpChangeRequest) adminSelf.get("changeRequest")).getStatus());
    }

    @Test
    void med02ReviewUsesRowLocksAndRejectsNonSubmittedAfterLock() {
        PmpChangeRequest approved = submittedChange(10, 1, 30);
        approved.setStatus("APPROVED");
        when(changeRequestMapper.selectByIdForUpdate(10)).thenReturn(approved);
        login(10, "pm", Set.of(1));

        BizException ex = assertThrows(BizException.class,
                () -> raidService.reviewChangeRequest(10, new PmpDtos.ChangeReviewReq("APPROVED", "重复", true, false)));
        assertEquals(40923, ex.getErrorCode().getCode());
        verify(changeRequestMapper).selectByIdForUpdate(10);
        verify(changeRequestMapper, never()).selectById(10);
        verify(projectMapper, never()).updateById(any(PmpProject.class));

        PmpChangeRequest cr = submittedChange(12, 1, 30);
        when(changeRequestMapper.selectByIdForUpdate(12)).thenReturn(cr);
        PmpProject project = project(1, 10);
        project.setBudgetBac(new BigDecimal("500.00"));
        when(projectMapper.selectByIdForUpdate(1)).thenReturn(project);

        raidService.reviewChangeRequest(12, new PmpDtos.ChangeReviewReq("APPROVED", "ok", true, false));
        InOrder order = inOrder(changeRequestMapper, projectMapper);
        order.verify(changeRequestMapper).selectByIdForUpdate(12);
        order.verify(projectMapper).selectByIdForUpdate(1);
        order.verify(changeRequestMapper).updateById(cr);
        order.verify(projectMapper).updateById(project);
    }

    @Test
    void med02TimesheetLogAndDeleteLockTaskAndRecalculateSum() {
        PmpTask task = new PmpTask();
        task.setId(21);
        task.setProjectId(1);
        when(taskMapper.selectByIdForUpdate(21)).thenReturn(task);
        when(projectMapper.selectById(1)).thenReturn(project(1, 20));
        login(20, "worker", Set.of(1));

        taskService.logTimesheet(21, new PmpDtos.TimesheetReq(LocalDate.of(2026, 12, 28), new BigDecimal("3.00"), new BigDecimal("100.00"), "n"));
        InOrder logOrder = inOrder(taskMapper, timesheetMapper);
        logOrder.verify(taskMapper).selectByIdForUpdate(21);
        logOrder.verify(timesheetMapper).insert(any(PmpTimesheet.class));
        logOrder.verify(taskMapper).recalcActualHours(21);
        verify(taskMapper, never()).updateById(any(PmpTask.class));

        PmpTimesheet ts = new PmpTimesheet();
        ts.setId(9L);
        ts.setProjectId(1);
        ts.setTaskId(21);
        ts.setUserId(20);
        ts.setHours(new BigDecimal("3.00"));
        when(timesheetMapper.selectById(9L)).thenReturn(ts);

        taskService.deleteTimesheet(9L);
        verify(taskMapper, times(2)).selectByIdForUpdate(21);
        verify(timesheetMapper).deleteById(9L);
        verify(taskMapper, times(2)).recalcActualHours(21);
    }

    @Test
    void high05RecordLevelWritesRejectUnrelatedUsersAndAllowPmOwnerOrAdmin() {
        PmpProject project = project(1, 10);
        when(projectMapper.selectById(1)).thenReturn(project);

        login(30, "other", Set.of(1));
        BizException projectDenied = assertThrows(BizException.class,
                () -> projectService.updateProject(1, new PmpDtos.ProjectReq(
                        null, "x", null, null, null, null, null, null, null, null, null, null, null, null, null)));
        assertEquals(ErrorCode.FORBIDDEN, projectDenied.getErrorCode());

        PmpTask task = new PmpTask();
        task.setId(21);
        task.setProjectId(1);
        task.setAssigneeId(20);
        when(taskMapper.selectById(21)).thenReturn(task);
        BizException taskDenied = assertThrows(BizException.class,
                () -> taskService.updateTask(21, new PmpDtos.TaskReq(
                        null, null, "改名", null, null, null, null, null, null, null, null, null, null, null, null, null)));
        assertEquals(ErrorCode.FORBIDDEN, taskDenied.getErrorCode());

        PmpRisk risk = new PmpRisk();
        risk.setId(3);
        risk.setProjectId(1);
        risk.setOwnerId(20);
        risk.setProbability(2);
        risk.setImpact(2);
        when(riskMapper.selectById(3)).thenReturn(risk);
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class, () -> raidService.deleteRisk(3)).getErrorCode());

        PmpIssue issue = new PmpIssue();
        issue.setId(4);
        issue.setProjectId(1);
        issue.setOwnerId(20);
        when(issueMapper.selectById(4)).thenReturn(issue);
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class, () -> raidService.deleteIssue(4)).getErrorCode());

        PmpLessonLearned lesson = new PmpLessonLearned();
        lesson.setId(5);
        lesson.setProjectId(1);
        lesson.setAuthorId(20);
        when(lessonMapper.selectById(5)).thenReturn(lesson);
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class, () -> lessonService.deleteLesson(5)).getErrorCode());

        login(20, "owner", Set.of(1));
        taskService.updateTask(21, new PmpDtos.TaskReq(
                null, null, "负责人可改", null, null, null, null, null, null, null, null, null, null, null, null, null));
        raidService.deleteRisk(3);
        raidService.deleteIssue(4);
        lessonService.deleteLesson(5);

        login(10, "pm", Set.of(1));
        projectService.updateProject(1, new PmpDtos.ProjectReq(
                null, "项目经理可改", null, null, null, null, null, null, null, null, null, null, null, null, null));

        loginAdmin();
        projectService.deleteProject(1);
        verify(projectMapper).deleteById(1);
    }


    @Test
    void high05NonMemberCannotReadForeignProjectAndMemberCan() {
        PmpProject project = project(1, 10);
        when(projectMapper.selectById(1)).thenReturn(project);

        login(30, "outsider", Set.of(1));
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class, () -> projectService.getProjectDetail(1)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> taskService.listTasks(1, "FLAT", null, null, null, null)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class, () -> costService.getProjectEvm(1)).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> raidService.listRisks(1, null, null, null, null, null, new PageQuery())).getErrorCode());

        PmpTask assigned = new PmpTask();
        assigned.setId(21);
        assigned.setProjectId(1);
        assigned.setAssigneeId(20);
        when(taskMapper.selectList(any())).thenReturn(List.of(assigned));
        when(stakeholderMapper.selectList(any())).thenReturn(List.of());
        when(taskMapper.selectList(any())).thenReturn(List.of(assigned));
        login(20, "member", Set.of(1));

        when(stakeholderMapper.selectCount(any())).thenReturn(0L);
        when(evmService.getProjectEvm(1)).thenReturn(emptyEvm());
        when(erpLinkMapper.selectList(any())).thenReturn(List.of());
        Map<String, Object> detail = projectService.getProjectDetail(1);
        assertEquals("PRJ-1", detail.get("code"));

        when(depMapper.selectList(any())).thenReturn(List.of());
        Map<String, Object> tasks = taskService.listTasks(1, "FLAT", null, null, null, null);
        assertNotNull(tasks.get("list"));
    }

    @Test
    void high05ListProjectsScopesNonAdminToAccessibleProjects() {
        login(30, "outsider", Set.of(1));
        when(projectMapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<PmpProject> page = inv.getArgument(0);
            page.setRecords(List.of());
            page.setTotal(0);
            return page;
        });
        when(projectMapper.selectList(any())).thenReturn(List.of());
        PageResult<Map<String, Object>> page = projectService.listProjects(null, null, null, null, null, new PageQuery());
        assertEquals(0, page.total());
        assertEquals(0, page.summary().get("totalProjects"));
    }

    @Test
    void high05NonMemberCreatesAreForbiddenAndMemberCreatesAllowed() {
        when(projectMapper.selectById(1)).thenReturn(project(1, 10));
        login(30, "outsider", Set.of(1));

        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> taskService.createTask(1, taskReq())).getErrorCode());
        PmpTask locked = new PmpTask();
        locked.setId(21);
        locked.setProjectId(1);
        when(taskMapper.selectByIdForUpdate(21)).thenReturn(locked);
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> taskService.logTimesheet(21, new PmpDtos.TimesheetReq(LocalDate.of(2026, 12, 28), new BigDecimal("2.0"), BigDecimal.ONE, "x"))).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> costService.createCost(1, new PmpDtos.CostEntryReq(null, "OTHER", new BigDecimal("10.00"), LocalDate.now(), null, "x"))).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> raidService.createRisk(1, new PmpDtos.RiskReq("RSK-X", "风险", "COST", 2, 2, "ACCEPT", null, null, null, null))).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> raidService.createIssue(1, new PmpDtos.IssueReq(null, "ISS-X", "问题", "LOW", null, null, null, null, null))).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> raidService.createChangeRequest(1, new PmpDtos.ChangeRequestReq("变更", null, null, 0, BigDecimal.ZERO, false, null))).getErrorCode());
        assertEquals(ErrorCode.FORBIDDEN, assertThrows(BizException.class,
                () -> lessonService.createLesson(new PmpDtos.LessonReq(1, "CLOSING", "SUCCESS", "经验", null, null, null))).getErrorCode());

        PmpRisk owned = new PmpRisk();
        owned.setProjectId(1);
        owned.setOwnerId(20);
        when(riskMapper.selectList(any())).thenReturn(List.of(owned));
        login(20, "member", Set.of(1));
        when(taskMapper.selectCount(any())).thenReturn(0L);
        PmpTask created = taskService.createTask(1, taskReq());
        assertEquals("9.9", created.getWbsCode());
    }

    @Test
    void high05CpmDefaultDoesNotPersistAndPersistRequiresPmOrAdmin() {
        PmpProject project = project(1, 10);
        when(projectMapper.selectById(1)).thenReturn(project);
        when(taskMapper.selectList(any())).thenReturn(List.of());
        when(depMapper.selectList(any())).thenReturn(List.of());

        login(10, "pm", Set.of(1));
        taskService.calculateCpm(1);
        verify(taskMapper, never()).updateById(any(PmpTask.class));

        PmpRisk owned = new PmpRisk();
        owned.setProjectId(1);
        owned.setOwnerId(20);
        when(riskMapper.selectList(any())).thenReturn(List.of(owned));
        login(20, "member", Set.of(1));
        BizException denied = assertThrows(BizException.class, () -> taskService.calculateCpm(1, true));
        assertEquals(ErrorCode.FORBIDDEN, denied.getErrorCode());

        login(10, "pm", Set.of(1));
        taskService.calculateCpm(1, true);
        loginAdmin();
        taskService.calculateCpm(1, true);

        RequestParamDefaultProbe();
    }

    @Test
    void high05ReviewRequiresProjectManagerEvenIfNotRequester() {
        PmpChangeRequest cr = submittedChange(10, 1, 30);
        when(changeRequestMapper.selectByIdForUpdate(10)).thenReturn(cr);
        PmpProject project = project(1, 10);
        project.setBudgetBac(new BigDecimal("1000.00"));
        when(projectMapper.selectByIdForUpdate(1)).thenReturn(project);

        login(40, "other-approver", Set.of(1));
        BizException denied = assertThrows(BizException.class,
                () -> raidService.reviewChangeRequest(10, new PmpDtos.ChangeReviewReq("APPROVED", "越权审批", true, false)));
        assertEquals(ErrorCode.FORBIDDEN, denied.getErrorCode());
        verify(changeRequestMapper, never()).updateById(any(PmpChangeRequest.class));

        login(10, "pm", Set.of(1));
        Map<String, Object> ok = raidService.reviewChangeRequest(10, new PmpDtos.ChangeReviewReq("REJECTED", "项目经理审批", false, false));
        assertEquals("REJECTED", ((PmpChangeRequest) ok.get("changeRequest")).getStatus());
    }

    @Test
    void med08AllTwentyRequestBodiesAreValidatedAndConstraintsFire() throws Exception {
        int bodies = 0;
        int valid = 0;
        for (Class<?> type : List.of(
                PmpProjectController.class, PmpTaskController.class, PmpEvmController.class,
                PmpRaidController.class, PmpLessonController.class)) {
            for (Method m : type.getDeclaredMethods()) {
                Annotation[][] params = m.getParameterAnnotations();
                for (Annotation[] anns : params) {
                    boolean body = false;
                    boolean isValid = false;
                    for (Annotation a : anns) {
                        if (a instanceof RequestBody) body = true;
                        if (a instanceof Valid) isValid = true;
                    }
                    if (body) {
                        bodies++;
                        if (isValid) valid++;
                    }
                }
            }
        }
        assertEquals(20, bodies);
        assertEquals(20, valid);

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            var hours = validator.validate(new PmpDtos.TimesheetReq(LocalDate.now(), new BigDecimal("25"), BigDecimal.ONE, null));
            assertFalse(hours.isEmpty());
            var blankName = validator.validate(new PmpDtos.ProjectReq(
                    "PRJ", "x".repeat(129), null, null, null, null, null, null, null,
                    null, null, null, null, null, null));
            assertFalse(blankName.isEmpty());
            var risk = validator.validate(new PmpDtos.RiskReq(null, "t", null, 6, 0, null, null, null, null, null));
            assertFalse(risk.isEmpty());
        }
    }

    private void RequestParamDefaultProbe() throws RuntimeException {
        try {
            Method m = PmpTaskController.class.getDeclaredMethod("calculateCpm", Integer.class, boolean.class);
            RequestParam rp = null;
            for (Annotation a : m.getParameterAnnotations()[1]) {
                if (a instanceof RequestParam p) rp = p;
            }
            assertNotNull(rp);
            assertEquals("false", rp.defaultValue());
        } catch (NoSuchMethodException e) {
            throw new RuntimeException(e);
        }
    }

    private PmpDtos.TaskReq taskReq() {
        return new PmpDtos.TaskReq(null, "9.9", "新任务", null, "TASK", "TODO", "MEDIUM",
                null, null, null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0);
    }

    private PmpDtos.EvmResult emptyEvm() {
        BigDecimal z = BigDecimal.ZERO;
        return new PmpDtos.EvmResult(
                z, z, z, z, z, z, BigDecimal.ONE, BigDecimal.ONE, z, z, z, z,
                "GREEN", "GREEN", List.of(), List.of());
    }


    @Test
    void high05StakeholderContactSubstringDoesNotGrantAccessButExactMatchDoes() throws Exception {
        PmpProject project = project(1, 10);
        when(projectMapper.selectList(any())).thenReturn(List.of());
        when(taskMapper.selectList(any())).thenReturn(List.of());
        when(riskMapper.selectList(any())).thenReturn(List.of());
        when(issueMapper.selectList(any())).thenReturn(List.of());
        when(changeRequestMapper.selectList(any())).thenReturn(List.of());
        when(timesheetMapper.selectList(any())).thenReturn(List.of());
        when(lessonMapper.selectList(any())).thenReturn(List.of());

        LoginUser li = new LoginUser(30, "li", "李四", 2, "staff", "员工", false, Set.of(), Set.of(1), "tok", 0L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(li, null, List.of()));

        PmpStakeholder substring = new PmpStakeholder();
        substring.setProjectId(1);
        substring.setName("刘某");
        substring.setContactInfo("liu@example.com");
        when(stakeholderMapper.selectList(any())).thenReturn(List.of(substring));

        BizException deniedRead = assertThrows(BizException.class,
                () -> guard.requireProjectReadAccess(project, li));
        assertEquals(ErrorCode.FORBIDDEN, deniedRead.getErrorCode());
        BizException deniedWrite = assertThrows(BizException.class,
                () -> guard.requireProjectWriteAccess(project, li));
        assertEquals(ErrorCode.FORBIDDEN, deniedWrite.getErrorCode());
        assertFalse(guard.accessibleProjectIds(li).contains(1));

        PmpStakeholder exactContact = new PmpStakeholder();
        exactContact.setProjectId(1);
        exactContact.setName("刘某");
        exactContact.setContactInfo("  li  ");
        when(stakeholderMapper.selectList(any())).thenReturn(List.of(exactContact));
        assertDoesNotThrow(() -> guard.requireProjectReadAccess(project, li));
        assertDoesNotThrow(() -> guard.requireProjectWriteAccess(project, li));
        assertTrue(guard.accessibleProjectIds(li).contains(1));

        PmpStakeholder exactName = new PmpStakeholder();
        exactName.setProjectId(1);
        exactName.setName(" 李四 ");
        exactName.setContactInfo("other");
        when(stakeholderMapper.selectList(any())).thenReturn(List.of(exactName));
        assertDoesNotThrow(() -> guard.requireProjectWriteAccess(project, li));

        assertTrue(java.lang.reflect.Modifier.isPublic(PmpAccessGuard.class.getModifiers()));
        Method ids = PmpAccessGuard.class.getMethod("accessibleProjectIds", LoginUser.class);
        Method write = PmpAccessGuard.class.getMethod("requireProjectWriteAccess", PmpProject.class, LoginUser.class);
        Method read = PmpAccessGuard.class.getMethod("requireProjectReadAccess", PmpProject.class, LoginUser.class);
        assertTrue(java.lang.reflect.Modifier.isPublic(ids.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isPublic(write.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isPublic(read.getModifiers()));
    }

    private void login(int id, String username, Set<Integer> warehouses) {
        LoginUser user = new LoginUser(id, username, username, 2, "staff", "员工", false, Set.of(), warehouses, "tok", 0L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    private void loginAdmin() {
        LoginUser admin = new LoginUser(1, "admin", "管理员", 1, "admin", "超级管理员", false, Set.of(), Set.of(), "tok", 0L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of()));
    }

    private PmpProject project(int id, int pmUserId) {
        PmpProject p = new PmpProject();
        p.setId(id);
        p.setCode("PRJ-" + id);
        p.setName("项目" + id);
        p.setPmUserId(pmUserId);
        p.setBudgetBac(BigDecimal.ZERO);
        return p;
    }

    private PmpErpLink link(int id, String type, int refId, String no) {
        PmpErpLink l = new PmpErpLink();
        l.setId(id);
        l.setProjectId(1);
        l.setLinkType(type);
        l.setRefOrderId(refId);
        l.setRefOrderNo(no);
        l.setAmount(BigDecimal.ZERO);
        return l;
    }

    private PmpChangeRequest submittedChange(int id, int projectId, int requesterId) {
        PmpChangeRequest cr = new PmpChangeRequest();
        cr.setId(id);
        cr.setProjectId(projectId);
        cr.setCrNo("CR-" + id);
        cr.setTitle("变更" + id);
        cr.setRequesterId(requesterId);
        cr.setCostImpactAmount(new BigDecimal("120.00"));
        cr.setScheduleImpactDays(0);
        cr.setStatus("SUBMITTED");
        return cr;
    }
}
