package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.pmp.dto.PmpDtos;
import com.smarterp.pmp.entity.PmpCostEntry;
import com.smarterp.pmp.entity.PmpEvmSnapshot;
import com.smarterp.pmp.service.PmpEvmService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * EVM 挣值管理与成本监控控制器（接口 24~28）。
 */
@RestController
@RequestMapping("/api/v1/pmp")
@RequiredArgsConstructor
public class PmpEvmController {

    private final PmpEvmService evmService;

    // 24. 实时计算项目 EVM 指标、成本构成与 S 曲线
    @GetMapping("/projects/{projectId}/evm")
    @RequirePerm("pmp:evm:view")
    public ApiResponse<PmpDtos.EvmResult> getProjectEvm(@PathVariable Integer projectId) {
        return ApiResponse.ok(evmService.getProjectEvm(projectId));
    }

    // 25. 手动留存当日 EVM 快照（upsert）
    @PostMapping("/projects/{projectId}/evm/snapshot")
    @RequirePerm("pmp:evm:cost-add")
    public ApiResponse<PmpEvmSnapshot> saveSnapshot(@PathVariable Integer projectId) {
        return ApiResponse.ok(evmService.saveSnapshot(projectId));
    }

    // 26. 成本明细分页查询
    @GetMapping("/projects/{projectId}/costs")
    @RequirePerm("pmp:evm:view")
    public ApiResponse<PageResult<Map<String, Object>>> listCosts(
            @PathVariable Integer projectId,
            @RequestParam(required = false) String costType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            PageQuery q) {
        return ApiResponse.ok(evmService.listCosts(projectId, costType, startDate, endDate, q));
    }

    // 27. 新增成本明细
    @PostMapping("/projects/{projectId}/costs")
    @RequirePerm("pmp:evm:cost-add")
    public ApiResponse<PmpCostEntry> createCost(
            @PathVariable Integer projectId, @Valid @RequestBody PmpDtos.CostEntryReq req) {
        return ApiResponse.ok(evmService.createCost(projectId, req));
    }

    // 28. 删除成本明细
    @DeleteMapping("/costs/{id}")
    @RequirePerm("pmp:evm:cost-add")
    public ApiResponse<Void> deleteCost(@PathVariable Long id) {
        evmService.deleteCost(id);
        return ApiResponse.ok();
    }
}
