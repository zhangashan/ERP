package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpErpLink;
import com.smarterp.pmp.entity.PmpProject;
import com.smarterp.pmp.entity.PmpStakeholder;
import com.smarterp.pmp.service.PmpProjectService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 项目组合、立项、干系人登记册与 ERP 业务单据联动控制器（接口 1~12）。
 */
@RestController
@RequestMapping("/api/v1/pmp")
@RequiredArgsConstructor
public class PmpProjectController {

    private final PmpProjectService projectService;

    // 1. 项目列表 + 组合汇总
    @GetMapping("/projects")
    @RequirePerm("pmp:project:list")
    public ApiResponse<PageResult<Map<String, Object>>> listProjects(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String phase,
            @RequestParam(required = false) String health,
            @RequestParam(required = false) Integer pmUserId,
            @RequestParam(required = false) Integer customerId,
            PageQuery q) {
        return ApiResponse.ok(projectService.listProjects(keyword, phase, health, pmUserId, customerId, q));
    }

    // 2. 项目详情（章程 + 干系人计数 + 实时 EVM 摘要 + 关联 ERP 单据汇总）
    @GetMapping("/projects/{id}")
    @RequirePerm("pmp:project:list")
    public ApiResponse<Map<String, Object>> getProject(@PathVariable Integer id) {
        return ApiResponse.ok(projectService.getProjectDetail(id));
    }

    // 3. 新建项目
    @PostMapping("/projects")
    @RequirePerm("pmp:project:add")
    public ApiResponse<PmpProject> createProject(@Valid @RequestBody PmpDtos.ProjectReq req) {
        return ApiResponse.ok(projectService.createProject(req));
    }

    // 4. 更新项目
    @PutMapping("/projects/{id}")
    @RequirePerm("pmp:project:edit")
    public ApiResponse<PmpProject> updateProject(@PathVariable Integer id, @Valid @RequestBody PmpDtos.ProjectReq req) {
        return ApiResponse.ok(projectService.updateProject(id, req));
    }

    // 5. 删除项目（级联清理子表 + 写审计日志）
    @DeleteMapping("/projects/{id}")
    @RequirePerm("pmp:project:remove")
    public ApiResponse<Void> deleteProject(@PathVariable Integer id) {
        projectService.deleteProject(id);
        return ApiResponse.ok();
    }

    // 6. 干系人列表 + 权力/利益四象限统计
    @GetMapping("/projects/{projectId}/stakeholders")
    @RequirePerm("pmp:project:list")
    public ApiResponse<Map<String, Object>> listStakeholders(@PathVariable Integer projectId) {
        return ApiResponse.ok(projectService.listStakeholders(projectId));
    }

    // 7. 新增干系人
    @PostMapping("/projects/{projectId}/stakeholders")
    @RequirePerm("pmp:project:edit")
    public ApiResponse<PmpStakeholder> createStakeholder(
            @PathVariable Integer projectId, @Valid @RequestBody PmpDtos.StakeholderReq req) {
        return ApiResponse.ok(projectService.createStakeholder(projectId, req));
    }

    // 8. 更新干系人
    @PutMapping("/stakeholders/{id}")
    @RequirePerm("pmp:project:edit")
    public ApiResponse<PmpStakeholder> updateStakeholder(
            @PathVariable Integer id, @Valid @RequestBody PmpDtos.StakeholderReq req) {
        return ApiResponse.ok(projectService.updateStakeholder(id, req));
    }

    // 9. 删除干系人
    @DeleteMapping("/stakeholders/{id}")
    @RequirePerm("pmp:project:edit")
    public ApiResponse<Void> deleteStakeholder(@PathVariable Integer id) {
        projectService.deleteStakeholder(id);
        return ApiResponse.ok();
    }

    // 10. 查询项目关联 ERP 单据（含实时状态/金额 + 已入库采购汇总）
    @GetMapping("/projects/{projectId}/erp-links")
    @RequirePerm("pmp:project:list")
    public ApiResponse<Map<String, Object>> listErpLinks(
            @PathVariable Integer projectId,
            @RequestParam(required = false) String linkType) {
        return ApiResponse.ok(projectService.listErpLinks(projectId, linkType));
    }

    // 11. 关联 ERP 单据（采购/组装/销售）
    @PostMapping("/projects/{projectId}/erp-links")
    @RequirePerm("pmp:project:edit")
    public ApiResponse<PmpErpLink> createErpLink(
            @PathVariable Integer projectId, @Valid @RequestBody PmpDtos.ErpLinkReq req) {
        return ApiResponse.ok(projectService.createErpLink(projectId, req));
    }

    // 12. 解除 ERP 单据关联
    @DeleteMapping("/erp-links/{id}")
    @RequirePerm("pmp:project:edit")
    public ApiResponse<Void> deleteErpLink(@PathVariable Integer id) {
        projectService.deleteErpLink(id);
        return ApiResponse.ok();
    }
}
