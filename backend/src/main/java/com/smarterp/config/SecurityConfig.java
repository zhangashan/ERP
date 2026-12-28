package com.smarterp.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smarterp.common.ApiResponse;
import com.smarterp.common.ErrorCode;
import com.smarterp.security.JwtAuthFilter;
import com.smarterp.security.JwtService;
import com.smarterp.security.UserLoader;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.util.List;

@Configuration
public class SecurityConfig {

    @Bean
    public org.springframework.security.core.userdetails.UserDetailsService userDetailsService() {
        return username -> { throw new org.springframework.security.core.userdetails.UsernameNotFoundException(username); };
    }

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(10); }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtService jwt, UserLoader loader, ObjectMapper om) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                // MED-03：统一安全响应头
                .headers(h -> h
                        .contentTypeOptions(c -> {})
                        .frameOptions(f -> f.sameOrigin())
                        .referrerPolicy(rp -> rp.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; frame-ancestors 'self'; object-src 'none'; base-uri 'self'"))
                        .httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31536000)))
                .cors(c -> {})
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/2fa/verify").permitAll()
                        // MED-03：仅站点公开资源 /uploads/site/**（Logo/Favicon，bizType=site 上传）匿名只读，仍受 UploadsGuardFilter 图片白名单与安全头保护
                        .requestMatchers(HttpMethod.GET, "/uploads/site/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/uploads/site/**").permitAll()
                        // 其余 /uploads/** 需登录鉴权
                        .requestMatchers(HttpMethod.GET, "/api/v1/settings/public").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/error").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, resp, ex) -> write(resp, om, ErrorCode.UNAUTHORIZED))
                        .accessDeniedHandler((req, resp, ex) -> write(resp, om, ErrorCode.FORBIDDEN)))
                .addFilterBefore(new JwtAuthFilter(jwt, loader), UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new UploadsGuardFilter(), JwtAuthFilter.class);
        return http.build();
    }

    private static void write(HttpServletResponse resp, ObjectMapper om, ErrorCode c) throws IOException {
        resp.setStatus(c.getHttpStatus());
        resp.setContentType("application/json;charset=UTF-8");
        om.writeValue(resp.getOutputStream(), ApiResponse.fail(c, null));
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins}") String origins) {
        CorsConfiguration c = new CorsConfiguration();
        c.setAllowedOriginPatterns(List.of(origins.split(",")));
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("*"));
        c.setExposedHeaders(List.of("Content-Disposition"));
        c.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource s = new UrlBasedCorsConfigurationSource();
        s.registerCorsConfiguration("/**", c);
        return s;
    }
}
