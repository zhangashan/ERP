package com.smarterp.controller;

import com.smarterp.common.ApiResponse;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.AiProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ai/profiles")
@RequiredArgsConstructor
public class AiProfileController {
    private final AiProfileService profiles;

    @GetMapping
    @RequirePerm("ai:setting:view")
    public ApiResponse<Map<String, Object>> list() {
        return ApiResponse.ok(profiles.listBundle());
    }

    @GetMapping("/presets")
    @RequirePerm("ai:setting:view")
    public ApiResponse<List<Map<String, Object>>> presets() {
        return ApiResponse.ok(profiles.presets());
    }

    @PostMapping
    @RequirePerm("ai:setting:edit")
    public ApiResponse<Map<String, Object>> create(@RequestBody @Valid AiProfileReq r) {
        return ApiResponse.ok(profiles.create(r));
    }

    @PutMapping("/{id}")
    @RequirePerm("ai:setting:edit")
    public ApiResponse<Map<String, Object>> update(@PathVariable Integer id, @RequestBody @Valid AiProfileReq r) {
        return ApiResponse.ok(profiles.update(id, r));
    }

    @DeleteMapping("/{id}")
    @RequirePerm("ai:setting:edit")
    public ApiResponse<Void> delete(@PathVariable Integer id) {
        profiles.delete(id);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/activate")
    @RequirePerm("ai:setting:edit")
    public ApiResponse<Map<String, Object>> activate(@PathVariable Integer id) {
        return ApiResponse.ok(profiles.activate(id));
    }

    @PutMapping("/enabled")
    @RequirePerm("ai:setting:edit")
    public ApiResponse<Map<String, Object>> toggleEnabled(@RequestBody @Valid AiEnabledReq r) {
        return ApiResponse.ok(profiles.setAiEnabled(Boolean.TRUE.equals(r.aiEnabled())));
    }

    @PostMapping("/{id}/test")
    @RequirePerm("ai:setting:test")
    public ApiResponse<Map<String, Object>> testById(@PathVariable Integer id) {
        return ApiResponse.ok(profiles.testById(id));
    }

    @PostMapping("/test")
    @RequirePerm("ai:setting:test")
    public ApiResponse<Map<String, Object>> testAdHoc(@RequestBody @Valid AiProfileTestReq r) {
        return ApiResponse.ok(profiles.testAdHoc(r));
    }

    @PostMapping("/models")
    @RequirePerm("ai:setting:view")
    public ApiResponse<List<String>> models(@RequestBody(required = false) @Valid AiProfileModelsReq r) {
        return ApiResponse.ok(profiles.fetchModels(r));
    }
}
