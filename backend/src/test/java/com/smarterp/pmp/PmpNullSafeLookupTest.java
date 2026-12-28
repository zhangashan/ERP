package com.smarterp.pmp;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smarterp.common.Db;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.mapper.*;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.pmp.service.*;
import com.smarterp.security.LoginUser;
import com.smarterp.service.AuditLogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 回归：可空外键（customerId / assigneeId / ownerId / requesterId / approverId）
 * 在名称映射为空的不可变 Map（Map.of()）上查询时不得抛 NullPointerException。
 */
@ExtendWith(MockitoExtension.class)
class PmpNullSafeLookupTest {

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

    @Mock private PmpRiskMapper riskMapper;
    @Mock private PmpIssueMapper issueMapper;
    @Mock private PmpChangeRequestMapper changeRequestMapper;
    @Mock private PmpLessonLearnedMapper lessonMapper;

    @BeforeEach
    void loginAdmin() {
        LoginUser admin = new LoginUser(1, "admin", "admin", 1, "admin", "admin", false, Set.of(), Set.of(), "tok", 0L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of()));
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getProjectDetailWithoutCustomerDoesNotThrowAndCustomerNameIsNull() {
        PmpProject p = project(7, null, 1);
        when(projectMapper.selectById(7)).thenReturn(p);
        when(userMapper.selectBatchIds(any())).thenReturn(List.of());
        when(stakeholderMapper.selectCount(any())).thenReturn(0L);
        when(evmService.getProjectEvm(7)).thenReturn(emptyEvm());
        when(erpLinkMapper.selectList(any())).thenReturn(List.of());

        PmpProjectService service = projectService();
        Map<String, Object> detail = assertDoesNotThrow(() -> service.getProjectDetail(7));

        assertNull(detail.get("customerId"));
        assertNull(detail.get("customerName"));
        assertEquals("PRJ-NO-CUSTOMER", detail.get("code"));
    }

    @Test
    void listProjectsWhenEveryRowHasNullCustomerDoesNotThrow() {
        PmpProject p = project(8, null, null);
        when(projectMapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<PmpProject> page = inv.getArgument(0);
            page.setRecords(List.of(p));
            page.setTotal(1);
            return page;
        });
        when(projectMapper.selectList(any())).thenReturn(List.of(p));

        PageResult<Map<String, Object>> result = assertDoesNotThrow(
                () -> projectService().listProjects(null, null, null, null, null, new PageQuery()));

        assertEquals(1, result.list().size());
        assertNull(result.list().get(0).get("customerName"));
        assertNull(result.list().get(0).get("pmUserName"));
    }

    @Test
    void listTasksWhenAllAssigneesAreNullDoesNotThrow() {
        when(projectMapper.selectById(1)).thenReturn(project(1, null, 1));
        PmpTask task = new PmpTask();
        task.setId(21);
        task.setProjectId(1);
        task.setWbsCode("1");
        task.setTitle("未分配任务");
        task.setStatus("TODO");
        task.setAssigneeId(null);
        when(taskMapper.selectList(any())).thenReturn(List.of(task));
        when(depMapper.selectList(any())).thenReturn(List.of());

        PmpTaskService service = new PmpTaskService(
                projectMapper, taskMapper, depMapper, timesheetMapper, userMapper, new PmpCpmCalculator(), new PmpAccessGuard(projectMapper, taskMapper, riskMapper, issueMapper, changeRequestMapper, timesheetMapper, lessonMapper, stakeholderMapper));

        Map<String, Object> tree = assertDoesNotThrow(
                () -> service.listTasks(1, "TREE", null, null, null, null));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes = (List<Map<String, Object>>) tree.get("list");
        assertEquals(1, nodes.size());
        assertNull(nodes.get(0).get("assigneeName"));

        Map<String, Object> flat = assertDoesNotThrow(
                () -> service.listTasks(1, "FLAT", null, null, null, null));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> flatNodes = (List<Map<String, Object>>) flat.get("list");
        assertNull(flatNodes.get(0).get("assigneeName"));
    }

    @Test
    void raidListsWithNullOwnersAndApproversDoNotThrow() {
        when(projectMapper.selectById(1)).thenReturn(project(1, null, 1));

        PmpRisk risk = new PmpRisk();
        risk.setId(1);
        risk.setProjectId(1);
        risk.setCode("RSK-NULL");
        risk.setTitle("无责任人风险");
        risk.setProbability(2);
        risk.setImpact(2);
        risk.setScore(4);
        risk.setOwnerId(null);
        when(riskMapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<PmpRisk> page = inv.getArgument(0);
            page.setRecords(List.of(risk));
            page.setTotal(1);
            return page;
        });

        PmpIssue issue = new PmpIssue();
        issue.setId(2);
        issue.setProjectId(1);
        issue.setCode("ISS-NULL");
        issue.setTitle("无责任人问题");
        issue.setOwnerId(null);
        when(issueMapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<PmpIssue> page = inv.getArgument(0);
            page.setRecords(List.of(issue));
            page.setTotal(1);
            return page;
        });

        PmpChangeRequest cr = new PmpChangeRequest();
        cr.setId(3);
        cr.setProjectId(1);
        cr.setCrNo("CR-NULL");
        cr.setTitle("无申请人变更");
        cr.setRequesterId(null);
        cr.setApproverId(null);
        cr.setStatus("DRAFT");
        when(changeRequestMapper.selectPage(any(), any())).thenAnswer(inv -> {
            Page<PmpChangeRequest> page = inv.getArgument(0);
            page.setRecords(List.of(cr));
            page.setTotal(1);
            return page;
        });

        PmpRaidService raid = new PmpRaidService(
                projectMapper, riskMapper, issueMapper, changeRequestMapper, userMapper, auditLogService, new PmpAccessGuard(projectMapper, taskMapper, riskMapper, issueMapper, changeRequestMapper, timesheetMapper, lessonMapper, stakeholderMapper));

        PageResult<Map<String, Object>> risks = assertDoesNotThrow(
                () -> raid.listRisks(1, null, null, null, null, null, new PageQuery()));
        assertNull(risks.list().get(0).get("ownerName"));

        PageResult<Map<String, Object>> issues = assertDoesNotThrow(
                () -> raid.listIssues(1, null, null, null, new PageQuery()));
        assertNull(issues.list().get(0).get("ownerName"));

        PageResult<Map<String, Object>> changes = assertDoesNotThrow(
                () -> raid.listChanges(1, null, new PageQuery()));
        assertNull(changes.list().get(0).get("requesterName"));
        assertNull(changes.list().get(0).get("approverName"));
    }

    private PmpProjectService projectService() {
        return new PmpProjectService(
                projectMapper, stakeholderMapper, erpLinkMapper,
                purchaseOrderMapper, assemblyOrderMapper, salesOrderMapper,
                userMapper, db, evmService, auditLogService, new PmpAccessGuard(projectMapper, taskMapper, riskMapper, issueMapper, changeRequestMapper, timesheetMapper, lessonMapper, stakeholderMapper));
    }

    private PmpProject project(int id, Integer customerId, Integer pmUserId) {
        PmpProject p = new PmpProject();
        p.setId(id);
        p.setCode(id == 7 ? "PRJ-NO-CUSTOMER" : "PRJ-" + id);
        p.setName("无客户项目");
        p.setCustomerId(customerId);
        p.setPmUserId(pmUserId);
        p.setPhase("INITIATING");
        p.setHealth("GREEN");
        p.setBudgetBac(BigDecimal.ZERO);
        p.setProgressPct(BigDecimal.ZERO);
        return p;
    }

    private PmpDtos.EvmResult emptyEvm() {
        BigDecimal z = BigDecimal.ZERO;
        return new PmpDtos.EvmResult(
                z, z, z, z, z, z, BigDecimal.ONE, BigDecimal.ONE, z, z, z, z,
                "GREEN", "GREEN", List.of(), List.of());
    }
}
