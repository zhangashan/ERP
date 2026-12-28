package com.smarterp.service;

import com.smarterp.common.*;
import com.smarterp.security.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class NotificationService {
    private final Db db;

    /**
     * MED-05：广播通知（user_id IS NULL）的已读状态按用户记录在 sys_notification_reads，
     * 个人通知仍使用 notifications.is_read。uid 来自已认证用户主键（Integer），以整数字面量写入 SQL，避免分页 COUNT 与 SELECT 参数顺序不一致。
     */
    private static String effectiveRead(int uid) {
        return "(CASE WHEN n.user_id IS NULL THEN (CASE WHEN EXISTS (SELECT 1 FROM sys_notification_reads nr"
                + " WHERE nr.notification_id = n.id AND nr.user_id = " + uid + ") THEN 1 ELSE 0 END) ELSE n.is_read END)";
    }

    public PageResult<Map<String, Object>> list(Boolean onlyUnread, String type, PageQuery q) {
        q.normalize(20);
        if (!V.blank(type)) V.oneOf(type, "type", "LOW_STOCK", "ORDER_TODO", "SYSTEM");
        int uid = CurrentUser.id();
        String read = effectiveRead(uid);
        Db.Where w = new Db.Where().and(visible(uid)).eq("n.type", type);
        if (Boolean.TRUE.equals(onlyUnread)) w.and(read + " = 0");
        PageResult<Map<String, Object>> p = db.page(
                "SELECT n.id, n.user_id, n.type, n.title, n.content, n.link_path, " + read + " AS is_read, n.created_at",
                "FROM notifications n",
                w,
                " ORDER BY is_read ASC, n.created_at DESC, n.id DESC",
                q);
        for (Map<String, Object> r : p.list()) r.put("isRead", Db.b(r.get("isRead")));
        long unread = unreadCount();
        return p.withSummary(M.of("unreadCount", unread));
    }

    public long unreadCount() {
        int uid = CurrentUser.id();
        return db.count("SELECT COUNT(*) FROM notifications n WHERE " + visible(uid) + " AND " + effectiveRead(uid) + " = 0");
    }

    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long id) {
        Integer uid = CurrentUser.id();
        Map<String, Object> n = db.one("SELECT id, user_id FROM notifications WHERE id = ? AND " + visible(uid).replace("n.", ""), id, uid);
        if (n == null) throw BizException.notFound("通知不存在");
        if (n.get("userId") == null) {
            db.update("INSERT IGNORE INTO sys_notification_reads (notification_id, user_id, read_at) VALUES (?, ?, NOW(3))", id, uid);
        } else {
            db.update("UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?", id, uid);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public int markAllRead() {
        Integer uid = CurrentUser.id();
        int own = db.update("UPDATE notifications SET is_read = 1 WHERE user_id = ? AND is_read = 0", uid);
        int broadcast = db.update(
                "INSERT IGNORE INTO sys_notification_reads (notification_id, user_id, read_at)"
                + " SELECT n.id, ?, NOW(3) FROM notifications n WHERE n.user_id IS NULL"
                + " AND NOT EXISTS (SELECT 1 FROM sys_notification_reads nr WHERE nr.notification_id = n.id AND nr.user_id = ?)",
                uid, uid);
        return own + broadcast;
    }

    public void notifyLowStock(Integer warehouseId, Integer productId, BigDecimal available, BigDecimal threshold) {
        Map<String, Object> info = db.one("SELECT w.name AS wname, p.sku, p.name AS pname, p.unit FROM warehouses w JOIN products p ON p.id = ? WHERE w.id = ?", productId, warehouseId);
        if (info == null) return;
        String title = "低库存预警：" + info.get("pname") + " (" + info.get("sku") + ")";
        String link = "/inventory?warehouseId=" + warehouseId + "&keyword=" + info.get("sku");
        String content = "仓库【" + info.get("wname") + "】商品 " + info.get("pname") + "（" + info.get("sku") + "）当前可用库存 "
                + available.stripTrailingZeros().toPlainString() + info.get("unit") + "，低于预警阈值 " + threshold.stripTrailingZeros().toPlainString() + "，请及时补货。";
        // MED-05：按仓库权限逐用户投递（超管 + 被分配该仓库的启用用户），不再写 user_id IS NULL 广播
        for (Integer recipient : recipients(warehouseId)) {
            // 按用户维度去重：该用户对同一链接仍有未读预警时不重复投递
            if (db.exists("SELECT COUNT(*) FROM notifications n WHERE n.type = 'LOW_STOCK' AND n.link_path = ? AND n.user_id = ? AND n.is_read = 0",
                    link, recipient)) continue;
            db.update("INSERT INTO notifications (user_id, type, title, content, link_path, is_read) VALUES (?, 'LOW_STOCK', ?, ?, ?, 0)",
                    recipient, V.cut(title, 128), V.cut(content, 500), V.cut(link, 255));
        }
    }

    /** 有该仓库权限的启用用户：超级管理员，或在 sys_user_warehouses 中被分配该仓库的用户。 */
    java.util.List<Integer> recipients(Integer warehouseId) {
        return db.ints("SELECT DISTINCT u.id FROM sys_users u JOIN sys_roles r ON r.id = u.role_id"
                + " WHERE u.status = 'ENABLED' AND (r.code = 'admin' OR EXISTS (SELECT 1 FROM sys_user_warehouses uw WHERE uw.user_id = u.id AND uw.warehouse_id = ?))"
                + " ORDER BY u.id", warehouseId);
    }

    /**
     * 可见范围：本人通知，或非低库存广播。历史遗留的 user_id IS NULL 低库存广播仅对超管或拥有该仓库权限的用户可见，
     * 仓库从 link_path（/inventory?warehouseId=N）解析。
     */
    private String visible(Integer uid) {
        String legacy = "(n.user_id IS NULL AND (n.type <> 'LOW_STOCK' OR " + legacyWarehouseAllowed(uid) + "))";
        return "(n.user_id = " + uid.intValue() + " OR " + legacy + ")";
    }

    private String legacyWarehouseAllowed(Integer uid) {
        if (db.exists("SELECT COUNT(*) FROM sys_users u JOIN sys_roles r ON r.id = u.role_id WHERE u.id = ? AND r.code = 'admin'", uid)) return "1 = 1";
        String wid = "CAST(SUBSTRING_INDEX(SUBSTRING_INDEX(n.link_path, 'warehouseId=', -1), '&', 1) AS UNSIGNED)";
        return "(n.link_path LIKE '%warehouseId=%' AND EXISTS (SELECT 1 FROM sys_user_warehouses uw WHERE uw.user_id = "
                + uid.intValue() + " AND uw.warehouse_id = " + wid + "))";
    }
}
