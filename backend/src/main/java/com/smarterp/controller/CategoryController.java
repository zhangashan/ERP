package com.smarterp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.dto.Dtos.CategoryReq;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.CategoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/product-categories")
@RequiredArgsConstructor
public class CategoryController {
    private final CategoryService service;

    @GetMapping("/tree")
    @RequirePerm("product:list")
    public ApiResponse<List<Map<String, Object>>> tree() {
        return ApiResponse.ok(service.tree());
    }

    @PostMapping
    @RequirePerm("product:category")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid CategoryReq r) {
        return ApiResponse.ok(service.create(r));
    }

    @PutMapping("/{id}")
    @RequirePerm("product:category")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @RequestBody @Valid CategoryReq r) {
        return ApiResponse.ok(service.update(id, r));
    }

    @DeleteMapping("/{id}")
    @RequirePerm("product:category")
    public ApiResponse<Void> delete(@PathVariable Integer id) {
        service.delete(id);
        return ApiResponse.ok();
    }
}
