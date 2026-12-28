package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.PurchaseReturnReq;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.PurchaseReturnService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/purchase-returns")
@RequiredArgsConstructor
public class PurchaseReturnController {
    private final PurchaseReturnService service;

    @GetMapping
    @RequirePerm("purchase-return:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String returnNo,
            @RequestParam(required = false) String purchaseOrderNo,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) String supplierName,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(service.list(returnNo, purchaseOrderNo, warehouseId, supplierName, startDate, endDate, q));
    }

    @GetMapping("/returnable/{purchaseOrderId}")
    @RequirePerm("purchase-return:create")
    public ApiResponse<Map<String, Object>> returnable(@PathVariable Integer purchaseOrderId) {
        return ApiResponse.ok(service.returnable(purchaseOrderId));
    }

    @PostMapping
    @RequirePerm("purchase-return:create")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid PurchaseReturnReq r) {
        return ApiResponse.ok(service.create(r));
    }
}
