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
@RequestMapping("/api/v1/warehouses")
@RequiredArgsConstructor
public class WarehouseController {
    private final WarehouseService service;
    private final AuthService auth;

    @GetMapping
    @RequirePerm("warehouse:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) String keyword, PageQuery q) { return ApiResponse.ok(service.list(keyword, q)); }

    @GetMapping("/options")
    public ApiResponse<List<Map<String, Object>>> options() { return ApiResponse.ok(auth.accessibleWarehouses()); }

    @PostMapping
    @RequirePerm("warehouse:add")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid WarehouseReq r) { return ApiResponse.ok(service.create(r)); }

    @PutMapping("/{id}")
    @RequirePerm("warehouse:edit")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @RequestBody @Valid WarehouseReq r) { return ApiResponse.ok(service.update(id, r)); }

    @DeleteMapping("/{id}")
    @RequirePerm("warehouse:remove")
    public ApiResponse<Void> delete(@PathVariable Integer id) { service.delete(id); return ApiResponse.ok(); }
}
