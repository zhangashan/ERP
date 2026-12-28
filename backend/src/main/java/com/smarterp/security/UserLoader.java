package com.smarterp.security;

import com.smarterp.common.Db;
import com.smarterp.entity.SysRole;
import com.smarterp.entity.SysUser;
import com.smarterp.mapper.SysRoleMapper;
import com.smarterp.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class UserLoader {
    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final Db db;

    public LoginUser load(Integer userId, String jti, long exp) {
        SysUser u = userMapper.selectById(userId);
        if (u == null || !"ENABLED".equals(u.getStatus())) return null;
        return build(u, jti, exp);
    }

    /** MED-01：校验 token 版本。 */
    public boolean tokenVersionMatches(Integer userId, int tokenVersion) {
        Integer current = db.ints("SELECT COALESCE(token_version, 1) FROM sys_users WHERE id = ?", userId).stream().findFirst().orElse(null);
        return current != null && current == tokenVersion;
    }

    public LoginUser build(SysUser u, String jti, long exp) {
        SysRole r = roleMapper.selectById(u.getRoleId());
        Set<String> perms = new LinkedHashSet<>("admin".equals(r.getCode())
                ? db.strings("SELECT permission FROM sys_menus WHERE permission IS NOT NULL AND permission <> '' ORDER BY id")
                : db.strings("SELECT m.permission FROM sys_menus m JOIN sys_role_menus rm ON rm.menu_id = m.id WHERE rm.role_id = ? AND m.permission IS NOT NULL AND m.permission <> '' ORDER BY m.id", r.getId()));
        Set<Integer> whs = new LinkedHashSet<>(db.ints("SELECT warehouse_id FROM sys_user_warehouses WHERE user_id = ? ORDER BY warehouse_id", u.getId()));
        return new LoginUser(u.getId(), u.getUsername(), u.getDisplayName(), r.getId(), r.getCode(), r.getName(),
                Boolean.TRUE.equals(u.getTotpEnabled()), perms, whs, jti, exp);
    }
}
