package com.smarterp.controller;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.security.RequirePerm;
import com.smarterp.service.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.*;

import com.smarterp.ai.LlmClient;

@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
public class SystemController {
    private final UserService users;
    private final RoleService roles;
    private final MenuService menus;
    private final SettingService settings;
    private final AiProfileService aiProfiles;
    private final LlmClient llm;

    @GetMapping("/users")
    @RequirePerm("system:user:list")
    public ApiResponse<PageResult<Map<String, Object>>> users(@RequestParam(required = false) String username, @RequestParam(required = false) String displayName, @RequestParam(required = false) Integer roleId, @RequestParam(required = false) String status, PageQuery q) {
        return ApiResponse.ok(users.list(username, displayName, roleId, status, q));
    }

    @PostMapping("/users")
    @RequirePerm("system:user:add")
    public ApiResponse<Map<String, Object>> createUser(@RequestBody @Valid UserCreateReq r) { return ApiResponse.ok(users.create(r)); }

    @PutMapping("/users/{id}")
    @RequirePerm("system:user:edit")
    public ApiResponse<Map<String, Object>> updateUser(@PathVariable Integer id, @RequestBody @Valid UserUpdateReq r) { return ApiResponse.ok(users.update(id, r)); }

    @PutMapping("/users/{id}/assign")
    @RequirePerm("system:user:assign")
    public ApiResponse<Map<String, Object>> assign(@PathVariable Integer id, @RequestBody @Valid UserAssignReq r) { return ApiResponse.ok(users.assign(id, r)); }

    @PostMapping("/users/{id}/reset-password")
    @RequirePerm("system:user:reset-password")
    public ApiResponse<Void> resetPassword(@PathVariable Integer id, @RequestBody @Valid ResetPasswordReq r) { users.resetPassword(id, r); return ApiResponse.ok(); }

    @PostMapping("/users/{id}/disable-2fa")
    @RequirePerm("system:user:2fa")
    public ApiResponse<Map<String, Object>> disable2fa(@PathVariable Integer id) { return ApiResponse.ok(users.disable2fa(id)); }

    @DeleteMapping("/users/{id}")
    @RequirePerm("system:user:remove")
    public ApiResponse<Void> deleteUser(@PathVariable Integer id) { users.delete(id); return ApiResponse.ok(); }

    @GetMapping("/roles")
    @RequirePerm("system:role:list")
    public ApiResponse<PageResult<Map<String, Object>>> roles(@RequestParam(required = false) String name, @RequestParam(required = false) String code, PageQuery q) { return ApiResponse.ok(roles.list(name, code, q)); }

    @PostMapping("/roles")
    @RequirePerm("system:role:add")
    public ApiResponse<Map<String, Object>> createRole(@RequestBody @Valid RoleReq r) { return ApiResponse.ok(roles.create(r)); }

    @PutMapping("/roles/{id}")
    @RequirePerm("system:role:edit")
    public ApiResponse<Map<String, Object>> updateRole(@PathVariable Integer id, @RequestBody @Valid RoleReq r) { return ApiResponse.ok(roles.update(id, r)); }

    @GetMapping("/roles/{id}/menus")
    @RequirePerm("system:role:assign")
    public ApiResponse<Map<String, Object>> roleMenus(@PathVariable Integer id) { return ApiResponse.ok(roles.menus(id)); }

    @PutMapping("/roles/{id}/menus")
    @RequirePerm("system:role:assign")
    public ApiResponse<Map<String, Object>> saveRoleMenus(@PathVariable Integer id, @RequestBody @Valid RoleMenusReq r) { return ApiResponse.ok(roles.saveMenus(id, r)); }

    @DeleteMapping("/roles/{id}")
    @RequirePerm("system:role:remove")
    public ApiResponse<Void> deleteRole(@PathVariable Integer id) { roles.delete(id); return ApiResponse.ok(); }

    @GetMapping("/menus")
    @RequirePerm("system:menu:list")
    public ApiResponse<List<Map<String, Object>>> menus(@RequestParam(required = false) String name) { return ApiResponse.ok(menus.list(name)); }

    @PostMapping("/menus")
    @RequirePerm("system:menu:add")
    public ApiResponse<Map<String, Object>> createMenu(@RequestBody @Valid MenuReq r) { return ApiResponse.ok(menus.create(r)); }

    @PutMapping("/menus/{id}")
    @RequirePerm("system:menu:edit")
    public ApiResponse<Map<String, Object>> updateMenu(@PathVariable Integer id, @RequestBody @Valid MenuReq r) { return ApiResponse.ok(menus.update(id, r)); }

    @DeleteMapping("/menus/{id}")
    @RequirePerm("system:menu:remove")
    public ApiResponse<Void> deleteMenu(@PathVariable Integer id) { menus.delete(id); return ApiResponse.ok(); }

    @GetMapping("/settings")
    @RequirePerm("system:setting:view")
    public ApiResponse<Map<String, Object>> settings() { return ApiResponse.ok(settings.settings()); }

    @PutMapping("/settings/site")
    @RequirePerm("system:setting:edit")
    public ApiResponse<Map<String, Object>> site(@RequestBody @Valid SiteReq r) { return ApiResponse.ok(settings.saveSite(r)); }

    @PutMapping("/settings/ai")
    @RequirePerm("system:setting:edit")
    public ApiResponse<Map<String, Object>> ai(@RequestBody @Valid AiSettingReq r) { return ApiResponse.ok(settings.saveAi(r)); }

    @PostMapping("/settings/ai/models")
    @RequirePerm("system:setting:edit")
    public ApiResponse<List<String>> models(@RequestBody(required = false) @Valid ModelsReq r) {
        SettingService.AiConfig c = settings.aiConfig();
        SettingService.ModelsTarget t = settings.resolveModelsTarget(r);
        return ApiResponse.ok(llm.models(t.baseUrl(), t.apiKey(), c.timeoutMs()));
    }

    @PostMapping("/settings/ai/test")
    @RequirePerm("system:setting:edit")
    public ApiResponse<Map<String, Object>> testAi(@RequestBody(required = false) @Valid AiProfileTestReq r) {
        AiProfileTestReq req = r != null ? r : new AiProfileTestReq(null, null, null, null, null, null, null);
        return ApiResponse.ok(aiProfiles.testAdHoc(req));
    }

    @PutMapping("/settings/params")
    @RequirePerm("system:setting:edit")
    public ApiResponse<Map<String, Object>> params(@RequestBody @Valid ParamsReq r) { return ApiResponse.ok(settings.saveParams(r)); }
}

