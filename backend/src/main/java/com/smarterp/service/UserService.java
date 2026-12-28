package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.SysRole;
import com.smarterp.entity.SysUser;
import com.smarterp.mapper.SysRoleMapper;
import com.smarterp.mapper.SysUserMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import com.smarterp.security.PasswordPolicy;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@RequiredArgsConstructor
public class UserService {
    private final SysUserMapper mapper;
    private final SysRoleMapper roleMapper;
    private final PasswordEncoder encoder;
    private final AuthService authService;
    private final Db db;

    private static final String SELECT = "SELECT u.id, u.username, u.display_name, u.status, u.role_id, r.code AS role_code, r.name AS role_name, u.totp_enabled, u.last_login_at, u.created_at";
    private static final String FROM = "FROM sys_users u JOIN sys_roles r ON r.id = u.role_id";

    private void decorate(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return;
        List<Integer> ids = rows.stream().map(r -> Db.i(r.get("id"))).toList();
        Map<Integer, List<Map<String, Object>>> whs = new HashMap<>();
        for (Map<String, Object> w : db.list("SELECT uw.user_id, w.id, w.name FROM sys_user_warehouses uw JOIN warehouses w ON w.id = uw.warehouse_id WHERE uw.user_id IN (" + Db.in(ids) + ") ORDER BY w.id", ids.toArray())) {
            whs.computeIfAbsent(Db.i(w.get("userId")), k -> new ArrayList<>()).add(M.of("id", w.get("id"), "name", w.get("name")));
        }
        for (Map<String, Object> r : rows) {
            List<Map<String, Object>> list = whs.getOrDefault(Db.i(r.get("id")), List.of());
            r.put("totpEnabled", Db.b(r.get("totpEnabled")));
            r.put("allWarehouses", "admin".equals(r.get("roleCode")));
            r.put("warehouseIds", list.stream().map(x -> x.get("id")).toList());
            r.put("warehouses", list);
        }
    }

    public PageResult<Map<String, Object>> list(String username, String displayName, Integer roleId, String status, PageQuery q) {
        q.normalize(10);
        if (!V.blank(status)) V.oneOf(status, "status", "ENABLED", "DISABLED");
        Db.Where w = new Db.Where().like("u.username", username).like("u.display_name", displayName).eq("u.role_id", roleId).eq("u.status", status);
        PageResult<Map<String, Object>> p = db.page(SELECT, FROM, w, q.orderBy(Map.of("id", "u.id", "username", "u.username", "createdAt", "u.created_at", "lastLoginAt", "u.last_login_at"), "u.id ASC"), q);
        decorate(p.list());
        return p;
    }

    private Map<String, Object> view(Integer id) {
        Map<String, Object> r = db.one(SELECT + " " + FROM + " WHERE u.id = ?", id);
        decorate(List.of(r));
        return r;
    }

    private String hash(String pwd) {
        // HIGH-02：强密码策略（≥8 位且同时包含英文字母和数字）
        PasswordPolicy.validate(pwd, ErrorCode.BAD_REQUEST);
        if (pwd.getBytes(StandardCharsets.UTF_8).length > 72) throw BizException.bad("密码过长");
        return encoder.encode(pwd);
    }

    private SysRole role(Integer roleId) {
        SysRole r = roleMapper.selectById(V.req(roleId, "角色"));
        if (r == null) throw BizException.notFound("角色不存在");
        return r;
    }

    /** HIGH-04：非超管只能分配菜单集合为其自身菜单子集的角色。 */
    private void checkRoleGrantScope(SysRole target) {
        LoginUser me = CurrentUser.get();
        if (me.isAdmin()) return;
        if ("admin".equalsIgnoreCase(target.getCode()))
            throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可分配超级管理员角色");
        Set<Integer> owned = new HashSet<>(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", me.roleId()));
        for (Integer m : db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", target.getId())) {
            if (!owned.contains(m)) throw BizException.of(ErrorCode.FORBIDDEN, "不能分配权限超出自身范围的角色");
        }
    }

    /**
     * HIGH-04：非超管通过管理员入口（update/resetPassword/disable2fa/delete）操作账号时，
     * 禁止操作自身；目标账号当前角色的菜单集合必须是操作者自身菜单的子集。用户修改自己的密码走 /auth/change-password。
     */
    private void checkManageScope(Integer id, SysUser target) {
        LoginUser me = CurrentUser.get();
        if (me.isAdmin()) return;
        if (id.equals(me.id())) throw BizException.of(ErrorCode.FORBIDDEN, "禁止操作当前登录账号自身");
        checkRoleGrantScope(role(target.getRoleId()));
    }

    private void guardRole(SysRole r) {
        if ("admin".equals(r.getCode()) && !CurrentUser.get().isAdmin()) throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可管理超级管理员账号");
    }

    private SysUser lockTarget(Integer id) {
        SysUser u = mapper.lockById(id);
        if (u == null) throw BizException.notFound("用户不存在");
        guardRole(role(u.getRoleId()));
        return u;
    }

    private void setWarehouses(Integer userId, List<Integer> ids) {
        Set<Integer> set = new LinkedHashSet<>(ids == null ? List.of() : ids);
        if (set.contains(null)) throw BizException.bad("仓库 ID 无效");
        if (!set.isEmpty() && db.count("SELECT COUNT(*) FROM warehouses WHERE id IN (" + Db.in(set) + ")", set.toArray()) != set.size())
            throw BizException.notFound("所选仓库不存在");
        LoginUser me = CurrentUser.get();
        if (!me.isAdmin()) {
            Set<Integer> before = new HashSet<>(db.ints("SELECT warehouse_id FROM sys_user_warehouses WHERE user_id = ?", userId));
            for (Integer w : set) if (!before.contains(w)) CurrentUser.checkWarehouse(w);
        }
        db.update("DELETE FROM sys_user_warehouses WHERE user_id = ?", userId);
        for (Integer w : set) db.update("INSERT INTO sys_user_warehouses (user_id, warehouse_id) VALUES (?, ?)", userId, w);
    }

    private boolean isLastAdmin(SysUser u) {
        if (!"admin".equals(role(u.getRoleId()).getCode())) return false;
        return db.count("SELECT COUNT(*) FROM sys_users x JOIN sys_roles r ON r.id = x.role_id WHERE r.code = 'admin' AND x.status = 'ENABLED' AND x.id <> ?", u.getId()) == 0;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(UserCreateReq r) {
        V.req(r, "请求体");
        SysUser u = new SysUser();
        u.setUsername(V.req(r.username(), "用户名", 64));
        u.setDisplayName(V.req(r.displayName(), "姓名", 64));
        u.setStatus(r.status() == null ? "ENABLED" : V.oneOf(r.status(), "status", "ENABLED", "DISABLED"));
        SysRole role = role(r.roleId());
        guardRole(role);
        checkRoleGrantScope(role);
        u.setRoleId(role.getId());
        if (db.exists("SELECT COUNT(*) FROM sys_users WHERE username = ?", u.getUsername())) throw BizException.dup("用户名已存在");
        u.setPasswordHash(hash(r.password()));
        u.setTotpEnabled(false);
        mapper.insert(u);
        setWarehouses(u.getId(), r.warehouseIds());
        return view(u.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, UserUpdateReq r) {
        V.req(r, "请求体");
        SysUser u = lockTarget(id);
        checkManageScope(id, u);
        if (r.username() != null && !r.username().equals(u.getUsername())) throw BizException.bad("用户名不可修改");
        String name = V.req(r.displayName(), "姓名", 64);
        String status = r.status() == null ? u.getStatus() : V.oneOf(r.status(), "status", "ENABLED", "DISABLED");
        if ("DISABLED".equals(status)) {
            if (id.equals(CurrentUser.id())) throw BizException.state("不能禁用当前登录账号");
            if (isLastAdmin(u)) throw BizException.ref("不能禁用唯一的超级管理员账号");
        }
        // MED-01：禁用账号时递增 token_version，重新启用后旧 token 也不会复活
        if ("DISABLED".equals(status) && !"DISABLED".equals(u.getStatus())) {
            db.update("UPDATE sys_users SET display_name = ?, status = ?, token_version = COALESCE(token_version, 1) + 1 WHERE id = ?", name, status, id);
        } else {
            db.update("UPDATE sys_users SET display_name = ?, status = ? WHERE id = ?", name, status, id);
        }
        return view(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> assign(Integer id, UserAssignReq r) {
        V.req(r, "请求体");
        SysUser u = lockTarget(id);
        SysRole role = role(r.roleId());
        guardRole(role);
        LoginUser me = CurrentUser.get();
        if (!me.isAdmin() && id.equals(me.id()))
            throw BizException.of(ErrorCode.FORBIDDEN, "禁止修改当前登录账号自身的角色");
        checkRoleGrantScope(role);
        // 非超管也不得调整权限超出自身范围的账号（防止借分配仓库/角色操作更高权限账号）
        if (!me.isAdmin()) checkRoleGrantScope(role(u.getRoleId()));
        if (!"admin".equals(role.getCode()) && isLastAdmin(u)) throw BizException.ref("不能变更唯一超级管理员账号的角色");
        db.update("UPDATE sys_users SET role_id = ? WHERE id = ?", role.getId(), id);
        setWarehouses(id, r.warehouseIds());
        return view(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(Integer id, ResetPasswordReq r) {
        checkManageScope(id, lockTarget(id));
        // MED-01：管理员重置密码后旧 token 失效
        db.update("UPDATE sys_users SET password_hash = ?, token_version = COALESCE(token_version, 1) + 1 WHERE id = ?", hash(V.req(r, "请求体").newPassword()), id);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> disable2fa(Integer id) {
        checkManageScope(id, lockTarget(id));
        authService.clear2fa(id);
        return view(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        LoginUser me = CurrentUser.get();
        if (!me.isAdmin() && id.equals(me.id())) throw BizException.of(ErrorCode.FORBIDDEN, "禁止操作当前登录账号自身");
        if (id.equals(CurrentUser.id())) throw BizException.state("不能删除当前登录账号");
        SysUser u = lockTarget(id);
        checkManageScope(id, u);
        if ("admin".equals(u.getUsername()) || isLastAdmin(u)) throw BizException.ref("内置超级管理员账号不可删除");
        mapper.deleteById(id);
    }
}
