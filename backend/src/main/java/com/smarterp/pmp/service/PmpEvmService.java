package com.smarterp.pmp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smarterp.common.*;
import com.smarterp.entity.PurchaseOrder;
import com.smarterp.mapper.PurchaseOrderMapper;
import com.smarterp.mapper.SysUserMapper;
import com.smarterp.entity.SysUser;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * EVM 挣值管理与成本监控服务（接口 24~28）。
 */
@Service
@RequiredArgsConstructor
public class PmpEvmService {

    private static final Set<String> COST_TYPES = Set.of("LABOR", "MATERIAL", "OUTSOURCE", "OTHER");

    private final PmpProjectMapper projectMapper;
    private final PmpTaskMapper taskMapper;
    private final PmpTimesheetMapper timesheetMapper;
    private final PmpCostEntryMapper costEntryMapper;
    private final PmpErpLinkMapper erpLinkMapper;
    private final PmpEvmSnapshotMapper snapshotMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final SysUserMapper userMapper;
    private final PmpEvmCalculator evmCalculator;
    private final PmpAccessGuard accessGuard;

    public PmpDtos.EvmResult getProjectEvm(Integer projectId) {
        return getProjectEvm(projectId, LocalDate.now());
    }

    public PmpDtos.EvmResult getProjectEvm(Integer projectId, LocalDate asOfDate) {
        PmpProject project = requireProject(projectId);
        accessGuard.requireProjectReadAccess(project, accessGuard.me());

        List<PmpTask> tasks = taskMapper.selectList(
                new LambdaQueryWrapper<PmpTask>().eq(PmpTask::getProjectId, projectId));
        List<PmpTimesheet> timesheets = timesheetMapper.selectList(
                new LambdaQueryWrapper<PmpTimesheet>().eq(PmpTimesheet::getProjectId, projectId));
        List<PmpCostEntry> costEntries = costEntryMapper.selectList(
                new LambdaQueryWrapper<PmpCostEntry>().eq(PmpCostEntry::getProjectId, projectId));
        List<PmpEvmSnapshot> snapshots = snapshotMapper.selectList(
                new LambdaQueryWrapper<PmpEvmSnapshot>()
                        .eq(PmpEvmSnapshot::getProjectId, projectId)
                        .orderByAsc(PmpEvmSnapshot::getSnapshotDate));

        // 查询已关联的 ERP 采购单，并过滤状态为 INBOUND 的已入库单据
        List<PmpErpLink> purchaseLinks = erpLinkMapper.selectList(
                new LambdaQueryWrapper<PmpErpLink>()
                        .eq(PmpErpLink::getProjectId, projectId)
                        .eq(PmpErpLink::getLinkType, "PURCHASE"));

        List<PmpEvmCalculator.InboundPurchaseLink> inboundPurchases = new ArrayList<>();
        if (!purchaseLinks.isEmpty()) {
            Set<Integer> poIds = purchaseLinks.stream()
                    .map(PmpErpLink::getRefOrderId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<Integer, PurchaseOrder> poMap = poIds.isEmpty() ? Map.of() :
                    purchaseOrderMapper.selectBatchIds(poIds).stream()
                            .collect(Collectors.toMap(PurchaseOrder::getId, p -> p, (a, b) -> a));
            for (PmpErpLink link : purchaseLinks) {
                PurchaseOrder po = PmpMaps.get(poMap, link.getRefOrderId());
                if (po != null && "INBOUND".equalsIgnoreCase(po.getStatus())) {
                    BigDecimal amt = po.getTotalAmount() != null ? po.getTotalAmount() : link.getAmount();
                    String refNo = !V.blank(po.getOrderNo()) ? po.getOrderNo() : link.getRefOrderNo();
                    inboundPurchases.add(new PmpEvmCalculator.InboundPurchaseLink(refNo, amt));
                }
            }
        }

        return evmCalculator.calculate(
                project.getBudgetBac(),
                asOfDate,
                tasks,
                timesheets,
                costEntries,
                inboundPurchases,
                snapshots
        );
    }

    @Transactional
    public PmpEvmSnapshot saveSnapshot(Integer projectId) {
        requireProject(projectId);
        accessGuard.requireProjectManager(projectId);
        LocalDate today = LocalDate.now();
        PmpDtos.EvmResult evm = getProjectEvm(projectId, today);

        PmpEvmSnapshot existing = snapshotMapper.selectOne(
                new LambdaQueryWrapper<PmpEvmSnapshot>()
                        .eq(PmpEvmSnapshot::getProjectId, projectId)
                        .eq(PmpEvmSnapshot::getSnapshotDate, today));
        if (existing != null) {
            existing.setPv(evm.pv());
            existing.setEv(evm.ev());
            existing.setAc(evm.ac());
            existing.setBac(evm.bac());
            snapshotMapper.updateById(existing);
            return existing;
        }
        PmpEvmSnapshot snap = new PmpEvmSnapshot();
        snap.setProjectId(projectId);
        snap.setSnapshotDate(today);
        snap.setPv(evm.pv());
        snap.setEv(evm.ev());
        snap.setAc(evm.ac());
        snap.setBac(evm.bac());
        snapshotMapper.insert(snap);
        return snap;
    }

    public PageResult<Map<String, Object>> listCosts(
            Integer projectId, String costType, LocalDate startDate, LocalDate endDate, PageQuery q) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        q.normalize(20);
        LambdaQueryWrapper<PmpCostEntry> w = new LambdaQueryWrapper<PmpCostEntry>()
                .eq(PmpCostEntry::getProjectId, projectId)
                .eq(!V.blank(costType), PmpCostEntry::getCostType, costType)
                .ge(startDate != null, PmpCostEntry::getIncurredDate, startDate)
                .le(endDate != null, PmpCostEntry::getIncurredDate, endDate)
                .orderByDesc(PmpCostEntry::getIncurredDate)
                .orderByDesc(PmpCostEntry::getId);

        Page<PmpCostEntry> page = costEntryMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        List<PmpCostEntry> records = page.getRecords();

        Set<Integer> taskIds = records.stream().map(PmpCostEntry::getTaskId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> userIds = records.stream().map(PmpCostEntry::getOperatorId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, PmpTask> taskMap = taskIds.isEmpty() ? Map.of() :
                taskMapper.selectBatchIds(taskIds).stream().collect(Collectors.toMap(PmpTask::getId, t -> t, (a, b) -> a));
        Map<Integer, SysUser> userMap = userIds.isEmpty() ? Map.of() :
                userMapper.selectBatchIds(userIds).stream().collect(Collectors.toMap(SysUser::getId, u -> u, (a, b) -> a));

        List<Map<String, Object>> list = new ArrayList<>();
        for (PmpCostEntry ce : records) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", ce.getId());
            row.put("projectId", ce.getProjectId());
            row.put("taskId", ce.getTaskId());
            PmpTask t = ce.getTaskId() == null ? null : taskMap.get(ce.getTaskId());
            row.put("taskTitle", t == null ? null : t.getTitle());
            row.put("wbsCode", t == null ? null : t.getWbsCode());
            row.put("costType", ce.getCostType());
            row.put("amount", ce.getAmount());
            row.put("incurredDate", ce.getIncurredDate());
            row.put("refOrderNo", ce.getRefOrderNo());
            row.put("description", ce.getDescription());
            row.put("operatorId", ce.getOperatorId());
            SysUser u = ce.getOperatorId() == null ? null : userMap.get(ce.getOperatorId());
            row.put("operatorName", u == null ? null : u.getDisplayName());
            row.put("createdAt", ce.getCreatedAt());
            list.add(row);
        }
        return PageResult.of(list, page.getTotal(), q);
    }

    @Transactional
    public PmpCostEntry createCost(Integer projectId, PmpDtos.CostEntryReq req) {
        requireProject(projectId);
        accessGuard.requireProjectWriteAccess(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        if (req.amount() == null || req.amount().signum() <= 0) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "成本金额必须大于 0");
        }
        String type = V.req(req.costType(), "成本分类", 32).toUpperCase(Locale.ROOT);
        if (!COST_TYPES.contains(type)) {
            throw BizException.bad("无效的成本分类：" + type);
        }
        if (req.taskId() != null) {
            PmpTask task = taskMapper.selectById(req.taskId());
            if (task == null || !Objects.equals(task.getProjectId(), projectId)) {
                throw BizException.notFound("关联的 WBS 任务不存在或不属于该项目");
            }
        }
        PmpCostEntry entry = new PmpCostEntry();
        entry.setProjectId(projectId);
        entry.setTaskId(req.taskId());
        entry.setCostType(type);
        entry.setAmount(req.amount().setScale(2, RoundingMode.HALF_UP));
        entry.setIncurredDate(req.incurredDate() == null ? LocalDate.now() : req.incurredDate());
        entry.setRefOrderNo(V.opt(req.refOrderNo(), "凭证/单号", 64));
        entry.setDescription(V.opt(req.description(), "费用说明", 500));
        entry.setOperatorId(CurrentUser.id());
        costEntryMapper.insert(entry);
        return entry;
    }

    @Transactional
    public void deleteCost(Long id) {
        PmpCostEntry existing = costEntryMapper.selectById(id);
        if (existing == null) throw BizException.notFound("成本明细不存在");
        accessGuard.requireRecordOwnerOrProjectManager(
                existing.getProjectId(), existing.getOperatorId(), "仅本人、项目经理或管理员可删除该成本明细");
        costEntryMapper.deleteById(id);
    }

    private PmpProject requireProject(Integer projectId) {
        PmpProject p = projectMapper.selectById(projectId);
        if (p == null) throw BizException.notFound("项目不存在");
        return p;
    }
}
