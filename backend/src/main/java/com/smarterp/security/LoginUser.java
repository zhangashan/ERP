package com.smarterp.security;

import java.util.Set;

public record LoginUser(Integer id, String username, String displayName, Integer roleId, String roleCode,
                        String roleName, boolean totpEnabled, Set<String> permissions, Set<Integer> warehouseIds,
                        String tokenId, long tokenExp) {
    public boolean isAdmin() { return "admin".equals(roleCode); }
    public boolean has(String perm) { return isAdmin() || permissions.contains(perm); }
    public boolean canAccess(Integer warehouseId) { return isAdmin() || (warehouseId != null && warehouseIds.contains(warehouseId)); }
}
