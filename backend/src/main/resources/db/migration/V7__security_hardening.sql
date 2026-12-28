-- ============================================================================
-- Smart ERP · V7 安全加固迁移（Flyway）
-- 覆盖安全审计项：MED-01（token_version 令牌版本）、MED-05（广播通知按用户独立已读）、
--                 LOW-03（TOTP 防重放持久化）
-- 规范：标准 MySQL 8 / Flyway；不含 CREATE DATABASE / USE；InnoDB + utf8mb4_unicode_ci
-- 幂等：加列前通过 INFORMATION_SCHEMA 判断，使用动态 SQL（无需 DELIMITER / 存储过程权限）；
--       新表使用 CREATE TABLE IF NOT EXISTS。可安全重复执行。
-- 兼容性说明：V1 中 sys_users.id 为 INT（有符号），notifications.id 为 BIGINT，
--             notifications.user_id 为 INT。按整改要求，新表关联列统一定义为 BIGINT，
--             因此不建立指向 sys_users(id) 的外键，避免 MySQL 8 错误 3780
--             （Referencing column ... incompatible）。引用完整性由应用层保证。
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- MED-01：sys_users 新增 token_version（签发 JWT 写入 ver，改密/重置/禁用/强制登出时递增）
-- ----------------------------------------------------------------------------
SET @col_exists = (
  SELECT COUNT(*)
  FROM INFORMATION_SCHEMA.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'sys_users'
    AND COLUMN_NAME = 'token_version'
);
SET @ddl = IF(
  @col_exists = 0,
  'ALTER TABLE sys_users ADD COLUMN token_version INT NOT NULL DEFAULT 1 COMMENT ''令牌版本号，改密/重置/禁用递增踢旧令牌''',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ----------------------------------------------------------------------------
-- MED-05：全局广播通知（notifications.user_id IS NULL）按用户独立记录已读状态
--   notification_id：对应 notifications.id（BIGINT），类型一致
--   user_id        ：对应 sys_users.id（INT），此处按要求定义为 BIGINT，故不建外键
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_notification_reads (
  notification_id BIGINT   NOT NULL COMMENT '通知ID（对应 notifications.id）',
  user_id         BIGINT   NOT NULL COMMENT '用户ID（对应 sys_users.id，V1 为 INT，故不建外键）',
  read_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '已读时间',
  PRIMARY KEY (notification_id, user_id),
  KEY idx_snr_user_id (user_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '广播通知按用户独立已读记录表（MED-05）';

-- ----------------------------------------------------------------------------
-- LOW-03：TOTP 防重放持久化（同一用户同一 30 秒时间步长只能使用一次）
--   主键 (user_id, time_step) 天然保证唯一；idx_tuc_created_at 便于定期清理过期窗口记录
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_totp_used_codes (
  user_id    BIGINT   NOT NULL COMMENT '用户ID（对应 sys_users.id，V1 为 INT，故不建外键）',
  time_step  BIGINT   NOT NULL COMMENT '30秒时间步长(epochSeconds/30)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '使用时间',
  PRIMARY KEY (user_id, time_step),
  KEY idx_tuc_created_at (created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = 'TOTP 已使用时间步长记录表（LOW-03 防重放）';
