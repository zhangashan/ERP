package com.smarterp.security;

import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserLoader loader;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain) throws ServletException, IOException {
        String h = req.getHeader("Authorization");
        if (h != null && h.startsWith("Bearer ")) {
            Claims c = jwt.parse(h.substring(7).trim(), JwtService.ACCESS);
            if (c != null) {
                LoginUser u = loader.load(Integer.valueOf(c.getSubject()), c.getId(), c.getExpiration().getTime());
                // MED-01：token 中的 tv 必须与库中 token_version 一致，否则视为已失效（不建立认证，受保护接口返回 401）
                if (u != null && !loader.tokenVersionMatches(u.id(), JwtService.tokenVersion(c))) u = null;
                if (u != null) {
                    var auths = u.permissions().stream().map(SimpleGrantedAuthority::new).toList();
                    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(u, null, auths));
                }
            }
        }
        chain.doFilter(req, resp);
    }
}
