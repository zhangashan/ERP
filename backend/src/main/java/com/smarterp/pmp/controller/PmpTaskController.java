package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpTask;
import com.smarterp.pmp.entity.PmpTaskDependency;
import com.smarterp.pmp.entity.PmpTimesheet;
import com.smarterp.pmp.service.PmpTaskService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * WBS 任务、看板、甘特图、依赖、CPM 关键路径与工时日志控制器（接口 13~23）。
 */
@RestController
@RequestMapping("/api/v1/pmp")
@RequiredArgsConstructor
public class PmpTaskController {

    private final PmpTaskService taskService;

    // 13. WBS 任务列表（TREE/FLAT/KANBAN）+ 依赖关系
    @GetMapping("/projects/{projectId}/tasks")
    @RequirePerm("pmp:task:list")
    public ApiResponse<Map<String, Object>> listTasks(
            @PathVariable Integer projectId,
            @RequestParam(required = false, defaultValue = "TREE") String view,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer assigneeId,
            @RequestParam(required = false) String priority,
            @RequestParam(required = false) Boolean onlyCritical) {
        return ApiResponse.ok(taskService.listTasks(projectId, view, status, assigneeId, priority, onlyCritical));
    }

    // 14. 新增 WBS 任务
    @PostMapping("/projects/{projectId}/tasks")
    @RequirePerm("pmp:task:add")
    public ApiResponse<PmpTask> createTask(@PathVariable Integer projectId, @Valid @RequestBody PmpDtos.TaskReq req) {
        return ApiResponse.ok(taskService.createTask(projectId, req));
    }

    // 15. 更新 WBS 任务（自动重算父阶段与项目整体进度）
    @PutMapping("/tasks/{id}")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<PmpTask> updateTask(@PathVariable Integer id, @Valid @RequestBody PmpDtos.TaskReq req) {
        return ApiResponse.ok(taskService.updateTask(id, req));
    }

    // 16. 看板状态快速流转
    @PatchMapping("/tasks/{id}/status")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<PmpTask> patchTaskStatus(@PathVariable Integer id, @Valid @RequestBody PmpDtos.TaskStatusPatchReq req) {
        return ApiResponse.ok(taskService.patchTaskStatus(id, req));
    }

    // 17. 删除任务（有子任务且 cascade=false 返回 40922）
    @DeleteMapping("/tasks/{id}")
    @RequirePerm("pmp:task:remove")
    public ApiResponse<Void> deleteTask(
            @PathVariable Integer id,
            @RequestParam(required = false, defaultValue = "false") boolean cascade) {
        taskService.deleteTask(id, cascade);
        return ApiResponse.ok();
    }

    // 18. 新增任务依赖（DAG 环检测，成环返回 40921）
    @PostMapping("/projects/{projectId}/dependencies")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<PmpTaskDependency> createDependency(
            @PathVariable Integer projectId, @Valid @RequestBody PmpDtos.DependencyReq req) {
        return ApiResponse.ok(taskService.createDependency(projectId, req));
    }

    // 19. 删除任务依赖
    @DeleteMapping("/dependencies/{id}")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Void> deleteDependency(@PathVariable Integer id) {
        taskService.deleteDependency(id);
        return ApiResponse.ok();
    }

    // 20. CPM 关键路径法计算
    @GetMapping("/projects/{projectId}/cpm")
    @RequirePerm("pmp:task:list")
    public ApiResponse<PmpDtos.CpmResult> calculateCpm(
            @PathVariable Integer projectId,
            @RequestParam(required = false, defaultValue = "false") boolean persist) {
        return ApiResponse.ok(taskService.calculateCpm(projectId, persist));
    }

    // 21. 工时日志分页查询
    @GetMapping("/projects/{projectId}/timesheets")
    @RequirePerm("pmp:task:list")
    public ApiResponse<PageResult<Map<String, Object>>> listTimesheets(
            @PathVariable Integer projectId,
            @RequestParam(required = false) Integer taskId,
            @RequestParam(required = false) Integer userId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            PageQuery q) {
        return ApiResponse.ok(taskService.listTimesheets(projectId, taskId, userId, startDate, endDate, q));
    }

    // 22. 填报任务工时（同事务累加 actual_hours）
    @PostMapping("/tasks/{taskId}/timesheets")
    @RequirePerm("pmp:task:log-time")
    public ApiResponse<PmpTimesheet> logTimesheet(
            @PathVariable Integer taskId, @Valid @RequestBody PmpDtos.TimesheetReq req) {
        return ApiResponse.ok(taskService.logTimesheet(taskId, req));
    }

    // 23. 删除工时日志（同事务扣减 actual_hours）
    @DeleteMapping("/timesheets/{id}")
    @RequirePerm("pmp:task:log-time")
    public ApiResponse<Void> deleteTimesheet(@PathVariable Long id) {
        taskService.deleteTimesheet(id);
        return ApiResponse.ok();
    }
}
