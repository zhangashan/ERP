-- ============================================================================
-- Smart ERP - Flyway Migration V10
-- 物流与报关管理模块（发货运单、装箱明细、报关清关、报关附件、物流轨迹、RBAC 菜单与演示数据）
-- ============================================================================

SET NAMES utf8mb4;

-- 1. 物流发货单主表
CREATE TABLE IF NOT EXISTS `logistics_shipments` (
  `id` INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `shipment_no` VARCHAR(40) NOT NULL COMMENT '物流发货单号（唯一）',
  `sales_order_id` INT UNSIGNED NULL COMMENT '关联销售单ID',
  `sales_order_no` VARCHAR(40) NULL COMMENT '关联销售单号',
  `warehouse_id` INT UNSIGNED NOT NULL COMMENT '发货仓库ID',
  `customer_id` INT UNSIGNED NULL COMMENT '客户ID',
  `customer_name` VARCHAR(100) NULL COMMENT '客户名称',
  `shipment_type` VARCHAR(20) NOT NULL DEFAULT 'INTERNATIONAL' COMMENT '类型：DOMESTIC/INTERNATIONAL',
  `transport_mode` VARCHAR(20) NOT NULL DEFAULT 'SEA' COMMENT '运输方式：SEA/AIR/EXPRESS/RAIL/TRUCK',
  `incoterm` VARCHAR(10) NULL COMMENT '国际贸易术语 Incoterms 2020',
  `origin_port` VARCHAR(100) NULL COMMENT '起运港/始发地',
  `destination_port` VARCHAR(100) NULL COMMENT '目的港/目的地',
  `destination_country` VARCHAR(80) NULL COMMENT '目的国/地区',
  `carrier_name` VARCHAR(100) NULL COMMENT '承运商',
  `tracking_no` VARCHAR(100) NULL COMMENT '运单号/提单号',
  `container_no` VARCHAR(60) NULL COMMENT '集装箱号',
  `vessel_flight_no` VARCHAR(80) NULL COMMENT '船名航次/航班号',
  `consignee_name` VARCHAR(100) NULL COMMENT '收货人姓名',
  `consignee_phone` VARCHAR(50) NULL COMMENT '收货人电话',
  `consignee_address` VARCHAR(300) NULL COMMENT '收货人地址',
  `total_packages` INT NOT NULL DEFAULT 0 COMMENT '总件数/总箱数',
  `gross_weight_kg` DECIMAL(12,3) NOT NULL DEFAULT 0.000 COMMENT '总毛重(kg)',
  `net_weight_kg` DECIMAL(12,3) NOT NULL DEFAULT 0.000 COMMENT '总净重(kg)',
  `volume_cbm` DECIMAL(12,4) NOT NULL DEFAULT 0.0000 COMMENT '总体积(CBM)',
  `freight_cost` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '运费',
  `insurance_cost` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '保费',
  `currency` VARCHAR(10) NOT NULL DEFAULT 'USD' COMMENT '币种',
  `status` VARCHAR(24) NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT/BOOKED/PICKED_UP/IN_TRANSIT/CUSTOMS_HOLD/CLEARED/DELIVERED/CANCELLED',
  `inventory_deduction_source` VARCHAR(30) NOT NULL DEFAULT 'NONE' COMMENT '防重复扣库存标记：NONE/SALES_ORDER_EXISTING/LOGISTICS_SYNCED',
  `inventory_synced_at` DATETIME(3) NULL COMMENT '库存扣减确认时间',
  `etd` DATETIME(3) NULL COMMENT '预计发运时间',
  `atd` DATETIME(3) NULL COMMENT '实际发运时间',
  `eta` DATETIME(3) NULL COMMENT '预计到达时间',
  `ata` DATETIME(3) NULL COMMENT '实际签收/到达时间',
  `remark` VARCHAR(500) NULL COMMENT '备注',
  `created_by` INT UNSIGNED NULL COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_logistics_shipment_no` (`shipment_no`),
  KEY `idx_ls_sales_order_id` (`sales_order_id`),
  KEY `idx_ls_warehouse_status` (`warehouse_id`, `status`),
  KEY `idx_ls_tracking_no` (`tracking_no`),
  KEY `idx_ls_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='物流发货单主表';

-- 2. 物流发货与装箱明细表
CREATE TABLE IF NOT EXISTS `logistics_shipment_items` (
  `id` INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `shipment_id` INT UNSIGNED NOT NULL COMMENT '所属发货单ID',
  `sales_order_item_id` INT UNSIGNED NULL COMMENT '关联销售单明细ID',
  `product_id` INT UNSIGNED NULL COMMENT '商品ID',
  `sku` VARCHAR(64) NULL COMMENT 'SKU编码',
  `product_name` VARCHAR(150) NOT NULL COMMENT '商品名称(中文)',
  `product_name_en` VARCHAR(150) NULL COMMENT '商品英文名称',
  `hs_code` VARCHAR(32) NULL COMMENT 'HS编码',
  `quantity` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '发货数量',
  `unit` VARCHAR(20) NOT NULL DEFAULT '件' COMMENT '计量单位',
  `unit_price` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '申报单价',
  `total_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '申报总价',
  `currency` VARCHAR(10) NOT NULL DEFAULT 'USD' COMMENT '币种',
  `carton_no` VARCHAR(40) NULL COMMENT '箱号(如 CTN-001)',
  `package_count` INT NOT NULL DEFAULT 1 COMMENT '件数/箱数',
  `unit_weight_kg` DECIMAL(12,3) NOT NULL DEFAULT 0.000 COMMENT '单箱重量(kg)',
  `gross_weight_kg` DECIMAL(12,3) NOT NULL DEFAULT 0.000 COMMENT '毛重(kg)',
  `net_weight_kg` DECIMAL(12,3) NOT NULL DEFAULT 0.000 COMMENT '净重(kg)',
  `volume_cbm` DECIMAL(12,4) NOT NULL DEFAULT 0.0000 COMMENT '体积(CBM)',
  `origin_country` VARCHAR(64) NOT NULL DEFAULT 'CN' COMMENT '原产国',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_lsi_shipment_id` (`shipment_id`),
  KEY `idx_lsi_product_id` (`product_id`),
  KEY `idx_lsi_hs_code` (`hs_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='物流发货与装箱明细表';

-- 3. 报关单主表
CREATE TABLE IF NOT EXISTS `customs_declarations` (
  `id` INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `declaration_no` VARCHAR(40) NOT NULL COMMENT '报关单号（唯一）',
  `shipment_id` INT UNSIGNED NOT NULL COMMENT '关联物流发货单ID',
  `shipment_no` VARCHAR(40) NOT NULL COMMENT '关联物流发货单号',
  `warehouse_id` INT UNSIGNED NOT NULL COMMENT '所属仓库ID',
  `declaration_type` VARCHAR(20) NOT NULL DEFAULT 'EXPORT' COMMENT '报关类型：EXPORT/IMPORT',
  `trade_mode` VARCHAR(50) NOT NULL DEFAULT '一般贸易' COMMENT '贸易方式',
  `customs_port` VARCHAR(100) NULL COMMENT '报关口岸',
  `broker_name` VARCHAR(100) NULL COMMENT '报关行',
  `incoterm` VARCHAR(10) NULL COMMENT '贸易术语',
  `origin_country` VARCHAR(64) NOT NULL DEFAULT 'CN' COMMENT '原产国',
  `destination_country` VARCHAR(64) NULL COMMENT '目的国',
  `currency` VARCHAR(10) NOT NULL DEFAULT 'USD' COMMENT '币种',
  `total_declared_value` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '申报总价',
  `duty_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '预计关税总额',
  `vat_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '预计增值税总额',
  `status` VARCHAR(24) NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT/PENDING/INSPECTING/RELEASED/CLEARED/EXCEPTION/CANCELLED',
  `status_remark` VARCHAR(500) NULL COMMENT '状态流转/查验/异常备注',
  `attachment_url` VARCHAR(500) NULL COMMENT '主附件下载地址',
  `attachment_name` VARCHAR(200) NULL COMMENT '主附件名称',
  `submitted_at` DATETIME(3) NULL COMMENT '提交申报时间',
  `cleared_at` DATETIME(3) NULL COMMENT '清关完成时间',
  `remark` VARCHAR(500) NULL COMMENT '备注',
  `created_by` INT UNSIGNED NULL COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_customs_declaration_no` (`declaration_no`),
  KEY `idx_cd_shipment_id` (`shipment_id`),
  KEY `idx_cd_warehouse_status` (`warehouse_id`, `status`),
  KEY `idx_cd_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='报关单主表';

-- 4. 报关商品明细表
CREATE TABLE IF NOT EXISTS `customs_declaration_items` (
  `id` INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `declaration_id` INT UNSIGNED NOT NULL COMMENT '所属报关单ID',
  `product_id` INT UNSIGNED NULL COMMENT '商品ID',
  `sku` VARCHAR(64) NULL COMMENT 'SKU编码',
  `product_name` VARCHAR(150) NOT NULL COMMENT '商品名称',
  `hs_code` VARCHAR(32) NOT NULL COMMENT 'HS编码',
  `declaration_elements` VARCHAR(500) NULL COMMENT '规范申报要素',
  `quantity` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '数量',
  `unit` VARCHAR(20) NOT NULL DEFAULT '件' COMMENT '计量单位',
  `unit_price` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '申报单价',
  `declared_value` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '申报总价',
  `currency` VARCHAR(10) NOT NULL DEFAULT 'USD' COMMENT '币种',
  `duty_rate` DECIMAL(6,4) NOT NULL DEFAULT 0.0000 COMMENT '关税税率(如0.0500表示5%)',
  `duty_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '关税金额',
  `origin_country` VARCHAR(64) NOT NULL DEFAULT 'CN' COMMENT '原产国',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_cdi_declaration_id` (`declaration_id`),
  KEY `idx_cdi_hs_code` (`hs_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='报关商品明细表';

-- 5. 报关附件表
CREATE TABLE IF NOT EXISTS `customs_declaration_attachments` (
  `id` INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `declaration_id` INT UNSIGNED NOT NULL COMMENT '所属报关单ID',
  `file_name` VARCHAR(200) NOT NULL COMMENT '原始文件名',
  `file_type` VARCHAR(40) NOT NULL DEFAULT 'OTHER' COMMENT '附件类型：PACKING_LIST/COMMERCIAL_INVOICE/BILL_OF_LADING/CERTIFICATE_OF_ORIGIN/CUSTOMS_FORM/OTHER',
  `storage_path` VARCHAR(400) NOT NULL COMMENT '相对存储路径',
  `file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '文件字节数',
  `mime_type` VARCHAR(120) NULL COMMENT 'MIME类型',
  `uploaded_by` INT UNSIGNED NULL COMMENT '上传人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_cda_declaration_id` (`declaration_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='报关单附件表';

-- 6. 物流轨迹节点表
CREATE TABLE IF NOT EXISTS `logistics_tracking_events` (
  `id` INT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `shipment_id` INT UNSIGNED NOT NULL COMMENT '关联发货单ID',
  `tracking_no` VARCHAR(100) NULL COMMENT '运单号/提单号',
  `event_time` DATETIME(3) NOT NULL COMMENT '节点时间',
  `location` VARCHAR(120) NULL COMMENT '所在地点',
  `status_code` VARCHAR(32) NOT NULL COMMENT '节点状态码',
  `description` VARCHAR(500) NOT NULL COMMENT '轨迹描述',
  `source` VARCHAR(20) NOT NULL DEFAULT 'MANUAL' COMMENT '来源：MANUAL/CARRIER_API/SYSTEM',
  `operator` VARCHAR(64) NULL COMMENT '操作人',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_lte_shipment_time` (`shipment_id`, `event_time`),
  KEY `idx_lte_tracking_no` (`tracking_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='物流轨迹节点表';

-- ----------------------------------------------------------------------------
-- 7. RBAC 菜单与权限码（使用独立 ID 段 10 / 101~102 / 1011~1022，与 V1-V9/V11 隔离）
-- ----------------------------------------------------------------------------
INSERT INTO `sys_menus` (`id`, `parent_id`, `type`, `name`, `path`, `component`, `permission`, `icon`, `sort`) VALUES
(10,   NULL, 1, '物流与报关', '/logistics',           NULL,                                       NULL,                      'Van',             10),
(101,  10,   2, '发货与运单', '/logistics/shipments', 'views/logistics/ShipmentManagement.vue',   'logistics:shipment:view', 'Ship',            1),
(102,  10,   2, '报关与清关', '/logistics/customs',   'views/logistics/CustomsManagement.vue',    'logistics:customs:view',  'DocumentChecked', 2),
(1011, 101,  3, '管理发货运单', NULL, NULL, 'logistics:shipment:edit',   NULL, 1),
(1012, 101,  3, '删除发货运单', NULL, NULL, 'logistics:shipment:delete', NULL, 2),
(1021, 102,  3, '管理报关单',   NULL, NULL, 'logistics:customs:edit',    NULL, 1),
(1022, 102,  3, '删除报关单',   NULL, NULL, 'logistics:customs:delete',  NULL, 2)
ON DUPLICATE KEY UPDATE
  `parent_id` = VALUES(`parent_id`),
  `type` = VALUES(`type`),
  `name` = VALUES(`name`),
  `path` = VALUES(`path`),
  `component` = VALUES(`component`),
  `permission` = VALUES(`permission`),
  `icon` = VALUES(`icon`),
  `sort` = VALUES(`sort`);

-- 超级管理员 (role_id=1) 授予全部物流与报关权限
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT r.`id`, m.`id`
FROM `sys_roles` r
JOIN `sys_menus` m ON m.`id` IN (10, 101, 102, 1011, 1012, 1021, 1022)
WHERE r.`id` = 1;

-- 仓储角色 (role_id=2) 授予发货运单查看/编辑与报关查看权限
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT r.`id`, m.`id`
FROM `sys_roles` r
JOIN `sys_menus` m ON m.`id` IN (10, 101, 102, 1011)
WHERE r.`id` = 2;

-- 销售角色 (role_id=3) 授予发货运单与报关单只读查看权限
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT r.`id`, m.`id`
FROM `sys_roles` r
JOIN `sys_menus` m ON m.`id` IN (10, 101, 102)
WHERE r.`id` = 3;

-- ----------------------------------------------------------------------------
-- 8. 演示种子数据（幂等 INSERT IGNORE，关联 V2 已发货销售单 SO202612260001，不触发重复扣库存）
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `logistics_shipments` (
  `id`, `shipment_no`, `sales_order_id`, `sales_order_no`, `warehouse_id`, `customer_id`, `customer_name`,
  `shipment_type`, `transport_mode`, `incoterm`, `origin_port`, `destination_port`, `destination_country`,
  `carrier_name`, `tracking_no`, `container_no`, `vessel_flight_no`,
  `consignee_name`, `consignee_phone`, `consignee_address`,
  `total_packages`, `gross_weight_kg`, `net_weight_kg`, `volume_cbm`,
  `freight_cost`, `insurance_cost`, `currency`, `status`,
  `inventory_deduction_source`, `inventory_synced_at`,
  `etd`, `atd`, `eta`, `remark`, `created_by`, `created_at`
) VALUES (
  1, 'SHP202612260001', 1, 'SO202612260001', 1, 1, '深圳创客教育有限公司',
  'INTERNATIONAL', 'AIR', 'CIF', '深圳宝安国际机场 (SZX)', '洛杉矶国际机场 (LAX)', 'United States',
  'DHL Express', 'DHL7788990011', NULL, 'PO-808',
  'Maker Edu Logistics', '+1-310-555-0192', '1280 Innovation Way, Los Angeles, CA 90045, USA',
  2, 18.500, 15.200, 0.1450,
  260.00, 35.00, 'USD', 'CLEARED',
  'SALES_ORDER_EXISTING', '2026-12-26 16:00:00.000',
  '2026-12-27 08:00:00.000', '2026-12-27 09:30:00.000', '2026-12-30 14:00:00.000',
  '已发货销售单补录国际空运与报关记录', 1, '2026-12-26 17:00:00.000'
);

INSERT IGNORE INTO `logistics_shipment_items` (
  `id`, `shipment_id`, `sales_order_item_id`, `product_id`, `sku`, `product_name`, `product_name_en`,
  `hs_code`, `quantity`, `unit`, `unit_price`, `total_amount`, `currency`,
  `carton_no`, `package_count`, `unit_weight_kg`, `gross_weight_kg`, `net_weight_kg`, `volume_cbm`, `origin_country`
) VALUES (
  1, 1, 1, 8, 'PETOI-BITTLE-EDU', '仿生机器狗教育套件', 'Bionic Robot Dog Educational Kit',
  '9503008900', 10.000, '套', 85.00, 850.00, 'USD',
  'CTN-001~002', 2, 9.250, 18.500, 15.200, 0.1450, 'CN'
);

INSERT IGNORE INTO `customs_declarations` (
  `id`, `declaration_no`, `shipment_id`, `shipment_no`, `warehouse_id`,
  `declaration_type`, `trade_mode`, `customs_port`, `broker_name`, `incoterm`,
  `origin_country`, `destination_country`, `currency`,
  `total_declared_value`, `duty_amount`, `vat_amount`,
  `status`, `status_remark`, `submitted_at`, `cleared_at`, `remark`, `created_by`, `created_at`
) VALUES (
  1, 'CUS202612270001', 1, 'SHP202612260001', 1,
  'EXPORT', '一般贸易', '深圳机场海关', '华南通国际报关行', 'CIF',
  'CN', 'United States', 'USD',
  850.00, 0.00, 0.00,
  'CLEARED', '出口放行并完成结关', '2026-12-27 06:30:00.000', '2026-12-27 08:40:00.000',
  '随附装箱单与商业发票', 1, '2026-12-27 06:00:00.000'
);

INSERT IGNORE INTO `customs_declaration_items` (
  `id`, `declaration_id`, `product_id`, `sku`, `product_name`,
  `hs_code`, `declaration_elements`, `quantity`, `unit`,
  `unit_price`, `declared_value`, `currency`, `duty_rate`, `duty_amount`, `origin_country`
) VALUES (
  1, 1, 8, 'PETOI-BITTLE-EDU', '仿生机器狗教育套件',
  '9503008900', '品名:智能编程机器狗玩具套件|品牌:Petoi|型号:Bittle-EDU|材质:ABS+电子元件|适用年龄:8岁以上',
  10.000, '套', 85.00, 850.00, 'USD', 0.0000, 0.00, 'CN'
);

INSERT IGNORE INTO `logistics_tracking_events` (
  `id`, `shipment_id`, `tracking_no`, `event_time`, `location`, `status_code`, `description`, `source`, `operator`
) VALUES
  (1, 1, 'DHL7788990011', '2026-12-26 17:30:00.000', '深圳主仓', 'PICKED_UP', '承运商已上门揽收，完成装箱复核', 'MANUAL', '系统管理员'),
  (2, 1, 'DHL7788990011', '2026-12-27 08:40:00.000', '深圳机场海关', 'CLEARED', '报关单 CUS202612270001 已放行结关', 'SYSTEM', '系统管理员'),
  (3, 1, 'DHL7788990011', '2026-12-27 09:30:00.000', '深圳宝安国际机场 (SZX)', 'IN_TRANSIT', '航班 PO-808 已起飞，飞往洛杉矶 (LAX)', 'MANUAL', '系统管理员');
