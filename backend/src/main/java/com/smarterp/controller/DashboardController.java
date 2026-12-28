package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService service;

    @GetMapping("/summary")
    @RequirePerm("dashboard:view")
    public ApiResponse<Map<String, Object>> summary() { return ApiResponse.ok(service.summary()); }

    @GetMapping("/v2-overview")
    @RequirePerm("dashboard:view")
    public ApiResponse<Map<String, Object>> v2Overview() { return ApiResponse.ok(service.v2Overview()); }
}
