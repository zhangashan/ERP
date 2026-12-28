package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.FinancePaymentReq;
import com.smarterp.service.FinanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/finance/bills")
@RequiredArgsConstructor
public class FinanceController {
    private final FinanceService service;

    @GetMapping
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam String billType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String counterpartyName,
            @RequestParam(required = false) String refOrderNo,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(service.list(billType, status, counterpartyName, refOrderNo, overdueOnly, startDate, endDate, q));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam String billType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String counterpartyName,
            @RequestParam(required = false) String refOrderNo,
            @RequestParam(required = false) Boolean overdueOnly,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return service.export(billType, status, counterpartyName, refOrderNo, overdueOnly, startDate, endDate, q);
    }

    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping("/{id}/payments")
    public ApiResponse<Map<String, Object>> addPayment(@PathVariable Integer id, @RequestBody @Valid FinancePaymentReq r) {
        return ApiResponse.ok(service.addPayment(id, r));
    }
}
