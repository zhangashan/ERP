-- ============================================================================
-- Smart ERP (Petoi ERP 1:1 复刻版) - Flyway Migration V4
-- ERP V2 增量 RBAC 权限树（31 个节点）与业务演示种子数据（100% 幂等）
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. V2 新增 RBAC 菜单目录、页面与按钮权限节点（ID 与 V1 零冲突）
-- ----------------------------------------------------------------------------
INSERT INTO `sys_menus` (`id`, `parent_id`, `type`, `name`, `path`, `component`, `permission`, `icon`, `sort`) VALUES
-- 一级目录：财务与报表
(6,   NULL, 1, '财务与报表', '/finance', NULL, NULL, 'Money', 6),

-- 二级菜单（页面）
(23,  2,    2, '仓库调拨',     '/transfers',           'views/TransferManagement.vue',         'transfer:list',        'Switch',         3),
(24,  2,    2, '库存盘点',     '/stocktakes',          'views/StocktakeManagement.vue',        'stocktake:list',       'Checked',        4),
(32,  3,    2, '生产拆卸',     '/disassembly',         'views/DisassemblyManagement.vue',      'disassemble:list',     'Scissor',        2),
(44,  4,    2, '采购退货',     '/purchase-returns',    'views/PurchaseReturnManagement.vue',   'purchase-return:list', 'SoldOut',        4),
(45,  4,    2, '供应商管理',   '/suppliers',           'views/SupplierManagement.vue',         'supplier:list',        'OfficeBuilding', 5),
(46,  4,    2, '客户管理',     '/customers',           'views/CustomerManagement.vue',         'customer:list',        'Avatar',         6),
(57,  5,    2, '操作审计日志', '/system/audit-logs',   'views/system/AuditLogManagement.vue',  'system:audit:list',    'Tickets',        7),
(61,  6,    2, '应收账款',     '/finance/receivables', 'views/finance/ReceivablesManagement.vue','finance:ar:list',     'Wallet',         1),
(62,  6,    2, '应付账款',     '/finance/payables',    'views/finance/PayablesManagement.vue', 'finance:ap:list',      'CreditCard',     2),
(63,  6,    2, '经营与毛利报表','/reports',            'views/ReportsManagement.vue',          'report:view',          'TrendCharts',    3),

-- 三级按钮权限
(231, 23,   3, '新建调拨单',   NULL, NULL, 'transfer:create',         NULL, 1),
(232, 23,   3, '确认调拨',     NULL, NULL, 'transfer:confirm',        NULL, 2),
(233, 23,   3, '取消调拨',     NULL, NULL, 'transfer:cancel',         NULL, 3),
(241, 24,   3, '新建盘点单',   NULL, NULL, 'stocktake:create',        NULL, 1),
(242, 24,   3, '审核过账',     NULL, NULL, 'stocktake:audit',         NULL, 2),
(243, 24,   3, '取消盘点',     NULL, NULL, 'stocktake:cancel',        NULL, 3),
(321, 32,   3, '执行拆卸',     NULL, NULL, 'disassemble:create',      NULL, 1),
(441, 44,   3, '新建采购退货', NULL, NULL, 'purchase-return:create',  NULL, 1),
(451, 45,   3, '新增供应商',   NULL, NULL, 'supplier:add',            NULL, 1),
(452, 45,   3, '编辑供应商',   NULL, NULL, 'supplier:edit',           NULL, 2),
(453, 45,   3, '删除供应商',   NULL, NULL, 'supplier:remove',         NULL, 3),
(461, 46,   3, '新增客户',     NULL, NULL, 'customer:add',            NULL, 1),
(462, 46,   3, '编辑客户',     NULL, NULL, 'customer:edit',           NULL, 2),
(463, 46,   3, '删除客户',     NULL, NULL, 'customer:remove',         NULL, 3),
(555, 55,   3, '导入商品',     NULL, NULL, 'product:import',          NULL, 5),
(556, 55,   3, '导出商品',     NULL, NULL, 'product:export',          NULL, 6),
(557, 55,   3, '管理商品分类', NULL, NULL, 'product:category',        NULL, 7),
(611, 61,   3, '登记收款',     NULL, NULL, 'finance:ar:pay',          NULL, 1),
(621, 62,   3, '登记付款',     NULL, NULL, 'finance:ap:pay',          NULL, 1),
(631, 63,   3, '导出报表',     NULL, NULL, 'report:export',           NULL, 1)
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
-- 2. V2 角色权限授权（幂等 INSERT IGNORE）
-- ----------------------------------------------------------------------------
-- 2.1 admin (role_id=1)：全量授予全部 V2 新增节点
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menus`
WHERE `id` IN (6, 23, 24, 32, 44, 45, 46, 57, 61, 62, 63,
               231, 232, 233, 241, 242, 243, 321, 441,
               451, 452, 453, 461, 462, 463, 555, 556, 557, 611, 621, 631);

-- 2.2 warehouse (role_id=2)：仓储调拨、盘点、生产拆卸、采购退货、供应商维护、商品导入导出分类
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(2, 3),
(2, 23), (2, 231), (2, 232), (2, 233),
(2, 24), (2, 241), (2, 242), (2, 243),
(2, 32), (2, 321),
(2, 44), (2, 441),
(2, 45), (2, 451), (2, 452),
(2, 555), (2, 556), (2, 557);

-- 2.3 sales (role_id=3)：客户管理、财务应收账款、经营与毛利报表
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
(3, 6),
(3, 46), (3, 461), (3, 462),
(3, 61), (3, 611),
(3, 63), (3, 631);

-- ----------------------------------------------------------------------------
-- 3. 商品分类树演示数据（幂等）
-- ----------------------------------------------------------------------------
INSERT INTO `product_categories` (`id`, `parent_id`, `name`, `sort_order`) VALUES
(1, NULL, '核心电子件', 1),
(2, NULL, '结构与外壳', 2),
(3, NULL, '传感器与模组', 3),
(4, NULL, '整机与成品套件', 4),
(5, 1,    '主控与电源', 1),
(6, 1,    '执行器与舵机', 2),
(7, 4,    '仿生机器狗整机', 1),
(8, 4,    '扩展功能成品', 2)
ON DUPLICATE KEY UPDATE
  `parent_id` = VALUES(`parent_id`),
  `name` = VALUES(`name`),
  `sort_order` = VALUES(`sort_order`);

-- 将 V1 演示商品幂等归类并设置部分单品安全库存阈值
UPDATE `products` SET `category_id` = 2, `low_stock_threshold` = 100.000 WHERE `id` = 1 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 2, `low_stock_threshold` = 80.000  WHERE `id` = 2 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 6, `low_stock_threshold` = 60.000  WHERE `id` = 3 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 5, `low_stock_threshold` = 30.000  WHERE `id` = 4 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 5, `low_stock_threshold` = 40.000  WHERE `id` = 5 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 3, `low_stock_threshold` = 50.000  WHERE `id` = 6 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 2, `low_stock_threshold` = 50.000  WHERE `id` = 7 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 8, `low_stock_threshold` = 20.000  WHERE `id` = 8 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 3, `low_stock_threshold` = 20.000  WHERE `id` = 9 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 8, `low_stock_threshold` = 20.000  WHERE `id` = 10 AND `category_id` IS NULL;
UPDATE `products` SET `category_id` = 7, `low_stock_threshold` = 10.000  WHERE `id` = 11 AND `category_id` IS NULL;

-- ----------------------------------------------------------------------------
-- 4. 供应商与客户档案演示数据（幂等）
-- ----------------------------------------------------------------------------
INSERT INTO `suppliers` (`id`, `code`, `name`, `contact_name`, `phone`, `email`, `address`, `payment_terms`, `status`, `remark`) VALUES
(1, 'SUP-001', '东莞精密塑胶厂', '陈工', '13800138101', 'chen@dg-plastic.local', '广东省东莞市长安镇工业园A栋', '月结30天', 1, '外壳与注塑结构件核心供应商'),
(2, 'SUP-002', '深圳博智电子',   '林经理', '13800138102', 'lin@bz-elec.local',   '广东省深圳市宝安区西乡智造园3楼', '月结30天', 1, '散件及电子套件供应商'),
(3, 'SUP-003', '深圳微控舵机',   '周总监', '13800138103', 'zhou@microservo.local','广东省深圳市龙华区观澜高新园',   '预付30%货到付尾款', 1, 'P1S金属舵机战略供应商'),
(4, 'SUP-004', '嘉立创电子',     '王客服', '13800138104', 'order@jlc.local',      '广东省深圳市福田区车公庙',       '款到发货', 1, 'PCB与SMT贴片主控板供应商'),
(5, 'SUP-005', '惠州锂电科技',   '李工',   '13800138105', 'li@hz-battery.local',  '广东省惠州市仲恺高新区',         '月结45天', 1, '2S锂电池组认证供应商')
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `contact_name` = VALUES(`contact_name`),
  `phone` = VALUES(`phone`),
  `payment_terms` = VALUES(`payment_terms`),
  `status` = VALUES(`status`);

INSERT INTO `customers` (`id`, `code`, `name`, `level`, `contact_name`, `phone`, `email`, `shipping_address`, `payment_terms`, `status`, `remark`) VALUES
(1, 'CUS-001', '深圳创客教育有限公司', 'VIP',       '刘老师', '13900139201', 'liu@maker-edu.local',  '广东省深圳市南山区科技园创客大厦8层', '月结30天', 1, '华南STEM教育核心合作校企'),
(2, 'CUS-002', '杭州智造实验室',       'WHOLESALE', '赵博士', '13900139202', 'zhao@hz-lab.local',    '浙江省杭州市余杭区未来科技城2号楼',   '预付50%发货前付清', 1, '科研采购批量客户'),
(3, 'CUS-003', '上海未来机器人体验馆', 'NORMAL',    '孙经理', '13900139203', 'sun@sh-robotics.local','上海市浦东新区张江科学城展示中心',     '款到发货', 1, '线下体验与零售渠道')
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `level` = VALUES(`level`),
  `contact_name` = VALUES(`contact_name`),
  `phone` = VALUES(`phone`),
  `status` = VALUES(`status`);

-- 回填 V1 演示采购单/销售单的外键关联（幂等）
UPDATE `purchase_orders` SET `supplier_id` = 1 WHERE `id` = 1 AND `supplier_id` IS NULL;
UPDATE `purchase_orders` SET `supplier_id` = 2 WHERE `id` = 2 AND `supplier_id` IS NULL;
UPDATE `purchase_orders` SET `supplier_id` = 3 WHERE `id` = 3 AND `supplier_id` IS NULL;

UPDATE `sales_orders` SET `customer_id` = 1, `carrier` = '顺丰速运', `tracking_no` = 'SF1029384756001' WHERE `id` = 1 AND `customer_id` IS NULL;
UPDATE `sales_orders` SET `customer_id` = 2 WHERE `id` = 2 AND `customer_id` IS NULL;

-- ----------------------------------------------------------------------------
-- 5. 演示财务应收应付账单与收付款记录（对应 V1 已入库采购单与已发货/已付款销售单）
-- ----------------------------------------------------------------------------
INSERT INTO `finance_bills` (`id`, `bill_no`, `bill_type`, `ref_order_type`, `ref_order_id`, `ref_order_no`, `counterparty_name`, `total_amount`, `paid_amount`, `status`, `due_date`, `remark`) VALUES
(1, 'AP-202612200001', 'PAYABLE',    'PURCHASE', 1, 'PO202612200001', '东莞精密塑胶厂',       37500.00, 20000.00, 'PARTIAL', '2027-01-19', '月结30天，已付首期款'),
(2, 'AP-202612220002', 'PAYABLE',    'PURCHASE', 2, 'PO202612220002', '深圳博智电子',         42000.00, 0.00,     'UNPAID',  '2027-01-21', '月结30天待结算'),
(3, 'AR-202612260001', 'RECEIVABLE', 'SALE',     1, 'SO202612260001', '深圳创客教育有限公司', 5980.00,  5980.00,  'PAID',    '2027-01-25', '已全额回款'),
(4, 'AR-202612280002', 'RECEIVABLE', 'SALE',     2, 'SO202612280002', '杭州智造实验室',       3980.00,  1990.00,  'PARTIAL', '2027-01-10', '已收50%预付款，待发货结清')
ON DUPLICATE KEY UPDATE
  `total_amount` = VALUES(`total_amount`),
  `paid_amount` = VALUES(`paid_amount`),
  `status` = VALUES(`status`),
  `due_date` = VALUES(`due_date`);

INSERT INTO `finance_payments` (`id`, `bill_id`, `amount`, `payment_method`, `paid_at`, `remark`, `operator_id`) VALUES
(1, 1, 20000.00, 'BANK',   '2026-12-23 14:30:00.000', '公户转账首期货款', 1),
(2, 3, 5980.00,  'BANK',   '2026-12-26 11:00:00.000', '创客教育全额回款', 3),
(3, 4, 1990.00,  'ALIPAY', '2026-12-28 09:45:00.000', '预付50%定金',      3)
ON DUPLICATE KEY UPDATE
  `amount` = VALUES(`amount`),
  `remark` = VALUES(`remark`);

-- ----------------------------------------------------------------------------
-- 6. 站内消息通知演示数据（幂等）
-- ----------------------------------------------------------------------------
INSERT INTO `notifications` (`id`, `user_id`, `type`, `title`, `content`, `link_path`, `is_read`) VALUES
(1, NULL, 'SYSTEM',     'Smart ERP V2 企业级功能已上线', '系统已升级支持仓库调拨、库存盘点、生产拆卸、供应商/客户档案、采购退货、财务AR/AP与操作审计日志。', '/dashboard', 0),
(2, 1,    'ORDER_TODO', '待处理草稿采购单提醒',         '采购单 PO202612280003（深圳微控舵机，¥9,600.00）当前仍为草稿状态，请及时确认入库。',             '/purchase',  0),
(3, 2,    'LOW_STOCK',  '低库存预警：2S 锂电池组',       '产线仓库商品「2S 锂电池组 (BAT-LI2S)」可用库存已低于单品安全阈值（40件），请安排补货。',         '/inventory', 0)
ON DUPLICATE KEY UPDATE
  `title` = VALUES(`title`),
  `content` = VALUES(`content`),
  `link_path` = VALUES(`link_path`);
