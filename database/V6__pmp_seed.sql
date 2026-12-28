-- ============================================================================
-- Smart ERP (Petoi ERP 1:1 复刻版) - Flyway Migration V6
-- PMP 项目管理子系统 RBAC 权限树（20 个节点）与 2 个真实感演示项目（100% 幂等）
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. PMP 新增 RBAC 一级目录「项目管理」、5 个二级页面与 14 个按钮权限（ID 7 / 71~75 / 711~753）
-- ----------------------------------------------------------------------------
INSERT INTO `sys_menus` (`id`, `parent_id`, `type`, `name`, `path`, `component`, `permission`, `icon`, `sort`) VALUES
-- 一级目录
(7,   NULL, 1, '项目管理',         '/pmp',          NULL,                          NULL,               'Briefcase',    7),

-- 二级菜单（页面）
(71,  7,    2, '项目组合与立项',   '/pmp/projects', 'views/pmp/ProjectPortfolio.vue', 'pmp:project:list', 'FolderOpened', 1),
(72,  7,    2, '任务与进度',       '/pmp/tasks',    'views/pmp/TaskWorkspace.vue',    'pmp:task:list',    'Calendar',     2),
(73,  7,    2, '挣值与成本监控',   '/pmp/evm',      'views/pmp/EvmDashboard.vue',     'pmp:evm:view',     'DataLine',     3),
(74,  7,    2, '风险问题与变更',   '/pmp/raid',     'views/pmp/RaidWorkspace.vue',    'pmp:risk:manage',  'Warning',      4),
(75,  7,    2, '项目复盘与经验库', '/pmp/lessons',  'views/pmp/LessonsLearned.vue',   'pmp:lesson:list',  'Reading',      5),

-- 三级按钮权限
(711, 71,   3, '新建项目',         NULL, NULL, 'pmp:project:add',    NULL, 1),
(712, 71,   3, '编辑项目',         NULL, NULL, 'pmp:project:edit',   NULL, 2),
(713, 71,   3, '删除项目',         NULL, NULL, 'pmp:project:remove', NULL, 3),
(721, 72,   3, '新建任务',         NULL, NULL, 'pmp:task:add',       NULL, 1),
(722, 72,   3, '编辑任务',         NULL, NULL, 'pmp:task:edit',      NULL, 2),
(723, 72,   3, '删除任务',         NULL, NULL, 'pmp:task:remove',    NULL, 3),
(724, 72,   3, '填报工时',         NULL, NULL, 'pmp:task:log-time',  NULL, 4),
(731, 73,   3, '录入项目成本',     NULL, NULL, 'pmp:evm:cost-add',   NULL, 1),
(741, 74,   3, '问题日志管理',     NULL, NULL, 'pmp:issue:manage',   NULL, 1),
(742, 74,   3, '变更请求管理',     NULL, NULL, 'pmp:change:manage',  NULL, 2),
(743, 74,   3, 'CCB变更审批',      NULL, NULL, 'pmp:change:approve', NULL, 3),
(751, 75,   3, '新增经验教训',     NULL, NULL, 'pmp:lesson:add',     NULL, 1),
(752, 75,   3, '编辑经验教训',     NULL, NULL, 'pmp:lesson:edit',    NULL, 2),
(753, 75,   3, '删除经验教训',     NULL, NULL, 'pmp:lesson:remove',  NULL, 3)
ON DUPLICATE KEY UPDATE
  `parent_id` = VALUES(`parent_id`),
  `type` = VALUES(`type`),
  `name` = VALUES(`name`),
  `path` = VALUES(`path`),
  `component` = VALUES(`component`),
  `permission` = VALUES(`permission`),
  `icon` = VALUES(`icon`),
  `sort` = VALUES(`sort`);

-- ----------------------------------------------------------------------------
-- 2. PMP 角色权限授权（幂等 INSERT IGNORE）
-- ----------------------------------------------------------------------------
-- admin (role_id=1)：全部 20 个 PMP 节点
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menus`
WHERE `id` IN (7, 71, 72, 73, 74, 75,
               711, 712, 713, 721, 722, 723, 724, 731, 741, 742, 743, 751, 752, 753);

-- warehouse (role_id=2)：查看项目、执行任务/填报工时、查看EVM、管理风险与问题、经验库查看与新增
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(2, 7),
(2, 71),
(2, 72), (2, 722), (2, 724),
(2, 73),
(2, 74), (2, 741),
(2, 75), (2, 751);

-- sales (role_id=3)：查看项目组合与进度、查看经验库
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(3, 7),
(3, 71),
(3, 72), (3, 724),
(3, 75);

-- ----------------------------------------------------------------------------
-- 3. 演示项目（2 个真实感项目：执行中硬件量产交付 + 规划中定制研发）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_projects` (`id`, `code`, `name`, `customer_id`, `pm_user_id`, `sponsor_name`, `charter_summary`, `scope_statement`, `phase`, `health`, `planned_start_date`, `planned_end_date`, `actual_start_date`, `actual_end_date`, `budget_bac`, `progress_pct`) VALUES
(1, 'PRJ-2026-001', 'Bittle X 教育版批量交付项目（创客教育200台）', 1, 1, '曹雨生（项目总监）',
 '为深圳创客教育有限公司按期交付 200 台 Bittle 机器狗教育定制套件，打通备料采购、产线组装、老化质检与分批发货闭环。',
 '包含：1) 核心电子件与结构件采购入库；2) 产线 200 台整机 BOM 组装与舵机标定；3) 课程配套超声波模组集成测试；4) 包装发货与验收培训。不含校内师资长期驻场服务。',
 'EXECUTING', 'YELLOW', '2026-12-01', '2027-01-31', '2026-12-02', NULL, 180000.00, 58.50),
(2, 'PRJ-2026-002', '智造实验室多传感器机器狗定制研发项目', 2, 1, '赵博士（客户方技术负责人）',
 '面向杭州智造实验室科研场景，定制开发高精度超声波与 RGB 视觉扩展模组，完成 50 套样机试产与接口 SDK 交付。',
 '包含：1) 传感器扩展板硬件打样与试产；2) 支架结构件定制加工；3) 50 套整机联调验收与技术文档交付。',
 'PLANNING', 'GREEN', '2027-01-05', '2027-03-15', NULL, NULL, 120000.00, 15.00)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `phase` = VALUES(`phase`),
  `health` = VALUES(`health`),
  `budget_bac` = VALUES(`budget_bac`),
  `progress_pct` = VALUES(`progress_pct`);

-- ----------------------------------------------------------------------------
-- 4. 干系人登记册（覆盖权力/利益 4 象限）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_stakeholders` (`id`, `project_id`, `name`, `role_title`, `organization`, `power_level`, `interest_level`, `engagement_level`, `communication_plan`, `contact_info`) VALUES
(1, 1, '刘老师',   '客户项目负责人', '深圳创客教育有限公司', 'HIGH', 'HIGH', 'SUPPORTIVE', '每周五下午 16:00 双周例会同步进度与交付风险（重点管理）', '13900139201 / liu@maker-edu.local'),
(2, 1, '曾琦',     '产线仓储经理',   '内部产线与供应链部',   'HIGH', 'HIGH', 'LEADING',    '每日站会核对核心件库存与组装良率（重点管理）',           'zq@smart-erp.local'),
(3, 1, '周总监',   '舵机供应商总监', '深圳微控舵机',         'HIGH', 'LOW',  'NEUTRAL',    '关键采购节点前 5 天电话确认交期（令其满意）',              '13800138103'),
(4, 1, '张销售',   '客户成功经理',   '内部销售部',           'LOW',  'HIGH', 'SUPPORTIVE', '同步周报与物流发货单号，协助催收尾款（随时告知）',         'sales01@smart-erp.local'),
(5, 1, '物流专员', '承运对接人',     '顺丰速运大客户部',     'LOW',  'LOW',  'NEUTRAL',    '发货前 24 小时发送预约取件清单（监督）',                   'sf-vip@local'),
(6, 2, '赵博士',   '科研课题负责人', '杭州智造实验室',       'HIGH', 'HIGH', 'SUPPORTIVE', '里程碑评审会 + 需求基线签字确认（重点管理）',              '13900139202 / zhao@hz-lab.local')
ON DUPLICATE KEY UPDATE
  `role_title` = VALUES(`role_title`),
  `engagement_level` = VALUES(`engagement_level`);

-- ----------------------------------------------------------------------------
-- 5. 项目与 ERP 业务单据关联（联动 V1 已有采购单、组装单、销售单）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_erp_links` (`id`, `project_id`, `link_type`, `ref_order_id`, `ref_order_no`, `amount`, `remark`) VALUES
(1, 1, 'PURCHASE', 1, 'PO202612200001', 37500.00, '塑胶上盖批量采购入库（计入项目物料AC）'),
(2, 1, 'PURCHASE', 2, 'PO202612220002', 42000.00, '高跨散件批量采购入库（计入项目物料AC）'),
(3, 1, 'ASSEMBLY', 1, 'ASM202612250001', 0.00,    '首批100台高跨成品产线组装完工'),
(4, 1, 'SALE',     1, 'SO202612260001', 5980.00,  '首批样机发货验收单'),
(5, 2, 'SALE',     2, 'SO202612280002', 3980.00,  '实验室前期样机验证订单')
ON DUPLICATE KEY UPDATE
  `amount` = VALUES(`amount`),
  `remark` = VALUES(`remark`);

-- ----------------------------------------------------------------------------
-- 6. 多级 WBS 任务、阶段与里程碑（含关键路径标注）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_tasks` (`id`, `project_id`, `parent_id`, `wbs_code`, `title`, `description`, `task_type`, `status`, `priority`, `assignee_id`, `planned_start`, `planned_end`, `actual_start`, `actual_end`, `planned_hours`, `actual_hours`, `planned_value_pv`, `progress_pct`, `is_critical_path`, `sort_order`) VALUES
-- 项目 1 WBS 树
(1,  1, NULL, '1',     '第一阶段：立项与核心物料备货',     '完成范围基线确认与全部BOM核心物料采购入库', 'PHASE',     'DONE',        'HIGH',     1, '2026-12-01', '2026-12-22', '2026-12-02', '2026-12-22', 40.00,  42.00,  0.00,     100.00, 1, 1),
(2,  1, 1,    '1.1',   '需求确认与项目章程签字',           '与创客教育确认200台配置清单与验收标准',     'TASK',      'DONE',        'HIGH',     1, '2026-12-01', '2026-12-05', '2026-12-02', '2026-12-05', 16.00,  16.00,  15000.00, 100.00, 1, 1),
(3,  1, 1,    '1.2',   'BOM核对与塑胶/电子件采购入库',     '下达PO202612200001与PO202612220002并验收入库','TASK',    'DONE',        'CRITICAL', 2, '2026-12-06', '2026-12-22', '2026-12-06', '2026-12-22', 24.00,  26.00,  80000.00, 100.00, 1, 2),
(4,  1, 1,    '1.3',   '里程碑 M1：核心物料齐套入库',      '全部关键件齐套达到产线开工条件',            'MILESTONE', 'DONE',        'CRITICAL', 2, '2026-12-22', '2026-12-22', '2026-12-22', '2026-12-22', 0.00,   0.00,   0.00,     100.00, 1, 3),

(5,  1, NULL, '2',     '第二阶段：产线批量组装与老化测试', '分两批完成200台整机组装、舵机校准与老化',   'PHASE',     'IN_PROGRESS', 'CRITICAL', 2, '2026-12-23', '2027-01-18', '2026-12-23', NULL,         120.00, 68.00,  0.00,     55.00,  1, 2),
(6,  1, 5,    '2.1',   '首批100台高跨成品产线组装',        '执行ASM202612250001并完成初检',             'TASK',      'DONE',        'HIGH',     2, '2026-12-23', '2026-12-28', '2026-12-23', '2026-12-27', 48.00,  46.00,  35000.00, 100.00, 1, 1),
(7,  1, 5,    '2.2',   '第二批舵机补货与100台组装',        '待PO202612280003入库后完成剩余100台组装',   'TASK',      'IN_PROGRESS', 'CRITICAL', 2, '2026-12-29', '2027-01-12', '2026-12-28', NULL,         52.00,  22.00,  30000.00, 30.00,  1, 2),
(8,  1, 5,    '2.3',   '超声波RGB模组集成与72小时老化',    '抽检20%执行连续步态与测距稳定性测试',       'TASK',      'TODO',        'MEDIUM',   2, '2027-01-08', '2027-01-18', NULL,         NULL,         20.00,  0.00,   10000.00, 0.00,   0, 3),

(9,  1, NULL, '3',     '第三阶段：发货交付与项目收尾',     '顺丰分批发货、客户签收及经验复盘',          'PHASE',     'TODO',        'HIGH',     3, '2027-01-19', '2027-01-31', NULL,         NULL,         24.00,  0.00,   0.00,     0.00,   1, 3),
(10, 1, 9,    '3.1',   '分批物流发货与签收验收',           '完成200台发货、回传物流单号并签署验收单',   'TASK',      'TODO',        'HIGH',     3, '2027-01-19', '2027-01-28', NULL,         NULL,         16.00,  0.00,   10000.00, 0.00,   1, 1),
(11, 1, 9,    '3.2',   '里程碑 M2：终验签收与项目结项',    '收回全部尾款并归档经验教训',                'MILESTONE', 'TODO',        'CRITICAL', 1, '2027-01-31', '2027-01-31', NULL,         NULL,         8.00,   0.00,   0.00,     0.00,   1, 2),

-- 项目 2 WBS 树
(12, 2, NULL, '1',     '需求冻结与扩展板方案设计',         '输出硬件原理图与SDK协议规范',               'PHASE',     'IN_PROGRESS', 'HIGH',     1, '2027-01-05', '2027-01-25', '2026-12-28', NULL,         48.00,  10.00,  40000.00, 25.00,  1, 1),
(13, 2, NULL, '2',     '50套样机试产与联调验收',           '完成打样、组装、联调并交付杭州实验室',      'PHASE',     'TODO',        'HIGH',     2, '2027-01-26', '2027-03-15', NULL,         NULL,         96.00,  0.00,   80000.00, 0.00,   1, 2)
ON DUPLICATE KEY UPDATE
  `title` = VALUES(`title`),
  `status` = VALUES(`status`),
  `progress_pct` = VALUES(`progress_pct`),
  `is_critical_path` = VALUES(`is_critical_path`);

-- ----------------------------------------------------------------------------
-- 7. 任务前后置依赖关系（FS 链驱动 CPM）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_task_dependencies` (`id`, `project_id`, `predecessor_task_id`, `successor_task_id`, `dep_type`, `lag_days`) VALUES
(1, 1, 2,  3,  'FS', 0),
(2, 1, 3,  4,  'FS', 0),
(3, 1, 4,  6,  'FS', 0),
(4, 1, 6,  7,  'FS', 0),
(5, 1, 6,  8,  'SS', 5),
(6, 1, 7,  10, 'FS', 0),
(7, 1, 8,  10, 'FS', 0),
(8, 1, 10, 11, 'FS', 0),
(9, 2, 12, 13, 'FS', 0)
ON DUPLICATE KEY UPDATE
  `dep_type` = VALUES(`dep_type`),
  `lag_days` = VALUES(`lag_days`);

-- ----------------------------------------------------------------------------
-- 8. 工时日志（自动计入人力 AC）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_timesheets` (`id`, `project_id`, `task_id`, `user_id`, `work_date`, `hours`, `hourly_rate`, `note`) VALUES
(1, 1, 2, 1, '2026-12-04', 16.00, 220.00, '需求评审与项目章程定稿'),
(2, 1, 3, 2, '2026-12-18', 26.00, 160.00, '跟进塑胶与电子件来料检验及入库'),
(3, 1, 6, 2, '2026-12-26', 46.00, 160.00, '产线首批100台高跨成品组装督导'),
(4, 1, 7, 2, '2026-12-28', 22.00, 160.00, '第二批工装准备与舵机预标定'),
(5, 2, 12,1, '2026-12-28', 10.00, 220.00, '与杭州实验室评审传感器接口协议')
ON DUPLICATE KEY UPDATE
  `hours` = VALUES(`hours`),
  `hourly_rate` = VALUES(`hourly_rate`);

-- ----------------------------------------------------------------------------
-- 9. 项目成本明细
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_cost_entries` (`id`, `project_id`, `task_id`, `cost_type`, `amount`, `incurred_date`, `ref_order_no`, `description`, `operator_id`) VALUES
(1, 1, 3,  'MATERIAL',  37500.00, '2026-12-20', 'PO202612200001', '塑胶上盖采购入库成本', 1),
(2, 1, 3,  'MATERIAL',  42000.00, '2026-12-22', 'PO202612220002', '高跨散件采购入库成本', 1),
(3, 1, 6,  'OUTSOURCE', 8500.00,  '2026-12-25', 'OUT-20261225',   '外部包装彩盒定制与说明书印刷', 2),
(4, 1, 7,  'OTHER',     3200.00,  '2026-12-27', 'TEST-20261227',  '产线测试治具与标定夹具费用', 2),
(5, 2, 12, 'OUTSOURCE', 6000.00,  '2026-12-28', 'PCB-20261228',   '传感器扩展板首版PCB打样费', 1)
ON DUPLICATE KEY UPDATE
  `amount` = VALUES(`amount`),
  `description` = VALUES(`description`);

-- ----------------------------------------------------------------------------
-- 10. EVM 挣值历史快照（支撑 S 曲线趋势图）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_evm_snapshots` (`id`, `project_id`, `snapshot_date`, `pv`, `ev`, `ac`, `bac`) VALUES
(1, 1, '2026-12-07', 25000.00,  22000.00,  21000.00,  180000.00),
(2, 1, '2026-12-14', 65000.00,  60000.00,  58500.00,  180000.00),
(3, 1, '2026-12-21', 105000.00, 95000.00,  94000.00,  180000.00),
(4, 1, '2026-12-28', 145000.00, 139000.00, 109760.00, 180000.00),
(5, 2, '2026-12-28', 10000.00,  10000.00,  8200.00,   120000.00)
ON DUPLICATE KEY UPDATE
  `pv` = VALUES(`pv`),
  `ev` = VALUES(`ev`),
  `ac` = VALUES(`ac`),
  `bac` = VALUES(`bac`);

-- ----------------------------------------------------------------------------
-- 11. 风险登记册（5×5 概率-影响矩阵演示数据）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_risks` (`id`, `project_id`, `code`, `title`, `category`, `probability`, `impact`, `score`, `response_strategy`, `mitigation_plan`, `contingency_plan`, `owner_id`, `status`) VALUES
(1, 1, 'RSK-001', 'P1S 金属舵机二批来料延期风险', 'SUPPLY_CHAIN', 4, 5, 20, 'MITIGATE', '提前7天锁定深圳微控舵机产线排期并派员驻厂跟单', '启用备选供应商紧急调货500个并分批交付', 2, 'MITIGATING'),
(2, 1, 'RSK-002', '产线组装舵机零位校准返工率偏高', 'TECHNICAL',  3, 4, 12, 'MITIGATE', '上线自动标定工装治具并执行首件全检', '安排周末加班补齐测试工时', 2, 'OPEN'),
(3, 1, 'RSK-003', '春运前夕顺丰大宗物流运力紧张',   'EXTERNAL',   3, 3, 9,  'TRANSFER', '与顺丰大客户部签署保运力协议并购买运输险', '切换德邦专车直发深圳科技园', 3, 'OPEN'),
(4, 1, 'RSK-004', '包装彩盒单价小幅上涨',             'COST',       2, 2, 4,  'ACCEPT',   '维持管理储备覆盖小幅材料波动', '从项目应急储备列支', 1, 'CLOSED'),
(5, 2, 'RSK-001', '多传感器扩展板I2C总线干扰问题',    'TECHNICAL',  4, 4, 16, 'AVOID',    '原理图评审增加硬件上拉与屏蔽地设计', '改用独立SPI通道隔离超声波模组', 1, 'OPEN')
ON DUPLICATE KEY UPDATE
  `probability` = VALUES(`probability`),
  `impact` = VALUES(`impact`),
  `score` = VALUES(`score`),
  `status` = VALUES(`status`);

-- ----------------------------------------------------------------------------
-- 12. 问题日志（Issue Log）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_issues` (`id`, `project_id`, `task_id`, `code`, `title`, `severity`, `owner_id`, `due_date`, `root_cause`, `resolution`, `status`) VALUES
(1, 1, 7, 'ISS-001', '第二批采购单 PO202612280003 尚未确认入库导致组装待料', 'HIGH',   2, '2026-12-30', '供应商发货批次质检报告未随箱附带，仓库暂挂草稿', '已通知供应商补发电子版质检报告，预计明日上午完成入库', 'IN_PROGRESS'),
(2, 1, 6, 'ISS-002', '首批组装中发现 3 件上盖卡扣公差偏紧',                 'MEDIUM', 2, '2026-12-27', '东莞精密塑胶厂2号模腔温度偏低导致缩水',           '已更换备品并反馈供应商调模，问题已关闭',               'CLOSED')
ON DUPLICATE KEY UPDATE
  `severity` = VALUES(`severity`),
  `status` = VALUES(`status`),
  `resolution` = VALUES(`resolution`);

-- ----------------------------------------------------------------------------
-- 13. CCB 变更请求
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_change_requests` (`id`, `project_id`, `cr_no`, `title`, `reason`, `scope_impact`, `schedule_impact_days`, `cost_impact_amount`, `status`, `requester_id`, `approver_id`, `approval_comment`, `approved_at`) VALUES
(1, 1, 'CR-202612260001', '增配200套超声波RGB灯带防护罩与课程手册', '深圳创客教育提出寒假营教学需要增强防摔保护并附纸质实验手册', '新增200套防护罩采购与手册印刷，不改变整机主控设计', 3, 12000.00, 'SUBMITTED', 3, NULL, NULL, NULL),
(2, 1, 'CR-202612150001', '将锂电池升级为带过充保护板版本',         '提升中小学课堂充电安全性',                                   '单组电池成本增加10元，200套合计增加2000元',           0, 2000.00,  'APPROVED',  2, 1,    '安全升级必要，批准并已计入预算基线', '2026-12-16 10:20:00.000')
ON DUPLICATE KEY UPDATE
  `status` = VALUES(`status`),
  `cost_impact_amount` = VALUES(`cost_impact_amount`);

-- ----------------------------------------------------------------------------
-- 14. 经验教训库（组织过程资产 OPA）
-- ----------------------------------------------------------------------------
INSERT INTO `pmp_lessons_learned` (`id`, `project_id`, `phase`, `category`, `title`, `situation`, `recommendation`, `tags`, `author_id`) VALUES
(1, 1, 'EXECUTING', 'SUCCESS', 'BOM 齐套校验前置至采购下达前可显著降低产线停工',
 '在第一阶段备货期通过 ERP BOM 展开提前锁定了 7 类核心零件安全库存，使首批 100 台组装一次齐套完工。',
 '后续所有批量交付项目在规划阶段必须执行 BOM 齐套检查，并至少预留 5% 易损件备品。',
 'BOM,齐套,供应链,量产', 1),
(2, 1, 'MONITORING', 'FAILURE', '供应商随箱质检报告缺失会导致采购入库阻塞关键路径',
 'PO202612280003 因缺少电子质检单导致仓库无法及时确认入库，直接影响关键路径任务 2.2 的开工。',
 '在供应商档案与采购合同中明确要求发货前 24 小时上传电子版出厂质检报告至系统。',
 '采购,质检,关键路径,供应链', 2)
ON DUPLICATE KEY UPDATE
  `title` = VALUES(`title`),
  `recommendation` = VALUES(`recommendation`),
  `tags` = VALUES(`tags`);
