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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * WBS 任务分解、看板、甘特图、依赖环检测、CPM 关键路径与工时日志服务（接口 13~23）。
 */
@Service
@RequiredArgsConstructor
public class PmpTaskService {

    private static final Set<String> TASK_TYPES = Set.of("PHASE", "TASK", "MILESTONE");
    private static final Set<String> STATUSES = Set.of("TODO", "IN_PROGRESS", "REVIEW", "DONE", "BLOCKED");
    private static final Set<String> PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<String> DEP_TYPES = Set.of("FS", "SS", "FF", "SF");

    private final PmpProjectMapper projectMapper;
    private final PmpTaskMapper taskMapper;
    private final PmpTaskDependencyMapper depMapper;
    private final PmpTimesheetMapper timesheetMapper;
    private final SysUserMapper userMapper;
    private final PmpCpmCalculator cpmCalculator;
    private final PmpAccessGuard accessGuard;

    // ==================== 13. 任务列表（TREE / FLAT / KANBAN） ====================

    public Map<String, Object> listTasks(
            Integer projectId, String view, String status, Integer assigneeId, String priority, Boolean onlyCritical) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        String mode = V.blank(view) ? "TREE" : view.toUpperCase(Locale.ROOT);

        List<PmpTask> allTasks = taskMapper.selectList(
                new LambdaQueryWrapper<PmpTask>()
                        .eq(PmpTask::getProjectId, projectId)
                        .orderByAsc(PmpTask::getSortOrder)
                        .orderByAsc(PmpTask::getId));

        List<PmpTaskDependency> deps = depMapper.selectList(
                new LambdaQueryWrapper<PmpTaskDependency>()
                        .eq(PmpTaskDependency::getProjectId, projectId)
                        .orderByAsc(PmpTaskDependency::getId));

        Set<Integer> assigneeIds = allTasks.stream().map(PmpTask::getAssigneeId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, String> userNames = assigneeIds.isEmpty() ? Map.of() :
                userMapper.selectBatchIds(assigneeIds).stream()
                        .collect(Collectors.toMap(SysUser::getId, SysUser::getDisplayName, (a, b) -> a));

        boolean hasFilter = !V.blank(status) || assigneeId != null || !V.blank(priority) || Boolean.TRUE.equals(onlyCritical);
        List<PmpTask> filtered = allTasks.stream().filter(t -> {
            if (!V.blank(status) && !status.equalsIgnoreCase(t.getStatus())) return false;
            if (assigneeId != null && !Objects.equals(assigneeId, t.getAssigneeId())) return false;
            if (!V.blank(priority) && !priority.equalsIgnoreCase(t.getPriority())) return false;
            if (Boolean.TRUE.equals(onlyCritical) && !Boolean.TRUE.equals(t.getIsCriticalPath())) return false;
            return true;
        }).toList();

        List<Map<String, Object>> depDtos = deps.stream().map(d -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", d.getId());
            m.put("predecessorTaskId", d.getPredecessorTaskId());
            m.put("successorTaskId", d.getSuccessorTaskId());
            m.put("depType", d.getDepType());
            m.put("lagDays", d.getLagDays());
            return m;
        }).toList();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("view", mode);

        if ("KANBAN".equals(mode)) {
            Map<String, List<Map<String, Object>>> columns = new LinkedHashMap<>();
            for (String s : List.of("TODO", "IN_PROGRESS", "REVIEW", "DONE", "BLOCKED")) {
                columns.put(s, new ArrayList<>());
            }
            List<Map<String, Object>> flat = new ArrayList<>();
            for (PmpTask t : filtered) {
                Map<String, Object> m = toTaskMap(t, PmpMaps.get(userNames, t.getAssigneeId()));
                flat.add(m);
                columns.computeIfAbsent(t.getStatus(), k -> new ArrayList<>()).add(m);
            }
            res.put("list", flat);
            res.put("tasks", flat);
            res.put("columns", columns);
        } else if ("FLAT".equals(mode) || hasFilter) {
            List<Map<String, Object>> flat = filtered.stream()
                    .map(t -> toTaskMap(t, PmpMaps.get(userNames, t.getAssigneeId())))
                    .toList();
            res.put("list", flat);
            res.put("tasks", flat);
        } else {
            // TREE 视图
            Map<Integer, Map<String, Object>> nodeMap = new LinkedHashMap<>();
            for (PmpTask t : allTasks) {
                Map<String, Object> m = toTaskMap(t, PmpMaps.get(userNames, t.getAssigneeId()));
                m.put("children", new ArrayList<Map<String, Object>>());
                nodeMap.put(t.getId(), m);
            }
            List<Map<String, Object>> roots = new ArrayList<>();
            for (PmpTask t : allTasks) {
                Map<String, Object> node = nodeMap.get(t.getId());
                if (t.getParentId() != null && nodeMap.containsKey(t.getParentId())) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> children = (List<Map<String, Object>>) nodeMap.get(t.getParentId()).get("children");
                    children.add(node);
                } else {
                    roots.add(node);
                }
            }
            res.put("list", roots);
            res.put("tasks", roots);
        }
        res.put("dependencies", depDtos);
        return res;
    }

    // ==================== 14~17 任务 CRUD & 看板流转 ====================

    @Transactional
    public PmpTask createTask(Integer projectId, PmpDtos.TaskReq req) {
        requireProject(projectId);
        accessGuard.requireProjectWriteAccess(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        String wbsCode = V.req(req.wbsCode(), "WBS 编码", 32);
        String title = V.req(req.title(), "任务名称", 160);

        Long dup = taskMapper.selectCount(new LambdaQueryWrapper<PmpTask>()
                .eq(PmpTask::getProjectId, projectId).eq(PmpTask::getWbsCode, wbsCode));
        if (dup != null && dup > 0) throw BizException.dup("同项目下 WBS 编码已存在：" + wbsCode);

        if (req.parentId() != null) {
            PmpTask parent = taskMapper.selectById(req.parentId());
            if (parent == null || !Objects.equals(parent.getProjectId(), projectId)) {
                throw BizException.notFound("父任务不存在或不属于该项目");
            }
        }

        String taskType = V.blank(req.taskType()) ? "TASK" : req.taskType().toUpperCase(Locale.ROOT);
        if (!TASK_TYPES.contains(taskType)) throw BizException.bad("无效的任务类型：" + taskType);
        String status = V.blank(req.status()) ? "TODO" : req.status().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) throw BizException.bad("无效的任务状态：" + status);
        String priority = V.blank(req.priority()) ? "MEDIUM" : req.priority().toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(priority)) throw BizException.bad("无效的优先级：" + priority);

        BigDecimal plannedHours = req.plannedHours() == null ? BigDecimal.ZERO : req.plannedHours();
        BigDecimal plannedPv = req.plannedValuePv() == null ? BigDecimal.ZERO : req.plannedValuePv();
        BigDecimal progressPct = req.progressPct() == null ? BigDecimal.ZERO : req.progressPct();
        validateTaskNumbers(plannedHours, plannedPv, progressPct);

        PmpTask task = new PmpTask();
        task.setProjectId(projectId);
        task.setParentId(req.parentId());
        task.setWbsCode(wbsCode);
        task.setTitle(title);
        task.setDescription(req.description());
        task.setTaskType(taskType);
        task.setStatus(status);
        task.setPriority(priority);
        task.setAssigneeId(req.assigneeId());
        task.setPlannedStart(req.plannedStart());
        task.setPlannedEnd(req.plannedEnd());
        task.setActualStart(req.actualStart());
        task.setActualEnd(req.actualEnd());
        task.setPlannedHours(plannedHours.setScale(2, RoundingMode.HALF_UP));
        task.setActualHours(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        task.setPlannedValuePv(plannedPv.setScale(2, RoundingMode.HALF_UP));
        task.setProgressPct(progressPct.setScale(2, RoundingMode.HALF_UP));
        task.setIsCriticalPath(false);
        task.setSortOrder(req.sortOrder() == null ? 0 : req.sortOrder());
        taskMapper.insert(task);

        recalcParentAndProjectProgress(projectId, task.getParentId());
        return task;
    }

    @Transactional
    public PmpTask updateTask(Integer id, PmpDtos.TaskReq req) {
        PmpTask task = requireTask(id);
        accessGuard.requireTaskWriter(task);
        if (req == null) throw BizException.bad("请求体不能为空");
        Integer oldParentId = task.getParentId();

        if (!V.blank(req.wbsCode()) && !req.wbsCode().trim().equals(task.getWbsCode())) {
            String newWbs = V.req(req.wbsCode(), "WBS 编码", 32);
            Long dup = taskMapper.selectCount(new LambdaQueryWrapper<PmpTask>()
                    .eq(PmpTask::getProjectId, task.getProjectId())
                    .eq(PmpTask::getWbsCode, newWbs)
                    .ne(PmpTask::getId, id));
            if (dup != null && dup > 0) throw BizException.dup("同项目下 WBS 编码已存在：" + newWbs);
            task.setWbsCode(newWbs);
        }
        if (req.parentId() != null) {
            if (Objects.equals(req.parentId(), id)) throw BizException.bad("父任务不能为自身");
            PmpTask parent = taskMapper.selectById(req.parentId());
            if (parent == null || !Objects.equals(parent.getProjectId(), task.getProjectId())) {
                throw BizException.notFound("父任务不存在或不属于该项目");
            }
            task.setParentId(req.parentId());
        }
        if (!V.blank(req.title())) task.setTitle(V.req(req.title(), "任务名称", 160));
        if (req.description() != null) task.setDescription(req.description());
        if (!V.blank(req.taskType())) {
            String tt = req.taskType().toUpperCase(Locale.ROOT);
            if (!TASK_TYPES.contains(tt)) throw BizException.bad("无效的任务类型：" + tt);
            task.setTaskType(tt);
        }
        if (!V.blank(req.status())) {
            String st = req.status().toUpperCase(Locale.ROOT);
            if (!STATUSES.contains(st)) throw BizException.bad("无效的任务状态：" + st);
            task.setStatus(st);
        }
        if (!V.blank(req.priority())) {
            String pr = req.priority().toUpperCase(Locale.ROOT);
            if (!PRIORITIES.contains(pr)) throw BizException.bad("无效的优先级：" + pr);
            task.setPriority(pr);
        }
        if (req.assigneeId() != null) task.setAssigneeId(req.assigneeId());
        if (req.plannedStart() != null) task.setPlannedStart(req.plannedStart());
        if (req.plannedEnd() != null) task.setPlannedEnd(req.plannedEnd());
        if (req.actualStart() != null) task.setActualStart(req.actualStart());
        if (req.actualEnd() != null) task.setActualEnd(req.actualEnd());

        BigDecimal plannedHours = req.plannedHours() != null ? req.plannedHours() : task.getPlannedHours();
        BigDecimal plannedPv = req.plannedValuePv() != null ? req.plannedValuePv() : task.getPlannedValuePv();
        BigDecimal progressPct = req.progressPct() != null ? req.progressPct() : task.getProgressPct();
        validateTaskNumbers(plannedHours, plannedPv, progressPct);

        if (req.plannedHours() != null) task.setPlannedHours(plannedHours.setScale(2, RoundingMode.HALF_UP));
        if (req.plannedValuePv() != null) task.setPlannedValuePv(plannedPv.setScale(2, RoundingMode.HALF_UP));
        if (req.progressPct() != null) task.setProgressPct(progressPct.setScale(2, RoundingMode.HALF_UP));
        if (req.sortOrder() != null) task.setSortOrder(req.sortOrder());

        taskMapper.updateById(task);
        if (oldParentId != null && !Objects.equals(oldParentId, task.getParentId())) {
            recalcParentAndProjectProgress(task.getProjectId(), oldParentId);
        }
        recalcParentAndProjectProgress(task.getProjectId(), task.getParentId());
        return task;
    }

    @Transactional
    public PmpTask patchTaskStatus(Integer id, PmpDtos.TaskStatusPatchReq req) {
        PmpTask task = requireTask(id);
        accessGuard.requireTaskWriter(task);
        if (req == null) throw BizException.bad("请求体不能为空");
        String status = V.req(req.status(), "任务状态", 32).toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) throw BizException.bad("无效的任务状态：" + status);

        task.setStatus(status);
        if (req.progressPct() != null) {
            validateTaskNumbers(BigDecimal.ZERO, BigDecimal.ZERO, req.progressPct());
            task.setProgressPct(req.progressPct().setScale(2, RoundingMode.HALF_UP));
        } else if ("DONE".equals(status)) {
            task.setProgressPct(new BigDecimal("100.00"));
        }

        if ("DONE".equals(status) && task.getActualEnd() == null) {
            task.setActualEnd(LocalDate.now());
        }
        if ("IN_PROGRESS".equals(status) && task.getActualStart() == null) {
            task.setActualStart(LocalDate.now());
        }
        if (req.sortOrder() != null) {
            task.setSortOrder(req.sortOrder());
        }

        taskMapper.updateById(task);
        recalcParentAndProjectProgress(task.getProjectId(), task.getParentId());
        return task;
    }

    @Transactional
    public void deleteTask(Integer id, boolean cascade) {
        PmpTask task = requireTask(id);
        accessGuard.requireTaskWriter(task);
        Long childCount = taskMapper.selectCount(new LambdaQueryWrapper<PmpTask>().eq(PmpTask::getParentId, id));
        if (childCount != null && childCount > 0 && !cascade) {
            throw BizException.of(ErrorCode.PMP_TASK_HAS_CHILDREN, "任务存在子任务，请先删除子任务或传 cascade=true");
        }
        Integer projectId = task.getProjectId();
        Integer parentId = task.getParentId();
        // 外键 ON DELETE CASCADE 自动删除子任务、依赖与工时
        taskMapper.deleteById(id);
        recalcParentAndProjectProgress(projectId, parentId);
    }

    // ==================== 18~20 依赖关系 & CPM 关键路径 ====================

    @Transactional
    public PmpTaskDependency createDependency(Integer projectId, PmpDtos.DependencyReq req) {
        requireProject(projectId);
        accessGuard.requireProjectManager(projectId);
        if (req == null) throw BizException.bad("请求体不能为空");
        Integer predId = V.req(req.predecessorTaskId(), "前置任务 ID");
        Integer succId = V.req(req.successorTaskId(), "后置任务 ID");
        if (Objects.equals(predId, succId)) {
            throw BizException.of(ErrorCode.PMP_CYCLE_DEPENDENCY, "前置任务与后置任务不能相同（自环）");
        }
        String depType = V.blank(req.depType()) ? "FS" : req.depType().toUpperCase(Locale.ROOT);
        if (!DEP_TYPES.contains(depType)) throw BizException.bad("无效的依赖类型：" + depType);

        PmpTask pred = taskMapper.selectById(predId);
        PmpTask succ = taskMapper.selectById(succId);
        if (pred == null || succ == null
                || !Objects.equals(pred.getProjectId(), projectId)
                || !Objects.equals(succ.getProjectId(), projectId)) {
            throw BizException.notFound("前置或后置任务不存在或不属于该项目");
        }

        Long dup = depMapper.selectCount(new LambdaQueryWrapper<PmpTaskDependency>()
                .eq(PmpTaskDependency::getPredecessorTaskId, predId)
                .eq(PmpTaskDependency::getSuccessorTaskId, succId));
        if (dup != null && dup > 0) throw BizException.dup("该前后置任务依赖关系已存在");

        // 插入前执行 DAG 环检测
        List<PmpTask> allTasks = taskMapper.selectList(
                new LambdaQueryWrapper<PmpTask>().eq(PmpTask::getProjectId, projectId));
        List<PmpTaskDependency> existingDeps = new ArrayList<>(depMapper.selectList(
                new LambdaQueryWrapper<PmpTaskDependency>().eq(PmpTaskDependency::getProjectId, projectId)));

        PmpTaskDependency candidate = new PmpTaskDependency();
        candidate.setProjectId(projectId);
        candidate.setPredecessorTaskId(predId);
        candidate.setSuccessorTaskId(succId);
        candidate.setDepType(depType);
        candidate.setLagDays(req.lagDays() == null ? 0 : req.lagDays());
        existingDeps.add(candidate);

        Set<Integer> nodeIds = allTasks.stream().map(PmpTask::getId).collect(Collectors.toSet());
        cpmCalculator.validateNoCycle(nodeIds, existingDeps);

        depMapper.insert(candidate);
        return candidate;
    }

    @Transactional
    public void deleteDependency(Integer id) {
        PmpTaskDependency dep = depMapper.selectById(id);
        if (dep == null) throw BizException.notFound("任务依赖关系不存在");
        accessGuard.requireProjectManager(dep.getProjectId());
        depMapper.deleteById(id);
    }

    @Transactional
    public PmpDtos.CpmResult calculateCpm(Integer projectId) {
        return calculateCpm(projectId, false);
    }

    public PmpDtos.CpmResult calculateCpm(Integer projectId, boolean persist) {
        PmpProject project = requireProject(projectId);
        accessGuard.requireProjectReadAccess(project, accessGuard.me());
        if (persist) {
            accessGuard.requireProjectManager(project);
        }
        List<PmpTask> allTasks = taskMapper.selectList(
                new LambdaQueryWrapper<PmpTask>()
                        .eq(PmpTask::getProjectId, projectId)
                        .orderByAsc(PmpTask::getSortOrder)
                        .orderByAsc(PmpTask::getId));
        List<PmpTaskDependency> allDeps = depMapper.selectList(
                new LambdaQueryWrapper<PmpTaskDependency>().eq(PmpTaskDependency::getProjectId, projectId));

        PmpDtos.CpmResult result = cpmCalculator.calculate(projectId, allTasks, allDeps);

        if (persist && !allTasks.isEmpty()) {
            Set<Integer> criticalSet = new HashSet<>(result.criticalPathTaskIds());
            // 若父阶段有任意子任务处于关键路径，则父阶段也标为关键路径
            Set<Integer> criticalParents = new HashSet<>();
            Map<Integer, PmpTask> byId = allTasks.stream().collect(Collectors.toMap(PmpTask::getId, t -> t));
            for (Integer cid : criticalSet) {
                PmpTask cur = byId.get(cid);
                while (cur != null && cur.getParentId() != null) {
                    criticalParents.add(cur.getParentId());
                    cur = byId.get(cur.getParentId());
                }
            }
            for (PmpTask t : allTasks) {
                boolean isCrit = criticalSet.contains(t.getId()) || criticalParents.contains(t.getId());
                if (!Objects.equals(t.getIsCriticalPath(), isCrit)) {
                    t.setIsCriticalPath(isCrit);
                    taskMapper.updateById(t);
                }
            }
        }
        return result;
    }

    // ==================== 21~23 工时日志 ====================

    public PageResult<Map<String, Object>> listTimesheets(
            Integer projectId, Integer taskId, Integer userId, LocalDate startDate, LocalDate endDate, PageQuery q) {
        requireProject(projectId);
        accessGuard.requireProjectReadAccess(projectId);
        q.normalize(20);
        LambdaQueryWrapper<PmpTimesheet> w = new LambdaQueryWrapper<PmpTimesheet>()
                .eq(PmpTimesheet::getProjectId, projectId)
                .eq(taskId != null, PmpTimesheet::getTaskId, taskId)
                .eq(userId != null, PmpTimesheet::getUserId, userId)
                .ge(startDate != null, PmpTimesheet::getWorkDate, startDate)
                .le(endDate != null, PmpTimesheet::getWorkDate, endDate)
                .orderByDesc(PmpTimesheet::getWorkDate)
                .orderByDesc(PmpTimesheet::getId);

        Page<PmpTimesheet> page = timesheetMapper.selectPage(new Page<>(q.getPage(), q.getPageSize()), w);
        List<PmpTimesheet> records = page.getRecords();

        Set<Integer> tIds = records.stream().map(PmpTimesheet::getTaskId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Integer> uIds = records.stream().map(PmpTimesheet::getUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, PmpTask> taskMap = tIds.isEmpty() ? Map.of() :
                taskMapper.selectBatchIds(tIds).stream().collect(Collectors.toMap(PmpTask::getId, t -> t, (a, b) -> a));
        Map<Integer, SysUser> userMap = uIds.isEmpty() ? Map.of() :
                userMapper.selectBatchIds(uIds).stream().collect(Collectors.toMap(SysUser::getId, u -> u, (a, b) -> a));

        List<Map<String, Object>> list = new ArrayList<>();
        for (PmpTimesheet ts : records) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", ts.getId());
            m.put("projectId", ts.getProjectId());
            m.put("taskId", ts.getTaskId());
            PmpTask t = PmpMaps.get(taskMap, ts.getTaskId());
            m.put("wbsCode", t == null ? null : t.getWbsCode());
            m.put("taskTitle", t == null ? null : t.getTitle());
            m.put("userId", ts.getUserId());
            SysUser u = PmpMaps.get(userMap, ts.getUserId());
            m.put("userName", u == null ? null : u.getDisplayName());
            m.put("workDate", ts.getWorkDate());
            m.put("hours", ts.getHours());
            m.put("hourlyRate", ts.getHourlyRate());
            BigDecimal laborCost = (ts.getHours() == null ? BigDecimal.ZERO : ts.getHours())
                    .multiply(ts.getHourlyRate() == null ? BigDecimal.ZERO : ts.getHourlyRate())
                    .setScale(2, RoundingMode.HALF_UP);
            m.put("laborCost", laborCost);
            m.put("note", ts.getNote());
            m.put("createdAt", ts.getCreatedAt());
            list.add(m);
        }
        return PageResult.of(list, page.getTotal(), q);
    }

    @Transactional
    public PmpTimesheet logTimesheet(Integer taskId, PmpDtos.TimesheetReq req) {
        PmpTask task = taskMapper.selectByIdForUpdate(taskId);
        if (task == null) throw BizException.notFound("任务不存在");
        accessGuard.requireProjectWriteAccess(task.getProjectId());
        if (req == null) throw BizException.bad("请求体不能为空");
        if (req.hours() == null || req.hours().signum() <= 0) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "填报工时必须大于 0");
        }
        BigDecimal rate = req.hourlyRate() == null ? BigDecimal.ZERO : req.hourlyRate();
        if (rate.signum() < 0) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "时薪费率不能为负数");
        }

        PmpTimesheet ts = new PmpTimesheet();
        ts.setProjectId(task.getProjectId());
        ts.setTaskId(taskId);
        ts.setUserId(CurrentUser.id());
        ts.setWorkDate(req.workDate() == null ? LocalDate.now() : req.workDate());
        ts.setHours(req.hours().setScale(2, RoundingMode.HALF_UP));
        ts.setHourlyRate(rate.setScale(2, RoundingMode.HALF_UP));
        ts.setNote(V.opt(req.note(), "工作内容说明", 500));
        timesheetMapper.insert(ts);
        taskMapper.recalcActualHours(taskId);
        return ts;
    }

    @Transactional
    public void deleteTimesheet(Long id) {
        PmpTimesheet ts = timesheetMapper.selectById(id);
        if (ts == null) throw BizException.notFound("工时日志不存在");
        accessGuard.requireRecordOwnerOrProjectManager(
                ts.getProjectId(), ts.getUserId(), "仅本人、项目经理或管理员可删除该工时");
        PmpTask locked = taskMapper.selectByIdForUpdate(ts.getTaskId());
        timesheetMapper.deleteById(id);
        if (locked != null) {
            taskMapper.recalcActualHours(ts.getTaskId());
        }
    }

    // ==================== 辅助方法 ====================

    private void recalcParentAndProjectProgress(Integer projectId, Integer startParentId) {
        Integer curParentId = startParentId;
        while (curParentId != null) {
            PmpTask parent = taskMapper.selectById(curParentId);
            if (parent == null) break;
            List<PmpTask> children = taskMapper.selectList(
                    new LambdaQueryWrapper<PmpTask>().eq(PmpTask::getParentId, curParentId));
            if (!children.isEmpty()) {
                parent.setProgressPct(weightedProgress(children));
                taskMapper.updateById(parent);
            }
            curParentId = parent.getParentId();
        }

        // 重算项目整体 progress_pct
        List<PmpTask> allTasks = taskMapper.selectList(
                new LambdaQueryWrapper<PmpTask>().eq(PmpTask::getProjectId, projectId));
        if (!allTasks.isEmpty()) {
            Set<Integer> parentIds = allTasks.stream().map(PmpTask::getParentId).filter(Objects::nonNull).collect(Collectors.toSet());
            List<PmpTask> leaves = allTasks.stream().filter(t -> !parentIds.contains(t.getId())).toList();
            BigDecimal projPct = weightedProgress(leaves.isEmpty() ? allTasks : leaves);
            PmpProject proj = projectMapper.selectById(projectId);
            if (proj != null) {
                proj.setProgressPct(projPct);
                projectMapper.updateById(proj);
            }
        }
    }

    private BigDecimal weightedProgress(List<PmpTask> tasks) {
        if (tasks.isEmpty()) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        // 优先按 plannedValuePv 加权，其次按 plannedHours，最后等权
        BigDecimal totalPv = tasks.stream()
                .map(t -> t.getPlannedValuePv() == null ? BigDecimal.ZERO : t.getPlannedValuePv())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalPv.signum() > 0) {
            BigDecimal weighted = tasks.stream()
                    .map(t -> (t.getPlannedValuePv() == null ? BigDecimal.ZERO : t.getPlannedValuePv())
                            .multiply(t.getProgressPct() == null ? BigDecimal.ZERO : t.getProgressPct()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return weighted.divide(totalPv, 2, RoundingMode.HALF_UP);
        }
        BigDecimal totalHours = tasks.stream()
                .map(t -> t.getPlannedHours() == null ? BigDecimal.ZERO : t.getPlannedHours())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalHours.signum() > 0) {
            BigDecimal weighted = tasks.stream()
                    .map(t -> (t.getPlannedHours() == null ? BigDecimal.ZERO : t.getPlannedHours())
                            .multiply(t.getProgressPct() == null ? BigDecimal.ZERO : t.getProgressPct()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return weighted.divide(totalHours, 2, RoundingMode.HALF_UP);
        }
        BigDecimal sum = tasks.stream()
                .map(t -> t.getProgressPct() == null ? BigDecimal.ZERO : t.getProgressPct())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(tasks.size()), 2, RoundingMode.HALF_UP);
    }

    private void validateTaskNumbers(BigDecimal plannedHours, BigDecimal plannedPv, BigDecimal progressPct) {
        if (plannedHours != null && plannedHours.signum() < 0) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "计划工时不能为负数");
        }
        if (plannedPv != null && plannedPv.signum() < 0) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "计划价值 PV 不能为负数");
        }
        if (progressPct != null && (progressPct.compareTo(BigDecimal.ZERO) < 0 || progressPct.compareTo(new BigDecimal("100")) > 0)) {
            throw BizException.of(ErrorCode.PMP_INVALID_RANGE, "完成进度必须在 0~100 之间");
        }
    }

    private PmpProject requireProject(Integer projectId) {
        PmpProject p = projectMapper.selectById(projectId);
        if (p == null) throw BizException.notFound("项目不存在");
        return p;
    }

    private PmpTask requireTask(Integer id) {
        PmpTask t = taskMapper.selectById(id);
        if (t == null) throw BizException.notFound("任务不存在");
        return t;
    }

    private Map<String, Object> toTaskMap(PmpTask t, String assigneeName) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("projectId", t.getProjectId());
        m.put("parentId", t.getParentId());
        m.put("wbsCode", t.getWbsCode());
        m.put("title", t.getTitle());
        m.put("description", t.getDescription());
        m.put("taskType", t.getTaskType());
        m.put("status", t.getStatus());
        m.put("priority", t.getPriority());
        m.put("assigneeId", t.getAssigneeId());
        m.put("assigneeName", assigneeName);
        m.put("plannedStart", t.getPlannedStart());
        m.put("plannedEnd", t.getPlannedEnd());
        m.put("actualStart", t.getActualStart());
        m.put("actualEnd", t.getActualEnd());
        m.put("plannedHours", t.getPlannedHours());
        m.put("actualHours", t.getActualHours());
        m.put("plannedValuePv", t.getPlannedValuePv());
        m.put("progressPct", t.getProgressPct());
        m.put("isCriticalPath", Boolean.TRUE.equals(t.getIsCriticalPath()));
        m.put("sortOrder", t.getSortOrder());
        m.put("createdAt", t.getCreatedAt());
        m.put("updatedAt", t.getUpdatedAt());
        return m;
    }
}
