package com.smarterp.pmp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.pmp.dto.PmpEnhancementDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/**
 * PMP 成员资源负载热力视图与敏捷迭代(Sprint / Backlog)规划服务。
 * CRIT-01：修正 sys_users.display_name 与 status = 'ENABLED'；
 * HIGH-02：全面补齐 PmpAccessGuard 项目级访问控制。
 */
@Service
@RequiredArgsConstructor
public class PmpResourceSprintService {
    private final PmpMemberCapacityMapper capacityMapper;
    private final PmpSprintMapper sprintMapper;
    private final PmpSprintTaskMapper sprintTaskMapper;
    private final PmpTaskMapper taskMapper;
    private final PmpAccessGuard guard;
    private final Db db;

    // ------------------------------------------------------------------------
    // 1. 成员资源每周排期工时与过载预警
    // ------------------------------------------------------------------------
    public Map<String, Object> resourceWorkload(LocalDate startDate, Integer weeks, Integer projectId) {
        LoginUser me = guard.me();
        Set<Integer> accessibleProjects = null;
        if (projectId != null) {
            guard.requireProjectReadAccess(projectId);
        } else if (!me.isAdmin()) {
            accessibleProjects = guard.accessibleProjectIds(me);
        }

        int numWeeks = (weeks == null || weeks < 2) ? 6 : Math.min(weeks, 12);
        LocalDate baseMonday = (startDate == null ? LocalDate.now() : startDate)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate rangeEnd = baseMonday.plusDays(numWeeks * 7L - 1);

        List<Map<String, Object>> weekCols = new ArrayList<>();
        for (int i = 0; i < numWeeks; i++) {
            LocalDate ws = baseMonday.plusWeeks(i);
            LocalDate we = ws.plusDays(6);
            weekCols.add(M.of(
                    "key", "W" + (i + 1),
                    "label", ws.toString().substring(5) + "~" + we.toString().substring(5),
                    "startDate", ws.toString(),
                    "endDate", we.toString()
            ));
        }

        List<Map<String, Object>> users = db.list(
                "SELECT u.id, u.username, COALESCE(NULLIF(u.display_name,''), u.username) AS display_name, " +
                "COALESCE(c.weekly_hours_limit, 40.00) AS weekly_hours_limit " +
                "FROM sys_users u LEFT JOIN pmp_member_capacities c ON c.user_id = u.id " +
                "WHERE u.status = 'ENABLED' ORDER BY u.id ASC");

        List<Map<String, Object>> tasks;
        if (projectId != null) {
            tasks = db.list(
                    "SELECT t.id, t.project_id, p.name AS project_name, t.wbs_code, t.title, t.status, t.priority, " +
                    "t.assignee_id, t.planned_start, t.planned_end, t.planned_hours, t.actual_hours, t.progress_pct " +
                    "FROM pmp_tasks t JOIN pmp_projects p ON p.id = t.project_id " +
                    "WHERE t.assignee_id IS NOT NULL AND t.task_type <> 'PHASE' AND t.status <> 'DONE' " +
                    "AND t.project_id = ? ORDER BY t.planned_start ASC, t.id ASC", projectId);
        } else if (accessibleProjects == null) {
            tasks = db.list(
                    "SELECT t.id, t.project_id, p.name AS project_name, t.wbs_code, t.title, t.status, t.priority, " +
                    "t.assignee_id, t.planned_start, t.planned_end, t.planned_hours, t.actual_hours, t.progress_pct " +
                    "FROM pmp_tasks t JOIN pmp_projects p ON p.id = t.project_id " +
                    "WHERE t.assignee_id IS NOT NULL AND t.task_type <> 'PHASE' AND t.status <> 'DONE' " +
                    "ORDER BY t.planned_start ASC, t.id ASC");
        } else if (accessibleProjects.isEmpty()) {
            tasks = List.of();
        } else {
            tasks = db.list(
                    "SELECT t.id, t.project_id, p.name AS project_name, t.wbs_code, t.title, t.status, t.priority, " +
                    "t.assignee_id, t.planned_start, t.planned_end, t.planned_hours, t.actual_hours, t.progress_pct " +
                    "FROM pmp_tasks t JOIN pmp_projects p ON p.id = t.project_id " +
                    "WHERE t.assignee_id IS NOT NULL AND t.task_type <> 'PHASE' AND t.status <> 'DONE' " +
                    "AND t.project_id IN (" + Db.in(accessibleProjects) + ") " +
                    "ORDER BY t.planned_start ASC, t.id ASC", accessibleProjects.toArray());
        }

        Map<Integer, List<Map<String, Object>>> tasksByUser = new HashMap<>();
        for (Map<String, Object> t : tasks) {
            tasksByUser.computeIfAbsent(Db.i(t.get("assigneeId")), k -> new ArrayList<>()).add(t);
        }

        List<Map<String, Object>> members = new ArrayList<>();
        int overloadedMembers = 0;
        int overloadedCells = 0;
        BigDecimal totalScheduled = BigDecimal.ZERO;

        for (Map<String, Object> u : users) {
            Integer uid = Db.i(u.get("id"));
            BigDecimal limit = Db.d(u.get("weeklyHoursLimit"));
            if (limit.compareTo(BigDecimal.ZERO) <= 0) limit = new BigDecimal("40.00");

            List<Map<String, Object>> userTasks = tasksByUser.getOrDefault(uid, List.of());
            BigDecimal[] weekHours = new BigDecimal[numWeeks];
            Arrays.fill(weekHours, BigDecimal.ZERO);

            for (Map<String, Object> t : userTasks) {
                BigDecimal planned = Db.d(t.get("plannedHours"));
                if (planned.compareTo(BigDecimal.ZERO) <= 0) planned = new BigDecimal("8.00");
                LocalDate ts = t.get("plannedStart") instanceof LocalDate d ? d : baseMonday;
                LocalDate te = t.get("plannedEnd") instanceof LocalDate d ? d : ts.plusDays(4);
                if (te.isBefore(ts)) te = ts;
                if (te.isBefore(baseMonday) || ts.isAfter(rangeEnd)) continue;

                long totalDays = Math.max(1, ChronoUnit.DAYS.between(ts, te) + 1);
                for (int i = 0; i < numWeeks; i++) {
                    LocalDate ws = baseMonday.plusWeeks(i);
                    LocalDate we = ws.plusDays(6);
                    LocalDate ovStart = ts.isAfter(ws) ? ts : ws;
                    LocalDate ovEnd = te.isBefore(we) ? te : we;
                    if (!ovEnd.isBefore(ovStart)) {
                        long ovDays = ChronoUnit.DAYS.between(ovStart, ovEnd) + 1;
                        BigDecimal share = planned.multiply(BigDecimal.valueOf(ovDays))
                                .divide(BigDecimal.valueOf(totalDays), 2, RoundingMode.HALF_UP);
                        weekHours[i] = weekHours[i].add(share);
                    }
                }
            }

            List<Map<String, Object>> cells = new ArrayList<>();
            BigDecimal memberTotal = BigDecimal.ZERO;
            BigDecimal maxWeek = BigDecimal.ZERO;
            boolean memberOverloaded = false;
            for (int i = 0; i < numWeeks; i++) {
                BigDecimal h = weekHours[i].setScale(1, RoundingMode.HALF_UP);
                memberTotal = memberTotal.add(h);
                if (h.compareTo(maxWeek) > 0) maxWeek = h;
                BigDecimal loadPct = h.multiply(new BigDecimal("100")).divide(limit, 1, RoundingMode.HALF_UP);
                boolean over = h.compareTo(limit) > 0;
                if (over) {
                    memberOverloaded = true;
                    overloadedCells++;
                }
                cells.add(M.of("weekKey", "W" + (i + 1), "hours", h, "loadPct", loadPct, "overloaded", over));
            }
            if (memberOverloaded) overloadedMembers++;
            totalScheduled = totalScheduled.add(memberTotal);

            Map<String, Object> mRow = new LinkedHashMap<>();
            mRow.put("userId", uid);
            mRow.put("displayName", u.get("displayName"));
            mRow.put("username", u.get("username"));
            mRow.put("weeklyHoursLimit", limit);
            mRow.put("activeTaskCount", userTasks.size());
            mRow.put("totalHours", memberTotal);
            mRow.put("peakWeekHours", maxWeek);
            mRow.put("overloaded", memberOverloaded);
            mRow.put("weeks", cells);
            mRow.put("tasks", userTasks);
            members.add(mRow);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("startDate", baseMonday.toString());
        res.put("endDate", rangeEnd.toString());
        res.put("weekColumns", weekCols);
        res.put("members", members);
        res.put("summary", M.of(
                "memberCount", members.size(),
                "overloadedMembers", overloadedMembers,
                "overloadedCells", overloadedCells,
                "totalScheduledHours", totalScheduled
        ));
        return res;
    }

    @AuditLog(module = "PMP_RESOURCE", action = "UPDATE_CAPACITY", summary = "更新成员每周工时上限")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateMemberCapacity(Integer userId, BigDecimal weeklyHoursLimit) {
        LoginUser me = guard.me();
        if (!me.isAdmin() && !Objects.equals(me.id(), userId)) {
            boolean isPm = db.exists("SELECT COUNT(*) FROM pmp_projects WHERE pm_user_id = ?", me.id());
            if (!isPm) {
                throw BizException.of(ErrorCode.FORBIDDEN, "仅管理员、项目经理或本人可调整成员每周工时上限");
            }
        }
        if (!db.exists("SELECT COUNT(*) FROM sys_users WHERE id = ?", userId)) {
            throw BizException.notFound("用户不存在");
        }
        Map<String, Object> existing = db.one("SELECT id FROM pmp_member_capacities WHERE user_id = ?", userId);
        if (existing == null) {
            PmpMemberCapacity cap = new PmpMemberCapacity();
            cap.setUserId(userId);
            cap.setWeeklyHoursLimit(weeklyHoursLimit);
            capacityMapper.insert(cap);
        } else {
            db.update("UPDATE pmp_member_capacities SET weekly_hours_limit = ?, updated_at = NOW(3) WHERE user_id = ?",
                    weeklyHoursLimit, userId);
        }
        return M.of("userId", userId, "weeklyHoursLimit", weeklyHoursLimit);
    }

    // ------------------------------------------------------------------------
    // 2. 敏捷迭代 (Sprint) 与待办池 (Backlog) 规划
    // ------------------------------------------------------------------------
    public Map<String, Object> getSprintBoard(Integer projectId) {
        if (projectId == null) throw BizException.bad("请选择项目");
        guard.requireProjectReadAccess(projectId);

        List<Map<String, Object>> sprints = db.list(
                "SELECT id, project_id, name, goal, status, start_date, end_date, velocity_points, created_at " +
                "FROM pmp_sprints WHERE project_id = ? ORDER BY FIELD(status,'ACTIVE','PLANNING','COMPLETED'), start_date DESC, id DESC",
                projectId);

        List<Map<String, Object>> sprintTasks = db.list(
                "SELECT st.id AS link_id, st.sprint_id, st.task_id, st.story_points, st.sort_order, " +
                "t.wbs_code, t.title, t.task_type, t.status, t.priority, t.assignee_id, " +
                "COALESCE(NULLIF(u.display_name,''), u.username) AS assignee_name, " +
                "t.planned_start, t.planned_end, t.planned_hours, t.progress_pct " +
                "FROM pmp_sprint_tasks st " +
                "JOIN pmp_tasks t ON t.id = st.task_id " +
                "LEFT JOIN sys_users u ON u.id = t.assignee_id " +
                "WHERE t.project_id = ? ORDER BY st.sort_order ASC, st.id ASC", projectId);

        Map<Integer, List<Map<String, Object>>> bySprint = new HashMap<>();
        for (Map<String, Object> st : sprintTasks) {
            bySprint.computeIfAbsent(Db.i(st.get("sprintId")), k -> new ArrayList<>()).add(st);
        }

        for (Map<String, Object> sp : sprints) {
            Integer sid = Db.i(sp.get("id"));
            List<Map<String, Object>> list = bySprint.getOrDefault(sid, List.of());
            int totalPts = list.stream().mapToInt(m -> Db.i(m.get("storyPoints"))).sum();
            int donePts = list.stream().filter(m -> "DONE".equals(m.get("status"))).mapToInt(m -> Db.i(m.get("storyPoints"))).sum();
            long doneCount = list.stream().filter(m -> "DONE".equals(m.get("status"))).count();
            sp.put("tasks", list);
            sp.put("totalPoints", totalPts);
            sp.put("donePoints", donePts);
            sp.put("taskCount", list.size());
            sp.put("doneCount", doneCount);
        }

        List<Map<String, Object>> backlog = db.list(
                "SELECT t.id AS task_id, t.wbs_code, t.title, t.task_type, t.status, t.priority, t.assignee_id, " +
                "COALESCE(NULLIF(u.display_name,''), u.username) AS assignee_name, " +
                "t.planned_start, t.planned_end, t.planned_hours, t.progress_pct " +
                "FROM pmp_tasks t LEFT JOIN sys_users u ON u.id = t.assignee_id " +
                "WHERE t.project_id = ? AND t.task_type <> 'PHASE' " +
                "AND NOT EXISTS (SELECT 1 FROM pmp_sprint_tasks st WHERE st.task_id = t.id) " +
                "ORDER BY t.sort_order ASC, t.id ASC", projectId);

        return M.of("projectId", projectId, "sprints", sprints, "backlog", backlog);
    }

    @AuditLog(module = "PMP_SPRINT", action = "CREATE", summary = "创建敏捷迭代")
    @Transactional(rollbackFor = Exception.class)
    public PmpSprint createSprint(PmpEnhancementDtos.SprintReq req) {
        if (req.endDate().isBefore(req.startDate())) {
            throw BizException.bad("迭代结束日期不能早于开始日期");
        }
        guard.requireProjectWriteAccess(req.projectId());
        PmpSprint sp = new PmpSprint();
        sp.setProjectId(req.projectId());
        sp.setName(req.name().trim());
        sp.setGoal(V.opt(req.goal(), "迭代目标", 500));
        sp.setStatus("PLANNING");
        sp.setStartDate(req.startDate());
        sp.setEndDate(req.endDate());
        sp.setVelocityPoints(0);
        sp.setCreatedBy(CurrentUser.id());
        sprintMapper.insert(sp);
        return sp;
    }

    @AuditLog(module = "PMP_SPRINT", action = "START", summary = "启动敏捷迭代")
    @Transactional(rollbackFor = Exception.class)
    public PmpSprint startSprint(Integer sprintId) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectWriteAccess(sp.getProjectId());
        if (!"PLANNING".equals(sp.getStatus())) throw BizException.state("仅规划中迭代可启动");
        sp.setStatus("ACTIVE");
        sprintMapper.updateById(sp);
        return sp;
    }

    @AuditLog(module = "PMP_SPRINT", action = "COMPLETE", summary = "完成敏捷迭代")
    @Transactional(rollbackFor = Exception.class)
    public PmpSprint completeSprint(Integer sprintId) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectWriteAccess(sp.getProjectId());
        if ("COMPLETED".equals(sp.getStatus())) throw BizException.state("迭代已完成");
        // 未完成任务自动回退至 Backlog 待办池
        db.update("DELETE st FROM pmp_sprint_tasks st JOIN pmp_tasks t ON t.id = st.task_id WHERE st.sprint_id = ? AND t.status <> 'DONE'", sprintId);
        int velocity = Db.i(db.one("SELECT COALESCE(SUM(story_points),0) AS pts FROM pmp_sprint_tasks WHERE sprint_id = ?", sprintId).get("pts"));
        sp.setStatus("COMPLETED");
        sp.setVelocityPoints(velocity);
        sprintMapper.updateById(sp);
        return sp;
    }

    @AuditLog(module = "PMP_SPRINT", action = "DELETE", summary = "删除敏捷迭代")
    @Transactional(rollbackFor = Exception.class)
    public void deleteSprint(Integer sprintId) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectWriteAccess(sp.getProjectId());
        sprintMapper.deleteById(sprintId);
    }

    @AuditLog(module = "PMP_SPRINT", action = "ASSIGN_TASKS", summary = "规划任务进入迭代")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assignTasksToSprint(Integer sprintId, PmpEnhancementDtos.SprintAssignReq req) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectWriteAccess(sp.getProjectId());
        if ("COMPLETED".equals(sp.getStatus())) throw BizException.state("已完成迭代不可再移入任务");
        int defaultPts = req.defaultStoryPoints() != null ? req.defaultStoryPoints() : 3;

        for (Integer taskId : req.taskIds()) {
            PmpTask t = taskMapper.selectById(taskId);
            if (t == null || !Objects.equals(t.getProjectId(), sp.getProjectId())) {
                throw BizException.bad("任务不存在或不属于当前项目：" + taskId);
            }
            // 若已在其他迭代，先移出
            db.update("DELETE FROM pmp_sprint_tasks WHERE task_id = ?", taskId);
            PmpSprintTask st = new PmpSprintTask();
            st.setSprintId(sprintId);
            st.setTaskId(taskId);
            st.setStoryPoints(defaultPts);
            st.setSortOrder(0);
            st.setAddedAt(LocalDateTime.now());
            sprintTaskMapper.insert(st);
        }
        recalcSprintVelocity(sprintId);
        return getSprintBoard(sp.getProjectId());
    }

    @AuditLog(module = "PMP_SPRINT", action = "REMOVE_TASK", summary = "将任务移回待办池")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> removeTaskFromSprint(Integer sprintId, Integer taskId) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectWriteAccess(sp.getProjectId());
        db.update("DELETE FROM pmp_sprint_tasks WHERE sprint_id = ? AND task_id = ?", sprintId, taskId);
        recalcSprintVelocity(sprintId);
        return getSprintBoard(sp.getProjectId());
    }

    @AuditLog(module = "PMP_SPRINT", action = "UPDATE_POINTS", summary = "更新任务故事点")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateStoryPoints(Integer sprintId, Integer taskId, Integer storyPoints) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectWriteAccess(sp.getProjectId());
        int updated = db.update("UPDATE pmp_sprint_tasks SET story_points = ? WHERE sprint_id = ? AND task_id = ?",
                storyPoints, sprintId, taskId);
        if (updated == 0) throw BizException.notFound("该任务不在当前迭代中");
        recalcSprintVelocity(sprintId);
        return getSprintBoard(sp.getProjectId());
    }

    public Map<String, Object> getBurndown(Integer sprintId) {
        PmpSprint sp = requireSprint(sprintId);
        guard.requireProjectReadAccess(sp.getProjectId());
        List<Map<String, Object>> tasks = db.list(
                "SELECT st.story_points, t.status, t.actual_end, t.updated_at " +
                "FROM pmp_sprint_tasks st JOIN pmp_tasks t ON t.id = st.task_id WHERE st.sprint_id = ?", sprintId);
        int totalPts = tasks.stream().mapToInt(m -> Db.i(m.get("storyPoints"))).sum();

        LocalDate start = sp.getStartDate();
        LocalDate end = sp.getEndDate();
        long totalDays = Math.max(1, ChronoUnit.DAYS.between(start, end));
        LocalDate today = LocalDate.now();

        List<String> dates = new ArrayList<>();
        List<BigDecimal> ideal = new ArrayList<>();
        List<Integer> actual = new ArrayList<>();

        for (long d = 0; d <= totalDays; d++) {
            LocalDate cur = start.plusDays(d);
            dates.add(cur.toString().substring(5));
            BigDecimal idealRem = BigDecimal.valueOf(totalPts)
                    .multiply(BigDecimal.valueOf(totalDays - d))
                    .divide(BigDecimal.valueOf(totalDays), 1, RoundingMode.HALF_UP);
            ideal.add(idealRem);

            if (cur.isAfter(today) && !"COMPLETED".equals(sp.getStatus())) {
                actual.add(null);
            } else {
                int doneByDate = 0;
                for (Map<String, Object> t : tasks) {
                    if ("DONE".equals(t.get("status"))) {
                        LocalDate doneDate = t.get("actualEnd") instanceof LocalDate ad ? ad
                                : (t.get("updatedAt") instanceof LocalDateTime dt ? dt.toLocalDate() : start);
                        if (!doneDate.isAfter(cur)) {
                            doneByDate += Db.i(t.get("storyPoints"));
                        }
                    }
                }
                actual.add(Math.max(0, totalPts - doneByDate));
            }
        }
        return M.of("sprintId", sprintId, "sprintName", sp.getName(), "totalPoints", totalPts,
                "dates", dates, "ideal", ideal, "actual", actual);
    }

    private PmpSprint requireSprint(Integer sprintId) {
        PmpSprint sp = sprintMapper.selectById(sprintId);
        if (sp == null) throw BizException.notFound("迭代不存在");
        return sp;
    }

    private void recalcSprintVelocity(Integer sprintId) {
        Map<String, Object> r = db.one("SELECT COALESCE(SUM(story_points),0) AS pts FROM pmp_sprint_tasks WHERE sprint_id = ?", sprintId);
        int pts = r != null ? Db.i(r.get("pts")) : 0;
        db.update("UPDATE pmp_sprints SET velocity_points = ?, updated_at = NOW(3) WHERE id = ?", pts, sprintId);
    }
}
