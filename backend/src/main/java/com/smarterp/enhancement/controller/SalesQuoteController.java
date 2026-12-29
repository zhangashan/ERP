package com.smarterp.enhancement.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.service.SalesQuoteService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/enhancement/sales-quotes")
@RequiredArgsConstructor
public class SalesQuoteController {
    private final SalesQuoteService service;

    @GetMapping
    @RequirePerm("enhancement:quote:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer warehouseId,
            PageQuery q) {
        return ApiResponse.ok(service.list(keyword, status, warehouseId, q));
    }

    @GetMapping("/{id}")
    @RequirePerm("enhancement:quote:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @RequirePerm("enhancement:quote:edit")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody EnhancementDtos.SalesQuoteReq req) {
        return ApiResponse.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm("enhancement:quote:edit")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @Valid @RequestBody EnhancementDtos.SalesQuoteReq req) {
        return ApiResponse.ok(service.update(id, req));
    }

    @PatchMapping("/{id}/status")
    @RequirePerm("enhancement:quote:edit")
    public ApiResponse<Map<String, Object>> updateStatus(@PathVariable Integer id, @Valid @RequestBody EnhancementDtos.QuoteStatusReq req) {
        return ApiResponse.ok(service.updateStatus(id, req.status()));
    }

    @PostMapping("/{id}/convert")
    @RequirePerm("enhancement:quote:convert")
    public ApiResponse<Map<String, Object>> convertToSalesOrder(@PathVariable Integer id) {
        return ApiResponse.ok(service.convertToSalesOrder(id));
    }

    @DeleteMapping("/{id}")
    @RequirePerm("enhancement:quote:edit")
    public ApiResponse<Void> delete(@PathVariable Integer id) {
        service.delete(id);
        return ApiResponse.ok();
    }
}
