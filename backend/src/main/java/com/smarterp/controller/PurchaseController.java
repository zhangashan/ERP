package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/purchases")
@RequiredArgsConstructor
public class PurchaseController {
    private final PurchaseService service;

    @GetMapping
    @RequirePerm("purchase:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String orderNo, @RequestParam(required = false) String supplier, @RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String status, PageQuery q) {
        return ApiResponse.ok(service.list(orderNo, supplier, warehouseId, status, q));
    }

    @GetMapping("/{id}")
    @RequirePerm("purchase:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) { return ApiResponse.ok(service.detail(id)); }

    @PostMapping
    @RequirePerm("purchase:create")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid PurchaseReq r) { return ApiResponse.ok(service.create(r)); }

    @PutMapping("/{id}")
    @RequirePerm("purchase:edit")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @RequestBody @Valid PurchaseReq r) { return ApiResponse.ok(service.update(id, r)); }

    @PostMapping("/{id}/inbound")
    @RequirePerm("purchase:inbound")
    public ApiResponse<Map<String, Object>> inbound(@PathVariable Integer id) { return ApiResponse.ok(service.inbound(id)); }

    @PostMapping("/{id}/cancel")
    @RequirePerm("purchase:cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Integer id) { return ApiResponse.ok(service.cancel(id)); }
}
