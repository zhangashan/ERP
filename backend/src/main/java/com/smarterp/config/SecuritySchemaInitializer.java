package com.smarterp.config;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;

/**
 * 安全加固所需结构（MED-01 / MED-05 / LOW-03）的兜底检查。
 * 正常情况下由 Flyway V7__security_hardening.sql 创建：
 *   - sys_users.token_version INT NOT NULL DEFAULT 1
 *   - sys_notification_reads(notification_id, user_id, read_at)，主键 (notification_id, user_id)
 *   - sys_totp_used_codes(user_id, time_step, created_at)，主键 (user_id, time_step)
 * 若 V7 已执行则本组件不做任何 DDL；仅当迁移目录中没有 V7 且结构缺失时，按与 V7 完全一致的定义幂等补齐。
 */
@Slf4j
@Component
public class SecuritySchemaInitializer {
    private final JdbcTemplate jdbc;

    public SecuritySchemaInitializer(DataSource ds, Flyway flyway) {
        this.jdbc = new JdbcTemplate(ds);
        if (flywayManaged()) {
            log.debug("V7 安全加固迁移已执行，安全相关表结构由 Flyway 管理");
            return;
        }
        ensure();
    }

    private boolean flywayManaged() {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '7' AND success = 1", Integer.class);
            return n != null && n > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean columnExists(String table, String column) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                Integer.class, table, column);
        return n != null && n > 0;
    }

    private boolean tableExists(String table) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
                Integer.class, table);
        return n != null && n > 0;
    }

    private void ensure() {
        try {
            if (!columnExists("sys_users", "token_version")) {
                jdbc.execute("ALTER TABLE sys_users ADD COLUMN token_version INT NOT NULL DEFAULT 1 COMMENT '令牌版本号，改密/重置/禁用递增踢旧令牌'");
                log.info("已补充 sys_users.token_version 列");
            }
            if (!tableExists("sys_notification_reads")) {
                jdbc.execute("CREATE TABLE IF NOT EXISTS sys_notification_reads ("
                        + "notification_id BIGINT NOT NULL COMMENT '通知ID',"
                        + "user_id BIGINT NOT NULL COMMENT '用户ID',"
                        + "read_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '已读时间',"
                        + "PRIMARY KEY (notification_id, user_id),"
                        + "KEY idx_snr_user_id (user_id)"
                        + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='广播通知按用户独立已读记录表'");
                log.info("已创建 sys_notification_reads 表");
            }
            if (!tableExists("sys_totp_used_codes")) {
                jdbc.execute("CREATE TABLE IF NOT EXISTS sys_totp_used_codes ("
                        + "user_id BIGINT NOT NULL COMMENT '用户ID',"
                        + "time_step BIGINT NOT NULL COMMENT '30秒时间步长',"
                        + "created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '使用时间',"
                        + "PRIMARY KEY (user_id, time_step),"
                        + "KEY idx_tuc_created_at (created_at)"
                        + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='TOTP 已使用时间步长记录表'");
                log.info("已创建 sys_totp_used_codes 表");
            }
        } catch (Exception e) {
            if (!columnExists("sys_users", "token_version") || !tableExists("sys_notification_reads") || !tableExists("sys_totp_used_codes")) {
                throw new IllegalStateException("安全加固表结构初始化失败", e);
            }
        }
    }
}
