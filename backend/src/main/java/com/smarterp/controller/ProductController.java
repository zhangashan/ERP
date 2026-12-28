package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService service;
    private final FileService files;

    @GetMapping("/products")
    @RequirePerm("product:list")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Integer categoryId,
            PageQuery q) {
        return ApiResponse.ok(service.list(keyword, type, categoryId, q));
    }

    @GetMapping("/products/import-template")
    @RequirePerm("product:import")
    public ResponseEntity<byte[]> importTemplate() {
        return service.importTemplate();
    }

    @PostMapping("/products/import")
    @RequirePerm("product:import")
    public ApiResponse<Map<String, Object>> importExcel(@RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(service.importExcel(file));
    }

    @GetMapping("/products/export")
    @RequirePerm("product:export")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Integer categoryId,
            PageQuery q) {
        return service.exportExcel(keyword, type, categoryId, q);
    }

    @PostMapping("/products")
    @RequirePerm("product:add")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid ProductReq r) { return ApiResponse.ok(service.create(r)); }

    @PutMapping("/products/{id}")
    @RequirePerm("product:edit")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @RequestBody @Valid ProductReq r) { return ApiResponse.ok(service.update(id, r)); }

    @DeleteMapping("/products/{id}")
    @RequirePerm("product:remove")
    public ApiResponse<Void> delete(@PathVariable Integer id) { service.delete(id); return ApiResponse.ok(); }

    @PostMapping("/files/upload")
    public ApiResponse<Map<String, Object>> upload(@RequestParam("file") MultipartFile file, @RequestParam(required = false) String bizType) { return ApiResponse.ok(files.upload(file, bizType)); }

    @GetMapping("/products/{id}/bom")
    @RequirePerm({"product:bom", "product:list"})
    public ApiResponse<Map<String, Object>> bom(@PathVariable Integer id) { return ApiResponse.ok(service.bom(id)); }

    @PutMapping("/products/{id}/bom")
    @RequirePerm("product:bom")
    public ApiResponse<Map<String, Object>> saveBom(@PathVariable Integer id, @RequestBody @Valid BomReq r) { return ApiResponse.ok(service.saveBom(id, r)); }
}
