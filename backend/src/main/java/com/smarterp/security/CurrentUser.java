package com.smarterp.security;

import com.smarterp.common.BizException;
import com.smarterp.common.Db;
import com.smarterp.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class CurrentUser {
    private CurrentUser() {}

    public static LoginUser get() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !(a.getPrincipal() instanceof LoginUser u)) throw BizException.of(ErrorCode.UNAUTHORIZED);
        return u;
    }

    public static Integer id() { return get().id(); }

    public static void requirePerm(String perm) {
        if (!get().has(perm)) throw BizException.of(ErrorCode.FORBIDDEN, "缺少权限：" + perm);
    }

    public static void checkWarehouse(Integer warehouseId) {
        if (!get().canAccess(warehouseId)) throw BizException.of(ErrorCode.WAREHOUSE_FORBIDDEN, "无权访问目标仓库");
    }

    /** 将仓库数据范围附加到查询条件。 */
    public static Db.Where scope(Db.Where w, String col, Integer requested) {
        LoginUser u = get();
        if (requested != null) {
            checkWarehouse(requested);
            return w.and(col + " = ?", requested);
        }
        if (!u.isAdmin()) w.in(col, u.warehouseIds());
        return w;
    }
}
