package com.smarterp.logistics.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.common.PageQuery;
import com.smarterp.common.PageResult;
import com.smarterp.logistics.dto.LogisticsDtos.*;
import com.smarterp.logistics.service.CustomsDeclarationService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 报关与清关管理控制器（报关单 CRUD、HS 编码明细、清关状态流转、报关附件管理）。
 */
@RestController
@RequestMapping("/api/v1/logistics/customs")
@RequiredArgsConstructor
public class CustomsDeclarationController {
    private final CustomsDeclarationService customsService;

    @GetMapping
    @RequirePerm("logistics:customs:view")
    public ApiResponse<PageResult<Map<String, Object>>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String hsCode,
            @RequestParam(required = false) String declarationType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer warehouseId,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(customsService.list(keyword, hsCode, declarationType, status, warehouseId, startDate, endDate, q));
    }

    @GetMapping("/{id}")
    @RequirePerm("logistics:customs:view")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer id) {
        return ApiResponse.ok(customsService.detail(id));
    }

    @PostMapping
    @RequirePerm("logistics:customs:edit")
    public ApiResponse<Map<String, Object>> create(@Valid @RequestBody CustomsReq req) {
        return ApiResponse.ok(customsService.create(req));
    }

    @PostMapping("/from-shipment")
    @RequirePerm("logistics:customs:edit")
    public ApiResponse<Map<String, Object>> createFromShipment(@Valid @RequestBody CustomsFromShipmentReq req) {
        return ApiResponse.ok(customsService.createFromShipment(req));
    }

    @PutMapping("/{id}")
    @RequirePerm("logistics:customs:edit")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @Valid @RequestBody CustomsReq req) {
        return ApiResponse.ok(customsService.update(id, req));
    }

    @DeleteMapping("/{id}")
    @RequirePerm("logistics:customs:delete")
    public ApiResponse<Void> delete(@PathVariable Integer id) {
        customsService.delete(id);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/status")
    @RequirePerm("logistics:customs:edit")
    public ApiResponse<Map<String, Object>> transitionStatus(@PathVariable Integer id, @Valid @RequestBody CustomsStatusReq req) {
        return ApiResponse.ok(customsService.transitionStatus(id, req));
    }

    @GetMapping("/{id}/attachments")
    @RequirePerm("logistics:customs:view")
    public ApiResponse<List<Map<String, Object>>> listAttachments(@PathVariable Integer id) {
        return ApiResponse.ok(customsService.listAttachments(id));
    }

    @PostMapping(value = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePerm("logistics:customs:edit")
    public ApiResponse<Map<String, Object>> uploadAttachment(
            @PathVariable Integer id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "OTHER") String fileType) {
        return ApiResponse.ok(customsService.uploadAttachment(id, file, fileType));
    }

    @GetMapping("/attachments/{attachmentId}/download")
    @RequirePerm("logistics:customs:view")
    public ResponseEntity<byte[]> downloadAttachment(@PathVariable Integer attachmentId) {
        return customsService.downloadAttachment(attachmentId);
    }

    @DeleteMapping("/attachments/{attachmentId}")
    @RequirePerm("logistics:customs:edit")
    public ApiResponse<Void> deleteAttachment(@PathVariable Integer attachmentId) {
        customsService.deleteAttachment(attachmentId);
        return ApiResponse.ok();
    }
}
