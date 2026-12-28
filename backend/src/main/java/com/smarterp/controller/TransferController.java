package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.TransferReq;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.TransferService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/transfers")
@RequiredArgsConstructor
public class TransferController {
    private final TransferService service;

    @GetMapping
    @RequirePerm("transfer:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String transferNo,
            @RequestParam(required = false) Integer fromWarehouseId,
            @RequestParam(required = false) Integer toWarehouseId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(service.list(transferNo, fromWarehouseId, toWarehouseId, status, startDate, endDate, q));
    }

    @GetMapping("/{id}")
    @RequirePerm("transfer:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @RequirePerm("transfer:create")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid TransferReq r) {
        return ApiResponse.ok(service.create(r));
    }

    @PostMapping("/{id}/confirm")
    @RequirePerm("transfer:confirm")
    public ApiResponse<Map<String, Object>> confirm(@PathVariable Integer id) {
        return ApiResponse.ok(service.confirm(id));
    }

    @PostMapping("/{id}/cancel")
    @RequirePerm("transfer:cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable Integer id) {
        return ApiResponse.ok(service.cancel(id));
    }
}
