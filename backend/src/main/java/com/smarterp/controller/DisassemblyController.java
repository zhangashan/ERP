package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.DisassemblyReq;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.DisassemblyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/disassembly")
@RequiredArgsConstructor
public class DisassemblyController {
    private final DisassemblyService service;

    @GetMapping
    @RequirePerm("disassemble:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) Integer finishedProductId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(service.list(orderNo, warehouseId, finishedProductId, startDate, endDate, q));
    }

    @PostMapping("/preview")
    @RequirePerm("disassemble:create")
    public ApiResponse<Map<String, Object>> preview(@RequestBody @Valid DisassemblyReq r) {
        return ApiResponse.ok(service.preview(r));
    }

    @PostMapping
    @RequirePerm("disassemble:create")
    public ApiResponse<Map<String, Object>> execute(@RequestBody @Valid DisassemblyReq r) {
        return ApiResponse.ok(service.execute(r));
    }
}
