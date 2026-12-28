package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.CustomerReq;
import com.smarterp.dto.Dtos.SupplierReq;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.PartnerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PartnerController {
    private final PartnerService service;

    @GetMapping("/suppliers")
    @RequirePerm("supplier:list")
    public ApiResponse<PageResult<Map<String, Object>>> listSuppliers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            PageQuery q) {
        return ApiResponse.ok(service.listSuppliers(keyword, status, q));
    }

    @GetMapping("/suppliers/options")
    public ApiResponse<List<Map<String, Object>>> supplierOptions() {
        return ApiResponse.ok(service.supplierOptions());
    }

    @PostMapping("/suppliers")
    @RequirePerm("supplier:add")
    public ApiResponse<Map<String, Object>> createSupplier(@RequestBody @Valid SupplierReq r) {
        return ApiResponse.ok(service.createSupplier(r));
    }

    @PutMapping("/suppliers/{id}")
    @RequirePerm("supplier:edit")
    public ApiResponse<Map<String, Object>> updateSupplier(@PathVariable Integer id, @RequestBody @Valid SupplierReq r) {
        return ApiResponse.ok(service.updateSupplier(id, r));
    }

    @DeleteMapping("/suppliers/{id}")
    @RequirePerm("supplier:remove")
    public ApiResponse<Void> deleteSupplier(@PathVariable Integer id) {
        service.deleteSupplier(id);
        return ApiResponse.ok();
    }

    @GetMapping("/customers")
    @RequirePerm("customer:list")
    public ApiResponse<PageResult<Map<String, Object>>> listCustomers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) Integer status,
            PageQuery q) {
        return ApiResponse.ok(service.listCustomers(keyword, level, status, q));
    }

    @GetMapping("/customers/options")
    public ApiResponse<List<Map<String, Object>>> customerOptions() {
        return ApiResponse.ok(service.customerOptions());
    }

    @PostMapping("/customers")
    @RequirePerm("customer:add")
    public ApiResponse<Map<String, Object>> createCustomer(@RequestBody @Valid CustomerReq r) {
        return ApiResponse.ok(service.createCustomer(r));
    }

    @PutMapping("/customers/{id}")
    @RequirePerm("customer:edit")
    public ApiResponse<Map<String, Object>> updateCustomer(@PathVariable Integer id, @RequestBody @Valid CustomerReq r) {
        return ApiResponse.ok(service.updateCustomer(id, r));
    }

    @DeleteMapping("/customers/{id}")
    @RequirePerm("customer:remove")
    public ApiResponse<Void> deleteCustomer(@PathVariable Integer id) {
        service.deleteCustomer(id);
        return ApiResponse.ok();
    }
}
