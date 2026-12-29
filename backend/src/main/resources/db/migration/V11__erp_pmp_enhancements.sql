-- ============================================================================
-- V11: ERP & PMP Practical Enhancements
-- Includes:
--   1. ERP Sales Quotes & One-Click Convert to Sales Order
--   2. ERP Purchase Requests & Low-Stock Auto Replenishment
--   3. ERP General Document Approval Center (PO / Transfer / Quote / Customs / PR)
--   4. ERP Invoice Ledger & AR/AP Aging Analysis
--   5. PMP Task Collaboration (Comments, Subtask Checklists, Attachments)
--   6. PMP Project Template Library (Built-in: 新品研发 / 客户交付 / 硬件量产)
--   7. PMP Member Resource Capacity & Agile Sprint / Backlog Planning
--   8. sys_menus & sys_role_menus permission seeds for new pages
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 1. ERP Sales Quotes (销售报价单主表 & 明细表)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `erp_sales_quotes` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '报价单主键',
  `quote_no` VARCHAR(64) NOT NULL COMMENT '报价单号',
  `customer_id` INT DEFAULT NULL COMMENT '客户档案ID',
  `customer_name` VARCHAR(128) NOT NULL COMMENT '客户名称',
  `warehouse_id` INT NOT NULL COMMENT '默认出库仓库ID',
  `valid_until` DATE NOT NULL COMMENT '报价有效期至',
  `total_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '报价总额',
  `total_cost` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '预估总成本',
  `gross_profit` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '预估毛利',
  `gross_margin_pct` DECIMAL(6,2) NOT NULL DEFAULT 0.00 COMMENT '预估毛利率(%)',
  `status` ENUM('DRAFT','SENT','ACCEPTED','CONVERTED','EXPIRED') NOT NULL DEFAULT 'DRAFT' COMMENT '状态：草稿/已发送/已接受/已转单/已过期',
  `converted_order_id` INT DEFAULT NULL COMMENT '已转销售单ID',
  `converted_order_no` VARCHAR(64) DEFAULT NULL COMMENT '已转销售单号',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `created_by` INT DEFAULT NULL COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_erp_sales_quotes_no` (`quote_no`),
  KEY `idx_erp_sales_quotes_status` (`status`, `valid_until`),
  KEY `idx_erp_sales_quotes_customer` (`customer_id`),
  KEY `idx_erp_sales_quotes_wh` (`warehouse_id`),
  CONSTRAINT `fk_erp_sq_customer` FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_erp_sq_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP销售报价单主表';

CREATE TABLE IF NOT EXISTS `erp_sales_quote_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '报价明细主键',
  `quote_id` INT NOT NULL COMMENT '所属报价单ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `quantity` DECIMAL(14,3) NOT NULL COMMENT '报价数量',
  `unit_price` DECIMAL(12,2) NOT NULL COMMENT '报价单价',
  `cost_price` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '参考成本单价',
  `subtotal` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '销售小计',
  `cost_subtotal` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '成本小计',
  `gross_profit` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '行毛利',
  PRIMARY KEY (`id`),
  KEY `idx_erp_sq_items_quote` (`quote_id`),
  KEY `idx_erp_sq_items_prod` (`product_id`),
  CONSTRAINT `fk_erp_sq_items_quote` FOREIGN KEY (`quote_id`) REFERENCES `erp_sales_quotes` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_erp_sq_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP销售报价单明细表';

-- ----------------------------------------------------------------------------
-- 2. ERP Purchase Requests (采购申请单主表 & 明细表)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `erp_purchase_requests` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '采购申请主键',
  `request_no` VARCHAR(64) NOT NULL COMMENT '采购申请单号',
  `warehouse_id` INT NOT NULL COMMENT '补货目标仓库ID',
  `supplier_id` INT DEFAULT NULL COMMENT '建议供应商ID',
  `supplier_name` VARCHAR(128) DEFAULT NULL COMMENT '建议供应商名称',
  `source_type` ENUM('MANUAL','INVENTORY_ALERT') NOT NULL DEFAULT 'MANUAL' COMMENT '来源：手工新建/库存预警生成',
  `urgency` ENUM('LOW','NORMAL','HIGH','URGENT') NOT NULL DEFAULT 'NORMAL' COMMENT '紧急程度',
  `total_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '预计采购总额',
  `status` ENUM('DRAFT','PENDING_APPROVAL','APPROVED','REJECTED','CONVERTED') NOT NULL DEFAULT 'DRAFT' COMMENT '状态',
  `converted_po_id` INT DEFAULT NULL COMMENT '已转采购单ID',
  `converted_po_no` VARCHAR(64) DEFAULT NULL COMMENT '已转采购单号',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '申请说明/备注',
  `created_by` INT DEFAULT NULL COMMENT '申请人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_erp_pr_no` (`request_no`),
  KEY `idx_erp_pr_status` (`status`, `created_at`),
  KEY `idx_erp_pr_wh` (`warehouse_id`),
  CONSTRAINT `fk_erp_pr_wh` FOREIGN KEY (`warehouse_id`) REFERENCES `warehouses` (`id`) ON UPDATE CASCADE,
  CONSTRAINT `fk_erp_pr_sup` FOREIGN KEY (`supplier_id`) REFERENCES `suppliers` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP采购申请单主表';

CREATE TABLE IF NOT EXISTS `erp_purchase_request_items` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '申请明细主键',
  `request_id` INT NOT NULL COMMENT '所属采购申请ID',
  `product_id` INT NOT NULL COMMENT '商品ID',
  `current_stock` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '申请时可用库存',
  `safety_stock` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '安全库存预警阈值',
  `suggested_qty` DECIMAL(14,3) NOT NULL DEFAULT 0.000 COMMENT '系统建议补货量',
  `request_qty` DECIMAL(14,3) NOT NULL COMMENT '实际申请采购数量',
  `estimated_price` DECIMAL(12,2) NOT NULL DEFAULT 0.00 COMMENT '预估采购单价',
  `subtotal` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '预估小计',
  PRIMARY KEY (`id`),
  KEY `idx_erp_pr_items_req` (`request_id`),
  KEY `idx_erp_pr_items_prod` (`product_id`),
  CONSTRAINT `fk_erp_pr_items_req` FOREIGN KEY (`request_id`) REFERENCES `erp_purchase_requests` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_erp_pr_items_prod` FOREIGN KEY (`product_id`) REFERENCES `products` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP采购申请单明细表';

-- ----------------------------------------------------------------------------
-- 3. ERP General Document Approval Center (通用单据审批中心)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `erp_approval_requests` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '审批单主键',
  `approval_no` VARCHAR(64) NOT NULL COMMENT '审批单号',
  `biz_type` ENUM('PURCHASE_ORDER','TRANSFER_ORDER','SALES_QUOTE','CUSTOMS_DECLARATION','PURCHASE_REQUEST') NOT NULL COMMENT '业务单据类型',
  `biz_id` INT DEFAULT NULL COMMENT '关联业务单据ID',
  `biz_no` VARCHAR(64) NOT NULL COMMENT '关联业务单据号',
  `title` VARCHAR(160) NOT NULL COMMENT '审批标题',
  `amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '涉及金额',
  `applicant_id` INT NOT NULL COMMENT '申请人ID',
  `applicant_name` VARCHAR(64) NOT NULL COMMENT '申请人姓名',
  `approver_id` INT DEFAULT NULL COMMENT '审批人ID',
  `approver_name` VARCHAR(64) DEFAULT NULL COMMENT '审批人姓名',
  `status` ENUM('PENDING','APPROVED','REJECTED','WITHDRAWN') NOT NULL DEFAULT 'PENDING' COMMENT '审批状态',
  `apply_reason` VARCHAR(500) DEFAULT NULL COMMENT '申请说明',
  `review_comment` VARCHAR(500) DEFAULT NULL COMMENT '审批意见',
  `reviewed_at` DATETIME(3) DEFAULT NULL COMMENT '审批时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '提交时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_erp_approval_no` (`approval_no`),
  KEY `idx_erp_approval_status` (`status`, `created_at`),
  KEY `idx_erp_approval_biz` (`biz_type`, `biz_id`),
  KEY `idx_erp_approval_applicant` (`applicant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP通用单据审批申请表';

CREATE TABLE IF NOT EXISTS `erp_approval_logs` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '审批日志主键',
  `request_id` INT NOT NULL COMMENT '所属审批单ID',
  `action` ENUM('SUBMIT','APPROVE','REJECT','WITHDRAW') NOT NULL COMMENT '操作动作',
  `operator_id` INT NOT NULL COMMENT '操作人ID',
  `operator_name` VARCHAR(64) NOT NULL COMMENT '操作人姓名',
  `comment` VARCHAR(500) DEFAULT NULL COMMENT '审批意见/备注',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_erp_approval_logs_req` (`request_id`, `created_at`),
  CONSTRAINT `fk_erp_approval_logs_req` FOREIGN KEY (`request_id`) REFERENCES `erp_approval_requests` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP通用单据审批历史记录表';

-- ----------------------------------------------------------------------------
-- 4. ERP Invoice Ledger (发票台账表，与 finance_bills 协同支撑账龄分析)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `erp_invoices` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '发票主键',
  `invoice_no` VARCHAR(64) NOT NULL COMMENT '发票号码',
  `invoice_type` ENUM('OUTPUT','INPUT') NOT NULL COMMENT '发票类型：OUTPUT销项(应收)/INPUT进项(应付)',
  `bill_id` INT DEFAULT NULL COMMENT '关联应收/应付账单ID(finance_bills.id)',
  `bill_no` VARCHAR(64) DEFAULT NULL COMMENT '关联账单编号',
  `counterparty_name` VARCHAR(128) NOT NULL COMMENT '往来单位/发票抬头',
  `tax_no` VARCHAR(64) DEFAULT NULL COMMENT '纳税人识别号',
  `amount_excl_tax` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '不含税金额',
  `tax_rate` DECIMAL(5,2) NOT NULL DEFAULT 13.00 COMMENT '税率(%)',
  `tax_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '税额',
  `total_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '价税合计(开票金额)',
  `issue_date` DATE NOT NULL COMMENT '开票日期',
  `status` ENUM('DRAFT','ISSUED','VOIDED') NOT NULL DEFAULT 'ISSUED' COMMENT '开票状态：草稿/已开具/已作废',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `created_by` INT DEFAULT NULL COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_erp_invoices_no` (`invoice_no`),
  KEY `idx_erp_invoices_type_status` (`invoice_type`, `status`),
  KEY `idx_erp_invoices_bill` (`bill_id`),
  CONSTRAINT `fk_erp_invoices_bill` FOREIGN KEY (`bill_id`) REFERENCES `finance_bills` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='ERP发票台账表';

-- ----------------------------------------------------------------------------
-- 5. PMP Task Collaboration (任务评论、子任务清单 Checklist、任务附件)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_task_comments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '评论主键',
  `task_id` INT NOT NULL COMMENT '所属任务ID',
  `parent_id` BIGINT DEFAULT NULL COMMENT '回复父评论ID',
  `author_id` INT NOT NULL COMMENT '评论人用户ID',
  `content` TEXT NOT NULL COMMENT '评论正文',
  `mentions_json` VARCHAR(500) DEFAULT NULL COMMENT '@提及成员JSON数组',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_comments_task` (`task_id`, `created_at`),
  CONSTRAINT `fk_pmp_comments_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_comments_author` FOREIGN KEY (`author_id`) REFERENCES `sys_users` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP任务协作评论表';

CREATE TABLE IF NOT EXISTS `pmp_task_checklists` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '子任务清单主键',
  `task_id` INT NOT NULL COMMENT '所属任务ID',
  `title` VARCHAR(200) NOT NULL COMMENT '检查项/子任务标题',
  `is_done` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否完成：0未完成 1已完成',
  `assignee_id` INT DEFAULT NULL COMMENT '负责人用户ID',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_checklists_task` (`task_id`, `sort_order`),
  CONSTRAINT `fk_pmp_checklists_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_checklists_assignee` FOREIGN KEY (`assignee_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP任务子任务清单(Checklist)表';

CREATE TABLE IF NOT EXISTS `pmp_task_attachments` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '附件主键',
  `task_id` INT NOT NULL COMMENT '所属任务ID',
  `file_name` VARCHAR(255) NOT NULL COMMENT '文件名/文档标题',
  `file_url` VARCHAR(512) NOT NULL COMMENT '访问路径或文档链接URL',
  `file_size` BIGINT NOT NULL DEFAULT 0 COMMENT '文件字节大小',
  `file_type` VARCHAR(100) DEFAULT NULL COMMENT 'MIME类型或扩展名',
  `link_type` ENUM('UPLOAD','DOCUMENT_URL') NOT NULL DEFAULT 'DOCUMENT_URL' COMMENT '类型：UPLOAD本地上传/DOCUMENT_URL外链文档',
  `uploader_id` INT DEFAULT NULL COMMENT '上传人用户ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_attachments_task` (`task_id`, `created_at`),
  CONSTRAINT `fk_pmp_attachments_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_attachments_uploader` FOREIGN KEY (`uploader_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP任务附件与文档关联表';

-- ----------------------------------------------------------------------------
-- 6. PMP Project Template Library (项目模板主表 & 模板WBS任务树明细表)
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_project_templates` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '模板主键',
  `code` VARCHAR(64) NOT NULL COMMENT '模板编码',
  `name` VARCHAR(128) NOT NULL COMMENT '模板名称',
  `category` VARCHAR(64) NOT NULL DEFAULT '通用项目' COMMENT '模板分类',
  `description` TEXT DEFAULT NULL COMMENT '模板说明',
  `default_duration_days` INT NOT NULL DEFAULT 30 COMMENT '默认周期(天)',
  `is_builtin` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否系统内置：1是 0自定义',
  `created_by` INT DEFAULT NULL COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_templates_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目模板主表';

CREATE TABLE IF NOT EXISTS `pmp_project_template_tasks` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '模板任务主键',
  `template_id` INT NOT NULL COMMENT '所属模板ID',
  `parent_wbs_code` VARCHAR(32) DEFAULT NULL COMMENT '父级WBS编码',
  `wbs_code` VARCHAR(32) NOT NULL COMMENT 'WBS编码',
  `title` VARCHAR(160) NOT NULL COMMENT '任务/阶段/里程碑标题',
  `task_type` ENUM('PHASE','TASK','MILESTONE') NOT NULL DEFAULT 'TASK' COMMENT '节点类型',
  `priority` ENUM('LOW','MEDIUM','HIGH','CRITICAL') NOT NULL DEFAULT 'MEDIUM' COMMENT '默认优先级',
  `offset_start_days` INT NOT NULL DEFAULT 0 COMMENT '相对项目开工日偏移天数',
  `duration_days` INT NOT NULL DEFAULT 3 COMMENT '预计工期(天)',
  `planned_hours` DECIMAL(8,2) NOT NULL DEFAULT 8.00 COMMENT '默认计划工时(小时)',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序号',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_tpl_tasks_tpl` (`template_id`, `sort_order`),
  CONSTRAINT `fk_pmp_tpl_tasks_tpl` FOREIGN KEY (`template_id`) REFERENCES `pmp_project_templates` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目模板WBS任务树表';

-- ----------------------------------------------------------------------------
-- 7. PMP Resource Capacity & Agile Sprint / Backlog
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_member_capacities` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '容量配置主键',
  `user_id` INT NOT NULL COMMENT '成员用户ID',
  `weekly_hours_limit` DECIMAL(6,2) NOT NULL DEFAULT 40.00 COMMENT '每周标准工时上限(小时)',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_member_cap_user` (`user_id`),
  CONSTRAINT `fk_pmp_member_cap_user` FOREIGN KEY (`user_id`) REFERENCES `sys_users` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP成员每周工时容量配置表';

CREATE TABLE IF NOT EXISTS `pmp_sprints` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '迭代主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `name` VARCHAR(128) NOT NULL COMMENT '迭代名称(如 Sprint 1)',
  `goal` VARCHAR(500) DEFAULT NULL COMMENT '迭代目标',
  `status` ENUM('PLANNING','ACTIVE','COMPLETED') NOT NULL DEFAULT 'PLANNING' COMMENT '迭代状态',
  `start_date` DATE NOT NULL COMMENT '迭代开始日期',
  `end_date` DATE NOT NULL COMMENT '迭代结束日期',
  `velocity_points` INT NOT NULL DEFAULT 0 COMMENT '规划故事点总量',
  `created_by` INT DEFAULT NULL COMMENT '创建人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_sprints_proj` (`project_id`, `status`),
  CONSTRAINT `fk_pmp_sprints_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP敏捷迭代(Sprint)表';

CREATE TABLE IF NOT EXISTS `pmp_sprint_tasks` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '迭代任务关联主键',
  `sprint_id` INT NOT NULL COMMENT '所属迭代ID',
  `task_id` INT NOT NULL COMMENT '关联WBS任务ID',
  `story_points` INT NOT NULL DEFAULT 3 COMMENT '故事点(Story Points)',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '迭代内排序',
  `added_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '加入迭代时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_sprint_task` (`task_id`),
  KEY `idx_pmp_sprint_tasks_sprint` (`sprint_id`, `sort_order`),
  CONSTRAINT `fk_pmp_st_sprint` FOREIGN KEY (`sprint_id`) REFERENCES `pmp_sprints` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_st_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP迭代与任务关联表';

-- ----------------------------------------------------------------------------
-- 8. Built-in PMP Project Templates Seed (新品研发 / 客户交付 / 硬件量产)
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_project_templates` (`id`, `code`, `name`, `category`, `description`, `default_duration_days`, `is_builtin`, `created_by`) VALUES
(1, 'TPL-NPD',      '新品研发标准模板', '新品研发', '适用于软硬件结合或智能产品从立项、原型验证、研发测试到发布上市的全生命周期 WBS 模板。', 60, 1, 1),
(2, 'TPL-DELIVERY', '客户交付实施模板', '客户交付', '适用于企业客户签约后的蓝图设计、系统部署、数据迁移、UAT 验收与上线运维标准交付流程。', 45, 1, 1),
(3, 'TPL-MASSPROD', '硬件量产导入模板', '硬件量产', '适用于 EVT/DVT/PVT 试产验证、BOM 冻结、模具治具准备、供应商齐套与首批量产入库流程。', 75, 1, 1)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `category` = VALUES(`category`),
  `description` = VALUES(`description`),
  `default_duration_days` = VALUES(`default_duration_days`);

INSERT IGNORE INTO `pmp_project_template_tasks`
(`id`, `template_id`, `parent_wbs_code`, `wbs_code`, `title`, `task_type`, `priority`, `offset_start_days`, `duration_days`, `planned_hours`, `sort_order`) VALUES
-- Template 1: 新品研发
(101, 1, NULL,  '1',     '立项与需求定义',       'PHASE',     'HIGH',     0,  10, 0.00,  1),
(102, 1, '1',   '1.1',   '市场调研与 PRD 评审',  'TASK',      'HIGH',     0,   5, 24.00, 2),
(103, 1, '1',   '1.2',   '系统架构与技术方案',   'TASK',      'HIGH',     5,   5, 32.00, 3),
(104, 1, '1',   '1.3',   '需求冻结里程碑',       'MILESTONE', 'CRITICAL', 10,  0, 0.00,  4),
(105, 1, NULL,  '2',     '核心研发与联调',       'PHASE',     'HIGH',     11, 30, 0.00,  5),
(106, 1, '2',   '2.1',   '核心模块开发实现',     'TASK',      'HIGH',     11, 20, 80.00, 6),
(107, 1, '2',   '2.2',   '接口联调与集成测试',   'TASK',      'MEDIUM',   31, 10, 40.00, 7),
(108, 1, NULL,  '3',     '质量验收与发布上市',   'PHASE',     'HIGH',     41, 19, 0.00,  8),
(109, 1, '3',   '3.1',   'QA 全量回归与压测',    'TASK',      'HIGH',     41, 12, 48.00, 9),
(110, 1, '3',   '3.2',   '正式发布上线里程碑',   'MILESTONE', 'CRITICAL', 60,  0, 0.00,  10),

-- Template 2: 客户交付
(201, 2, NULL,  '1',     '启动与蓝图调研',       'PHASE',     'HIGH',     0,  10, 0.00,  1),
(202, 2, '1',   '1.1',   '项目启动会(Kick-off)', 'MILESTONE', 'HIGH',     1,   0, 4.00,  2),
(203, 2, '1',   '1.2',   '业务流程调研与蓝图确认','TASK',     'HIGH',     2,   8, 32.00, 3),
(204, 2, NULL,  '2',     '环境部署与配置迁移',   'PHASE',     'HIGH',     11, 18, 0.00,  4),
(205, 2, '2',   '2.1',   '生产/测试环境部署',    'TASK',      'HIGH',     11,  6, 24.00, 5),
(206, 2, '2',   '2.2',   '历史主数据清洗与导入', 'TASK',      'MEDIUM',   17, 12, 40.00, 6),
(207, 2, NULL,  '3',     'UAT 验收与正式上线',   'PHASE',     'CRITICAL', 29, 16, 0.00,  7),
(208, 2, '3',   '3.1',   '关键用户培训与 UAT',   'TASK',      'HIGH',     29, 10, 36.00, 8),
(209, 2, '3',   '3.2',   '客户签字验收里程碑',   'MILESTONE', 'CRITICAL', 45,  0, 0.00,  9),

-- Template 3: 硬件量产
(301, 3, NULL,  '1',     'EVT/DVT 工程验证',     'PHASE',     'HIGH',     0,  25, 0.00,  1),
(302, 3, '1',   '1.1',   'BOM 冻结与关键物料打样','TASK',     'CRITICAL', 0,  12, 48.00, 2),
(303, 3, '1',   '1.2',   'DVT 可靠性与安规测试', 'TASK',      'HIGH',     12, 13, 56.00, 3),
(304, 3, '1',   '1.3',   'DVT 评审通过里程碑',   'MILESTONE', 'CRITICAL', 25,  0, 0.00,  4),
(305, 3, NULL,  '2',     'PVT 小批试产导入',     'PHASE',     'HIGH',     26, 25, 0.00,  5),
(306, 3, '2',   '2.1',   '产线治具调试与 SOP 固化','TASK',    'HIGH',     26, 12, 40.00, 6),
(307, 3, '2',   '2.2',   'PVT 小批试产与良率爬坡','TASK',     'CRITICAL', 38, 13, 60.00, 7),
(308, 3, NULL,  '3',     'MP 正式量产与入库',    'PHASE',     'CRITICAL', 51, 24, 0.00,  8),
(309, 3, '3',   '3.1',   '供应链齐套与首批投产', 'TASK',      'HIGH',     51, 18, 64.00, 9),
(310, 3, '3',   '3.2',   '首批量产成品入库里程碑','MILESTONE','CRITICAL', 75,  0, 0.00,  10);

-- ----------------------------------------------------------------------------
-- 9. sys_menus & sys_role_menus Permission Seeds for V11 New Pages
--    Non-conflicting IDs: 47/48/49 (under Trade=4), 64 (under Finance=6), 76/77 (under PMP=7)
-- ----------------------------------------------------------------------------
INSERT INTO `sys_menus` (`id`, `parent_id`, `type`, `name`, `path`, `component`, `permission`, `icon`, `sort`) VALUES
-- ERP 增强页面（归属 4=进销存、6=财务与报表）
(47,  4,  2, '销售报价单',     '/sales-quotes',          'views/enhancement/SalesQuoteManagement.vue',      'enhancement:quote:list',    'Document',    7),
(471, 47, 3, '维护报价单',     NULL,                     NULL,                                              'enhancement:quote:edit',    NULL,          1),
(472, 47, 3, '报价转销售单',   NULL,                     NULL,                                              'enhancement:quote:convert', NULL,          2),

(48,  4,  2, '采购申请与补货', '/purchase-requests',     'views/enhancement/PurchaseRequestManagement.vue', 'enhancement:pr:list',       'ShoppingBag', 8),
(481, 48, 3, '维护采购申请',   NULL,                     NULL,                                              'enhancement:pr:edit',       NULL,          1),
(482, 48, 3, '申请转采购单',   NULL,                     NULL,                                              'enhancement:pr:convert',    NULL,          2),

(49,  4,  2, '单据审批中心',   '/approvals',             'views/enhancement/ApprovalCenter.vue',            'enhancement:approval:list', 'Stamp',       9),
(491, 49, 3, '发起审批申请',   NULL,                     NULL,                                              'enhancement:approval:submit', NULL,        1),
(492, 49, 3, '审核审批单',     NULL,                     NULL,                                              'enhancement:approval:review', NULL,        2),

(64,  6,  2, '发票与账龄分析', '/finance/invoices-aging','views/enhancement/InvoiceAgingManagement.vue',    'enhancement:invoice:list',  'Tickets',     4),
(641, 64, 3, '维护发票台账',   NULL,                     NULL,                                              'enhancement:invoice:edit',  NULL,          1),

-- PMP 增强页面（归属 7=项目管理）
(76,  7,  2, '项目模板库',     '/pmp/templates',         'views/pmp/PmpTemplateManagement.vue',             'pmp:template:list',         'Collection',  6),
(761, 76, 3, '管理项目模板',   NULL,                     NULL,                                              'pmp:template:manage',       NULL,          1),
(762, 76, 3, '按模板创建项目', NULL,                     NULL,                                              'pmp:template:apply',        NULL,          2),

(77,  7,  2, '资源负载与迭代', '/pmp/resource-sprint',   'views/pmp/PmpResourceSprint.vue',                 'pmp:sprint:list',           'DataBoard',   7),
(771, 77, 3, '管理迭代与排期', NULL,                     NULL,                                              'pmp:sprint:manage',         NULL,          1)
ON DUPLICATE KEY UPDATE
  `parent_id` = VALUES(`parent_id`),
  `type` = VALUES(`type`),
  `name` = VALUES(`name`),
  `path` = VALUES(`path`),
  `component` = VALUES(`component`),
  `permission` = VALUES(`permission`),
  `icon` = VALUES(`icon`),
  `sort` = VALUES(`sort`);

-- admin (role_id=1): 授予全部 V11 新增菜单与按钮权限
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menus`
WHERE `id` IN (47, 471, 472, 48, 481, 482, 49, 491, 492, 64, 641, 76, 761, 762, 77, 771);

-- role_id=2 (仓储/采购运营): 采购申请、审批发起、PMP模板与资源视图
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(2, 48), (2, 481), (2, 482),
(2, 49), (2, 491),
(2, 76), (2, 762),
(2, 77);

-- role_id=3 (销售/财务): 销售报价单、审批发起、发票与账龄分析、PMP视图
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(3, 47), (3, 471), (3, 472),
(3, 49), (3, 491),
(3, 64), (3, 641),
(3, 76), (3, 77);
