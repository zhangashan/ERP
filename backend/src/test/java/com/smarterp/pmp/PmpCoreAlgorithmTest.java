package com.smarterp.pmp;

import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;
import com.smarterp.mapper.SysUserMapper;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.pmp.service.PmpAccessGuard;
import com.smarterp.pmp.service.PmpCpmCalculator;
import com.smarterp.pmp.service.PmpEvmCalculator;
import com.smarterp.pmp.service.PmpRaidService;
import com.smarterp.security.LoginUser;
import com.smarterp.service.AuditLogService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * PMP 核心算法与事务闭环单元测试：
 * 1. CPM 关键路径计算（ES/EF/LS/LF/Float=0 + FS/SS/lag + 依赖成环 40921 拦截）
 * 2. EVM 实时计算与 pmp_cost_entries / pmp_erp_links(PURCHASE) 按 ref_order_no 去重防双算 + S 曲线
 * 3. 5×5 风险概率-影响矩阵聚合
 * 4. CCB 审批通过同事务调整 budget_bac 并写 audit_logs + 非 SUBMITTED 状态 40923 拦截
 */
@ExtendWith(MockitoExtension.class)
class PmpCoreAlgorithmTest {

    private final PmpCpmCalculator cpmCalculator = new PmpCpmCalculator();
    private final PmpEvmCalculator evmCalculator = new PmpEvmCalculator();

    @Mock private PmpProjectMapper projectMapper;
    @Mock private PmpTaskMapper taskMapper;
    @Mock private PmpTimesheetMapper timesheetMapper;
    @Mock private PmpLessonLearnedMapper lessonMapper;
    @Mock private PmpStakeholderMapper stakeholderMapper;
    @Mock private PmpRiskMapper riskMapper;
    @Mock private PmpIssueMapper issueMapper;
    @Mock private PmpChangeRequestMapper changeRequestMapper;
    @Mock private SysUserMapper userMapper;
    @Mock private AuditLogService auditLogService;

    private PmpRaidService raidService;

    @BeforeEach
    void setUp() {
        raidService = new PmpRaidService(projectMapper, riskMapper, issueMapper, changeRequestMapper, userMapper, auditLogService, new PmpAccessGuard(projectMapper, taskMapper, riskMapper, issueMapper, changeRequestMapper, timesheetMapper, lessonMapper, stakeholderMapper));
        LoginUser admin = new LoginUser(1, "admin", "系统管理员", 1, "admin", "超级管理员", false, Set.of(), Set.of(), "tok", 0L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(admin, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void cpmCalculatesEsEfLsLfFloatAndCriticalPathWithFsAndSsLag() {
        // 构造含分支与 SS+5 滞后量的任务图：
        // T1(5d) ->FS-> T2(10d) ->FS-> T4(6d) ->FS-> M1(0d)  总长 = 21d (关键路径)
        // T1(5d) ->SS+2-> T3(4d) ->FS-> T4(6d)               ES(T3)=2, EF(T3)=6, LS(T3)=11, LF(T3)=15, Float=9 (非关键)
        PmpTask t1 = task(1, null, "1.1", "需求确认", "TASK", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5));
        PmpTask t2 = task(2, null, "1.2", "核心研发", "TASK", LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 15));
        PmpTask t3 = task(3, null, "1.3", "辅助文档", "TASK", LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 6));
        PmpTask t4 = task(4, null, "2.1", "联调验收", "TASK", LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 21));
        PmpTask m1 = task(5, null, "2.2", "终验里程碑", "MILESTONE", LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 21));

        List<PmpTaskDependency> deps = List.of(
                dep(1, 2, "FS", 0),
                dep(2, 4, "FS", 0),
                dep(1, 3, "SS", 2),
                dep(3, 4, "FS", 0),
                dep(4, 5, "FS", 0)
        );

        PmpDtos.CpmResult res = cpmCalculator.calculate(1, List.of(t1, t2, t3, t4, m1), deps);

        assertEquals(21, res.projectDurationDays());
        assertEquals(List.of(1, 2, 4, 5), res.criticalPathTaskIds());

        Map<Integer, PmpDtos.CpmNode> byId = new HashMap<>();
        for (PmpDtos.CpmNode n : res.nodes()) byId.put(n.taskId(), n);

        PmpDtos.CpmNode n1 = byId.get(1);
        assertEquals(0, n1.es()); assertEquals(5, n1.ef());
        assertEquals(0, n1.ls()); assertEquals(5, n1.lf());
        assertEquals(0, n1.totalFloat()); assertTrue(n1.isCritical());

        PmpDtos.CpmNode n3 = byId.get(3);
        assertEquals(2, n3.es()); assertEquals(6, n3.ef());
        assertEquals(11, n3.ls()); assertEquals(15, n3.lf());
        assertEquals(9, n3.totalFloat()); assertFalse(n3.isCritical());

        PmpDtos.CpmNode n5 = byId.get(5);
        assertEquals(0, n5.durationDays());
        assertEquals(21, n5.es()); assertEquals(21, n5.ef());
        assertEquals(0, n5.totalFloat()); assertTrue(n5.isCritical());
    }

    @Test
    void cpmDetectsCycleAndThrows40921() {
        PmpTask t1 = task(1, null, "1.1", "A", "TASK", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3));
        PmpTask t2 = task(2, null, "1.2", "B", "TASK", LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 6));
        PmpTask t3 = task(3, null, "1.3", "C", "TASK", LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9));

        List<PmpTaskDependency> cyclicDeps = List.of(
                dep(1, 2, "FS", 0),
                dep(2, 3, "FS", 0),
                dep(3, 1, "FS", 0)
        );

        BizException ex = assertThrows(BizException.class,
                () -> cpmCalculator.calculate(1, List.of(t1, t2, t3), cyclicDeps));
        assertEquals(ErrorCode.PMP_CYCLE_DEPENDENCY, ex.getErrorCode());
        assertEquals(40921, ex.getErrorCode().getCode());

        // 新增前环检测同样拦截
        BizException ex2 = assertThrows(BizException.class,
                () -> cpmCalculator.validateNoCycle(List.of(1, 2, 3), cyclicDeps));
        assertEquals(40921, ex2.getErrorCode().getCode());
    }

    @Test
    void evmDeduplicatesInboundPurchaseByRefOrderNoAndBuildsSCurve() {
        // 计划任务：T1(PV=50000, 100%, 已过期), T2(PV=50000, 60%, 跨当日 5/10 天 => PV线性=25000)
        PmpTask t1 = task(1, null, "1.1", "备料", "TASK", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));
        t1.setPlannedValuePv(new BigDecimal("50000.00"));
        t1.setProgressPct(new BigDecimal("100.00"));

        PmpTask t2 = task(2, null, "1.2", "组装", "TASK", LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 20));
        t2.setPlannedValuePv(new BigDecimal("50000.00"));
        t2.setProgressPct(new BigDecimal("60.00"));

        // 人工工时：10h * 200 = 2000
        PmpTimesheet ts = new PmpTimesheet();
        ts.setHours(new BigDecimal("10.00"));
        ts.setHourlyRate(new BigDecimal("200.00"));

        // 成本明细：PO-001 (30000) + 外包 (5000)
        PmpCostEntry c1 = new PmpCostEntry();
        c1.setCostType("MATERIAL");
        c1.setAmount(new BigDecimal("30000.00"));
        c1.setRefOrderNo("PO-001");

        PmpCostEntry c2 = new PmpCostEntry();
        c2.setCostType("OUTSOURCE");
        c2.setAmount(new BigDecimal("5000.00"));
        c2.setRefOrderNo("OUT-001");

        // 关联已入库 ERP 采购单：PO-001 (重复，必须去重不双算!) + PO-002 (15000，未录入 cost_entries，必须计入 MATERIAL & AC!)
        List<PmpEvmCalculator.InboundPurchaseLink> inbound = List.of(
                new PmpEvmCalculator.InboundPurchaseLink("po-001 ", new BigDecimal("30000.00")),
                new PmpEvmCalculator.InboundPurchaseLink("PO-002", new BigDecimal("15000.00"))
        );

        // 历史快照
        PmpEvmSnapshot snap1 = new PmpEvmSnapshot();
        snap1.setSnapshotDate(LocalDate.of(2026, 12, 10));
        snap1.setPv(new BigDecimal("50000.00"));
        snap1.setEv(new BigDecimal("48000.00"));
        snap1.setAc(new BigDecimal("32000.00"));
        snap1.setBac(new BigDecimal("100000.00"));

        LocalDate asOf = LocalDate.of(2026, 12, 15); // T2 第 5 天 / 共 10 天 => PV = 50000 + 25000 = 75000
        PmpDtos.EvmResult res = evmCalculator.calculate(
                new BigDecimal("100000.00"), asOf,
                List.of(t1, t2), List.of(ts), List.of(c1, c2), inbound, List.of(snap1)
        );

        // PV = 75000, EV = 50000 + 30000 = 80000, AC = 2000(LABOR) + 30000(PO-001) + 5000(OUT) + 15000(PO-002) = 52000
        assertEquals(new BigDecimal("75000.00"), res.pv());
        assertEquals(new BigDecimal("80000.00"), res.ev());
        assertEquals(new BigDecimal("52000.00"), res.ac()); // 若未去重则会错算成 82000!
        assertEquals(new BigDecimal("5000.00"), res.sv());
        assertEquals(new BigDecimal("28000.00"), res.cv());
        assertEquals(new BigDecimal("1.07"), res.spi());
        assertEquals(new BigDecimal("1.54"), res.cpi());
        assertEquals("GREEN", res.scheduleStatus());
        assertEquals("GREEN", res.costStatus());

        // 核对成本构成 MATERIAL = 30000 + 15000 = 45000
        BigDecimal materialAmt = res.costBreakdown().stream()
                .filter(b -> "MATERIAL".equals(b.costType()))
                .findFirst().orElseThrow().amount();
        assertEquals(new BigDecimal("45000.00"), materialAmt);

        // 核对 S 曲线按时间升序包含历史点 + 当日实时点
        assertEquals(2, res.sCurve().size());
        assertEquals(LocalDate.of(2026, 12, 10), res.sCurve().get(0).snapshotDate());
        assertEquals(asOf, res.sCurve().get(1).snapshotDate());
        assertEquals(new BigDecimal("52000.00"), res.sCurve().get(1).ac());
    }

    @Test
    void riskMatrixAggregates5x5CellsAndRiskLevelsCorrectly() {
        PmpRisk r1 = risk(1, "RSK-001", 4, 5); // score 20 HIGH
        PmpRisk r2 = risk(2, "RSK-002", 4, 5); // score 20 HIGH (同格累加)
        PmpRisk r3 = risk(3, "RSK-003", 3, 3); // score 9  MEDIUM
        PmpRisk r4 = risk(4, "RSK-004", 1, 2); // score 2  LOW

        Map<String, Object> matrix = raidService.buildRiskMatrix(1, List.of(r1, r2, r3, r4));
        assertEquals(4, matrix.get("totalRisks"));
        assertEquals(2, matrix.get("highCount"));
        assertEquals(1, matrix.get("mediumCount"));
        assertEquals(1, matrix.get("lowCount"));

        @SuppressWarnings("unchecked")
        List<PmpDtos.RiskMatrixCell> cells = (List<PmpDtos.RiskMatrixCell>) matrix.get("cells");
        assertEquals(25, cells.size());

        PmpDtos.RiskMatrixCell cell45 = cells.stream()
                .filter(c -> c.probability() == 4 && c.impact() == 5).findFirst().orElseThrow();
        assertEquals(20, cell45.score());
        assertEquals(2, cell45.count());
        assertEquals("HIGH", cell45.level());
        assertEquals(List.of(1, 2), cell45.riskIds());

        PmpDtos.RiskMatrixCell cell33 = cells.stream()
                .filter(c -> c.probability() == 3 && c.impact() == 3).findFirst().orElseThrow();
        assertEquals(9, cell33.score());
        assertEquals(1, cell33.count());
        assertEquals("MEDIUM", cell33.level());
    }

    @Test
    void ccbApproveUpdatesBudgetBacAndWritesAuditLogInSameTransaction() {
        PmpChangeRequest cr = new PmpChangeRequest();
        cr.setId(10);
        cr.setProjectId(1);
        cr.setCrNo("CR-202612280001");
        cr.setTitle("增配防护罩");
        cr.setScheduleImpactDays(3);
        cr.setCostImpactAmount(new BigDecimal("12000.00"));
        cr.setStatus("SUBMITTED");

        PmpProject proj = new PmpProject();
        proj.setId(1);
        proj.setCode("PRJ-2026-001");
        proj.setBudgetBac(new BigDecimal("180000.00"));
        proj.setPlannedEndDate(LocalDate.of(2027, 1, 31));

        when(changeRequestMapper.selectByIdForUpdate(10)).thenReturn(cr);
        when(projectMapper.selectByIdForUpdate(1)).thenReturn(proj);

        Map<String, Object> res = raidService.reviewChangeRequest(
                10, new PmpDtos.ChangeReviewReq("APPROVED", "CCB批准追加预算", true, true));

        assertEquals("APPROVED", cr.getStatus());
        assertEquals(1, cr.getApproverId());
        assertNotNull(cr.getApprovedAt());
        assertEquals(true, res.get("bacAdjusted"));
        assertEquals(new BigDecimal("192000.00"), res.get("afterBac"));
        assertEquals(new BigDecimal("192000.00"), proj.getBudgetBac());
        assertEquals(LocalDate.of(2027, 2, 3), proj.getPlannedEndDate());

        verify(changeRequestMapper, times(1)).updateById(cr);
        verify(projectMapper, times(1)).updateById(proj);

        ArgumentCaptor<String> summaryCap = ArgumentCaptor.forClass(String.class);
        verify(auditLogService, times(1)).record(eq("PMP"), eq("CCB_APPROVE"), eq("10"), summaryCap.capture());
        assertTrue(summaryCap.getValue().contains("180000.00 -> 192000.00"));

        // 重复审批必须抛 40923
        BizException dupEx = assertThrows(BizException.class,
                () -> raidService.reviewChangeRequest(10, new PmpDtos.ChangeReviewReq("APPROVED", "重复", true, false)));
        assertEquals(40923, dupEx.getErrorCode().getCode());
    }

    private PmpTask task(int id, Integer parentId, String wbs, String title, String type, LocalDate s, LocalDate e) {
        PmpTask t = new PmpTask();
        t.setId(id);
        t.setProjectId(1);
        t.setParentId(parentId);
        t.setWbsCode(wbs);
        t.setTitle(title);
        t.setTaskType(type);
        t.setPlannedStart(s);
        t.setPlannedEnd(e);
        return t;
    }

    private PmpTaskDependency dep(int pred, int succ, String type, int lag) {
        PmpTaskDependency d = new PmpTaskDependency();
        d.setProjectId(1);
        d.setPredecessorTaskId(pred);
        d.setSuccessorTaskId(succ);
        d.setDepType(type);
        d.setLagDays(lag);
        return d;
    }

    private PmpRisk risk(int id, String code, int prob, int impact) {
        PmpRisk r = new PmpRisk();
        r.setId(id);
        r.setProjectId(1);
        r.setCode(code);
        r.setTitle("风险 " + code);
        r.setCategory("SUPPLY_CHAIN");
        r.setProbability(prob);
        r.setImpact(impact);
        r.setScore(prob * impact);
        r.setStatus("OPEN");
        return r;
    }
}
