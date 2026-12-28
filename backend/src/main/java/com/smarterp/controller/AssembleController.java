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
@RequestMapping("/api/v1/assemble")
@RequiredArgsConstructor
public class AssembleController {
    private final AssemblyService service;

    @GetMapping
    @RequirePerm("assemble:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(@RequestParam(required = false) Integer warehouseId, @RequestParam(required = false) String productName, @RequestParam(required = false) String orderNo, @RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate, PageQuery q) {
        return ApiResponse.ok(service.list(warehouseId, productName, orderNo, startDate, endDate, q));
    }

    @PostMapping("/preview")
    @RequirePerm({"assemble:create", "assemble:list"})
    public ApiResponse<Map<String, Object>> preview(@RequestBody @Valid AssembleReq r) { return ApiResponse.ok(service.preview(r)); }

    @PostMapping
    @RequirePerm("assemble:create")
    public ApiResponse<Map<String, Object>> execute(@RequestBody @Valid AssembleReq r) { return ApiResponse.ok(service.execute(r)); }
}
