-- ============================================================================
-- Smart ERP (Petoi ERP 1:1 复刻版) - Flyway Migration V5
-- PMP 项目管理子系统（美国 PMI PMP 五大过程组 × 十大知识领域，12 张独立 pmp_ 表）
-- 兼容：MySQL 8.0+ / MariaDB 10.6+ | 字符集：utf8mb4_unicode_ci | 引擎：InnoDB
-- 原则：独立表前缀 pmp_，零破坏 V1/V2 结构
-- ============================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------------------------------------------------------
-- 1. 项目主表（项目立项与组合管理）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_projects` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '项目主键',
  `code` VARCHAR(64) NOT NULL COMMENT '项目唯一编号（如 PRJ-2026-001）',
  `name` VARCHAR(128) NOT NULL COMMENT '项目名称',
  `customer_id` INT DEFAULT NULL COMMENT '关联ERP客户ID（可选）',
  `pm_user_id` INT NOT NULL COMMENT '项目经理用户ID（关联sys_users.id）',
  `sponsor_name` VARCHAR(64) DEFAULT NULL COMMENT '项目发起人（Sponsor）',
  `charter_summary` TEXT DEFAULT NULL COMMENT '项目章程与商业目标摘要',
  `scope_statement` TEXT DEFAULT NULL COMMENT '项目范围说明书（交付物与边界）',
  `phase` ENUM('INITIATING','PLANNING','EXECUTING','MONITORING','CLOSING','CLOSED','ON_HOLD') NOT NULL DEFAULT 'INITIATING' COMMENT 'PMP过程组阶段',
  `health` ENUM('GREEN','YELLOW','RED') NOT NULL DEFAULT 'GREEN' COMMENT '项目健康灯：GREEN=正常 YELLOW=预警 RED=严重偏离',
  `planned_start_date` DATE DEFAULT NULL COMMENT '计划开始日期',
  `planned_end_date` DATE DEFAULT NULL COMMENT '计划结束日期',
  `actual_start_date` DATE DEFAULT NULL COMMENT '实际开始日期',
  `actual_end_date` DATE DEFAULT NULL COMMENT '实际结束日期',
  `budget_bac` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '完工预算 BAC（元）',
  `progress_pct` DECIMAL(5,2) NOT NULL DEFAULT 0.00 COMMENT '整体完成进度（0.00~100.00）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_projects_code` (`code`),
  KEY `idx_pmp_projects_phase_health` (`phase`, `health`),
  KEY `idx_pmp_projects_pm` (`pm_user_id`),
  KEY `fk_pmp_projects_customer` (`customer_id`),
  CONSTRAINT `fk_pmp_projects_customer` FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_projects_pm` FOREIGN KEY (`pm_user_id`) REFERENCES `sys_users` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目立项与组合主表';

-- ----------------------------------------------------------------------------
-- 2. 干系人登记册表（权力/利益四象限）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_stakeholders` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '干系人主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `name` VARCHAR(64) NOT NULL COMMENT '干系人姓名',
  `role_title` VARCHAR(64) DEFAULT NULL COMMENT '职务/项目角色',
  `organization` VARCHAR(128) DEFAULT NULL COMMENT '所属组织/部门',
  `power_level` ENUM('HIGH','LOW') NOT NULL DEFAULT 'LOW' COMMENT '权力等级：HIGH/LOW',
  `interest_level` ENUM('HIGH','LOW') NOT NULL DEFAULT 'LOW' COMMENT '利益关注度：HIGH/LOW',
  `engagement_level` ENUM('UNAWARE','RESISTANT','NEUTRAL','SUPPORTIVE','LEADING') NOT NULL DEFAULT 'NEUTRAL' COMMENT '参与评估矩阵等级',
  `communication_plan` VARCHAR(500) DEFAULT NULL COMMENT '沟通策略与频率',
  `contact_info` VARCHAR(128) DEFAULT NULL COMMENT '联系方式（电话/邮箱）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_stakeholders_proj_quad` (`project_id`, `power_level`, `interest_level`),
  CONSTRAINT `fk_pmp_stakeholders_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目干系人登记册';

-- ----------------------------------------------------------------------------
-- 3. 项目与 ERP 业务单据关联表（采购/组装/销售全链路）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_erp_links` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '关联主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `link_type` ENUM('PURCHASE','ASSEMBLY','SALE') NOT NULL COMMENT '关联单据类型：PURCHASE采购/ASSEMBLY组装/SALE销售',
  `ref_order_id` INT NOT NULL COMMENT 'ERP单据主键ID',
  `ref_order_no` VARCHAR(64) NOT NULL COMMENT 'ERP单据编号',
  `amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '单据金额快照（采购入库金额可自动计入项目AC）',
  `remark` VARCHAR(500) DEFAULT NULL COMMENT '关联备注',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_erp_links_ref` (`project_id`, `link_type`, `ref_order_id`),
  KEY `idx_pmp_erp_links_type_no` (`link_type`, `ref_order_no`),
  CONSTRAINT `fk_pmp_erp_links_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目与ERP业务单据关联表';

-- ----------------------------------------------------------------------------
-- 4. WBS 任务与里程碑表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_tasks` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '任务主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `parent_id` INT DEFAULT NULL COMMENT '父任务ID（NULL为顶层阶段/任务）',
  `wbs_code` VARCHAR(32) NOT NULL COMMENT 'WBS分层编码（如 1、1.1、1.1.2）',
  `title` VARCHAR(160) NOT NULL COMMENT '任务/里程碑名称',
  `description` TEXT DEFAULT NULL COMMENT '任务详细说明与验收标准',
  `task_type` ENUM('PHASE','TASK','MILESTONE') NOT NULL DEFAULT 'TASK' COMMENT '节点类型：PHASE阶段/TASK任务/MILESTONE里程碑',
  `status` ENUM('TODO','IN_PROGRESS','REVIEW','DONE','BLOCKED') NOT NULL DEFAULT 'TODO' COMMENT '看板状态',
  `priority` ENUM('LOW','MEDIUM','HIGH','CRITICAL') NOT NULL DEFAULT 'MEDIUM' COMMENT '优先级',
  `assignee_id` INT DEFAULT NULL COMMENT '负责人用户ID',
  `planned_start` DATE DEFAULT NULL COMMENT '计划开始日期',
  `planned_end` DATE DEFAULT NULL COMMENT '计划结束日期',
  `actual_start` DATE DEFAULT NULL COMMENT '实际开始日期',
  `actual_end` DATE DEFAULT NULL COMMENT '实际结束日期',
  `planned_hours` DECIMAL(8,2) NOT NULL DEFAULT 0.00 COMMENT '计划工时（小时）',
  `actual_hours` DECIMAL(8,2) NOT NULL DEFAULT 0.00 COMMENT '累计实际工时（小时）',
  `planned_value_pv` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '该工作包计划价值 PV（元）',
  `progress_pct` DECIMAL(5,2) NOT NULL DEFAULT 0.00 COMMENT '完成百分比（0.00~100.00）',
  `is_critical_path` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否处于CPM关键路径（1=是 0=否）',
  `sort_order` INT NOT NULL DEFAULT 0 COMMENT '同级排序号',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_tasks_proj_wbs` (`project_id`, `wbs_code`),
  KEY `idx_pmp_tasks_proj_parent_sort` (`project_id`, `parent_id`, `sort_order`),
  KEY `idx_pmp_tasks_proj_status` (`project_id`, `status`),
  KEY `idx_pmp_tasks_assignee` (`assignee_id`, `status`),
  CONSTRAINT `fk_pmp_tasks_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_tasks_parent` FOREIGN KEY (`parent_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_tasks_assignee` FOREIGN KEY (`assignee_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目WBS任务与里程碑表';

-- ----------------------------------------------------------------------------
-- 5. 任务前后置依赖关系表（CPM 关键路径输入）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_task_dependencies` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '依赖关系主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `predecessor_task_id` INT NOT NULL COMMENT '前置任务ID',
  `successor_task_id` INT NOT NULL COMMENT '后置任务ID',
  `dep_type` ENUM('FS','SS','FF','SF') NOT NULL DEFAULT 'FS' COMMENT '依赖类型：FS完成-开始/SS开始-开始/FF完成-完成/SF开始-完成',
  `lag_days` INT NOT NULL DEFAULT 0 COMMENT '提前量(负)/滞后量(正)天数',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_task_dep_pair` (`predecessor_task_id`, `successor_task_id`),
  KEY `idx_pmp_task_dep_proj` (`project_id`),
  KEY `fk_pmp_task_dep_succ` (`successor_task_id`),
  CONSTRAINT `fk_pmp_task_dep_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_task_dep_pred` FOREIGN KEY (`predecessor_task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_task_dep_succ` FOREIGN KEY (`successor_task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP任务依赖关系表';

-- ----------------------------------------------------------------------------
-- 6. 工时日志表（驱动人力实际成本 AC）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_timesheets` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '工时日志主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `task_id` INT NOT NULL COMMENT '所属任务ID',
  `user_id` INT NOT NULL COMMENT '填报人用户ID',
  `work_date` DATE NOT NULL COMMENT '工作日期',
  `hours` DECIMAL(6,2) NOT NULL COMMENT '投入工时（小时）',
  `hourly_rate` DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '时薪/人力费率（元/小时）',
  `note` VARCHAR(500) DEFAULT NULL COMMENT '工作内容说明',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_timesheets_proj_date` (`project_id`, `work_date`),
  KEY `idx_pmp_timesheets_task` (`task_id`),
  KEY `idx_pmp_timesheets_user_date` (`user_id`, `work_date`),
  CONSTRAINT `fk_pmp_timesheets_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_timesheets_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_timesheets_user` FOREIGN KEY (`user_id`) REFERENCES `sys_users` (`id`) ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目工时日志表';

-- ----------------------------------------------------------------------------
-- 7. 项目成本明细表
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_cost_entries` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '成本明细主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `task_id` INT DEFAULT NULL COMMENT '关联WBS任务ID（可选）',
  `cost_type` ENUM('LABOR','MATERIAL','OUTSOURCE','OTHER') NOT NULL COMMENT '成本分类：LABOR人力/MATERIAL物料/OUTSOURCE外包/OTHER其他',
  `amount` DECIMAL(14,2) NOT NULL COMMENT '发生金额（元）',
  `incurred_date` DATE NOT NULL COMMENT '发生日期',
  `ref_order_no` VARCHAR(64) DEFAULT NULL COMMENT '关联ERP采购单号或凭证号',
  `description` VARCHAR(500) DEFAULT NULL COMMENT '费用说明',
  `operator_id` INT DEFAULT NULL COMMENT '录入人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_cost_proj_type_date` (`project_id`, `cost_type`, `incurred_date`),
  KEY `fk_pmp_cost_task` (`task_id`),
  KEY `fk_pmp_cost_operator` (`operator_id`),
  CONSTRAINT `fk_pmp_cost_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_cost_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_cost_operator` FOREIGN KEY (`operator_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目实际成本明细表';

-- ----------------------------------------------------------------------------
-- 8. EVM 挣值趋势快照表（S 曲线数据源）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_evm_snapshots` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '快照主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `snapshot_date` DATE NOT NULL COMMENT '快照日期',
  `pv` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '计划价值 PV（元）',
  `ev` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '挣值 EV（元）',
  `ac` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '实际成本 AC（元）',
  `bac` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '完工预算 BAC（元）',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_evm_proj_date` (`project_id`, `snapshot_date`),
  CONSTRAINT `fk_pmp_evm_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP挣值管理(EVM)周期快照表';

-- ----------------------------------------------------------------------------
-- 9. 风险登记册表（5×5 概率-影响热力矩阵）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_risks` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '风险主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `code` VARCHAR(32) NOT NULL COMMENT '风险编号（如 RSK-001）',
  `title` VARCHAR(160) NOT NULL COMMENT '风险标题',
  `category` ENUM('TECHNICAL','SCHEDULE','COST','SUPPLY_CHAIN','RESOURCE','EXTERNAL') NOT NULL DEFAULT 'TECHNICAL' COMMENT '风险类别',
  `probability` TINYINT NOT NULL COMMENT '发生概率（1~5）',
  `impact` TINYINT NOT NULL COMMENT '影响程度（1~5）',
  `score` TINYINT NOT NULL COMMENT '风险分值（probability * impact，1~25）',
  `response_strategy` ENUM('AVOID','TRANSFER','MITIGATE','ACCEPT') NOT NULL DEFAULT 'MITIGATE' COMMENT '应对策略：AVOID规避/TRANSFER转移/MITIGATE减轻/ACCEPT接受',
  `mitigation_plan` TEXT DEFAULT NULL COMMENT '预防与减轻措施',
  `contingency_plan` TEXT DEFAULT NULL COMMENT '应急预案',
  `owner_id` INT DEFAULT NULL COMMENT '风险责任人ID',
  `status` ENUM('OPEN','MITIGATING','CLOSED','OCCURRED') NOT NULL DEFAULT 'OPEN' COMMENT '风险状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_risks_proj_code` (`project_id`, `code`),
  KEY `idx_pmp_risks_proj_score_status` (`project_id`, `score`, `status`),
  KEY `fk_pmp_risks_owner` (`owner_id`),
  CONSTRAINT `fk_pmp_risks_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_risks_owner` FOREIGN KEY (`owner_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目风险登记册';

-- ----------------------------------------------------------------------------
-- 10. 问题日志表（Issue Log）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_issues` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '问题主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `task_id` INT DEFAULT NULL COMMENT '关联WBS任务ID（可选）',
  `code` VARCHAR(32) NOT NULL COMMENT '问题编号（如 ISS-001）',
  `title` VARCHAR(160) NOT NULL COMMENT '问题标题',
  `severity` ENUM('LOW','MEDIUM','HIGH','BLOCKER') NOT NULL DEFAULT 'MEDIUM' COMMENT '严重程度',
  `owner_id` INT DEFAULT NULL COMMENT '问题责任人ID',
  `due_date` DATE DEFAULT NULL COMMENT '计划解决截止日',
  `root_cause` TEXT DEFAULT NULL COMMENT '根因分析',
  `resolution` TEXT DEFAULT NULL COMMENT '解决方案与关闭记录',
  `status` ENUM('OPEN','IN_PROGRESS','RESOLVED','CLOSED') NOT NULL DEFAULT 'OPEN' COMMENT '问题状态',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_issues_proj_code` (`project_id`, `code`),
  KEY `idx_pmp_issues_proj_sev_status` (`project_id`, `severity`, `status`),
  KEY `fk_pmp_issues_task` (`task_id`),
  KEY `fk_pmp_issues_owner` (`owner_id`),
  CONSTRAINT `fk_pmp_issues_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_issues_task` FOREIGN KEY (`task_id`) REFERENCES `pmp_tasks` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_issues_owner` FOREIGN KEY (`owner_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目问题日志表';

-- ----------------------------------------------------------------------------
-- 11. 变更控制请求表（CCB）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_change_requests` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '变更单主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `cr_no` VARCHAR(64) NOT NULL COMMENT '变更单号（CR-+时间戳）',
  `title` VARCHAR(160) NOT NULL COMMENT '变更标题',
  `reason` TEXT DEFAULT NULL COMMENT '变更原因说明',
  `scope_impact` TEXT DEFAULT NULL COMMENT '范围影响评估',
  `schedule_impact_days` INT NOT NULL DEFAULT 0 COMMENT '进度影响天数（正数延期，负数提前）',
  `cost_impact_amount` DECIMAL(14,2) NOT NULL DEFAULT 0.00 COMMENT '成本影响金额（元，审批通过可自动叠加至BAC）',
  `status` ENUM('DRAFT','SUBMITTED','APPROVED','REJECTED') NOT NULL DEFAULT 'DRAFT' COMMENT 'CCB审批状态',
  `requester_id` INT DEFAULT NULL COMMENT '变更申请人ID',
  `approver_id` INT DEFAULT NULL COMMENT 'CCB审批人ID',
  `approval_comment` VARCHAR(500) DEFAULT NULL COMMENT 'CCB审批意见',
  `approved_at` DATETIME(3) DEFAULT NULL COMMENT '审批时间',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pmp_cr_no` (`cr_no`),
  KEY `idx_pmp_cr_proj_status` (`project_id`, `status`, `created_at`),
  KEY `fk_pmp_cr_requester` (`requester_id`),
  KEY `fk_pmp_cr_approver` (`approver_id`),
  CONSTRAINT `fk_pmp_cr_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_cr_requester` FOREIGN KEY (`requester_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_cr_approver` FOREIGN KEY (`approver_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP变更控制委员会(CCB)变更请求表';

-- ----------------------------------------------------------------------------
-- 12. 经验教训库表（组织过程资产 OPA）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `pmp_lessons_learned` (
  `id` INT NOT NULL AUTO_INCREMENT COMMENT '经验教训主键',
  `project_id` INT NOT NULL COMMENT '所属项目ID',
  `phase` ENUM('INITIATING','PLANNING','EXECUTING','MONITORING','CLOSING') NOT NULL DEFAULT 'CLOSING' COMMENT '对应PMP过程组',
  `category` ENUM('SUCCESS','FAILURE','PROCESS','TECHNICAL') NOT NULL DEFAULT 'SUCCESS' COMMENT '经验类别',
  `title` VARCHAR(160) NOT NULL COMMENT '标题',
  `situation` TEXT DEFAULT NULL COMMENT '背景与发生经过',
  `recommendation` TEXT DEFAULT NULL COMMENT '改进建议与复用指南',
  `tags` VARCHAR(255) DEFAULT NULL COMMENT '标签（逗号分隔，如 BOM,供应链,交期）',
  `author_id` INT DEFAULT NULL COMMENT '记录人ID',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_pmp_lessons_proj_cat` (`project_id`, `category`),
  KEY `idx_pmp_lessons_tags` (`tags`),
  KEY `fk_pmp_lessons_author` (`author_id`),
  CONSTRAINT `fk_pmp_lessons_proj` FOREIGN KEY (`project_id`) REFERENCES `pmp_projects` (`id`) ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_pmp_lessons_author` FOREIGN KEY (`author_id`) REFERENCES `sys_users` (`id`) ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='PMP项目复盘与经验教训库(OPA)';

-- ----------------------------------------------------------------------------
-- 13. 扩展 AI 确认卡片动作类型（兼容保留 V1 全部 5 类，新增 CREATE_PMP_TASK）
-- ----------------------------------------------------------------------------
ALTER TABLE `ai_action_cards`
  MODIFY COLUMN `action_type` ENUM('CREATE_PURCHASE','EXECUTE_ASSEMBLY','CREATE_PRODUCT','CREATE_SALES','CREATE_RETURN','CREATE_PMP_TASK') NOT NULL COMMENT '写操作类型（含PMP创建项目任务）';

SET FOREIGN_KEY_CHECKS = 1;
