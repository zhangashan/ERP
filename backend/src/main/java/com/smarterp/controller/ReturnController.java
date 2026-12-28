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
@RequestMapping("/api/v1/returns")
@RequiredArgsConstructor
public class ReturnController {
    private final ReturnService service;

    @GetMapping
    @RequirePerm("return:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String orderNo, @RequestParam(required = false) String salesOrderNo, @RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String status, PageQuery q) {
        return ApiResponse.ok(service.list(orderNo, salesOrderNo, warehouseId, status, q));
    }

    @GetMapping("/eligible-sales")
    @RequirePerm("return:create")
    public ApiResponse<List<Map<String, Object>>> eligible(@RequestParam(required = false) String keyword) { return ApiResponse.ok(service.eligibleSales(keyword)); }

    @PostMapping
    @RequirePerm("return:create")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid ReturnReq r) { return ApiResponse.ok(service.create(r)); }
}
