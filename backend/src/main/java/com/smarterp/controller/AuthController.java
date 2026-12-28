package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    private final SettingService settings;

    @GetMapping("/settings/public")
    public ApiResponse<Map<String, Object>> publicSettings() { return ApiResponse.ok(settings.publicSettings()); }

    @PostMapping("/auth/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody @Valid LoginReq r) { return ApiResponse.ok(auth.login(r)); }

    @PostMapping("/auth/2fa/verify")
    public ApiResponse<Map<String, Object>> verify(@RequestBody @Valid Verify2faReq r) { return ApiResponse.ok(auth.verify2fa(r)); }

    @GetMapping("/auth/me")
    public ApiResponse<Map<String, Object>> me() { return ApiResponse.ok(auth.me()); }

    @PostMapping("/auth/logout")
    public ApiResponse<Void> logout() { auth.logout(); return ApiResponse.ok(); }

    @GetMapping("/auth/2fa/status")
    public ApiResponse<Map<String, Object>> status() { return ApiResponse.ok(auth.status()); }

    @PostMapping("/auth/2fa/setup")
    public ApiResponse<Map<String, Object>> setup() { return ApiResponse.ok(auth.setup()); }

    @PostMapping("/auth/2fa/enable")
    public ApiResponse<Map<String, Object>> enable(@RequestBody @Valid CodeReq r) { return ApiResponse.ok(auth.enable(r)); }

    @PostMapping("/auth/2fa/disable")
    public ApiResponse<Map<String, Object>> disable(@RequestBody @Valid CodeReq r) { return ApiResponse.ok(auth.disable(r)); }

    @PostMapping("/auth/change-password")
    public ApiResponse<Void> changePassword(@RequestBody @Valid ChangePasswordReq r) {
        auth.changePassword(r);
        return ApiResponse.ok();
    }
}
