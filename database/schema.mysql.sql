-- ============================================================================
-- Smart ERP (Petoi ERP 1:1 Clone) - Standard MySQL 8 DDL
-- Charset: utf8mb4 | Collation: utf8mb4_unicode_ci | Engine: InnoDB
-- Compatible with MySQL 8.0+ and MariaDB 10.6+ / 11.x
-- ============================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------------------------------------------------------
-- 1. RBAC & Warehouse Scope
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `sys_roles` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '角色主键',
  `code` VARCHAR(64) NOT NULL COMMENT '角色编码（如 admin / warehouse / sales）',
  `name` VARCHAR(64) NOT NULL COMMENT '角色名称',
  `description` VARCHAR(255) NULL COMMENT '角色描述',
  `is_builtin` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否内置受保护角色（1=不可删除）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_roles_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统角色表';

CREATE TABLE IF NOT EXISTS `sys_menus` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '菜单主键',
  `parent_id` INT NULL COMMENT '上级菜单ID（NULL为顶级）',
  `type` TINYINT NOT NULL COMMENT '菜单类型：1=目录 2=菜单(页面) 3=按钮',
  `name` VARCHAR(64) NOT NULL COMMENT '菜单/按钮名称',
  `path` VARCHAR(128) NULL COMMENT '路由地址（type=2必填）',
  `component` VARCHAR(128) NULL COMMENT '前端组件路径（type=2必填）',
  `permission` VARCHAR(128) NULL COMMENT '权限标识（type=2/3必填）',
  `icon` VARCHAR(64) NULL COMMENT '图标名称',
  `sort` INT NOT NULL DEFAULT 0 COMMENT '排序值（升序）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_sys_menus_parent_sort` (`parent_id`, `sort`),
  KEY `idx_sys_menus_permission` (`permission`),
  CONSTRAINT `fk_sys_menus_parent` FOREIGN KEY (`parent_id`) REFERENCES `sys_menus` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RBAC菜单与按钮权限树';

CREATE TABLE IF NOT EXISTS `sys_role_menus` (
  `role_id` INT NOT NULL COMMENT '角色ID',
  `menu_id` INT NOT NULL COMMENT '菜单ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '分配时间',
  PRIMARY KEY (`role_id`, `menu_id`),
  KEY `idx_sys_role_menus_menu` (`menu_id`),
  CONSTRAINT `fk_sys_role_menus_role` FOREIGN KEY (`role_id`) REFERENCES `sys_roles` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_sys_role_menus_menu` FOREIGN KEY (`menu_id`) REFERENCES `sys_menus` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色-菜单权限关联表';

CREATE TABLE IF NOT EXISTS `sys_users` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '用户主键',
  `username` VARCHAR(64) NOT NULL COMMENT '登录用户名（创建后不可修改）',
  `password_hash` VARCHAR(255) NOT NULL COMMENT 'bcrypt密码哈希',
  `display_name` VARCHAR(64) NOT NULL COMMENT '用户姓名',
  `status` ENUM('ENABLED', 'DISABLED') NOT NULL DEFAULT 'ENABLED' COMMENT '账号状态：ENABLED=启用 DISABLED=禁用',
  `role_id` INT NOT NULL COMMENT '所属角色ID',
  `totp_enabled` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否开启TOTP两步验证',
  `totp_secret` VARCHAR(255) NULL COMMENT 'TOTP密钥（AES-256-GCM加密或Base32）',
  `totp_pending_secret` VARCHAR(255) NULL COMMENT '绑定流程中待验证的临时TOTP密钥',
  `last_login_at` DATETIME(3) NULL COMMENT '最后登录时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sys_users_username` (`username`),
  KEY `idx_sys_users_role_status` (`role_id`, `status`),
  CONSTRAINT `fk_sys_users_role` FOREIGN KEY (`role_id`) REFERENCES `sys_roles` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统用户表';

-- ----------------------------------------------------------------------------
-- 2. Warehouses & User Warehouse Scope
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `warehouses` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '仓库主键',
  `name` VARCHAR(80) NOT NULL COMMENT '仓库名称（<=80）',
  `address` VARCHAR(255) NULL COMMENT '仓库地址（<=255）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_warehouses_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='仓库节点表';

CREATE TABLE IF NOT EXISTS `sys_user_warehouses` (
  `user_id` INT NOT NULL COMMENT '用户ID',
  `warehouse_id` INT NOT NULL COMMENT '可访问仓库ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '分配时间',
  PRIMARY KEY (`user_id`, `warehouse_id`),
  KEY `idx_sys_user_warehouses_wh` (`warehouse_id`),
  CONSTRAINT `fk_sys_user_warehouses_user` FOREIGN KEY (`user_id`) REFERENCES `sys_users` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_sys_user_warehouses_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户可访问仓库范围表';

-- ----------------------------------------------------------------------------
-- 3. Products & BOM
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `products` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '商品主键',
  `sku` VARCHAR(64) NOT NULL COMMENT 'SKU唯一编码（创建后不可修改）',
  `name` VARCHAR(128) NOT NULL COMMENT '商品名称',
  `type` ENUM('PART', 'FINISHED') NOT NULL DEFAULT 'PART' COMMENT '商品类型：PART=零件 FINISHED=成品',
  `unit` VARCHAR(32) NOT NULL DEFAULT '件' COMMENT '计量单位（默认件）',
  `image_url` VARCHAR(512) NULL COMMENT '产品图URL（<=2MB）',
  `default_supplier` VARCHAR(100) NULL COMMENT '常用供应商',
  `default_purchase_price` DECIMAL(12, 2) NULL COMMENT '默认采购单价（元）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_products_sku` (`sku`),
  KEY `idx_products_type_name` (`type`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品主数据表';

CREATE TABLE IF NOT EXISTS `product_boms` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT 'BOM行主键',
  `finished_product_id` INT NOT NULL COMMENT '成品商品ID',
  `part_product_id` INT NOT NULL COMMENT '零件商品ID',
  `quantity` DECIMAL(12, 3) NOT NULL COMMENT '生产1件成品所需零件用量（3位小数）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_product_boms_pair` (`finished_product_id`, `part_product_id`),
  KEY `idx_product_boms_part` (`part_product_id`),
  CONSTRAINT `fk_product_boms_finished` FOREIGN KEY (`finished_product_id`) REFERENCES `products` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_product_boms_part` FOREIGN KEY (`part_product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='成品BOM物料清单表';

-- ----------------------------------------------------------------------------
-- 4. Inventory & Append-Only Ledger
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `inventories` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '库存记录主键',
  `warehouse_id` INT NOT NULL COMMENT '仓库ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `total_stock` DECIMAL(14, 3) NOT NULL DEFAULT 0.000 COMMENT '总库存',
  `locked_stock` DECIMAL(14, 3) NOT NULL DEFAULT 0.000 COMMENT '锁定库存（销售付款锁定）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '最后更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_inventories_wh_prod` (`warehouse_id`, `product_id`),
  KEY `idx_inventories_prod` (`product_id`),
  CONSTRAINT `fk_inventories_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_inventories_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='实时库存表（可用库存=total_stock-locked_stock）';

CREATE TABLE IF NOT EXISTS `inventory_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '流水主键',
  `warehouse_id` INT NOT NULL COMMENT '仓库ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `change_qty` DECIMAL(14, 3) NOT NULL COMMENT '变动数量（正数入库，负数出库）',
  `before_stock` DECIMAL(14, 3) NOT NULL COMMENT '变动前总库存',
  `after_stock` DECIMAL(14, 3) NOT NULL COMMENT '变动后总库存',
  `biz_type` ENUM('PURCHASE', 'ASSEMBLE', 'DISASSEMBLE', 'SALE', 'RETURN', 'TRANSFER') NOT NULL COMMENT '业务类型',
  `ref_order_no` VARCHAR(64) NOT NULL COMMENT '关联业务单号',
  `remark` VARCHAR(255) NULL COMMENT '变动说明',
  `operator_id` INT NULL COMMENT '操作人用户ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '变动时间（只增不改）',
  PRIMARY KEY (`id`),
  KEY `idx_inv_logs_wh_type_time` (`warehouse_id`, `biz_type`, `created_at`),
  KEY `idx_inv_logs_prod_time` (`product_id`, `created_at`),
  KEY `idx_inv_logs_ref_no` (`ref_order_no`),
  CONSTRAINT `fk_inv_logs_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_inv_logs_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_inv_logs_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='库存流水账本表（Append-Only）';

-- ----------------------------------------------------------------------------
-- 5. Purchase Orders
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `purchase_orders` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '采购单主键',
  `order_no` VARCHAR(64) NOT NULL COMMENT '采购单号（PO+时间戳）',
  `warehouse_id` INT NOT NULL COMMENT '入库仓库ID',
  `supplier` VARCHAR(100) NOT NULL COMMENT '供应商名称',
  `total_amount` DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '采购总金额（元）',
  `status` ENUM('DRAFT', 'INBOUND', 'CANCELLED') NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT=草稿 INBOUND=已入库 CANCELLED=已取消',
  `remark` VARCHAR(500) NULL COMMENT '备注',
  `created_by` INT NULL COMMENT '创建人ID',
  `inbound_at` DATETIME(3) NULL COMMENT '确认入库时间',
  `cancelled_at` DATETIME(3) NULL COMMENT '取消时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_purchase_orders_no` (`order_no`),
  KEY `idx_purchase_wh_status_time` (`warehouse_id`, `status`, `created_at`),
  KEY `idx_purchase_supplier` (`supplier`),
  CONSTRAINT `fk_purchase_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_purchase_creator` FOREIGN KEY (`created_by`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='采购订单主表';

CREATE TABLE IF NOT EXISTS `purchase_order_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '采购明细主键',
  `purchase_order_id` INT NOT NULL COMMENT '采购单ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `quantity` DECIMAL(14, 3) NOT NULL COMMENT '采购数量（3位小数）',
  `unit_price` DECIMAL(12, 2) NOT NULL COMMENT '采购单价（元）',
  `subtotal` DECIMAL(14, 2) NOT NULL COMMENT '小计金额（元）',
  PRIMARY KEY (`id`),
  KEY `idx_purchase_items_order` (`purchase_order_id`),
  KEY `idx_purchase_items_prod` (`product_id`),
  CONSTRAINT `fk_purchase_items_order` FOREIGN KEY (`purchase_order_id`) REFERENCES `purchase_orders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_purchase_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='采购订单明细表';

-- ----------------------------------------------------------------------------
-- 6. Assembly Orders
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `assembly_orders` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '组装单主键',
  `order_no` VARCHAR(64) NOT NULL COMMENT '组装单号（ASM+时间戳）',
  `warehouse_id` INT NOT NULL COMMENT '组装仓库ID',
  `finished_product_id` INT NOT NULL COMMENT '成品商品ID',
  `quantity` DECIMAL(14, 3) NOT NULL COMMENT '组装数量（3位小数）',
  `status` ENUM('COMPLETED') NOT NULL DEFAULT 'COMPLETED' COMMENT '状态：COMPLETED=已完成',
  `remark` VARCHAR(255) NULL COMMENT '备注（<=255）',
  `created_by` INT NULL COMMENT '操作人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '组装时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_assembly_orders_no` (`order_no`),
  KEY `idx_assembly_wh_time` (`warehouse_id`, `created_at`),
  KEY `idx_assembly_prod` (`finished_product_id`),
  CONSTRAINT `fk_assembly_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_assembly_prod` FOREIGN KEY (`finished_product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_assembly_creator` FOREIGN KEY (`created_by`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='生产组装单主表';

CREATE TABLE IF NOT EXISTS `assembly_order_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '组装扣料明细主键',
  `assembly_order_id` INT NOT NULL COMMENT '组装单ID',
  `part_product_id` INT NOT NULL COMMENT '消耗零件ID',
  `unit_qty` DECIMAL(12, 3) NOT NULL COMMENT '单台BOM用量快照',
  `consumed_qty` DECIMAL(14, 3) NOT NULL COMMENT '本次实际消耗数量（向上取整3位小数）',
  PRIMARY KEY (`id`),
  KEY `idx_assembly_items_order` (`assembly_order_id`),
  KEY `idx_assembly_items_part` (`part_product_id`),
  CONSTRAINT `fk_assembly_items_order` FOREIGN KEY (`assembly_order_id`) REFERENCES `assembly_orders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_assembly_items_part` FOREIGN KEY (`part_product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='生产组装零件消耗快照表';

-- ----------------------------------------------------------------------------
-- 7. Sales Orders
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `sales_orders` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '销售单主键',
  `order_no` VARCHAR(64) NOT NULL COMMENT '销售单号（SO+时间戳）',
  `warehouse_id` INT NOT NULL COMMENT '发货仓库ID',
  `customer_name` VARCHAR(100) NOT NULL COMMENT '客户名称',
  `total_amount` DECIMAL(14, 2) NOT NULL DEFAULT 0.00 COMMENT '订单总金额（元）',
  `status` ENUM('UNPAID', 'PAID', 'SHIPPED', 'CANCELLED') NOT NULL DEFAULT 'UNPAID' COMMENT '状态：UNPAID=待付款 PAID=待发货 SHIPPED=已发货 CANCELLED=已取消',
  `remark` VARCHAR(500) NULL COMMENT '备注',
  `created_by` INT NULL COMMENT '创建人ID',
  `paid_at` DATETIME(3) NULL COMMENT '确认付款时间',
  `shipped_at` DATETIME(3) NULL COMMENT '确认发货时间',
  `cancelled_at` DATETIME(3) NULL COMMENT '取消时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sales_orders_no` (`order_no`),
  KEY `idx_sales_wh_status_time` (`warehouse_id`, `status`, `created_at`),
  KEY `idx_sales_customer` (`customer_name`),
  CONSTRAINT `fk_sales_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_sales_creator` FOREIGN KEY (`created_by`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='销售订单主表';

CREATE TABLE IF NOT EXISTS `sales_order_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '销售明细主键',
  `sales_order_id` INT NOT NULL COMMENT '销售单ID',
  `product_id` INT NOT NULL COMMENT '商品ID（成品或零件均可）',
  `quantity` DECIMAL(14, 3) NOT NULL COMMENT '销售数量（3位小数）',
  `unit_price` DECIMAL(12, 2) NOT NULL COMMENT '销售单价（元）',
  `subtotal` DECIMAL(14, 2) NOT NULL COMMENT '小计金额（元）',
  PRIMARY KEY (`id`),
  KEY `idx_sales_items_order` (`sales_order_id`),
  KEY `idx_sales_items_prod` (`product_id`),
  CONSTRAINT `fk_sales_items_order` FOREIGN KEY (`sales_order_id`) REFERENCES `sales_orders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_sales_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='销售订单明细表';

-- ----------------------------------------------------------------------------
-- 8. Return Orders
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `return_orders` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '退货单主键',
  `order_no` VARCHAR(64) NOT NULL COMMENT '退货单号（RET-前缀）',
  `sales_order_id` INT NOT NULL COMMENT '原已发货销售单ID',
  `warehouse_id` INT NOT NULL COMMENT '退货入库仓库ID',
  `total_qty` DECIMAL(14, 3) NOT NULL DEFAULT 0.000 COMMENT '退货商品总数量',
  `status` ENUM('PENDING', 'COMPLETED') NOT NULL DEFAULT 'COMPLETED' COMMENT '状态：PENDING=待处理 COMPLETED=已完成',
  `remark` VARCHAR(500) NULL COMMENT '退货备注',
  `created_by` INT NULL COMMENT '操作人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_return_orders_no` (`order_no`),
  KEY `idx_returns_wh_status_time` (`warehouse_id`, `status`, `created_at`),
  KEY `idx_returns_sales_order` (`sales_order_id`),
  CONSTRAINT `fk_returns_sales` FOREIGN KEY (`sales_order_id`) REFERENCES `sales_orders` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_returns_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_returns_creator` FOREIGN KEY (`created_by`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='销售退货单主表';

CREATE TABLE IF NOT EXISTS `return_order_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '退货明细主键',
  `return_order_id` INT NOT NULL COMMENT '退货单ID',
  `sales_order_item_id` INT NOT NULL COMMENT '原销售单明细ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `quantity` DECIMAL(14, 3) NOT NULL COMMENT '本次退货数量（3位小数）',
  PRIMARY KEY (`id`),
  KEY `idx_return_items_order` (`return_order_id`),
  KEY `idx_return_items_sales_item` (`sales_order_item_id`),
  KEY `idx_return_items_prod` (`product_id`),
  CONSTRAINT `fk_return_items_order` FOREIGN KEY (`return_order_id`) REFERENCES `return_orders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_return_items_sales_item` FOREIGN KEY (`sales_order_item_id`) REFERENCES `sales_order_items` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT `fk_return_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='销售退货明细表';

-- ----------------------------------------------------------------------------
-- 9. System Settings
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `system_settings` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '配置主键',
  `group_key` VARCHAR(32) NOT NULL COMMENT '配置分组：site / ai / params',
  `setting_key` VARCHAR(64) NOT NULL COMMENT '配置键名',
  `setting_value` TEXT NULL COMMENT '配置值（is_encrypted=1时为AES-256-GCM密文）',
  `is_encrypted` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否加密存储',
  `description` VARCHAR(255) NULL COMMENT '配置说明',
  `updated_by` INT NULL COMMENT '最后修改人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_system_settings_key` (`setting_key`),
  KEY `idx_system_settings_group` (`group_key`),
  CONSTRAINT `fk_system_settings_updater` FOREIGN KEY (`updated_by`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统设置键值表';

-- ----------------------------------------------------------------------------
-- 10. AI Assistant Sessions, Messages & Confirmation Cards
-- ----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `ai_sessions` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT 'AI会话主键',
  `user_id` INT NOT NULL COMMENT '所属用户ID（按账号隔离）',
  `title` VARCHAR(128) NOT NULL DEFAULT '新对话' COMMENT '会话标题',
  `last_message_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '最后消息时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ai_sessions_user_time` (`user_id`, `last_message_at`),
  CONSTRAINT `fk_ai_sessions_user` FOREIGN KEY (`user_id`) REFERENCES `sys_users` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI助手会话表';

CREATE TABLE IF NOT EXISTS `ai_messages` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '消息主键',
  `session_id` INT NOT NULL COMMENT '所属会话ID',
  `role` ENUM('USER', 'ASSISTANT', 'SYSTEM', 'TOOL') NOT NULL COMMENT '消息角色',
  `content` LONGTEXT NOT NULL COMMENT '消息正文（Markdown，输入上限30000字）',
  `metadata` JSON NULL COMMENT '扩展元数据（工具调用、Token消耗等）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '发送时间',
  PRIMARY KEY (`id`),
  KEY `idx_ai_messages_session_time` (`session_id`, `created_at`),
  CONSTRAINT `fk_ai_messages_session` FOREIGN KEY (`session_id`) REFERENCES `ai_sessions` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI助手消息表';

CREATE TABLE IF NOT EXISTS `ai_action_cards` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '确认卡片主键',
  `session_id` INT NOT NULL COMMENT '所属会话ID',
  `message_id` BIGINT NOT NULL COMMENT '所属AI消息ID',
  `action_type` ENUM('CREATE_PURCHASE', 'EXECUTE_ASSEMBLY', 'CREATE_PRODUCT', 'CREATE_SALES', 'CREATE_RETURN') NOT NULL COMMENT '写操作类型',
  `title` VARCHAR(128) NOT NULL COMMENT '卡片标题',
  `summary` VARCHAR(500) NOT NULL COMMENT '操作摘要',
  `status` ENUM('PENDING', 'EXECUTED', 'NEEDS_REVIEW', 'CANCELLED') NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING=待确认 EXECUTED=已执行 NEEDS_REVIEW=待核实 CANCELLED=已取消',
  `payload` JSON NOT NULL COMMENT '结构化业务参数JSON',
  `missing_fields` JSON NULL COMMENT '待补全必填字段定义数组JSON',
  `result_message` VARCHAR(500) NULL COMMENT '执行结果或待核实提示文案',
  `result_ref_no` VARCHAR(64) NULL COMMENT '执行成功后生成的业务单号或SKU',
  `executed_at` DATETIME(3) NULL COMMENT '执行时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_ai_cards_session_status` (`session_id`, `status`),
  KEY `idx_ai_cards_message` (`message_id`),
  CONSTRAINT `fk_ai_cards_session` FOREIGN KEY (`session_id`) REFERENCES `ai_sessions` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_ai_cards_message` FOREIGN KEY (`message_id`) REFERENCES `ai_messages` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI写操作确认卡片表';

SET FOREIGN_KEY_CHECKS = 1;
