package com.smarterp.security;

import com.smarterp.common.BizException;
import com.smarterp.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class PermInterceptor implements HandlerInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse resp, Object handler) {
        if (!(handler instanceof HandlerMethod hm)) return true;
        RequirePerm p = hm.getMethodAnnotation(RequirePerm.class);
        if (p == null) p = hm.getBeanType().getAnnotation(RequirePerm.class);
        if (p == null) return true;
        LoginUser u = CurrentUser.get();
        for (String code : p.value()) if (u.has(code)) return true;
        throw BizException.of(ErrorCode.FORBIDDEN, "缺少权限：" + String.join(" / ", p.value()));
    }
}
