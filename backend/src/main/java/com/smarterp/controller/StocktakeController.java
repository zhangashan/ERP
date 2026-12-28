package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.StocktakeReq;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.StocktakeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/stocktakes")
@RequiredArgsConstructor
public class StocktakeController {
    private final StocktakeService service;

    @GetMapping
    @RequirePerm("stocktake:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String stocktakeNo,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(service.list(stocktakeNo, warehouseId, status, startDate, endDate, q));
    }

    @GetMapping("/warehouse-items")
    @RequirePerm("stocktake:create")
    public ApiResponse<List<Map<String, Object>>> warehouseItems(@RequestParam Integer warehouseId) {
        return ApiResponse.ok(service.warehouseItems(warehouseId));
    }

    @GetMapping("/{id}")
    @RequirePerm("stocktake:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @RequirePerm("stocktake:create")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid StocktakeReq r) {
        return ApiResponse.ok(service.create(r));
    }

    @PostMapping("/{id}/audit")
    @RequirePerm("stocktake:audit")
    public ApiResponse<Map<String, Object>> audit(@PathVariable Integer id) {
        return ApiResponse.ok(service.audit(id));
    }

    @PostMapping("/{id}/cancel")
    @RequirePerm("stocktake:cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Integer id) {
        return ApiResponse.ok(service.cancel(id));
    }
}
