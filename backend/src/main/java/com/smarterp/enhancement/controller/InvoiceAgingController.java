package com.smarterp.enhancement.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.enhancement.dto.EnhancementDtos;
import com.smarterp.enhancement.entity.ErpInvoice;
import com.smarterp.enhancement.service.InvoiceAgingService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/enhancement/invoices-aging")
@RequiredArgsConstructor
public class InvoiceAgingController {
    private final InvoiceAgingService service;

    @GetMapping("/invoices")
    @RequirePerm("enhancement:invoice:list")
    public ApiResponse<PageResult<Map<String, Object>>> listInvoices(
            @RequestParam(required = false) String invoiceType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            PageQuery q) {
        return ApiResponse.ok(service.listInvoices(invoiceType, status, keyword, q));
    }

    @GetMapping("/bill-options")
    @RequirePerm("enhancement:invoice:list")
    public ApiResponse<List<Map<String, Object>>> billOptions(@RequestParam(required = false) String billType) {
        return ApiResponse.ok(service.listBillOptions(billType));
    }

    @PostMapping("/invoices")
    @RequirePerm("enhancement:invoice:edit")
    public ApiResponse<ErpInvoice> createInvoice(@Valid @RequestBody EnhancementDtos.InvoiceReq req) {
        return ApiResponse.ok(service.createInvoice(req));
    }

    @PutMapping("/invoices/{id}")
    @RequirePerm("enhancement:invoice:edit")
    public ApiResponse<ErpInvoice> updateInvoice(@PathVariable Integer id, @Valid @RequestBody EnhancementDtos.InvoiceReq req) {
        return ApiResponse.ok(service.updateInvoice(id, req));
    }

    @PostMapping("/invoices/{id}/void")
    @RequirePerm("enhancement:invoice:edit")
    public ApiResponse<ErpInvoice> voidInvoice(@PathVariable Integer id) {
        return ApiResponse.ok(service.voidInvoice(id));
    }

    @DeleteMapping("/invoices/{id}")
    @RequirePerm("enhancement:invoice:edit")
    public ApiResponse<Void> deleteInvoice(@PathVariable Integer id) {
        service.deleteInvoice(id);
        return ApiResponse.ok();
    }

    @GetMapping("/aging")
    @RequirePerm("enhancement:invoice:list")
    public ApiResponse<Map<String, Object>> aging(@RequestParam(required = false, defaultValue = "RECEIVABLE") String billType) {
        return ApiResponse.ok(service.agingAnalysis(billType));
    }
}
