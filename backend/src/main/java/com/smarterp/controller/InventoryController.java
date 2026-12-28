package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

import org.springframework.http.ResponseEntity;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
public class InventoryController {
    private final InventoryService service;

    @GetMapping
    @RequirePerm("inventory:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String keyword, PageQuery q) {
        return ApiResponse.ok(service.list(warehouseId, keyword, q));
    }

    @GetMapping("/export")
    @RequirePerm("inventory:export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String keyword, PageQuery q) { return service.export(warehouseId, keyword, q); }

    @GetMapping("/logs")
    @RequirePerm("inventory:logs")
    public ApiResponse<PageResult<Map<String, Object>>> logs(@RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String keyword, @RequestParam(required = false) String bizType, PageQuery q) {
        return ApiResponse.ok(service.logs(warehouseId, keyword, bizType, q));
    }
}
