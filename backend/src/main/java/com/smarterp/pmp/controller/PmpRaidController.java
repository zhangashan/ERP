package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpChangeRequest;
import com.smarterp.pmp.entity.PmpIssue;
import com.smarterp.pmp.entity.PmpRisk;
import com.smarterp.pmp.service.PmpRaidService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * RAID 风险登记册（含 5×5 热力矩阵）、问题日志与 CCB 变更控制控制器（接口 29~41）。
 */
@RestController
@RequestMapping("/api/v1/pmp")
@RequiredArgsConstructor
public class PmpRaidController {

    private final PmpRaidService raidService;

    // 29. 风险列表
    @GetMapping("/projects/{projectId}/risks")
    @RequirePerm({"pmp:risk:manage", "pmp:project:list"})
    public ApiResponse<PageResult<Map<String, Object>>> listRisks(
            @PathVariable Integer projectId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer probability,
            @RequestParam(required = false) Integer impact,
            @RequestParam(required = false) Integer minScore,
            PageQuery q) {
        return ApiResponse.ok(raidService.listRisks(projectId, category, status, probability, impact, minScore, q));
    }

    // 30. 5×5 风险概率-影响热力矩阵聚合
    @GetMapping("/projects/{projectId}/risks/matrix")
    @RequirePerm({"pmp:risk:manage", "pmp:project:list"})
    public ApiResponse<Map<String, Object>> getRiskMatrix(@PathVariable Integer projectId) {
        return ApiResponse.ok(raidService.getRiskMatrix(projectId));
    }

    // 31. 新增风险
    @PostMapping("/projects/{projectId}/risks")
    @RequirePerm("pmp:risk:manage")
    public ApiResponse<PmpRisk> createRisk(@PathVariable Integer projectId, @Valid @RequestBody PmpDtos.RiskReq req) {
        return ApiResponse.ok(raidService.createRisk(projectId, req));
    }

    // 32. 更新风险
    @PutMapping("/risks/{id}")
    @RequirePerm("pmp:risk:manage")
    public ApiResponse<PmpRisk> updateRisk(@PathVariable Integer id, @Valid @RequestBody PmpDtos.RiskReq req) {
        return ApiResponse.ok(raidService.updateRisk(id, req));
    }

    // 33. 删除风险
    @DeleteMapping("/risks/{id}")
    @RequirePerm("pmp:risk:manage")
    public ApiResponse<Void> deleteRisk(@PathVariable Integer id) {
        raidService.deleteRisk(id);
        return ApiResponse.ok();
    }

    // 34. 问题日志列表
    @GetMapping("/projects/{projectId}/issues")
    @RequirePerm({"pmp:issue:manage", "pmp:project:list"})
    public ApiResponse<PageResult<Map<String, Object>>> listIssues(
            @PathVariable Integer projectId,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer ownerId,
            PageQuery q) {
        return ApiResponse.ok(raidService.listIssues(projectId, severity, status, ownerId, q));
    }

    // 35. 新增问题
    @PostMapping("/projects/{projectId}/issues")
    @RequirePerm("pmp:issue:manage")
    public ApiResponse<PmpIssue> createIssue(@PathVariable Integer projectId, @Valid @RequestBody PmpDtos.IssueReq req) {
        return ApiResponse.ok(raidService.createIssue(projectId, req));
    }

    // 36. 更新问题
    @PutMapping("/issues/{id}")
    @RequirePerm("pmp:issue:manage")
    public ApiResponse<PmpIssue> updateIssue(@PathVariable Integer id, @Valid @RequestBody PmpDtos.IssueReq req) {
        return ApiResponse.ok(raidService.updateIssue(id, req));
    }

    // 37. 删除问题
    @DeleteMapping("/issues/{id}")
    @RequirePerm("pmp:issue:manage")
    public ApiResponse<Void> deleteIssue(@PathVariable Integer id) {
        raidService.deleteIssue(id);
        return ApiResponse.ok();
    }

    // 38. CCB 变更单列表
    @GetMapping("/projects/{projectId}/changes")
    @RequirePerm({"pmp:change:manage", "pmp:project:list"})
    public ApiResponse<PageResult<Map<String, Object>>> listChanges(
            @PathVariable Integer projectId,
            @RequestParam(required = false) String status,
            PageQuery q) {
        return ApiResponse.ok(raidService.listChanges(projectId, status, q));
    }

    // 39. 新建 CCB 变更单
    @PostMapping("/projects/{projectId}/changes")
    @RequirePerm("pmp:change:manage")
    public ApiResponse<PmpChangeRequest> createChange(
            @PathVariable Integer projectId, @Valid @RequestBody PmpDtos.ChangeRequestReq req) {
        return ApiResponse.ok(raidService.createChangeRequest(projectId, req));
    }

    // 40. 更新或提交 CCB 变更单（仅 DRAFT 允许）
    @PutMapping("/changes/{id}")
    @RequirePerm("pmp:change:manage")
    public ApiResponse<PmpChangeRequest> updateChange(
            @PathVariable Integer id, @Valid @RequestBody PmpDtos.ChangeRequestReq req) {
        return ApiResponse.ok(raidService.updateChangeRequest(id, req));
    }

    // 41. CCB 审批（原子事务调整 BAC + 写 audit_logs）
    @PostMapping("/changes/{id}/review")
    @RequirePerm("pmp:change:approve")
    public ApiResponse<Map<String, Object>> reviewChange(
            @PathVariable Integer id, @Valid @RequestBody PmpDtos.ChangeReviewReq req) {
        return ApiResponse.ok(raidService.reviewChangeRequest(id, req));
    }
}
