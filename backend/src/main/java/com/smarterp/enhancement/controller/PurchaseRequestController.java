package com.smarterp.enhancement.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.service.PurchaseRequestService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/enhancement/purchase-requests")
@RequiredArgsConstructor
public class PurchaseRequestController {
    private final PurchaseRequestService service;

    @GetMapping("/low-stock-alerts")
    @RequirePerm("enhancement:pr:list")
    public ApiResponse<List<Map<String, Object>>> lowStockAlerts(
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.listLowStockAlerts(warehouseId, keyword));
    }

    @GetMapping
    @RequirePerm("enhancement:pr:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer warehouseId,
            PageQuery q) {
        return ApiResponse.ok(service.list(keyword, status, warehouseId, q));
    }

    @GetMapping("/{id}")
    @RequirePerm("enhancement:pr:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @RequirePerm("enhancement:pr:edit")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody EnhancementDtos.PurchaseRequestReq req) {
        return ApiResponse.ok(service.create(req));
    }

    @PostMapping("/direct-po")
    @RequirePerm("enhancement:pr:convert")
    public ApiResponse<Map<String, Object>> directPo(@Valid @RequestBody EnhancementDtos.DirectPoFromAlertReq req) {
        return ApiResponse.ok(service.createDirectPoFromAlerts(req));
    }

    @PostMapping("/{id}/convert")
    @RequirePerm("enhancement:pr:convert")
    public ApiResponse<Map<String, Object>> convert(@PathVariable Integer id) {
        return ApiResponse.ok(service.convertToPurchaseOrder(id));
    }

    @DeleteMapping("/{id}")
    @RequirePerm("enhancement:pr:edit")
    public ApiResponse<Void> delete(@PathVariable Integer id) {
        service.delete(id);
        return ApiResponse.ok();
    }
}
