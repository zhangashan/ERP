package com.smarterp.audit;

import com.smarterp.common.ApiResponse;
import com.smarterp.service.AuditLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AuditLogAspect {
    private final AuditLogService auditLogService;

    @AfterReturning(pointcut = "@annotation(anno)", returning = "ret")
    public void afterReturning(JoinPoint jp, AuditLog anno, Object ret) {
        try {
            String targetId = extractTargetId(jp.getArgs(), ret);
            String summary = anno.summary().isBlank() ? anno.module() + ":" + anno.action() : anno.summary();
            auditLogService.record(anno.module(), anno.action(), targetId, summary);
        } catch (Exception e) {
            log.warn("AuditLog record failed: {}", e.getMessage());
        }
    }

    private String extractTargetId(Object[] args, Object ret) {
        Object body = ret instanceof ApiResponse<?> ar ? ar.data() : ret;
        if (body instanceof Map<?, ?> m) {
            Object id = m.get("id");
            if (id != null) return id.toString();
            Object no = m.get("orderNo");
            if (no != null) return no.toString();
        }
        if (args != null) {
            for (Object a : args) {
                if (a instanceof Integer || a instanceof Long) return a.toString();
            }
        }
        return null;
    }
}
