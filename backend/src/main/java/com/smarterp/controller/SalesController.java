package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/v1/sales")
@RequiredArgsConstructor
public class SalesController {
    private final SalesService service;

    @GetMapping
    @RequirePerm("sales:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String keyword, @RequestParam(required = false) String sku, @RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String status, @RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate, PageQuery q) {
        return ApiResponse.ok(service.list(new SalesService.Filter(keyword, sku, warehouseId, status, startDate, endDate), q));
    }

    @GetMapping("/export")
    @RequirePerm("sales:export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String keyword, @RequestParam(required = false) String sku, @RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String status, @RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate, PageQuery q) {
        return service.export(new SalesService.Filter(keyword, sku, warehouseId, status, startDate, endDate), q);
    }

    @GetMapping("/{id}")
    @RequirePerm("sales:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) { return ApiResponse.ok(service.detail(id)); }

    @PostMapping
    @RequirePerm("sales:create")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid SalesReq r) { return ApiResponse.ok(service.create(r)); }

    @PostMapping("/{id}/pay")
    @RequirePerm("sales:pay")
    public ApiResponse<Map<String, Object>> pay(@PathVariable Integer id) { return ApiResponse.ok(service.pay(id)); }

    @PostMapping("/{id}/ship")
    @RequirePerm("sales:ship")
    public ApiResponse<Map<String, Object>> ship(@PathVariable Integer id, @RequestBody(required = false) @Valid ShipReq r) { return ApiResponse.ok(service.ship(id, r)); }

    @PostMapping("/{id}/cancel")
    @RequirePerm("sales:cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Integer id) { return ApiResponse.ok(service.cancel(id)); }
}
