package com.smarterp.pmp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.pmp.dto.PmpEnhancementDtos;
import com.smarterp.pmp.service.PmpTaskCollabService;
import com.smarterp.security.RequirePerm;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/pmp/tasks/{taskId}/collab")
@RequiredArgsConstructor
public class PmpTaskCollabController {
    private final PmpTaskCollabService service;

    @GetMapping
    @RequirePerm("pmp:task:list")
    public ApiResponse<Map<String, Object>> detail(@PathVariable Integer taskId) {
        return ApiResponse.ok(service.getTaskCollab(taskId));
    }

    @PostMapping("/comments")
    @RequirePerm("pmp:task:list")
    public ApiResponse<Map<String, Object>> addComment(@PathVariable Integer taskId, @Valid @RequestBody PmpEnhancementDtos.CommentReq req) {
        return ApiResponse.ok(service.addComment(taskId, req));
    }

    @DeleteMapping("/comments/{commentId}")
    @RequirePerm("pmp:task:list")
    public ApiResponse<Map<String, Object>> deleteComment(@PathVariable Integer taskId, @PathVariable Long commentId) {
        return ApiResponse.ok(service.deleteComment(taskId, commentId));
    }

    @PostMapping("/checklists")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Map<String, Object>> addChecklist(@PathVariable Integer taskId, @Valid @RequestBody PmpEnhancementDtos.ChecklistReq req) {
        return ApiResponse.ok(service.addChecklist(taskId, req));
    }

    @PatchMapping("/checklists/{checklistId}")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Map<String, Object>> toggleChecklist(@PathVariable Integer taskId, @PathVariable Long checklistId,
                                                            @Valid @RequestBody PmpEnhancementDtos.ChecklistToggleReq req) {
        return ApiResponse.ok(service.toggleChecklist(taskId, checklistId, Boolean.TRUE.equals(req.done())));
    }

    @DeleteMapping("/checklists/{checklistId}")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Map<String, Object>> deleteChecklist(@PathVariable Integer taskId, @PathVariable Long checklistId) {
        return ApiResponse.ok(service.deleteChecklist(taskId, checklistId));
    }

    @PostMapping("/attachments/link")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Map<String, Object>> addAttachmentLink(@PathVariable Integer taskId, @Valid @RequestBody PmpEnhancementDtos.AttachmentLinkReq req) {
        return ApiResponse.ok(service.addAttachmentLink(taskId, req));
    }

    @PostMapping("/attachments/upload")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Map<String, Object>> uploadAttachment(@PathVariable Integer taskId, @RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(service.uploadAttachment(taskId, file));
    }

    @DeleteMapping("/attachments/{attachmentId}")
    @RequirePerm("pmp:task:edit")
    public ApiResponse<Map<String, Object>> deleteAttachment(@PathVariable Integer taskId, @PathVariable Long attachmentId) {
        return ApiResponse.ok(service.deleteAttachment(taskId, attachmentId));
    }

    @GetMapping("/attachments/{attachmentId}/download")
    @RequirePerm("pmp:task:list")
    public ResponseEntity<byte[]> downloadAttachment(@PathVariable Integer taskId, @PathVariable Long attachmentId) {
        return service.downloadAttachment(taskId, attachmentId);
    }
}
