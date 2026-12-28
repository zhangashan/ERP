-- ============================================================================
-- Smart ERP (Petoi ERP 1:1 Clone) - Idempotent Seed Data Script (MySQL 8)
-- Default Accounts (Spring Security BCrypt $2a$10$):
--   admin   / Admin@123456    (超级管理员，全权限 + 全部仓库)
--   zq      / Warehouse@123   (仓库管理员，产线仓库)
--   sales01 / Sales@123       (销售员，产线 + 办公室仓库)
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. Roles (3 built-in/standard roles)
-- ----------------------------------------------------------------------------
INSERT INTO `sys_roles` (`id`, `code`, `name`, `description`, `is_builtin`) VALUES
  (1, 'admin',     '超级管理员', '拥有全部菜单权限，可访问全部仓库数据（内置受保护）', 1),
  (2, 'warehouse', '仓库管理员', '负责仓库、库存、采购、退货与商品档案业务', 0),
  (3, 'sales',     '销售员',     '负责销售订单与客户退货相关业务', 0)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `description` = VALUES(`description`),
  `is_builtin` = VALUES(`is_builtin`);

-- ----------------------------------------------------------------------------
-- 2. RBAC Menu & Button Permission Tree (5 top-level nodes, 13 pages, 32 buttons)
-- type: 1=目录, 2=菜单页面, 3=按钮权限
-- ----------------------------------------------------------------------------
INSERT INTO `sys_menus` (`id`, `parent_id`, `type`, `name`, `path`, `component`, `permission`, `icon`, `sort`) VALUES
  -- Top-level 5 nodes
  (1,   NULL, 2, '数据看板', '/dashboard',            'views/Dashboard.vue',              'dashboard:view',               'Odometer',     1),
  (2,   NULL, 1, '库存管理', '/inventory-management', NULL,                               NULL,                           'DataAnalysis', 2),
  (3,   NULL, 1, '生产管理', '/production',           NULL,                               NULL,                           'Operation',    3),
  (4,   NULL, 1, '进销存',   '/trade',                NULL,                               NULL,                           'ShoppingCart', 4),
  (5,   NULL, 1, '系统管理', '/system',               NULL,                               NULL,                           'Tools',        5),

  -- 库存管理 -> 子页面 & 按钮
  (21,  2,    2, '库存看板', '/inventory',            'views/InventoryBoard.vue',         'inventory:list',               'Box',          1),
  (211, 21,   3, '导出库存', NULL,                    NULL,                               'inventory:export',             NULL,           1),
  (22,  2,    2, '库存流水', '/inventory/logs',       'views/InventoryLogs.vue',          'inventory:logs',               'Document',     2),

  -- 生产管理 -> 子页面 & 按钮
  (31,  3,    2, '生产组装', '/assembly',             'views/AssemblyManagement.vue',     'assemble:list',                'SetUp',        1),
  (311, 31,   3, '执行组装', NULL,                    NULL,                               'assemble:create',              NULL,           1),

  -- 进销存 -> 采购管理 / 销售管理 / 退货管理 & 按钮
  (41,  4,    2, '采购管理', '/purchase',             'views/PurchaseManagement.vue',     'purchase:list',                'ShoppingBag',  1),
  (411, 41,   3, '新建采购单', NULL,                  NULL,                               'purchase:create',              NULL,           1),
  (412, 41,   3, '编辑采购单', NULL,                  NULL,                               'purchase:edit',                NULL,           2),
  (413, 41,   3, '取消采购单', NULL,                  NULL,                               'purchase:cancel',              NULL,           3),
  (414, 41,   3, '确认入库',   NULL,                  NULL,                               'purchase:inbound',             NULL,           4),

  (42,  4,    2, '销售管理', '/sales',                'views/SalesManagement.vue',        'sales:list',                   'Sell',         2),
  (421, 42,   3, '新建销售单', NULL,                  NULL,                               'sales:create',                 NULL,           1),
  (422, 42,   3, '确认付款',   NULL,                  NULL,                               'sales:pay',                    NULL,           2),
  (423, 42,   3, '确认发货',   NULL,                  NULL,                               'sales:ship',                   NULL,           3),
  (424, 42,   3, '取消销售单', NULL,                  NULL,                               'sales:cancel',                 NULL,           4),
  (425, 42,   3, '导出销售',   NULL,                  NULL,                               'sales:export',                 NULL,           5),

  (43,  4,    2, '退货管理', '/returns',              'views/ReturnManagement.vue',       'return:list',                  'RefreshLeft',  3),
  (431, 43,   3, '新建退货单', NULL,                  NULL,                               'return:create',                NULL,           1),

  -- 系统管理 -> 6 个页面 & 按钮
  (51,  5,    2, '用户管理', '/system/users',         'views/system/UserManagement.vue',  'system:user:list',             'User',         1),
  (511, 51,   3, '新增用户',     NULL,                NULL,                               'system:user:add',              NULL,           1),
  (512, 51,   3, '编辑用户',     NULL,                NULL,                               'system:user:edit',             NULL,           2),
  (513, 51,   3, '删除用户',     NULL,                NULL,                               'system:user:remove',           NULL,           3),
  (514, 51,   3, '重置密码',     NULL,                NULL,                               'system:user:reset-password',   NULL,           4),
  (515, 51,   3, '分配角色仓库', NULL,                NULL,                               'system:user:assign',           NULL,           5),
  (516, 51,   3, '取消用户2FA',  NULL,                NULL,                               'system:user:2fa',              NULL,           6),

  (52,  5,    2, '角色管理', '/system/roles',         'views/system/RoleManagement.vue',  'system:role:list',             'UserFilled',   2),
  (521, 52,   3, '新增角色',     NULL,                NULL,                               'system:role:add',              NULL,           1),
  (522, 52,   3, '编辑角色',     NULL,                NULL,                               'system:role:edit',             NULL,           2),
  (523, 52,   3, '删除角色',     NULL,                NULL,                               'system:role:remove',           NULL,           3),
  (524, 52,   3, '分配菜单权限', NULL,                NULL,                               'system:role:assign',           NULL,           4),

  (53,  5,    2, '菜单管理', '/system/menus',         'views/system/MenuManagement.vue',  'system:menu:list',             'Menu',         3),
  (531, 53,   3, '新增菜单',     NULL,                NULL,                               'system:menu:add',              NULL,           1),
  (532, 53,   3, '编辑菜单',     NULL,                NULL,                               'system:menu:edit',             NULL,           2),
  (533, 53,   3, '删除菜单',     NULL,                NULL,                               'system:menu:remove',           NULL,           3),

  (54,  5,    2, '系统设置', '/system/settings',      'views/system/SystemSettings.vue',  'system:setting:view',          'Setting',      4),
  (541, 54,   3, '保存系统设置', NULL,                NULL,                               'system:setting:edit',          NULL,           1),

  (55,  5,    2, '商品管理', '/products',             'views/ProductManagement.vue',      'product:list',                 'Goods',        5),
  (551, 55,   3, '新增商品',     NULL,                NULL,                               'product:add',                  NULL,           1),
  (552, 55,   3, '编辑商品',     NULL,                NULL,                               'product:edit',                 NULL,           2),
  (553, 55,   3, '删除商品',     NULL,                NULL,                               'product:remove',               NULL,           3),
  (554, 55,   3, '配置BOM',      NULL,                NULL,                               'product:bom',                  NULL,           4),

  (56,  5,    2, '仓库管理', '/warehouses',           'views/WarehouseManagement.vue',    'warehouse:list',               'House',        6),
  (561, 56,   3, '新增仓库',     NULL,                NULL,                               'warehouse:add',                NULL,           1),
  (562, 56,   3, '编辑仓库',     NULL,                NULL,                               'warehouse:edit',               NULL,           2),
  (563, 56,   3, '删除仓库',     NULL,                NULL,                               'warehouse:remove',             NULL,           3)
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
-- 3. Role -> Menu Permission Assignments
-- ----------------------------------------------------------------------------
-- admin (role_id=1): ALL 49 nodes
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`)
SELECT 1, `id` FROM `sys_menus`;

-- warehouse (role_id=2): dashboard + inventory(all) + trade(all) + system/products(all)
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
  (2, 1),
  (2, 2), (2, 21), (2, 211), (2, 22),
  (2, 4), (2, 41), (2, 411), (2, 412), (2, 413), (2, 414),
  (2, 42), (2, 421), (2, 422), (2, 423), (2, 424), (2, 425),
  (2, 43), (2, 431),
  (2, 5), (2, 55), (2, 551), (2, 552), (2, 553), (2, 554);

-- sales (role_id=3): dashboard + inventory(list) + sales(all) + returns(all)
INSERT IGNORE INTO `sys_role_menus` (`role_id`, `menu_id`) VALUES
  (3, 1),
  (3, 2), (3, 21),
  (3, 4), (3, 42), (3, 421), (3, 422), (3, 423), (3, 424), (3, 425),
  (3, 43), (3, 431);

-- ----------------------------------------------------------------------------
-- 4. Default Users (Spring Security BCrypt $2a$10$ hashes)
-- ----------------------------------------------------------------------------
INSERT INTO `sys_users` (`id`, `username`, `password_hash`, `display_name`, `status`, `role_id`, `totp_enabled`) VALUES
  (1, 'admin',   '$2a$10$YFtxUFOLaq3bapE9sPcUqO/0h22t1MmTeSSwDavKG2FQmhMEAcQvm', '超级管理员', 'ENABLED', 1, 0),
  (2, 'zq',      '$2a$10$yp0E/XtfNX/1mP0MBw2e0.K8muwMZxsJWtQcB0s513mm3XSjzcMt2', '曾琦',       'ENABLED', 2, 0),
  (3, 'sales01', '$2a$10$rNIbNK7qGUum24BFaYBTJ.LmqVQ4QmFCR3WWggvLPqLFJegcsTkp6', '张销售',     'ENABLED', 3, 0)
ON DUPLICATE KEY UPDATE
  `display_name` = VALUES(`display_name`),
  `role_id` = VALUES(`role_id`);

-- ----------------------------------------------------------------------------
-- 5. Default Warehouses & User Warehouse Scope
-- ----------------------------------------------------------------------------
INSERT INTO `warehouses` (`id`, `name`, `address`) VALUES
  (1, '产线',   '东莞市横沥镇'),
  (2, '办公室', '广东深圳宝安区')
ON DUPLICATE KEY UPDATE
  `address` = VALUES(`address`);

-- admin不受仓库限制（无需分配）；zq -> 产线；sales01 -> 产线 + 办公室
INSERT IGNORE INTO `sys_user_warehouses` (`user_id`, `warehouse_id`) VALUES
  (2, 1),
  (3, 1),
  (3, 2);

-- ----------------------------------------------------------------------------
-- 6. Demo Products (7 Parts + 4 Finished Goods) & BOMs
-- ----------------------------------------------------------------------------
INSERT INTO `products` (`id`, `sku`, `name`, `type`, `unit`, `default_supplier`, `default_purchase_price`) VALUES
  -- Parts
  (1,  'SHANGGAI',    '上盖',                       'PART',     '件', '东莞精密塑胶厂', 12.50),
  (2,  'PTQSLK1',     '高跨散件',                   'PART',     '件', '深圳博智电子',   35.00),
  (3,  'SERVO-P1S',   'P1S 金属舵机',               'PART',     '个', '深圳微控舵机',   48.00),
  (4,  'BOARD-NYB',   'NyBoard V1.2 主控板',        'PART',     '块', '嘉立创电子',    120.00),
  (5,  'BAT-LI2S',    '2S 锂电池组',                'PART',     '组', '惠州锂电科技',   65.00),
  (6,  'SENSOR-US',   '超声波探头模块',             'PART',     '个', '深圳传感科技',   18.00),
  (7,  'FRAME-QS',    '支架结构件',                 'PART',     '套', '东莞五金加工厂', 22.00),
  -- Finished
  (8,  'PTQSLA1',     '高跨成品',                   'FINISHED', '件', NULL,             NULL),
  (9,  'PTAUS',       '带 RGB 灯带的超声波测距传感器', 'FINISHED', '件', NULL,           NULL),
  (10, 'PTAQS',       '测试支架 / Quaddle 支架',     'FINISHED', '件', NULL,             NULL),
  (11, 'FIN-DOG-A01', 'Bittle 机器狗整机',          'FINISHED', '台', NULL,             NULL)
ON DUPLICATE KEY UPDATE
  `name` = VALUES(`name`),
  `unit` = VALUES(`unit`),
  `default_supplier` = VALUES(`default_supplier`),
  `default_purchase_price` = VALUES(`default_purchase_price`);

-- BOMs (确保列表零件计数与实际 BOM 行 100% 一致)
INSERT INTO `product_boms` (`finished_product_id`, `part_product_id`, `quantity`) VALUES
  -- PTQSLA1 (高跨成品): 上盖x1 + 高跨散件x2 + 舵机x4
  (8,  1, 1.000),
  (8,  2, 2.000),
  (8,  3, 4.000),
  -- PTAUS (超声波传感器): 探头x1 + 上盖x1
  (9,  6, 1.000),
  (9,  1, 1.000),
  -- PTAQS (测试支架): 支架结构件x1
  (10, 7, 1.000),
  -- FIN-DOG-A01 (Bittle 机器狗整机): 上盖x1 + 舵机x9 + 主控板x1 + 电池x1
  (11, 1, 1.000),
  (11, 3, 9.000),
  (11, 4, 1.000),
  (11, 5, 1.000)
ON DUPLICATE KEY UPDATE
  `quantity` = VALUES(`quantity`);

-- ----------------------------------------------------------------------------
-- 7. Initial Inventory (产线 + 办公室, 含低库存预警 <=50 及锁定库存演示)
-- ----------------------------------------------------------------------------
INSERT INTO `inventories` (`warehouse_id`, `product_id`, `total_stock`, `locked_stock`) VALUES
  (1, 1,  2900.000, 0.000),
  (1, 2,  1000.000, 0.000),
  (1, 3,    45.000, 0.000),  -- 低库存预警 (<=50)
  (1, 4,    30.000, 0.000),  -- 低库存预警 (<=50)
  (1, 5,   120.000, 0.000),
  (1, 6,   200.000, 0.000),
  (1, 7,    80.000, 0.000),
  (1, 8,   101.000, 0.000),
  (1, 11,   12.000, 2.000),  -- 可用10, 锁定2 (对应下方 PAID 销售单)
  (2, 9,    25.000, 0.000),  -- 办公室低库存预警
  (2, 10,   60.000, 0.000)
ON DUPLICATE KEY UPDATE
  `total_stock` = VALUES(`total_stock`),
  `locked_stock` = VALUES(`locked_stock`);

-- ----------------------------------------------------------------------------
-- 8. Demo Business Orders & Append-Only Inventory Logs
-- ----------------------------------------------------------------------------
INSERT IGNORE INTO `purchase_orders` (`id`, `order_no`, `warehouse_id`, `supplier`, `total_amount`, `status`, `remark`, `created_by`, `inbound_at`, `created_at`) VALUES
  (1, 'PO202612200001', 1, '东莞精密塑胶厂', 37500.00, 'INBOUND', '首批上盖物料采购入库', 1, '2026-12-20 10:30:00.000', '2026-12-20 09:00:00.000'),
  (2, 'PO202612220002', 1, '深圳博智电子',   42000.00, 'INBOUND', '高跨散件常规补货',     1, '2026-12-22 15:00:00.000', '2026-12-22 14:00:00.000'),
  (3, 'PO202612280003', 1, '深圳微控舵机',    9600.00, 'DRAFT',   '由新建组装单生成（P1S 金属舵机 ×200）', 1, NULL, '2026-12-28 09:30:00.000');

INSERT IGNORE INTO `purchase_order_items` (`id`, `purchase_order_id`, `product_id`, `quantity`, `unit_price`, `subtotal`) VALUES
  (1, 1, 1, 3000.000, 12.50, 37500.00),
  (2, 2, 2, 1200.000, 35.00, 42000.00),
  (3, 3, 3,  200.000, 48.00,  9600.00);

INSERT IGNORE INTO `assembly_orders` (`id`, `order_no`, `warehouse_id`, `finished_product_id`, `quantity`, `status`, `remark`, `created_by`, `created_at`) VALUES
  (1, 'ASM202612250001', 1, 8, 100.000, 'COMPLETED', '高跨成品常规批次生产', 1, '2026-12-25 14:20:00.000');

INSERT IGNORE INTO `assembly_order_items` (`id`, `assembly_order_id`, `part_product_id`, `unit_qty`, `consumed_qty`) VALUES
  (1, 1, 1, 1.000, 100.000),
  (2, 1, 2, 2.000, 200.000),
  (3, 1, 3, 4.000, 400.000);

INSERT IGNORE INTO `sales_orders` (`id`, `order_no`, `warehouse_id`, `customer_name`, `total_amount`, `status`, `remark`, `created_by`, `paid_at`, `shipped_at`, `created_at`) VALUES
  (1, 'SO202612260001', 1, '深圳创客教育有限公司', 5980.00, 'SHIPPED', '教育采购首批发货', 3, '2026-12-26 10:00:00.000', '2026-12-26 16:00:00.000', '2026-12-26 09:30:00.000'),
  (2, 'SO202612280002', 1, '杭州智造实验室',       3980.00, 'PAID',    '已付款锁定库存待发', 3, '2026-12-28 11:00:00.000', NULL,                      '2026-12-28 10:15:00.000');

INSERT IGNORE INTO `sales_order_items` (`id`, `sales_order_id`, `product_id`, `quantity`, `unit_price`, `subtotal`) VALUES
  (1, 1, 8,  10.000,  598.00, 5980.00),
  (2, 2, 11,  2.000, 1990.00, 3980.00);

INSERT IGNORE INTO `inventory_logs` (`id`, `warehouse_id`, `product_id`, `change_qty`, `before_stock`, `after_stock`, `biz_type`, `ref_order_no`, `remark`, `operator_id`, `created_at`) VALUES
  (1, 1, 1,  3000.000,    0.000, 3000.000, 'PURCHASE', 'PO202612200001',  '采购入库',     1, '2026-12-20 10:30:00.000'),
  (2, 1, 2,  1200.000,    0.000, 1200.000, 'PURCHASE', 'PO202612220002',  '采购入库',     1, '2026-12-22 15:00:00.000'),
  (3, 1, 1,  -100.000, 3000.000, 2900.000, 'ASSEMBLE', 'ASM202612250001', '组装扣减零件', 1, '2026-12-25 14:20:00.000'),
  (4, 1, 2,  -200.000, 1200.000, 1000.000, 'ASSEMBLE', 'ASM202612250001', '组装扣减零件', 1, '2026-12-25 14:20:00.000'),
  (5, 1, 8,   100.000,   11.000,  111.000, 'ASSEMBLE', 'ASM202612250001', '组装成品入库', 1, '2026-12-25 14:20:00.000'),
  (6, 1, 8,   -10.000,  111.000,  101.000, 'SALE',     'SO202612260001',  '销售出库',     3, '2026-12-26 16:00:00.000');

-- ----------------------------------------------------------------------------
-- 9. System Settings (3 Tabs: site / ai / params)
-- ----------------------------------------------------------------------------
INSERT INTO `system_settings` (`group_key`, `setting_key`, `setting_value`, `is_encrypted`, `description`) VALUES
  -- Tab 1: 站点信息
  ('site',   'site_logo',                  '',                                                                0, '网站 Logo URL（留空使用默认）'),
  ('site',   'site_favicon',               '',                                                                0, '网站 Favicon URL（建议 32x32 或 64x64）'),
  ('site',   'site_name',                  'Smart ERP 智能仓储与进销存系统',                                   0, '站点名称（<=80）'),
  ('site',   'site_short_name',            'Smart ERP',                                                       0, '站点短名称（<=50）'),
  ('site',   'company_name',               'Petoi Smart Manufacturing Co., Ltd.',                             0, '公司名称'),
  ('site',   'contact_email',              'ops@smart-erp.local',                                             0, '联系邮箱'),
  ('site',   'site_description',           '面向多仓、BOM 生产组装与智能进销存的现代化企业 ERP 平台',           0, '站点描述（<=255）'),
  ('site',   'login_title',                '智能 ERP 业务工作台',                                              0, '登录页主标题（<=120，支持换行）'),
  ('site',   'login_feature_tags',         '多仓实时库存,BOM 原子组装,AI 确认卡片,TOTP 两步验证',              0, '登录页特色标签（逗号分隔）'),
  ('site',   'login_description',          '统一管理采购、生产组装、销售发货与退货入库，AI 助手辅助查询与确认制写入。', 0, '登录页说明文案（<=300）'),
  ('site',   'copyright',                  '© 2026 Smart ERP. All rights reserved.',                          0, '版权信息'),

  -- Tab 2: AI 接口配置
  ('ai',     'ai_enabled',                 'true',                                                            0, '启用 AI 智能助手（关闭后隐藏浮窗且接口拒绝）'),
  ('ai',     'ai_protocol',                'chat_completions',                                                0, '接口协议：chat_completions | responses'),
  ('ai',     'ai_base_url',                'https://dashscope.aliyuncs.com/compatible-mode/v1',               0, 'OpenAI 兼容网关 Base URL'),
  ('ai',     'ai_model',                   'qwen-plus',                                                       0, '默认推理模型名称'),
  ('ai',     'ai_timeout_ms',              '30000',                                                           0, '请求超时时间（毫秒）'),
  ('ai',     'ai_api_key',                 '',                                                                1, 'AI API Key（AES-256-GCM加密存储，数据库优先，回退LLM_API_KEY）'),

  -- Tab 3: 系统参数
  ('params', 'inventory_warning_threshold', '50',                                                             0, '库存预警阈值（可用库存 <= 该值触发低库存高亮与看板预警）')
ON DUPLICATE KEY UPDATE
  `group_key` = VALUES(`group_key`),
  `description` = VALUES(`description`);
