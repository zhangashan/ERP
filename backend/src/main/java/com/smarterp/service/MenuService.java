package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.dto.Dtos.MenuReq;
import com.smarterp.entity.SysMenu;
import com.smarterp.mapper.SysMenuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class MenuService {
    private final SysMenuMapper mapper;
    private final Db db;

    private List<SysMenu> all() {
        return mapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<SysMenu>().orderByAsc("sort", "id"));
    }

    public static Map<String, Object> node(SysMenu m) {
        return M.of("id", m.getId(), "parentId", m.getParentId(), "type", m.getType(), "name", m.getName(),
                "path", m.getPath(), "component", m.getComponent(), "permission", m.getPermission(),
                "icon", m.getIcon(), "sort", m.getSort(), "children", new ArrayList<Map<String, Object>>());
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> tree(List<SysMenu> menus) {
        Map<Integer, Map<String, Object>> idx = new LinkedHashMap<>();
        for (SysMenu m : menus) idx.put(m.getId(), node(m));
        List<Map<String, Object>> roots = new ArrayList<>();
        for (SysMenu m : menus) {
            Map<String, Object> n = idx.get(m.getId());
            Map<String, Object> p = m.getParentId() == null ? null : idx.get(m.getParentId());
            if (p == null) roots.add(n); else ((List<Map<String, Object>>) p.get("children")).add(n);
        }
        return roots;
    }

    private List<SysMenu> withAncestors(List<SysMenu> all, Set<Integer> ids) {
        Map<Integer, SysMenu> byId = new HashMap<>();
        all.forEach(m -> byId.put(m.getId(), m));
        Set<Integer> keep = new HashSet<>();
        for (Integer id : ids) {
            SysMenu cur = byId.get(id);
            while (cur != null && keep.add(cur.getId())) cur = cur.getParentId() == null ? null : byId.get(cur.getParentId());
        }
        return all.stream().filter(m -> keep.contains(m.getId())).toList();
    }

    public List<Map<String, Object>> list(String name) {
        List<SysMenu> all = all();
        if (V.blank(name)) return tree(all);
        Set<Integer> hit = new HashSet<>();
        all.stream().filter(m -> m.getName().contains(name.trim())).forEach(m -> hit.add(m.getId()));
        return tree(withAncestors(all, hit));
    }

    /** 当前用户可见的导航菜单树（目录 + 页面，按钮权限通过 permissions 返回）。 */
    public List<Map<String, Object>> navTree(Integer roleId, boolean admin) {
        List<SysMenu> all = all();
        Set<Integer> ids = new HashSet<>();
        if (admin) all.forEach(m -> ids.add(m.getId()));
        else ids.addAll(db.ints("SELECT menu_id FROM sys_role_menus WHERE role_id = ?", roleId));
        List<SysMenu> visible = withAncestors(all, ids).stream().filter(m -> m.getType() != 3).toList();
        return tree(visible);
    }

    private void fill(SysMenu m, MenuReq r) {
        V.req(r, "请求体");
        int type = V.req(r.type(), "菜单类型");
        if (type < 1 || type > 3) throw BizException.bad("菜单类型仅支持 1/2/3");
        m.setType(type);
        m.setName(V.req(r.name(), "菜单名称", 64));
        m.setPath(type == 2 ? V.req(r.path(), "路由路径", 128) : V.opt(r.path(), "路由路径", 128));
        m.setComponent(type == 2 ? V.req(r.component(), "组件路径", 128) : V.opt(r.component(), "组件路径", 128));
        m.setPermission(type == 3 ? V.req(r.permission(), "权限标识", 128) : V.opt(r.permission(), "权限标识", 128));
        m.setIcon(V.opt(r.icon(), "图标", 64));
        m.setSort(r.sort() == null ? 0 : r.sort());
        Integer pid = r.parentId() == null || r.parentId() == 0 ? null : r.parentId();
        if (pid != null) {
            SysMenu p = mapper.selectById(pid);
            if (p == null) throw BizException.notFound("父级菜单不存在");
            if (p.getType() == 3) throw BizException.bad("按钮下不能再添加子节点");
            SysMenu cur = p;
            while (cur != null) {
                if (m.getId() != null && m.getId().equals(cur.getId())) throw BizException.bad("父级菜单不能是自身或其子节点");
                cur = cur.getParentId() == null ? null : mapper.selectById(cur.getParentId());
            }
        }
        m.setParentId(pid);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> create(MenuReq r) {
        SysMenu m = new SysMenu();
        fill(m, r);
        mapper.insert(m);
        return node(m);
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(Integer id, MenuReq r) {
        SysMenu m = mapper.lockById(id);
        if (m == null) throw BizException.notFound("菜单不存在");
        fill(m, r);
        if (m.getType() == 3 && db.exists("SELECT COUNT(*) FROM sys_menus WHERE parent_id = ?", id))
            throw BizException.ref("存在子节点的菜单不能改为按钮");
        db.update("UPDATE sys_menus SET parent_id=?, type=?, name=?, path=?, component=?, permission=?, icon=?, sort=? WHERE id=?",
                m.getParentId(), m.getType(), m.getName(), m.getPath(), m.getComponent(), m.getPermission(), m.getIcon(), m.getSort(), id);
        return node(m);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Integer id) {
        if (mapper.lockById(id) == null) throw BizException.notFound("菜单不存在");
        if (db.exists("SELECT COUNT(*) FROM sys_menus WHERE parent_id = ?", id)) throw BizException.ref("存在子菜单，请先删除子节点");
        mapper.deleteById(id);
    }
}
