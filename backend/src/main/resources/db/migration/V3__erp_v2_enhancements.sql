-- ============================================================================
-- Smart ERP (Petoi ERP 1:1 复刻版) - Flyway Migration V3
-- ERP V2 查缺补漏与企业级功能增强（仓储闭环、往来档案、分类预警、采购退货、AR/AP、审计、通知）
-- 兼容：MySQL 8.0+ / MariaDB 10.6+ | 字符集：utf8mb4_unicode_ci | 引擎：InnoDB
-- 原则：100% 向后兼容 V1 已有 22 张表结构，不破坏现有字段与数据
-- ============================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------------------------------------------------------
-- 1. 商品分类表（多级树）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `product_categories` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '分类主键',
  `parent_id` INT DEFAULT NULL COMMENT '上级分类ID（NULL为顶级分类）',
  `name` VARCHAR(64) NOT NULL COMMENT '分类名称',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序值（升序）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_product_categories_parent_sort` (`parent_id`, `sort_order`),
  KEY `idx_product_categories_name` (`name`),
  CONSTRAINT `fk_product_categories_parent` FOREIGN KEY (`parent_id`) REFERENCES `product_categories` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='商品分类表';

-- ----------------------------------------------------------------------------
-- 2. 供应商档案表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `suppliers` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '供应商主键',
  `code` VARCHAR(64) NOT NULL COMMENT '供应商唯一编码（如 SUP-001）',
  `name` VARCHAR(128) NOT NULL COMMENT '供应商名称',
  `contact_name` VARCHAR(64) DEFAULT NULL COMMENT '联系人',
  `phone` VARCHAR(32) DEFAULT NULL COMMENT '联系电话',
  `email` VARCHAR(128) DEFAULT NULL COMMENT '联系邮箱',
  `address` VARCHAR(255) DEFAULT NULL COMMENT '联系地址',
  `payment_terms` VARCHAR(128) DEFAULT NULL COMMENT '账期/结算方式（如 月结30天/款到发货）',
  `status` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '状态：1=启用 0=禁用',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_suppliers_code` (`code`),
  KEY `idx_suppliers_name_status` (`name`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='供应商档案表';

-- ----------------------------------------------------------------------------
-- 3. 客户档案表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `customers` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '客户主键',
  `code` VARCHAR(64) NOT NULL COMMENT '客户唯一编码（如 CUS-001）',
  `name` VARCHAR(128) NOT NULL COMMENT '客户名称',
  `level` ENUM('NORMAL','VIP','WHOLESALE') NOT NULL DEFAULT 'NORMAL' COMMENT '客户等级：NORMAL=普通 VIP=VIP WHOLESALE=批发',
  `contact_name` VARCHAR(64) DEFAULT NULL COMMENT '联系人',
  `phone` VARCHAR(32) DEFAULT NULL COMMENT '联系电话',
  `email` VARCHAR(128) DEFAULT NULL COMMENT '联系邮箱',
  `shipping_address` VARCHAR(255) DEFAULT NULL COMMENT '默认收货地址',
  `payment_terms` VARCHAR(128) DEFAULT NULL COMMENT '账期/结算方式',
  `status` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '状态：1=启用 0=禁用',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_customers_code` (`code`),
  KEY `idx_customers_name_level_status` (`name`, `level`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='客户档案表';

-- ----------------------------------------------------------------------------
-- 4. 仓库调拨单主表与明细表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `warehouse_transfers` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '调拨单主键',
  `transfer_no` VARCHAR(64) NOT NULL COMMENT '调拨单号（TRF+时间戳）',
  `from_warehouse_id` INT NOT NULL COMMENT '源仓库ID',
  `to_warehouse_id` INT NOT NULL COMMENT '目标仓库ID',
  `status` ENUM('DRAFT','COMPLETED','CANCELLED') NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT=草稿 COMPLETED=已完成 CANCELLED=已取消',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `operator_id` INT DEFAULT NULL COMMENT '操作人ID',
  `confirmed_at` DATETIME(3) DEFAULT NULL COMMENT '确认调拨时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_warehouse_transfers_no` (`transfer_no`),
  KEY `idx_transfers_from_wh_status` (`from_warehouse_id`, `status`, `created_at`),
  KEY `idx_transfers_to_wh_status` (`to_warehouse_id`, `status`, `created_at`),
  KEY `fk_transfers_operator` (`operator_id`),
  CONSTRAINT `fk_transfers_from_wh` FOREIGN KEY (`from_warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_transfers_to_wh` FOREIGN KEY (`to_warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_transfers_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='仓库调拨单主表';

CREATE TABLE IF NOT EXISTS `warehouse_transfer_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '调拨明细主键',
  `transfer_id` INT NOT NULL COMMENT '调拨单ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `qty` DECIMAL(14,3) NOT NULL COMMENT '调拨数量',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_transfer_items_prod` (`transfer_id`, `product_id`),
  KEY `fk_transfer_items_prod` (`product_id`),
  CONSTRAINT `fk_transfer_items_order` FOREIGN KEY (`transfer_id`) REFERENCES `warehouse_transfers` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_transfer_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='仓库调拨单明细表';

-- ----------------------------------------------------------------------------
-- 5. 库存盘点单主表与明细表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `stocktakes` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '盘点单主键',
  `stocktake_no` VARCHAR(64) NOT NULL COMMENT '盘点单号（STK+时间戳）',
  `warehouse_id` INT NOT NULL COMMENT '盘点仓库ID',
  `status` ENUM('DRAFT','AUDITED','CANCELLED') NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT=草稿 AUDITED=已审核过账 CANCELLED=已取消',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '盘点说明',
  `operator_id` INT DEFAULT NULL COMMENT '制单人ID',
  `audited_by` INT DEFAULT NULL COMMENT '审核人ID',
  `audited_at` DATETIME(3) DEFAULT NULL COMMENT '审核过账时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stocktakes_no` (`stocktake_no`),
  KEY `idx_stocktakes_wh_status_time` (`warehouse_id`, `status`, `created_at`),
  KEY `fk_stocktakes_operator` (`operator_id`),
  KEY `fk_stocktakes_auditor` (`audited_by`),
  CONSTRAINT `fk_stocktakes_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_stocktakes_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_stocktakes_auditor` FOREIGN KEY (`audited_by`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='库存盘点单主表';

CREATE TABLE IF NOT EXISTS `stocktake_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '盘点明细主键',
  `stocktake_id` INT NOT NULL COMMENT '盘点单ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `book_qty` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '账面总库存',
  `actual_qty` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '实盘库存数量',
  `diff_qty` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '盈亏差异（actual_qty - book_qty）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stocktake_items_prod` (`stocktake_id`, `product_id`),
  KEY `fk_stocktake_items_prod` (`product_id`),
  CONSTRAINT `fk_stocktake_items_order` FOREIGN KEY (`stocktake_id`) REFERENCES `stocktakes` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_stocktake_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='库存盘点单明细表';

-- ----------------------------------------------------------------------------
-- 6. 生产拆卸单主表与明细表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `disassembly_orders` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '拆卸单主键',
  `order_no` VARCHAR(64) NOT NULL COMMENT '拆卸单号（DSM+时间戳）',
  `warehouse_id` INT NOT NULL COMMENT '仓库ID',
  `finished_product_id` INT NOT NULL COMMENT '被拆卸成品ID',
  `qty` DECIMAL(14,3) NOT NULL COMMENT '拆卸成品数量',
  `status` ENUM('COMPLETED') NOT NULL DEFAULT 'COMPLETED' COMMENT '状态：COMPLETED=已完成',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `operator_id` INT DEFAULT NULL COMMENT '操作人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_disassembly_orders_no` (`order_no`),
  KEY `idx_disassembly_wh_time` (`warehouse_id`, `created_at`),
  KEY `idx_disassembly_finished_prod` (`finished_product_id`),
  KEY `fk_disassembly_operator` (`operator_id`),
  CONSTRAINT `fk_disassembly_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_disassembly_finished_prod` FOREIGN KEY (`finished_product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_disassembly_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='生产拆卸单主表';

CREATE TABLE IF NOT EXISTS `disassembly_order_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '拆卸退回零件明细主键',
  `order_id` INT NOT NULL COMMENT '拆卸单ID',
  `part_product_id` INT NOT NULL COMMENT '退回零件ID',
  `qty` DECIMAL(14,3) NOT NULL COMMENT '退回零件数量',
  PRIMARY KEY (`id`),
  KEY `idx_disassembly_items_order` (`order_id`),
  KEY `fk_disassembly_items_part` (`part_product_id`),
  CONSTRAINT `fk_disassembly_items_order` FOREIGN KEY (`order_id`) REFERENCES `disassembly_orders` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_disassembly_items_part` FOREIGN KEY (`part_product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='生产拆卸退回零件明细表';

-- ----------------------------------------------------------------------------
-- 7. 采购退货单主表与明细表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `purchase_returns` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '采购退货单主键',
  `return_no` VARCHAR(64) NOT NULL COMMENT '采购退货单号（PRET-+时间戳）',
  `purchase_order_id` INT NOT NULL COMMENT '关联原采购单ID（仅INBOUND可退）',
  `warehouse_id` INT NOT NULL COMMENT '退货出库仓库ID',
  `supplier_name` VARCHAR(128) NOT NULL COMMENT '供应商名称快照',
  `total_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '退货总金额（元）',
  `status` ENUM('COMPLETED') NOT NULL DEFAULT 'COMPLETED' COMMENT '状态：COMPLETED=已完成',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '退货原因/备注',
  `operator_id` INT DEFAULT NULL COMMENT '操作人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_purchase_returns_no` (`return_no`),
  KEY `idx_purchase_returns_po` (`purchase_order_id`),
  KEY `idx_purchase_returns_wh_time` (`warehouse_id`, `created_at`),
  KEY `fk_purchase_returns_operator` (`operator_id`),
  CONSTRAINT `fk_purchase_returns_po` FOREIGN KEY (`purchase_order_id`) REFERENCES `purchase_orders` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_purchase_returns_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_purchase_returns_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='采购退货单主表';

CREATE TABLE IF NOT EXISTS `purchase_return_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '采购退货明细主键',
  `purchase_return_id` INT NOT NULL COMMENT '采购退货单ID',
  `product_id` INT NOT NULL COMMENT '退货商品ID',
  `qty` DECIMAL(14,3) NOT NULL COMMENT '退货数量',
  `unit_price` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '退货单价（元）',
  `subtotal` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '退货小计（元）',
  PRIMARY KEY (`id`),
  KEY `idx_purchase_return_items_ret` (`purchase_return_id`),
  KEY `fk_purchase_return_items_prod` (`product_id`),
  CONSTRAINT `fk_purchase_return_items_ret` FOREIGN KEY (`purchase_return_id`) REFERENCES `purchase_returns` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_purchase_return_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='采购退货单明细表';

-- ----------------------------------------------------------------------------
-- 8. 简易财务应收应付账款表与收付款流水表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `finance_bills` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '账单主键',
  `bill_no` VARCHAR(64) NOT NULL COMMENT '账单号（AR-/AP-+时间戳）',
  `bill_type` ENUM('RECEIVABLE','PAYABLE') NOT NULL COMMENT '账单类型：RECEIVABLE=应收 PAYABLE=应付',
  `ref_order_type` ENUM('SALE','PURCHASE') NOT NULL COMMENT '关联业务单类型：SALE=销售单 PURCHASE=采购单',
  `ref_order_id` INT NOT NULL COMMENT '关联业务单ID',
  `ref_order_no` VARCHAR(64) NOT NULL COMMENT '关联业务单号',
  `counterparty_name` VARCHAR(128) NOT NULL COMMENT '往来单位名称（客户或供应商）',
  `total_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '应收/应付总金额（元，退货可冲减）',
  `paid_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '已收/已付累计金额（元）',
  `status` ENUM('UNPAID','PARTIAL','PAID') NOT NULL DEFAULT 'UNPAID' COMMENT '核销状态：UNPAID=未结 PARTIAL=部分结清 PAID=已结清',
  `due_date` DATE DEFAULT NULL COMMENT '约定到期日',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_finance_bills_no` (`bill_no`),
  UNIQUE KEY `uk_finance_bills_ref` (`bill_type`, `ref_order_type`, `ref_order_id`),
  KEY `idx_finance_bills_type_status_due` (`bill_type`, `status`, `due_date`),
  KEY `idx_finance_bills_counterparty` (`counterparty_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='财务应收应付账款表（AR/AP）';

CREATE TABLE IF NOT EXISTS `finance_payments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '收付款流水主键',
  `bill_id` INT NOT NULL COMMENT '关联应收应付账单ID',
  `amount` DECIMAL(14,2) NOT NULL COMMENT '本次收/付金额（元）',
  `payment_method` ENUM('BANK','ALIPAY','WECHAT','CASH','OTHER') NOT NULL DEFAULT 'BANK' COMMENT '收付款方式',
  `paid_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '实际收付款时间',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '凭证号/备注',
  `operator_id` INT DEFAULT NULL COMMENT '登记人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_finance_payments_bill_time` (`bill_id`, `paid_at`),
  KEY `fk_finance_payments_operator` (`operator_id`),
  CONSTRAINT `fk_finance_payments_bill` FOREIGN KEY (`bill_id`) REFERENCES `finance_bills` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_finance_payments_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='财务收付款核销流水表';

-- ----------------------------------------------------------------------------
-- 9. 操作审计日志表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `audit_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '审计日志主键',
  `user_id` INT DEFAULT NULL COMMENT '操作人用户ID',
  `username` VARCHAR(64) DEFAULT NULL COMMENT '操作人用户名快照',
  `module` VARCHAR(64) NOT NULL COMMENT '业务模块（如 AUTH/PURCHASE/SALES/TRANSFER/STOCKTAKE/FINANCE/SYSTEM/PMP）',
  `action` VARCHAR(64) NOT NULL COMMENT '操作动作（如 LOGIN/CREATE/INBOUND/SHIP/AUDIT/APPROVE/UPDATE/DELETE）',
  `target_id` VARCHAR(64) DEFAULT NULL COMMENT '目标资源ID或业务单号',
  `summary` VARCHAR(500) DEFAULT NULL COMMENT '人类可读操作摘要',
  `request_method` VARCHAR(16) DEFAULT NULL COMMENT 'HTTP方法',
  `request_path` VARCHAR(255) DEFAULT NULL COMMENT '请求路径',
  `ip_address` VARCHAR(64) DEFAULT NULL COMMENT '客户端IP地址',
  `status_code` INT DEFAULT NULL COMMENT '业务/HTTP状态码',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_audit_logs_module_time` (`module`, `created_at`),
  KEY `idx_audit_logs_user_time` (`user_id`, `created_at`),
  KEY `idx_audit_logs_time` (`created_at`),
  CONSTRAINT `fk_audit_logs_user` FOREIGN KEY (`user_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系统操作审计日志表';

-- ----------------------------------------------------------------------------
-- 10. 站内消息通知表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `notifications` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '通知主键',
  `user_id` INT DEFAULT NULL COMMENT '接收用户ID（NULL表示全体用户广播）',
  `type` ENUM('LOW_STOCK','ORDER_TODO','SYSTEM') NOT NULL DEFAULT 'SYSTEM' COMMENT '通知类型：LOW_STOCK=低库存预警 ORDER_TODO=待办单据提醒 SYSTEM=系统通知',
  `title` VARCHAR(128) NOT NULL COMMENT '通知标题',
  `content` VARCHAR(500) NOT NULL COMMENT '通知正文',
  `link_path` VARCHAR(255) DEFAULT NULL COMMENT '点击跳转前端路由',
  `is_read` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否已读：0=未读 1=已读',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_notifications_user_read_time` (`user_id`, `is_read`, `created_at`),
  KEY `idx_notifications_type_time` (`type`, `created_at`),
  CONSTRAINT `fk_notifications_user` FOREIGN KEY (`user_id`) REFERENCES `sys_users` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='站内消息通知表';

-- ----------------------------------------------------------------------------
-- 11. V1 已有表向后兼容增量字段与枚举扩展
-- ----------------------------------------------------------------------------
ALTER TABLE `products`
  ADD COLUMN `category_id` INT DEFAULT NULL COMMENT '商品分类ID（关联product_categories.id）' AFTER `type`,
  ADD COLUMN `low_stock_threshold` DECIMAL(14,3) DEFAULT NULL COMMENT '单品安全库存预警阈值（NULL时回退全局系统参数inventory_warning_threshold）' AFTER `default_purchase_price`,
  ADD KEY `idx_products_category` (`category_id`),
  ADD CONSTRAINT `fk_products_category` FOREIGN KEY (`category_id`) REFERENCES `product_categories` (`id`) ON DELETE SET NULL ON UPDATE CASCADE;

ALTER TABLE `purchase_orders`
  ADD COLUMN `supplier_id` INT DEFAULT NULL COMMENT '供应商档案ID（关联suppliers.id，兼容V1纯文本supplier）' AFTER `warehouse_id`,
  ADD KEY `idx_purchase_supplier_id` (`supplier_id`),
  ADD CONSTRAINT `fk_purchase_supplier` FOREIGN KEY (`supplier_id`) REFERENCES `suppliers` (`id`) ON DELETE SET NULL ON UPDATE CASCADE;

ALTER TABLE `sales_orders`
  ADD COLUMN `customer_id` INT DEFAULT NULL COMMENT '客户档案ID（关联customers.id，兼容V1纯文本customer_name）' AFTER `warehouse_id`,
  ADD COLUMN `carrier` VARCHAR(64) DEFAULT NULL COMMENT '快递/物流公司' AFTER `remark`,
  ADD COLUMN `tracking_no` VARCHAR(100) DEFAULT NULL COMMENT '物流单号' AFTER `carrier`,
  ADD KEY `idx_sales_customer_id` (`customer_id`),
  ADD KEY `idx_sales_tracking_no` (`tracking_no`),
  ADD CONSTRAINT `fk_sales_customer` FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`) ON DELETE SET NULL ON UPDATE CASCADE;

ALTER TABLE `inventory_logs`
  MODIFY COLUMN `biz_type` ENUM('PURCHASE','ASSEMBLE','DISASSEMBLE','SALE','RETURN','TRANSFER','ADJUST','PURCHASE_RETURN') NOT NULL COMMENT '业务类型：PURCHASE采购/ASSEMBLE组装/DISASSEMBLE拆卸/SALE销售/RETURN销售退货/TRANSFER调拨/ADJUST盘点损溢/PURCHASE_RETURN采购退货';

SET FOREIGN_KEY_CHECKS = 1;
