package com.smarterp.pmp.service;

import com.smarterp.audit.AuditLog;
import com.smarterp.common.*;
import com.smarterp.pmp.dto.PmpEnhancementDtos;
import com.smarterp.pmp.entity.*;
import com.smarterp.pmp.mapper.*;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * PMP 项目模板库服务：内置/自定义模板管理、一键按模板生成新项目标准 WBS 任务树与里程碑。
 */
@Service
@RequiredArgsConstructor
public class PmpTemplateService {
    private final PmpProjectTemplateMapper templateMapper;
    private final PmpProjectTemplateTaskMapper templateTaskMapper;
    private final PmpProjectMapper projectMapper;
    private final PmpTaskMapper taskMapper;
    private final Db db;

    public List<Map<String, Object>> listTemplates(String category, String keyword) {
        Db.Where w = new Db.Where().eq("t.category", category);
        if (!V.blank(keyword)) {
            String k = Db.Where.pattern(keyword);
            w.and("(t.name LIKE ? OR t.code LIKE ? OR t.description LIKE ?)", k, k, k);
        }
        String sql = "SELECT t.id, t.code, t.name, t.category, t.description, t.default_duration_days, t.is_builtin, " +
                "t.created_at, t.updated_at, " +
                "(SELECT COUNT(*) FROM pmp_project_template_tasks tt WHERE tt.template_id = t.id) AS task_count, " +
                "(SELECT COUNT(*) FROM pmp_project_template_tasks tt WHERE tt.template_id = t.id AND tt.task_type = 'MILESTONE') AS milestone_count, " +
                "(SELECT COALESCE(SUM(tt.planned_hours),0) FROM pmp_project_template_tasks tt WHERE tt.template_id = t.id) AS total_planned_hours " +
                "FROM pmp_project_templates t " + w.sql() + " ORDER BY t.is_builtin DESC, t.id ASC";
        return db.list(sql, w.args());
    }

    public Map<String, Object> detail(Integer id) {
        Map<String, Object> head = db.one(
                "SELECT id, code, name, category, description, default_duration_days, is_builtin, created_at, updated_at " +
                "FROM pmp_project_templates WHERE id = ?", id);
        if (head == null) throw BizException.notFound("项目模板不存在");
        List<Map<String, Object>> tasks = db.list(
                "SELECT id, template_id, parent_wbs_code, wbs_code, title, task_type, priority, " +
                "offset_start_days, duration_days, planned_hours, sort_order " +
                "FROM pmp_project_template_tasks WHERE template_id = ? ORDER BY sort_order ASC, id ASC", id);
        head.put("tasks", tasks);
        return head;
    }

    @AuditLog(module = "PMP_TEMPLATE", action = "CREATE", summary = "新建自定义项目模板")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(PmpEnhancementDtos.TemplateReq req) {
        String code = V.blank(req.code()) ? V.orderNo("TPL") : req.code().trim();
        if (db.exists("SELECT COUNT(*) FROM pmp_project_templates WHERE code = ?", code)) {
            throw BizException.of(ErrorCode.DUPLICATE, "模板编码已存在：" + code);
        }
        PmpProjectTemplate tpl = new PmpProjectTemplate();
        tpl.setCode(code);
        tpl.setName(req.name().trim());
        tpl.setCategory(req.category().trim());
        tpl.setDescription(req.description());
        tpl.setDefaultDurationDays(req.defaultDurationDays() != null ? req.defaultDurationDays() : 30);
        tpl.setIsBuiltin(0);
        tpl.setCreatedBy(CurrentUser.id());
        templateMapper.insert(tpl);
        saveTemplateTasks(tpl.getId(), req.tasks());
        return detail(tpl.getId());
    }

    @AuditLog(module = "PMP_TEMPLATE", action = "UPDATE", summary = "更新项目模板")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, PmpEnhancementDtos.TemplateReq req) {
        PmpProjectTemplate tpl = templateMapper.selectById(id);
        if (tpl == null) throw BizException.notFound("项目模板不存在");
        tpl.setName(req.name().trim());
        tpl.setCategory(req.category().trim());
        tpl.setDescription(req.description());
        tpl.setDefaultDurationDays(req.defaultDurationDays() != null ? req.defaultDurationDays() : tpl.getDefaultDurationDays());
        templateMapper.updateById(tpl);
        db.update("DELETE FROM pmp_project_template_tasks WHERE template_id = ?", id);
        saveTemplateTasks(id, req.tasks());
        return detail(id);
    }

    @AuditLog(module = "PMP_TEMPLATE", action = "DELETE", summary = "删除自定义项目模板")
    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        PmpProjectTemplate tpl = templateMapper.selectById(id);
        if (tpl == null) throw BizException.notFound("项目模板不存在");
        if (Integer.valueOf(1).equals(tpl.getIsBuiltin())) {
            throw BizException.state("系统内置标准模板禁止删除");
        }
        templateMapper.deleteById(id);
    }

    @AuditLog(module = "PMP_TEMPLATE", action = "APPLY", summary = "按项目模板一键创建项目")
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> applyTemplate(Integer templateId, PmpEnhancementDtos.ApplyTemplateReq req) {
        PmpProjectTemplate tpl = templateMapper.selectById(templateId);
        if (tpl == null) throw BizException.notFound("项目模板不存在");

        List<Map<String, Object>> tplTasks = db.list(
                "SELECT parent_wbs_code, wbs_code, title, task_type, priority, offset_start_days, duration_days, planned_hours, sort_order " +
                "FROM pmp_project_template_tasks WHERE template_id = ? ORDER BY sort_order ASC, id ASC", templateId);

        String projectCode = V.blank(req.projectCode()) ? V.orderNo("PRJ") : req.projectCode().trim();
        if (db.exists("SELECT COUNT(*) FROM pmp_projects WHERE code = ?", projectCode)) {
            throw BizException.of(ErrorCode.DUPLICATE, "项目编码已存在：" + projectCode);
        }

        LocalDate start = req.plannedStartDate();
        LocalDate end = start.plusDays(Math.max(1, tpl.getDefaultDurationDays() != null ? tpl.getDefaultDurationDays() : 30));

        PmpProject proj = new PmpProject();
        proj.setCode(projectCode);
        proj.setName(req.projectName().trim());
        proj.setCustomerId(req.customerId());
        proj.setPmUserId(req.pmUserId() != null ? req.pmUserId() : CurrentUser.id());
        proj.setSponsorName(V.opt(req.sponsorName(), "发起人", 64));
        proj.setCharterSummary(!V.blank(req.charterSummary()) ? req.charterSummary()
                : "基于模板【" + tpl.getName() + "】一键创建的标准项目");
        proj.setPhase("PLANNING");
        proj.setHealth("GREEN");
        proj.setPlannedStartDate(start);
        proj.setPlannedEndDate(end);
        proj.setBudgetBac(req.budgetBac() != null ? req.budgetBac() : BigDecimal.ZERO);
        proj.setProgressPct(BigDecimal.ZERO);
        projectMapper.insert(proj);

        Map<String, Integer> wbsToId = new HashMap<>();
        int createdTasks = 0;
        for (Map<String, Object> tt : tplTasks) {
            String wbs = Db.s(tt.get("wbsCode"));
            String parentWbs = Db.s(tt.get("parentWbsCode"));
            int offset = Db.i(tt.get("offsetStartDays"));
            int dur = Db.i(tt.get("durationDays"));
            LocalDate tStart = start.plusDays(Math.max(0, offset));
            LocalDate tEnd = dur > 0 ? tStart.plusDays(dur) : tStart;

            PmpTask task = new PmpTask();
            task.setProjectId(proj.getId());
            task.setParentId(!V.blank(parentWbs) ? wbsToId.get(parentWbs) : null);
            task.setWbsCode(wbs);
            task.setTitle(Db.s(tt.get("title")));
            task.setTaskType(Db.s(tt.get("taskType")));
            task.setStatus("TODO");
            task.setPriority(Db.s(tt.get("priority")));
            task.setAssigneeId(proj.getPmUserId());
            task.setPlannedStart(tStart);
            task.setPlannedEnd(tEnd);
            task.setPlannedHours(Db.d(tt.get("plannedHours")));
            task.setActualHours(BigDecimal.ZERO);
            task.setPlannedValuePv(BigDecimal.ZERO);
            task.setProgressPct(BigDecimal.ZERO);
            task.setIsCriticalPath("MILESTONE".equals(task.getTaskType()));
            task.setSortOrder(Db.i(tt.get("sortOrder")));
            taskMapper.insert(task);

            wbsToId.put(wbs, task.getId());
            createdTasks++;
        }

        return M.of("project", proj, "createdTaskCount", createdTasks, "templateName", tpl.getName());
    }

    private void saveTemplateTasks(Integer templateId, List<PmpEnhancementDtos.TemplateTaskReq> tasks) {
        int idx = 1;
        for (PmpEnhancementDtos.TemplateTaskReq r : tasks) {
            String type = V.blank(r.taskType()) ? "TASK" : V.oneOf(r.taskType(), "taskType", "PHASE", "TASK", "MILESTONE");
            String prio = V.blank(r.priority()) ? "MEDIUM" : V.oneOf(r.priority(), "priority", "LOW", "MEDIUM", "HIGH", "CRITICAL");
            PmpProjectTemplateTask tt = new PmpProjectTemplateTask();
            tt.setTemplateId(templateId);
            tt.setParentWbsCode(V.blank(r.parentWbsCode()) ? null : r.parentWbsCode().trim());
            tt.setWbsCode(r.wbsCode().trim());
            tt.setTitle(r.title().trim());
            tt.setTaskType(type);
            tt.setPriority(prio);
            tt.setOffsetStartDays(r.offsetStartDays() != null ? Math.max(0, r.offsetStartDays()) : 0);
            tt.setDurationDays(r.durationDays() != null ? Math.max(0, r.durationDays()) : ("MILESTONE".equals(type) ? 0 : 3));
            tt.setPlannedHours(r.plannedHours() != null ? r.plannedHours() : ("TASK".equals(type) ? new BigDecimal("8.00") : BigDecimal.ZERO));
            tt.setSortOrder(r.sortOrder() != null ? r.sortOrder() : idx);
            templateTaskMapper.insert(tt);
            idx++;
        }
    }
}
