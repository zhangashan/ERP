package com.smarterp.enhancement.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.service.ApprovalService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/enhancement/approvals")
@RequiredArgsConstructor
public class ApprovalController {
    private final ApprovalService service;

    @GetMapping
    @RequirePerm("enhancement:approval:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false, defaultValue = "ALL") String scope,
            @RequestParam(required = false) String bizType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            PageQuery q) {
        return ApiResponse.ok(service.list(scope, bizType, status, keyword, q));
    }

    @GetMapping("/{id}")
    @RequirePerm("enhancement:approval:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @RequirePerm("enhancement:approval:submit")
    public ApiResponse<Map<String, Object>> submit(@Valid @RequestBody EnhancementDtos.ApprovalSubmitReq req) {
        return ApiResponse.ok(service.submit(req));
    }

    @PostMapping("/{id}/approve")
    @RequirePerm("enhancement:approval:review")
    public ApiResponse<Map<String, Object>> approve(@PathVariable Integer id, @RequestBody(required = false) EnhancementDtos.ApprovalReviewReq req) {
        return ApiResponse.ok(service.approve(id, req));
    }

    @PostMapping("/{id}/reject")
    @RequirePerm("enhancement:approval:review")
    public ApiResponse<Map<String, Object>> reject(@PathVariable Integer id, @RequestBody(required = false) EnhancementDtos.ApprovalReviewReq req) {
        return ApiResponse.ok(service.reject(id, req));
    }

    @PostMapping("/{id}/withdraw")
    @RequirePerm("enhancement:approval:submit")
    public ApiResponse<Map<String, Object>> withdraw(@PathVariable Integer id) {
        return ApiResponse.ok(service.withdraw(id));
    }
}
