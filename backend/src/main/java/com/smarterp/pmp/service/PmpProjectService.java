package com.smarterp.pmp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smarterp.common.*;
import com.smarterp.entity.*;
import com.smarterp.mapper.*;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import com.smarterp.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 项目主表、干系人登记册、ERP 单据联动服务（接口 1~12）。
 */
@Service
@RequiredArgsConstructor
public class PmpProjectService {

    private static final Set<String> PHASES = Set.of("INITIATING", "PLANNING", "EXECUTING", "MONITORING", "CLOSING", "CLOSED", "ON_HOLD");
    private static final Set<String> HEALTHS = Set.of("GREEN", "YELLOW", "RED");
    private static final Set<String> LEVELS = Set.of("HIGH", "LOW");
    private static final Set<String> ENGAGEMENTS = Set.of("UNAWARE", "RESISTANT", "NEUTRAL", "SUPPORTIVE", "LEADING");
    private static final Set<String> LINK_TYPES = Set.of("PURCHASE", "ASSEMBLY", "SALE");

    private final PmpProjectMapper projectMapper;
    private final PmpStakeholderMapper stakeholderMapper;
    private final PmpErpLinkMapper erpLinkMapper;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final AssemblyOrderMapper assemblyOrderMapper;
    private final SalesOrderMapper salesOrderMapper;
    private final SysUserMapper userMapper;
    private final Db db;
    private final PmpEvmService evmService;
    private final AuditLogService auditLogService;
    private final PmpAccessGuard accessGuard;

    // ==================== 1~5 项目主表 CRUD ====================

    public PageResult<Map<String, Object>> listProjects(
            String keyword, String phase, String health, Integer pmUserId, Integer customerId, PageQuery q) {
        q.normalize(20);
        Set<Integer> accessible = accessGuard.accessibleProjectIds(accessGuard.me());
        LambdaQueryWrapper<PmpProject> w = new LambdaQueryWrapper<PmpProject>()
                .and(!V.blank(keyword), qw -> qw.like(PmpProject::getCode, keyword.trim())
                        .or().like(PmpProject::getName, keyword.trim()))
                .eq(!V.blank(phase), PmpProject::getPhase, phase)
                .eq(!V.blank(health), PmpProject::getHealth, health)
                .eq(pmUserId != null, PmpProject::getPmUserId, pmUserId)
                .eq(customerId != null, PmpProject::getCustomerId, customerId)
                .orderByDesc(PmpProject::getId);
        applyProjectScope(w, accessible);

        Page<PmpProject> page = projectMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        List<PmpProject> records = page.getRecords();

        // 组合汇总（全量或筛选后，按全量项目统计以支撑顶部 KPI 卡）
        LambdaQueryWrapper<PmpProject> summaryScope = new LambdaQueryWrapper<>();
        applyProjectScope(summaryScope, accessible);
        List<PmpProject> all = projectMapper.selectList(summaryScope);
        long executingCount = all.stream().filter(p -> "EXECUTING".equals(p.getPhase())).count();
        long greenCount = all.stream().filter(p -> "GREEN".equals(p.getHealth())).count();
        long yellowCount = all.stream().filter(p -> "YELLOW".equals(p.getHealth())).count();
        long redCount = all.stream().filter(p -> "RED".equals(p.getHealth())).count();
        BigDecimal totalBac = all.stream()
                .map(p -> p.getBudgetBac() == null ? BigDecimal.ZERO : p.getBudgetBac())
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalProjects", all.size());
        summary.put("executingCount", executingCount);
        summary.put("greenCount", greenCount);
        summary.put("yellowCount", yellowCount);
        summary.put("redCount", redCount);
        summary.put("totalBudgetBac", totalBac);

        Map<Integer, String> userNames = loadUserNames(records.stream().map(PmpProject::getPmUserId).collect(Collectors.toSet()));
        Map<Integer, String> customerNames = loadCustomerNames(records.stream().map(PmpProject::getCustomerId).collect(Collectors.toSet()));

        List<Map<String, Object>> list = records.stream()
                .map(p -> toProjectMap(p, PmpMaps.get(userNames, p.getPmUserId()), PmpMaps.get(customerNames, p.getCustomerId())))
                .toList();

        return PageResult.of(list, page.getTotal(), q).withSummary(summary);
    }

    public Map<String, Object> getProjectDetail(Integer id) {
        PmpProject p = requireProject(id);
        accessGuard.requireProjectReadAccess(p, accessGuard.me());
        Map<Integer, String> userNames = loadUserNames(p.getPmUserId() == null ? Set.of() : Set.of(p.getPmUserId()));
        Map<Integer, String> customerNames = p.getCustomerId() == null ? Map.of() : loadCustomerNames(Set.of(p.getCustomerId()));

        Map<String, Object> detail = toProjectMap(p, PmpMaps.get(userNames, p.getPmUserId()), PmpMaps.get(customerNames, p.getCustomerId()));

        long stakeholderCount = stakeholderMapper.selectCount(
                new LambdaQueryWrapper<PmpStakeholder>().eq(PmpStakeholder::getProjectId, id));
        detail.put("stakeholderCount", stakeholderCount);

        PmpDtos.EvmResult evm = evmService.getProjectEvm(id);
        Map<String, Object> evmSummary = new LinkedHashMap<>();
        evmSummary.put("bac", evm.bac());
        evmSummary.put("pv", evm.pv());
        evmSummary.put("ev", evm.ev());
        evmSummary.put("ac", evm.ac());
        evmSummary.put("sv", evm.sv());
        evmSummary.put("cv", evm.cv());
        evmSummary.put("spi", evm.spi());
        evmSummary.put("cpi", evm.cpi());
        evmSummary.put("eac", evm.eac());
        evmSummary.put("etc", evm.etc());
        evmSummary.put("vac", evm.vac());
        evmSummary.put("tcpi", evm.tcpi());
        evmSummary.put("scheduleStatus", evm.scheduleStatus());
        evmSummary.put("costStatus", evm.costStatus());
        detail.put("evmSummary", evmSummary);

        Map<String, Object> erpLinks = listErpLinks(id, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> linksList = (List<Map<String, Object>>) erpLinks.get("list");
        Map<String, Object> erpSummary = new LinkedHashMap<>();
        erpSummary.put("totalCount", linksList.size());
        erpSummary.put("purchaseCount", linksList.stream().filter(m -> "PURCHASE".equals(m.get("linkType"))).count());
        erpSummary.put("assemblyCount", linksList.stream().filter(m -> "ASSEMBLY".equals(m.get("linkType"))).count());
        erpSummary.put("saleCount", linksList.stream().filter(m -> "SALE".equals(m.get("linkType"))).count());
        erpSummary.put("inboundPurchaseTotal", erpLinks.get("inboundPurchaseTotal"));
        detail.put("erpLinkSummary", erpSummary);
        return detail;
    }

    @Transactional
    public PmpProject createProject(PmpDtos.ProjectReq req) {
        if (req == null) throw BizException.bad("请求体不能为空");
        String code = V.req(req.code(), "项目编号", 64);
        String name = V.req(req.name(), "项目名称", 128);
        Long dup = projectMapper.selectCount(new LambdaQueryWrapper<PmpProject>().eq(PmpProject::getCode, code));
        if (dup != null && dup > 0) throw BizException.dup("项目编号已存在：" + code);

        String phase = V.blank(req.phase()) ? "INITIATING" : req.phase().toUpperCase(Locale.ROOT);
        if (!PHASES.contains(phase)) throw BizException.bad("无效的项目阶段：" + phase);
        String health = V.blank(req.health()) ? "GREEN" : req.health().toUpperCase(Locale.ROOT);
        if (!HEALTHS.contains(health)) throw BizException.bad("无效的健康状态：" + health);

        BigDecimal bac = req.budgetBac() == null ? BigDecimal.ZERO : req.budgetBac();
        if (bac.signum() < 0) throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "完工预算 BAC 不能为负数");
        BigDecimal pct = req.progressPct() == null ? BigDecimal.ZERO : req.progressPct();
        if (pct.compareTo(BigDecimal.ZERO) < 0 || pct.compareTo(new BigDecimal("100")) > 0) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "项目进度必须在 0~100 之间");
        }

        PmpProject p = new PmpProject();
        p.setCode(code);
        p.setName(name);
        p.setCustomerId(req.customerId());
        p.setPmUserId(req.pmUserId() != null ? req.pmUserId() : CurrentUser.id());
        p.setSponsorName(V.opt(req.sponsorName(), "发起人", 64));
        p.setCharterSummary(req.charterSummary());
        p.setScopeStatement(req.scopeStatement());
        p.setPhase(phase);
        p.setHealth(health);
        p.setPlannedStartDate(req.plannedStartDate());
        p.setPlannedEndDate(req.plannedEndDate());
        p.setActualStartDate(req.actualStartDate());
        p.setActualEndDate(req.actualEndDate());
        p.setBudgetBac(bac.setScale(2, RoundingMode.HALF_UP));
        p.setProgressPct(pct.setScale(2, RoundingMode.HALF_UP));
        projectMapper.insert(p);

        auditLogService.record("PMP", "PROJECT_CREATE", String.valueOf(p.getId()), "创建项目 " + code + " - " + name);
        return p;
    }

    @Transactional
    public PmpProject updateProject(Integer id, PmpDtos.ProjectReq req) {
        PmpProject p = requireProject(id);
        accessGuard.requireProjectManager(p);
        if (req == null) throw BizException.bad("请求体不能为空");
        if (!V.blank(req.code()) && !req.code().trim().equals(p.getCode())) {
            String newCode = V.req(req.code(), "项目编号", 64);
            Long dup = projectMapper.selectCount(new LambdaQueryWrapper<PmpProject>()
                    .eq(PmpProject::getCode, newCode).ne(PmpProject::getId, id));
            if (dup != null && dup > 0) throw BizException.dup("项目编号已存在：" + newCode);
            p.setCode(newCode);
        }
        if (!V.blank(req.name())) p.setName(V.req(req.name(), "项目名称", 128));
        if (req.customerId() != null) p.setCustomerId(req.customerId());
        if (req.pmUserId() != null) p.setPmUserId(req.pmUserId());
        if (req.sponsorName() != null) p.setSponsorName(V.opt(req.sponsorName(), "发起人", 64));
        if (req.charterSummary() != null) p.setCharterSummary(req.charterSummary());
        if (req.scopeStatement() != null) p.setScopeStatement(req.scopeStatement());
        if (!V.blank(req.phase())) {
            String phase = req.phase().toUpperCase(Locale.ROOT);
            if (!PHASES.contains(phase)) throw BizException.bad("无效的项目阶段：" + phase);
            p.setPhase(phase);
        }
        if (!V.blank(req.health())) {
            String health = req.health().toUpperCase(Locale.ROOT);
            if (!HEALTHS.contains(health)) throw BizException.bad("无效的健康状态：" + health);
            p.setHealth(health);
        }
        if (req.plannedStartDate() != null) p.setPlannedStartDate(req.plannedStartDate());
        if (req.plannedEndDate() != null) p.setPlannedEndDate(req.plannedEndDate());
        if (req.actualStartDate() != null) p.setActualStartDate(req.actualStartDate());
        if (req.actualEndDate() != null) p.setActualEndDate(req.actualEndDate());
        if (req.budgetBac() != null) {
            if (req.budgetBac().signum() < 0) throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "完工预算 BAC 不能为负数");
            p.setBudgetBac(req.budgetBac().setScale(2, RoundingMode.HALF_UP));
        }
        if (req.progressPct() != null) {
            if (req.progressPct().compareTo(BigDecimal.ZERO) < 0 || req.progressPct().compareTo(new BigDecimal("100")) > 0) {
                throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "项目进度必须在 0~100 之间");
            }
            p.setProgressPct(req.progressPct().setScale(2, RoundingMode.HALF_UP));
        }
        projectMapper.updateById(p);
        auditLogService.record("PMP", "PROJECT_UPDATE", String.valueOf(p.getId()), "更新项目 " + p.getCode());
        return p;
    }

    @Transactional
    public void deleteProject(Integer id) {
        PmpProject p = requireProject(id);
        accessGuard.requireProjectManager(p);
        projectMapper.deleteById(id); // 外键 ON DELETE CASCADE 自动级联清理子表
        auditLogService.record("PMP", "PROJECT_DELETE", String.valueOf(id), "删除项目 " + p.getCode() + " - " + p.getName());
    }

    // ==================== 6~9 干系人登记册 ====================

    public Map<String, Object> listStakeholders(Integer projectId) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        List<PmpStakeholder> list = stakeholderMapper.selectList(
                new LambdaQueryWrapper<PmpStakeholder>()
                        .eq(PmpStakeholder::getProjectId, projectId)
                        .orderByAsc(PmpStakeholder::getId));

        long manageClosely = 0, keepSatisfied = 0, keepInformed = 0, monitor = 0;
        for (PmpStakeholder s : list) {
            boolean hp = "HIGH".equalsIgnoreCase(s.getPowerLevel());
            boolean hi = "HIGH".equalsIgnoreCase(s.getInterestLevel());
            if (hp && hi) manageClosely++;
            else if (hp) keepSatisfied++;
            else if (hi) keepInformed++;
            else monitor++;
        }
        Map<String, Object> quadrants = new LinkedHashMap<>();
        quadrants.put("manageClosely", manageClosely);
        quadrants.put("keepSatisfied", keepSatisfied);
        quadrants.put("keepInformed", keepInformed);
        quadrants.put("monitor", monitor);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("list", list);
        res.put("quadrants", quadrants);
        return res;
    }

    @Transactional
    public PmpStakeholder createStakeholder(Integer projectId, PmpDtos.StakeholderReq req) {
        requireProject(projectId);
        accessGuard.requireProjectManager(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        PmpStakeholder s = new PmpStakeholder();
        s.setProjectId(projectId);
        applyStakeholderFields(s, req, true);
        stakeholderMapper.insert(s);
        return s;
    }

    @Transactional
    public PmpStakeholder updateStakeholder(Integer id, PmpDtos.StakeholderReq req) {
        PmpStakeholder s = stakeholderMapper.selectById(id);
        if (s == null) throw BizException.notFound("干系人不存在");
        accessGuard.requireProjectManager(s.getProjectId());
        if (req == null) throw BizException.bad("请求体不能为空");
        applyStakeholderFields(s, req, false);
        stakeholderMapper.updateById(s);
        return s;
    }

    @Transactional
    public void deleteStakeholder(Integer id) {
        PmpStakeholder s = stakeholderMapper.selectById(id);
        if (s == null) throw BizException.notFound("干系人不存在");
        accessGuard.requireProjectManager(s.getProjectId());
        stakeholderMapper.deleteById(id);
    }

    private void applyStakeholderFields(PmpStakeholder s, PmpDtos.StakeholderReq req, boolean isCreate) {
        if (isCreate || !V.blank(req.name())) s.setName(V.req(req.name(), "干系人姓名", 64));
        if (req.roleTitle() != null) s.setRoleTitle(V.opt(req.roleTitle(), "职务/角色", 64));
        if (req.organization() != null) s.setOrganization(V.opt(req.organization(), "所属组织", 128));
        if (!V.blank(req.powerLevel())) {
            String p = req.powerLevel().toUpperCase(Locale.ROOT);
            if (!LEVELS.contains(p)) throw BizException.bad("无效的权力等级：" + p);
            s.setPowerLevel(p);
        } else if (isCreate) {
            s.setPowerLevel("LOW");
        }
        if (!V.blank(req.interestLevel())) {
            String i = req.interestLevel().toUpperCase(Locale.ROOT);
            if (!LEVELS.contains(i)) throw BizException.bad("无效的利益等级：" + i);
            s.setInterestLevel(i);
        } else if (isCreate) {
            s.setInterestLevel("LOW");
        }
        if (!V.blank(req.engagementLevel())) {
            String e = req.engagementLevel().toUpperCase(Locale.ROOT);
            if (!ENGAGEMENTS.contains(e)) throw BizException.bad("无效的参与等级：" + e);
            s.setEngagementLevel(e);
        } else if (isCreate) {
            s.setEngagementLevel("NEUTRAL");
        }
        if (req.communicationPlan() != null) s.setCommunicationPlan(V.opt(req.communicationPlan(), "沟通计划", 500));
        if (req.contactInfo() != null) s.setContactInfo(V.opt(req.contactInfo(), "联系方式", 128));
    }

    // ==================== 10~12 ERP 单据联动 ====================

    public Map<String, Object> listErpLinks(Integer projectId, String linkType) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        List<PmpErpLink> links = erpLinkMapper.selectList(
                new LambdaQueryWrapper<PmpErpLink>()
                        .eq(PmpErpLink::getProjectId, projectId)
                        .eq(!V.blank(linkType), PmpErpLink::getLinkType, linkType)
                        .orderByDesc(PmpErpLink::getId));

        Set<Integer> poIds = new HashSet<>(), aoIds = new HashSet<>(), soIds = new HashSet<>();
        for (PmpErpLink l : links) {
            if ("PURCHASE".equals(l.getLinkType())) poIds.add(l.getRefOrderId());
            else if ("ASSEMBLY".equals(l.getLinkType())) aoIds.add(l.getRefOrderId());
            else if ("SALE".equals(l.getLinkType())) soIds.add(l.getRefOrderId());
        }
        Map<Integer, PurchaseOrder> poMap = poIds.isEmpty() ? Map.of() :
                purchaseOrderMapper.selectBatchIds(poIds).stream().collect(Collectors.toMap(PurchaseOrder::getId, x -> x, (a, b) -> a));
        Map<Integer, AssemblyOrder> aoMap = aoIds.isEmpty() ? Map.of() :
                assemblyOrderMapper.selectBatchIds(aoIds).stream().collect(Collectors.toMap(AssemblyOrder::getId, x -> x, (a, b) -> a));
        Map<Integer, SalesOrder> soMap = soIds.isEmpty() ? Map.of() :
                salesOrderMapper.selectBatchIds(soIds).stream().collect(Collectors.toMap(SalesOrder::getId, x -> x, (a, b) -> a));

        BigDecimal inboundPurchaseTotal = BigDecimal.ZERO;
        List<Map<String, Object>> rows = new ArrayList<>();
        boolean admin = accessGuard.me().isAdmin();
        for (PmpErpLink l : links) {
            if (!admin && !canViewLinkedOrder(l, poMap, aoMap, soMap)) {
                continue; // HIGH-03：无权仓库的关联单据不向普通用户暴露
            }
            String liveStatus = "UNKNOWN";
            BigDecimal liveAmount = l.getAmount() == null ? BigDecimal.ZERO : l.getAmount();
            if ("PURCHASE".equals(l.getLinkType())) {
                PurchaseOrder po = PmpMaps.get(poMap, l.getRefOrderId());
                if (po != null) {
                    liveStatus = po.getStatus();
                    if (po.getTotalAmount() != null) liveAmount = po.getTotalAmount();
                    if ("INBOUND".equalsIgnoreCase(liveStatus)) {
                        inboundPurchaseTotal = inboundPurchaseTotal.add(liveAmount);
                    }
                }
            } else if ("ASSEMBLY".equals(l.getLinkType())) {
                AssemblyOrder ao = PmpMaps.get(aoMap, l.getRefOrderId());
                if (ao != null) liveStatus = ao.getStatus();
            } else if ("SALE".equals(l.getLinkType())) {
                SalesOrder so = PmpMaps.get(soMap, l.getRefOrderId());
                if (so != null) {
                    liveStatus = so.getStatus();
                    if (so.getTotalAmount() != null) liveAmount = so.getTotalAmount();
                }
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", l.getId());
            m.put("projectId", l.getProjectId());
            m.put("linkType", l.getLinkType());
            m.put("refOrderId", l.getRefOrderId());
            m.put("refOrderNo", l.getRefOrderNo());
            m.put("amount", l.getAmount());
            m.put("liveStatus", liveStatus);
            m.put("liveAmount", liveAmount.setScale(2, RoundingMode.HALF_UP));
            m.put("remark", l.getRemark());
            m.put("createdAt", l.getCreatedAt());
            rows.add(m);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", rows);
        result.put("inboundPurchaseTotal", inboundPurchaseTotal.setScale(2, RoundingMode.HALF_UP));
        return result;
    }

    @Transactional
    public PmpErpLink createErpLink(Integer projectId, PmpDtos.ErpLinkReq req) {
        requireProject(projectId);
        accessGuard.requireProjectManager(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        String type = V.req(req.linkType(), "单据类型", 32).toUpperCase(Locale.ROOT);
        if (!LINK_TYPES.contains(type)) throw BizException.bad("无效的 ERP 单据类型：" + type);
        Integer refOrderId = V.req(req.refOrderId(), "ERP 单据 ID");

        Long dup = erpLinkMapper.selectCount(new LambdaQueryWrapper<PmpErpLink>()
                .eq(PmpErpLink::getProjectId, projectId)
                .eq(PmpErpLink::getLinkType, type)
                .eq(PmpErpLink::getRefOrderId, refOrderId));
        if (dup != null && dup > 0) {
            throw BizException.of(ErrorCode.PMP_ERP_LINK_CONFLICT, "该项目已关联此 ERP 单据，禁止重复关联");
        }

        String refOrderNo;
        BigDecimal amount = BigDecimal.ZERO;
        switch (type) {
            case "PURCHASE" -> {
                PurchaseOrder po = purchaseOrderMapper.selectById(refOrderId);
                if (po == null) throw BizException.of(ErrorCode.PMP_ERP_LINK_CONFLICT, "关联的采购单不存在：" + refOrderId);
                accessGuard.checkWarehouse(po.getWarehouseId());
                refOrderNo = po.getOrderNo();
                if (po.getTotalAmount() != null) amount = po.getTotalAmount();
            }
            case "ASSEMBLY" -> {
                AssemblyOrder ao = assemblyOrderMapper.selectById(refOrderId);
                if (ao == null) throw BizException.of(ErrorCode.PMP_ERP_LINK_CONFLICT, "关联的组装单不存在：" + refOrderId);
                accessGuard.checkWarehouse(ao.getWarehouseId());
                refOrderNo = ao.getOrderNo();
            }
            case "SALE" -> {
                SalesOrder so = salesOrderMapper.selectById(refOrderId);
                if (so == null) throw BizException.of(ErrorCode.PMP_ERP_LINK_CONFLICT, "关联的销售单不存在：" + refOrderId);
                accessGuard.checkWarehouse(so.getWarehouseId());
                refOrderNo = so.getOrderNo();
                if (so.getTotalAmount() != null) amount = so.getTotalAmount();
            }
            default -> throw BizException.bad("不支持的单据类型：" + type);
        }

        PmpErpLink link = new PmpErpLink();
        link.setProjectId(projectId);
        link.setLinkType(type);
        link.setRefOrderId(refOrderId);
        link.setRefOrderNo(refOrderNo);
        link.setAmount(amount.setScale(2, RoundingMode.HALF_UP));
        link.setRemark(V.opt(req.remark(), "关联备注", 500));
        erpLinkMapper.insert(link);
        return link;
    }

    @Transactional
    public void deleteErpLink(Integer id) {
        PmpErpLink link = erpLinkMapper.selectById(id);
        if (link == null) throw BizException.notFound("ERP 单据关联记录不存在");
        accessGuard.requireProjectManager(link.getProjectId());
        checkLinkedOrderWarehouse(link);
        erpLinkMapper.deleteById(id);
    }


    private boolean canViewLinkedOrder(
            PmpErpLink l,
            Map<Integer, PurchaseOrder> poMap,
            Map<Integer, AssemblyOrder> aoMap,
            Map<Integer, SalesOrder> soMap) {
        Integer warehouseId = linkedWarehouseId(l, poMap, aoMap, soMap);
        return warehouseId != null && accessGuard.canAccessWarehouse(warehouseId);
    }

    private void checkLinkedOrderWarehouse(PmpErpLink link) {
        Integer warehouseId = null;
        if ("PURCHASE".equals(link.getLinkType())) {
            PurchaseOrder po = purchaseOrderMapper.selectById(link.getRefOrderId());
            if (po != null) warehouseId = po.getWarehouseId();
        } else if ("ASSEMBLY".equals(link.getLinkType())) {
            AssemblyOrder ao = assemblyOrderMapper.selectById(link.getRefOrderId());
            if (ao != null) warehouseId = ao.getWarehouseId();
        } else if ("SALE".equals(link.getLinkType())) {
            SalesOrder so = salesOrderMapper.selectById(link.getRefOrderId());
            if (so != null) warehouseId = so.getWarehouseId();
        }
        if (warehouseId != null) {
            accessGuard.checkWarehouse(warehouseId);
        }
    }

    private Integer linkedWarehouseId(
            PmpErpLink l,
            Map<Integer, PurchaseOrder> poMap,
            Map<Integer, AssemblyOrder> aoMap,
            Map<Integer, SalesOrder> soMap) {
        if ("PURCHASE".equals(l.getLinkType())) {
            PurchaseOrder po = PmpMaps.get(poMap, l.getRefOrderId());
            return po == null ? null : po.getWarehouseId();
        }
        if ("ASSEMBLY".equals(l.getLinkType())) {
            AssemblyOrder ao = PmpMaps.get(aoMap, l.getRefOrderId());
            return ao == null ? null : ao.getWarehouseId();
        }
        if ("SALE".equals(l.getLinkType())) {
            SalesOrder so = PmpMaps.get(soMap, l.getRefOrderId());
            return so == null ? null : so.getWarehouseId();
        }
        return null;
    }

    // ==================== 辅助方法 ====================

    private void applyProjectScope(LambdaQueryWrapper<PmpProject> w, Set<Integer> accessible) {
        if (accessible == null) return;
        if (accessible.isEmpty()) w.eq(PmpProject::getId, -1);
        else w.in(PmpProject::getId, accessible);
    }

    private PmpProject requireProject(Integer id) {
        PmpProject p = projectMapper.selectById(id);
        if (p == null) throw BizException.notFound("项目不存在");
        return p;
    }

    private Map<Integer, String> loadUserNames(Set<Integer> ids) {
        Set<Integer> valid = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (valid.isEmpty()) return Map.of();
        return userMapper.selectBatchIds(valid).stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getDisplayName, (a, b) -> a));
    }

    private Map<Integer, String> loadCustomerNames(Set<Integer> ids) {
        Set<Integer> valid = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (valid.isEmpty()) return Map.of();
        List<Map<String, Object>> rows = db.list(
                "SELECT id, name FROM customers WHERE id IN (" + Db.in(valid) + ")", valid.toArray());
        Map<Integer, String> map = new HashMap<>();
        for (Map<String, Object> r : rows) {
            map.put(Db.i(r.get("id")), Objects.toString(r.get("name"), null));
        }
        return map;
    }

    private Map<String, Object> toProjectMap(PmpProject p, String pmUserName, String customerName) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("code", p.getCode());
        m.put("name", p.getName());
        m.put("customerId", p.getCustomerId());
        m.put("customerName", customerName);
        m.put("pmUserId", p.getPmUserId());
        m.put("pmUserName", pmUserName);
        m.put("sponsorName", p.getSponsorName());
        m.put("charterSummary", p.getCharterSummary());
        m.put("scopeStatement", p.getScopeStatement());
        m.put("phase", p.getPhase());
        m.put("health", p.getHealth());
        m.put("plannedStartDate", p.getPlannedStartDate());
        m.put("plannedEndDate", p.getPlannedEndDate());
        m.put("actualStartDate", p.getActualStartDate());
        m.put("actualEndDate", p.getActualEndDate());
        m.put("budgetBac", p.getBudgetBac());
        m.put("progressPct", p.getProgressPct());
        m.put("createdAt", p.getCreatedAt());
        m.put("updatedAt", p.getUpdatedAt());
        return m;
    }
}
