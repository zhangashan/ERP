package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.*;
import com.smarterp.entity.SysRole;
import com.smarterp.mapper.SysRoleMapper;
import com.smarterp.security.CurrentUser;
import com.smarterp.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class RoleService {
    private final SysRoleMapper mapper;
    private final Db db;

    private static final String SELECT = "SELECT r.id, r.code, r.name, r.description, r.is_builtin, r.created_at, (SELECT COUNT(*) FROM sys_users u WHERE u.role_id = r.id) AS user_count";

    private static Map<String, Object> fix(Map<String, Object> m) { m.put("isBuiltin", Db.b(m.get("isBuiltin"))); return m; }

    public PageResult<Map<String, Object>> list(String name, String code, PageQuery q) {
        q.normalize(10);
        Db.Where w = new Db.Where().like("r.name", name).like("r.code", code);
        PageResult<Map<String, Object>> p = db.page(SELECT, "FROM sys_roles r", w, q.orderBy(Map.of("id", "r.id", "code", "r.code", "name", "r.name", "createdAt", "r.created_at"), "r.id ASC"), q);
        p.list().forEach(RoleService::fix);
        return p;
    }

    private Map<String, Object> view(Integer id) { return fix(db.one(SELECT + " FROM sys_roles r WHERE r.id = ?", id)); }

    private SysRole lock(Integer id) {
        SysRole r = mapper.lockById(id);
        if (r == null) throw BizException.notFound("角色不存在");
        return r;
    }

    private String code(String c, Integer selfId) {
        String code = V.req(c, "角色编码", 64);
        if (!code.matches("[A-Za-z0-9_\\-]+")) throw BizException.bad("角色编码仅支持字母、数字、下划线和短横线");
        if (db.exists("SELECT COUNT(*) FROM sys_roles WHERE code = ? AND id <> ?", code, selfId == null ? 0 : selfId)) throw BizException.dup("角色编码已存在");
        return code;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(RoleReq r) {
        V.req(r, "请求体");
        SysRole role = new SysRole();
        role.setName(V.req(r.name(), "角色名称", 64));
        String newCode = code(r.code(), null);
        if (!CurrentUser.get().isAdmin() && "admin".equalsIgnoreCase(newCode.trim()))
            throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可将角色编码设置为 admin");
        role.setCode(newCode);
        role.setDescription(V.opt(r.description(), "描述", 255));
        role.setIsBuiltin(false);
        mapper.insert(role);
        return view(role.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, RoleReq r) {
        V.req(r, "请求体");
        SysRole role = lock(id);
        String code;
        if (Boolean.TRUE.equals(role.getIsBuiltin())) {
            if (!CurrentUser.get().isAdmin()) throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可编辑内置角色");
            if (r.code() != null && !r.code().trim().equals(role.getCode())) throw BizException.ref("内置角色编码不可修改");
            code = role.getCode();
        } else {
            code = code(r.code() == null ? role.getCode() : r.code(), id);
            // HIGH-04：内置 admin 角色编码不可修改；非超管不得把任何角色编码改为 admin（大小写不敏感）
            if ("admin".equalsIgnoreCase(role.getCode()) && !"admin".equals(code))
                throw BizException.ref("内置超级管理员角色编码不可修改");
            if (!CurrentUser.get().isAdmin() && "admin".equalsIgnoreCase(code.trim()))
                throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可将角色编码设置为 admin");
        }
        db.update("UPDATE sys_roles SET name = ?, code = ?, description = ? WHERE id = ?",
                V.req(r.name(), "角色名称", 64), code, V.opt(r.description(), "描述", 255), id);
        return view(id);
    }

    public Map<String, Object> menus(Integer id) {
        SysRole role = mapper.selectById(id);
        if (role == null) throw BizException.notFound("角色不存在");
        List<Integer> ids = "admin".equals(role.getCode())
                ? db.ints("SELECT id FROM sys_menus ORDER BY id")
                : db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ? ORDER BY menu_id", id);
        return M.of("roleId", id, "menuIds", ids);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveMenus(Integer id, RoleMenusReq r) {
        List<Integer> ids = V.req(V.req(r, "请求体").menuIds(), "menuIds");
        SysRole role = lock(id);
        if ("admin".equals(role.getCode()) && !CurrentUser.get().isAdmin()) throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可修改内置角色权限");
        Set<Integer> set = new LinkedHashSet<>(ids);
        if (set.contains(null)) throw BizException.bad("菜单 ID 无效");
        if (!set.isEmpty() && db.count("SELECT COUNT(*) FROM sys_menus WHERE id IN (" + Db.in(set) + ")", set.toArray()) != set.size())
            throw BizException.notFound("所选菜单不存在");
        checkGrantScope(id, set);
        db.update("DELETE FROM sys_role_menus WHERE role_id = ?", id);
        for (Integer m : set) db.update("INSERT INTO sys_role_menus (role_id, menu_id) VALUES (?, ?)", id, m);
        return menus(id);
    }

    /**
     * HIGH-04：防垂直提权。非超级管理员：
     * 1) 禁止修改自身所属角色的权限；
     * 2) 授予的每个菜单/权限节点必须是自身已拥有节点的子集；
     * 3) 不得移除目标角色中自身不拥有的节点（防止借整体替换剥夺更高权限）。
     */
    public void checkGrantScope(Integer roleId, Set<Integer> requested) {
        LoginUser me = CurrentUser.get();
        if (me.isAdmin()) return;
        if (Objects.equals(me.roleId(), roleId))
            throw BizException.of(ErrorCode.FORBIDDEN, "禁止修改当前登录账号所属角色的权限");
        Set<Integer> owned = new HashSet<>(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", me.roleId()));
        for (Integer m : requested) {
            if (!owned.contains(m)) throw BizException.of(ErrorCode.FORBIDDEN, "不能授予自身未拥有的菜单/权限节点：" + m);
        }
        for (Integer m : db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", roleId)) {
            if (!owned.contains(m) && !requested.contains(m))
                throw BizException.of(ErrorCode.FORBIDDEN, "不能移除自身未拥有的菜单/权限节点：" + m);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        SysRole role = lock(id);
        if (Boolean.TRUE.equals(role.getIsBuiltin())) throw BizException.ref("内置角色不可删除");
        if (db.exists("SELECT COUNT(*) FROM sys_users WHERE role_id = ?", id)) throw BizException.ref("该角色已关联用户，不可删除");
        mapper.deleteById(id);
    }
}
