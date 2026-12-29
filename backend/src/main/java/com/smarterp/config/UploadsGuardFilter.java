package com.smarterp.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

/**
 * /uploads/** 加固（MED-01 / MED-03）：
 * 仅允许静态访问 /uploads/site/**（站点 Logo/Favicon）与 /uploads/product/**（商品图）下的图片扩展名；
 * 受控业务附件（PMP/报关等）禁止经静态 /uploads/** 直连，必须通过鉴权下载接口读取。
 * 响应强制 nosniff、CSP sandbox（禁止脚本执行）。
 */
public class UploadsGuardFilter extends OncePerRequestFilter {
    private static final Set<String> IMAGE_EXT = Set.of("png", "jpg", "jpeg", "gif", "webp", "ico");

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain) throws ServletException, IOException {
        String path = req.getRequestURI();
        String ctx = req.getContextPath();
        if (ctx != null && !ctx.isEmpty() && path.startsWith(ctx)) path = path.substring(ctx.length());
        if (path.startsWith("/uploads/") || path.equals("/uploads")) {
            resp.setHeader("X-Content-Type-Options", "nosniff");
            resp.setHeader("Content-Security-Policy", "default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; sandbox");
            resp.setHeader("Cross-Origin-Resource-Policy", "same-site");
            int dot = path.lastIndexOf('.');
            int slash = path.lastIndexOf('/');
            String ext = dot > slash ? path.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
            String lower = path.toLowerCase(Locale.ROOT);
            boolean allowedPrefix = path.startsWith("/uploads/site/") || path.startsWith("/uploads/product/");
            if (!allowedPrefix || !IMAGE_EXT.contains(ext) || lower.contains("%2e") || path.contains("..") || path.contains("\\")) {
                resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
                resp.setContentType("application/json;charset=UTF-8");
                resp.getWriter().write("{\"code\":40401,\"message\":\"资源不存在\",\"data\":null}");
                return;
            }
        }
        chain.doFilter(req, resp);
    }
}
