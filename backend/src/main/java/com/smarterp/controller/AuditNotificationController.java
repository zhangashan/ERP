package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.AuditLogService;
import com.smarterp.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuditNotificationController {
    private final AuditLogService auditLogs;
    private final NotificationService notifications;

    @GetMapping("/system/audit-logs")
    @RequirePerm("system:audit:list")
    public ApiResponse<PageResult<Map<String, Object>>> auditLogs(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            PageQuery q) {
        return ApiResponse.ok(auditLogs.list(module, username, action, startDate, endDate, q));
    }

    @GetMapping("/notifications")
    public ApiResponse<PageResult<Map<String, Object>>> notifications(
            @RequestParam(required = false) Boolean onlyUnread,
            @RequestParam(required = false) String type,
            PageQuery q) {
        return ApiResponse.ok(notifications.list(onlyUnread, type, q));
    }

    @GetMapping("/notifications/unread-count")
    public ApiResponse<Map<String, Object>> unreadCount() {
        return ApiResponse.ok(M.of("unreadCount", notifications.unreadCount()));
    }

    @PostMapping("/notifications/{id}/read")
    public ApiResponse<Void> markRead(@PathVariable Long id) {
        notifications.markRead(id);
        return ApiResponse.ok();
    }

    @PostMapping("/notifications/read-all")
    public ApiResponse<Map<String, Object>> markAllRead() {
        int updated = notifications.markAllRead();
        return ApiResponse.ok(M.of("updatedCount", updated));
    }
}
