package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.pmp.dto.PmpEnhancementDtos;
import com.smarterp.pmp.service.PmpTemplateService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/pmp/templates")
@RequiredArgsConstructor
public class PmpTemplateController {
    private final PmpTemplateService service;

    @GetMapping
    @RequirePerm("pmp:template:list")
    public ApiResponse<List<Map<String, Object>>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(service.listTemplates(category, keyword));
    }

    @GetMapping("/{id}")
    @RequirePerm("pmp:template:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(service.detail(id));
    }

    @PostMapping
    @RequirePerm("pmp:template:manage")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody PmpEnhancementDtos.TemplateReq req) {
        return ApiResponse.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePerm("pmp:template:manage")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @Valid @RequestBody PmpEnhancementDtos.TemplateReq req) {
        return ApiResponse.ok(service.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm("pmp:template:manage")
    public ApiResponse<Void> delete(@PathVariable Integer id) {
        service.delete(id);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/apply")
    @RequirePerm("pmp:template:apply")
    public ApiResponse<Map<String, Object>> apply(@PathVariable Integer id, @Valid @RequestBody PmpEnhancementDtos.ApplyTemplateReq req) {
        return ApiResponse.ok(service.applyTemplate(id, req));
    }
}
