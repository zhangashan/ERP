package com.smarterp.security;

import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;
import com.smarterp.service.SettingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@RequiredArgsConstructor
public class AiEnabledInterceptor implements HandlerInterceptor {
    private final SettingService settings;

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse resp, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(req.getMethod())) return true;
        if (!settings.aiEnabled()) throw BizException.of(ErrorCode.AI_UNAVAILABLE, "AI 智能助手未启用");
        return true;
    }
}
