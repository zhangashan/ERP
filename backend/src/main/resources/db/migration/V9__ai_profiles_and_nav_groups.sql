-- ============================================================================
-- Smart ERP - Flyway Migration V9
-- 独立 AI API 多配置方案表 ai_api_profiles 及 /ai/settings 菜单与权限（100% 幂等）
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. 新增多套 AI API 配置方案表 ai_api_profiles
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `ai_api_profiles` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '配置方案主键',
  `name` VARCHAR(80) NOT NULL COMMENT '配置方案名称',
  `provider` VARCHAR(32) NOT NULL DEFAULT 'openai_compatible' COMMENT '服务商标识：openai / deepseek / dashscope / zhipu / siliconflow / moonshot / openai_compatible',
  `protocol` VARCHAR(32) NOT NULL DEFAULT 'chat_completions' COMMENT '接口协议：chat_completions / responses',
  `base_url` VARCHAR(512) NOT NULL COMMENT 'API Base URL',
  `api_key_encrypted` TEXT NULL COMMENT 'AES-256-GCM 加密后的 API Key',
  `model` VARCHAR(128) NOT NULL COMMENT '模型名称',
  `temperature` DECIMAL(3,2) NULL DEFAULT 0.70 COMMENT '采样温度（0.00~2.00）',
  `max_tokens` INT NULL DEFAULT NULL COMMENT '最大输出 tokens（NULL 表示服务端默认）',
  `top_p` DECIMAL(3,2) NULL DEFAULT NULL COMMENT '核采样 top_p（0.00~1.00）',
  `timeout_ms` INT NOT NULL DEFAULT 30000 COMMENT '请求超时时间（毫秒）',
  `system_prompt` TEXT NULL COMMENT '附加系统提示词',
  `extra_params` JSON NULL COMMENT '扩展模型参数（保留）',
  `is_active` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否当前默认激活配置',
  `is_enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
  `remark` VARCHAR(255) NULL COMMENT '备注说明',
  `created_by` INT NULL COMMENT '创建人 ID',
  `updated_by` INT NULL COMMENT '最后修改人 ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ai_api_profiles_active` (`is_active`, `is_enabled`),
  KEY `idx_ai_api_profiles_provider` (`provider`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI API 多配置方案表';

-- ----------------------------------------------------------------------------
-- 2. 若 ai_api_profiles 为空且 system_settings 已有历史 AI 配置，自动迁移为默认激活方案
-- ----------------------------------------------------------------------------
INSERT INTO `ai_api_profiles` (
  `name`, `provider`, `protocol`, `base_url`, `api_key_encrypted`, `model`,
  `temperature`, `timeout_ms`, `is_active`, `is_enabled`, `remark`
)
SELECT
  '默认配置（历史迁移）',
  CASE
    WHEN LOWER(IFNULL(base_s.`setting_value`, '')) LIKE '%deepseek%' THEN 'deepseek'
    WHEN LOWER(IFNULL(base_s.`setting_value`, '')) LIKE '%dashscope%' THEN 'dashscope'
    WHEN LOWER(IFNULL(base_s.`setting_value`, '')) LIKE '%bigmodel%' THEN 'zhipu'
    WHEN LOWER(IFNULL(base_s.`setting_value`, '')) LIKE '%siliconflow%' THEN 'siliconflow'
    WHEN LOWER(IFNULL(base_s.`setting_value`, '')) LIKE '%moonshot%' THEN 'moonshot'
    WHEN LOWER(IFNULL(base_s.`setting_value`, '')) LIKE '%openai.com%' THEN 'openai'
    ELSE 'openai_compatible'
  END,
  IF(IFNULL(proto_s.`setting_value`, '') IN ('chat_completions', 'responses'), proto_s.`setting_value`, 'chat_completions'),
  TRIM(base_s.`setting_value`),
  NULLIF(key_s.`setting_value`, ''),
  TRIM(model_s.`setting_value`),
  0.70,
  IF(IFNULL(timeout_s.`setting_value`, '') REGEXP '^[0-9]+$', CAST(timeout_s.`setting_value` AS UNSIGNED), 30000),
  1,
  1,
  '由系统设置自动迁移的默认 AI API 配置'
FROM (SELECT 1 AS `dummy`) AS `seed_guard`
LEFT JOIN `system_settings` AS `base_s` ON `base_s`.`setting_key` = 'ai_base_url'
LEFT JOIN `system_settings` AS `model_s` ON `model_s`.`setting_key` = 'ai_model'
LEFT JOIN `system_settings` AS `proto_s` ON `proto_s`.`setting_key` = 'ai_protocol'
LEFT JOIN `system_settings` AS `key_s` ON `key_s`.`setting_key` = 'ai_api_key'
LEFT JOIN `system_settings` AS `timeout_s` ON `timeout_s`.`setting_key` = 'ai_timeout_ms'
WHERE NOT EXISTS (SELECT 1 FROM `ai_api_profiles`)
  AND TRIM(IFNULL(`base_s`.`setting_value`, '')) <> ''
  AND TRIM(IFNULL(`model_s`.`setting_value`, '')) <> '';

-- ----------------------------------------------------------------------------
-- 3. 补齐 /ai/settings RBAC 菜单与权限记录（ID 8 / 81 / 811 / 812，幂等）
-- ----------------------------------------------------------------------------
INSERT INTO `sys_menus` (`id`, `parent_id`, `type`, `name`, `path`, `component`, `permission`, `icon`, `sort`) VALUES
(8,   NULL, 1, 'AI 智能助手',       '/ai-hub',      NULL,                     NULL,              'Sparkles', 0),
(81,  8,    2, 'AI API 配置',       '/ai/settings', 'views/ai/AiSettings.vue','ai:setting:view', 'KeyRound', 2),
(811, 81,   3, '管理 AI API 配置',  NULL,           NULL,                     'ai:setting:edit', NULL,       1),
(812, 81,   3, '测试 AI 连接',      NULL,           NULL,                     'ai:setting:test', NULL,       2)
ON DUPLICATE KEY UPDATE
  `parent_id`  = VALUES(`parent_id`),
  `type`       = VALUES(`type`),
  `name`       = VALUES(`name`),
  `path`       = VALUES(`path`),
  `component`  = VALUES(`component`),
  `permission` = VALUES(`permission`),
  `icon`       = VALUES(`icon`),
  `sort`       = VALUES(`sort`);

-- 授权 admin (role_id = 1) 全部 AI 配置菜单与按钮权限
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(1, 8),
(1, 81),
(1, 811),
(1, 812);

-- 兼容已有自定义角色：凡已拥有系统设置查看/编辑权限的角色自动授予对应 AI API 配置权限
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT DISTINCT rm.`role_id`, 8
FROM `sys_role_menus` rm
JOIN `sys_menus` m ON m.`id` = rm.`menu_id`
WHERE m.`permission` IN ('system:setting:view', 'system:setting:edit');

INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT DISTINCT rm.`role_id`, 81
FROM `sys_role_menus` rm
JOIN `sys_menus` m ON m.`id` = rm.`menu_id`
WHERE m.`permission` IN ('system:setting:view', 'system:setting:edit');

INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT DISTINCT rm.`role_id`, 811
FROM `sys_role_menus` rm
JOIN `sys_menus` m ON m.`id` = rm.`menu_id`
WHERE m.`permission` = 'system:setting:edit';

INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT DISTINCT rm.`role_id`, 812
FROM `sys_role_menus` rm
JOIN `sys_menus` m ON m.`id` = rm.`menu_id`
WHERE m.`permission` = 'system:setting:edit';
