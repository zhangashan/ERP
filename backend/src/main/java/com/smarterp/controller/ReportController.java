package com.smarterp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.ReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {
    private final ReportService service;

    @GetMapping("/inventory-summary")
    @RequirePerm("report:view")
    public ApiResponse<Map<String, Object>> inventorySummary(
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.inventorySummary(month, warehouseId, categoryId, keyword));
    }

    @GetMapping("/gross-profit")
    @RequirePerm("report:view")
    public ApiResponse<Map<String, Object>> grossProfit(
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Integer warehouseId) {
        return ApiResponse.ok(service.grossProfit(dimension, startDate, endDate, warehouseId));
    }

    @GetMapping("/export")
    @RequirePerm("report:export")
    public ResponseEntity<byte[]> export(
            @RequestParam String reportType,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String keyword) {
        return service.export(reportType, month, dimension, startDate, endDate, warehouseId, categoryId, keyword);
    }
}
