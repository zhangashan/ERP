package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.ClientIpResolver;
import com.smarterp.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuditLogService {
    private final Db db;

    public void record(String module, String action, String targetId, String summary) {
        Integer userId = null;
        String username = null;
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a != null && a.getPrincipal() instanceof LoginUser u) {
            userId = u.id();
            username = u.username();
        }
        String method = null, path = null, ip = null;
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            method = req.getMethod();
            path = req.getRequestURI();
            // LOW-01：仅当直接连接方为受信任代理时才采信 X-Forwarded-For
            ip = ClientIpResolver.current();
            if (ip == null) ip = req.getRemoteAddr();
        }
        db.update("INSERT INTO audit_logs (user_id, username, module, action, target_id, summary, request_method, request_path, ip_address, status_code) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                userId, username, module, action, targetId, V.cut(summary, 500), method, V.cut(path, 255), V.cut(ip, 64), 200);
    }

    public PageResult<Map<String, Object>> list(String module, String username, String action, String startDate, String endDate, PageQuery q) {
        q.normalize(20);
        Db.Where w = new Db.Where()
                .eq("module", module)
                .like("username", username)
                .eq("action", action)
                .range("created_at", startDate, endDate);
        return db.page(
                "SELECT id, user_id, username, module, action, target_id, summary, request_method, request_path, ip_address, status_code, created_at",
                "FROM audit_logs",
                w,
                q.orderBy(Map.of("createdAt", "created_at", "id", "id"), "created_at DESC, id DESC"),
                q);
    }
}
