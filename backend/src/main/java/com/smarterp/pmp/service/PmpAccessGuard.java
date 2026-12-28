package com.smarterp.pmp.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * PMP 记录级权限与仓库数据范围校验（HIGH-03 / HIGH-05）。
 * 管理员判定与仓库授权完全复用 {@link LoginUser#isAdmin()} / {@link LoginUser#canAccess(Integer)}
 * 以及 {@link CurrentUser#checkWarehouse(Integer)}。
 *
 * 项目参与判定（无成员表、不改表结构）：admin、项目经理，或在该项目下作为
 * 任务负责人、风险/问题责任人、变更申请人、工时填报人、经验作者出现；
 * 干系人无 user_id，按姓名（trim 后）严格等于当前用户的非空用户名或非空完整姓名，
 * 或联系方式（trim 后）严格等于当前用户的非空用户名判定；不做子串匹配。
 */
@Component
@RequiredArgsConstructor
public class PmpAccessGuard {

    private final PmpProjectMapper projectMapper;
    private final PmpTaskMapper taskMapper;
    private final PmpRiskMapper riskMapper;
    private final PmpIssueMapper issueMapper;
    private final PmpChangeRequestMapper changeRequestMapper;
    private final PmpTimesheetMapper timesheetMapper;
    private final PmpLessonLearnedMapper lessonMapper;
    private final PmpStakeholderMapper stakeholderMapper;

    public LoginUser me() {
        return CurrentUser.get();
    }

    public PmpProject requireProject(Integer projectId) {
        PmpProject p = projectMapper.selectById(projectId);
        if (p == null) throw BizException.notFound("项目不存在");
        return p;
    }

    /** 项目级写操作：仅 admin 或该项目项目经理。 */
    public void requireProjectManager(Integer projectId) {
        requireProjectManager(requireProject(projectId));
    }

    public void requireProjectManager(PmpProject project) {
        LoginUser u = me();
        if (u.isAdmin()) return;
        if (project != null && Objects.equals(project.getPmUserId(), u.id())) return;
        throw BizException.of(ErrorCode.FORBIDDEN, "仅项目经理或管理员可执行该操作");
    }

    public void requireProjectReadAccess(Integer projectId) {
        requireProjectReadAccess(requireProject(projectId), me());
    }

    public void requireProjectReadAccess(PmpProject project, LoginUser me) {
        if (canAccessProject(project, me)) return;
        throw BizException.of(ErrorCode.FORBIDDEN, "无权访问该项目");
    }

    public void requireProjectWriteAccess(Integer projectId) {
        requireProjectWriteAccess(requireProject(projectId), me());
    }

    /** 创建类写操作：admin、项目经理或项目参与人。 */
    public void requireProjectWriteAccess(PmpProject project, LoginUser me) {
        if (canAccessProject(project, me)) return;
        throw BizException.of(ErrorCode.FORBIDDEN, "无权在该项目下执行写操作");
    }

    /**
     * 当前用户可访问的项目 ID。admin 返回 null，表示不限制。
     */
    public Set<Integer> accessibleProjectIds(LoginUser me) {
        if (me == null || me.isAdmin()) return null;
        Set<Integer> ids = new HashSet<>();
        Integer uid = me.id();
        List<PmpProject> managed = projectMapper.selectList(
                new LambdaQueryWrapper<PmpProject>().eq(PmpProject::getPmUserId, uid));
        for (PmpProject p : managed) ids.add(p.getId());

        for (PmpTask t : taskMapper.selectList(new LambdaQueryWrapper<PmpTask>().eq(PmpTask::getAssigneeId, uid))) {
            if (t.getProjectId() != null) ids.add(t.getProjectId());
        }
        for (PmpRisk r : riskMapper.selectList(new LambdaQueryWrapper<PmpRisk>().eq(PmpRisk::getOwnerId, uid))) {
            if (r.getProjectId() != null) ids.add(r.getProjectId());
        }
        for (PmpIssue i : issueMapper.selectList(new LambdaQueryWrapper<PmpIssue>().eq(PmpIssue::getOwnerId, uid))) {
            if (i.getProjectId() != null) ids.add(i.getProjectId());
        }
        for (PmpChangeRequest c : changeRequestMapper.selectList(
                new LambdaQueryWrapper<PmpChangeRequest>().eq(PmpChangeRequest::getRequesterId, uid))) {
            if (c.getProjectId() != null) ids.add(c.getProjectId());
        }
        for (PmpTimesheet ts : timesheetMapper.selectList(
                new LambdaQueryWrapper<PmpTimesheet>().eq(PmpTimesheet::getUserId, uid))) {
            if (ts.getProjectId() != null) ids.add(ts.getProjectId());
        }
        for (PmpLessonLearned l : lessonMapper.selectList(
                new LambdaQueryWrapper<PmpLessonLearned>().eq(PmpLessonLearned::getAuthorId, uid))) {
            if (l.getProjectId() != null) ids.add(l.getProjectId());
        }
        addStakeholderProjects(ids, me);
        return ids;
    }

    public boolean canAccessProject(PmpProject project, LoginUser me) {
        if (project == null || me == null) return false;
        if (me.isAdmin()) return true;
        if (Objects.equals(project.getPmUserId(), me.id())) return true;
        Set<Integer> ids = accessibleProjectIds(me);
        return ids != null && ids.contains(project.getId());
    }

    private void addStakeholderProjects(Set<Integer> ids, LoginUser me) {
        String display = me.displayName();
        String username = me.username();
        List<PmpStakeholder> all = stakeholderMapper.selectList(null);
        for (PmpStakeholder s : all) {
            if (s.getProjectId() == null) continue;
            if (matchesStakeholder(s, display, username)) ids.add(s.getProjectId());
        }
    }

    private boolean matchesStakeholder(PmpStakeholder s, String display, String username) {
        String name = trimToNull(s.getName());
        String contact = trimToNull(s.getContactInfo());
        String user = trimToNull(username);
        String fullName = trimToNull(display);
        if (name != null) {
            if (user != null && name.equals(user)) return true;
            if (fullName != null && name.equals(fullName)) return true;
        }
        return contact != null && user != null && contact.equals(user);
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 任务写操作：admin、所属项目项目经理或该任务负责人。 */
    public void requireTaskWriter(PmpTask task) {
        LoginUser u = me();
        if (u.isAdmin()) return;
        if (task.getAssigneeId() != null && Objects.equals(task.getAssigneeId(), u.id())) return;
        PmpProject p = requireProject(task.getProjectId());
        if (Objects.equals(p.getPmUserId(), u.id())) return;
        throw BizException.of(ErrorCode.FORBIDDEN, "仅任务负责人、项目经理或管理员可修改该任务");
    }

    /** 记录写操作：admin、所属项目项目经理或记录责任人/作者/申请人。 */
    public void requireOwnerOrProjectManager(Integer projectId, Integer ownerId, String message) {
        LoginUser u = me();
        if (u.isAdmin()) return;
        if (ownerId != null && Objects.equals(ownerId, u.id())) return;
        PmpProject p = requireProject(projectId);
        if (Objects.equals(p.getPmUserId(), u.id())) return;
        throw BizException.of(ErrorCode.FORBIDDEN, message);
    }

    /** 工时/成本删除：admin、记录创建人或所属项目项目经理。 */
    public void requireRecordOwnerOrProjectManager(Integer projectId, Integer creatorId, String message) {
        requireOwnerOrProjectManager(projectId, creatorId, message);
    }

    /**
     * HIGH-03：复用现有仓库隔离。非 admin 且单据仓库不在授权集合时，
     * {@link CurrentUser#checkWarehouse(Integer)} 抛出 WAREHOUSE_FORBIDDEN（HTTP 403）。
     */
    public void checkWarehouse(Integer warehouseId) {
        CurrentUser.checkWarehouse(warehouseId);
    }

    public boolean canAccessWarehouse(Integer warehouseId) {
        return me().canAccess(warehouseId);
    }
}
