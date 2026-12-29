package com.smarterp.config;

import com.smarterp.security.AiEnabledInterceptor;
import com.smarterp.security.PermInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {
    private final PermInterceptor permInterceptor;
    private final AiEnabledInterceptor aiEnabledInterceptor;

    @Value("${app.upload.dir}")
    private String uploadDir;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permInterceptor).addPathPatterns("/api/v1/**");
        registry.addInterceptor(aiEnabledInterceptor).addPathPatterns("/api/v1/ai/**").excludePathPatterns("/api/v1/ai/profiles/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String loc = Path.of(uploadDir).toAbsolutePath().normalize().toUri().toString();
        if (!loc.endsWith("/")) loc += "/";
        registry.addResourceHandler("/uploads/**").addResourceLocations(loc);
    }
}

