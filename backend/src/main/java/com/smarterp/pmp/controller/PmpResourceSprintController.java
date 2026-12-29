package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.pmp.dto.PmpEnhancementDtos;
import com.smarterp.pmp.entity.PmpSprint;
import com.smarterp.pmp.service.PmpResourceSprintService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/pmp")
@RequiredArgsConstructor
public class PmpResourceSprintController {
    private final PmpResourceSprintService service;

    @GetMapping("/resources/workload")
    @RequirePerm("pmp:sprint:list")
    public ApiResponse<Map<String, Object>> workload(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false, defaultValue = "6") Integer weeks,
            @RequestParam(required = false) Integer projectId) {
        return ApiResponse.ok(service.resourceWorkload(startDate, weeks, projectId));
    }

    @PutMapping("/resources/capacity/{userId}")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<Map<String, Object>> updateCapacity(@PathVariable Integer userId,
                                                           @Valid @RequestBody PmpEnhancementDtos.CapacityReq req) {
        return ApiResponse.ok(service.updateMemberCapacity(userId, req.weeklyHoursLimit()));
    }

    @GetMapping("/sprints/board")
    @RequirePerm("pmp:sprint:list")
    public ApiResponse<Map<String, Object>> board(@RequestParam Integer projectId) {
        return ApiResponse.ok(service.getSprintBoard(projectId));
    }

    @PostMapping("/sprints")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<PmpSprint> createSprint(@Valid @RequestBody PmpEnhancementDtos.SprintReq req) {
        return ApiResponse.ok(service.createSprint(req));
    }

    @PostMapping("/sprints/{sprintId}/start")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<PmpSprint> startSprint(@PathVariable Integer sprintId) {
        return ApiResponse.ok(service.startSprint(sprintId));
    }

    @PostMapping("/sprints/{sprintId}/complete")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<PmpSprint> completeSprint(@PathVariable Integer sprintId) {
        return ApiResponse.ok(service.completeSprint(sprintId));
    }

    @DeleteMapping("/sprints/{sprintId}")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<Void> deleteSprint(@PathVariable Integer sprintId) {
        service.deleteSprint(sprintId);
        return ApiResponse.ok();
    }

    @PostMapping("/sprints/{sprintId}/tasks")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<Map<String, Object>> assignTasks(@PathVariable Integer sprintId,
                                                        @Valid @RequestBody PmpEnhancementDtos.SprintAssignReq req) {
        return ApiResponse.ok(service.assignTasksToSprint(sprintId, req));
    }

    @DeleteMapping("/sprints/{sprintId}/tasks/{taskId}")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<Map<String, Object>> removeTask(@PathVariable Integer sprintId, @PathVariable Integer taskId) {
        return ApiResponse.ok(service.removeTaskFromSprint(sprintId, taskId));
    }

    @PatchMapping("/sprints/{sprintId}/tasks/{taskId}/points")
    @RequirePerm("pmp:sprint:manage")
    public ApiResponse<Map<String, Object>> updatePoints(@PathVariable Integer sprintId, @PathVariable Integer taskId,
                                                         @Valid @RequestBody PmpEnhancementDtos.StoryPointsReq req) {
        return ApiResponse.ok(service.updateStoryPoints(sprintId, taskId, req.storyPoints()));
    }

    @GetMapping("/sprints/{sprintId}/burndown")
    @RequirePerm("pmp:sprint:list")
    public ApiResponse<Map<String, Object>> burndown(@PathVariable Integer sprintId) {
        return ApiResponse.ok(service.getBurndown(sprintId));
    }
}
