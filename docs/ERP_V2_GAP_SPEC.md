# 智能 ERP · V2 查缺补漏与企业级功能完善规格书

> 基于 V1（Petoi ERP 1:1 复刻版）增量演进，采用 Flyway `V3__erp_v2_enhancements.sql` 与 `V4__erp_v2_seed.sql` 增量迁移，**严禁破坏 V1 已有 22 张表结构与 56 个接口兼容性**。
> 所有新增前端页面均须严格遵守 `ERP_MASTER_SPEC.md` 中的**桌面端现代 SaaS 深色侧边栏 6 项交互**与**移动端 6 项适配规范**（复用 `@/components/mobile`）。

---

## 模块一：仓储与生产闭环补全

### 1.1 仓库调拨 `/transfers`（权限：`transfer:list/create/confirm/cancel`）
- **数据表**：`warehouse_transfers`（id, transfer_no `TRF+时间戳`, from_warehouse_id, to_warehouse_id, status `DRAFT/COMPLETED/CANCELLED`, remark, operator_id, confirmed_at, created_at）+ `warehouse_transfer_items`（id, transfer_id, product_id, qty DECIMAL(14,3)）。
- **业务规则**：
  - 源仓与目标仓不能相同；草稿不改库存。
  - 确认调拨在同一数据库事务内加行锁校验源仓 `available_stock >= qty`，扣减源仓 `total_stock`、增加目标仓 `total_stock`，分别写入源仓 `-qty` 与目标仓 `+qty` 两条 `TRANSFER` 库存流水。
  - 数据权限：普通用户须同时拥有源仓与目标仓访问权限（超管不限）。

### 1.2 库存盘点与损溢调整 `/stocktakes`（权限：`stocktake:list/create/audit/cancel`）
- **数据表**：`stocktakes`（id, stocktake_no `STK+时间戳`, warehouse_id, status `DRAFT/AUDITED/CANCELLED`, remark, operator_id, audited_by, audited_at, created_at）+ `stocktake_items`（id, stocktake_id, product_id, book_qty, actual_qty, diff_qty）。
- **业务规则**：
  - 新建盘点单选定仓库后可一键载入该仓在库商品及当前账面 `total_stock`，录入 `actual_qty`，自动计算 `diff_qty = actual_qty - book_qty`。
  - 审核过账（`AUDITED`）在同一事务内按 `diff_qty` 调整 `total_stock`（需校验调整后 `total_stock >= locked_stock`），写入 `ADJUST`（扩展 `inventory_logs.biz_type` 枚举增加 `ADJUST` 和 `PURCHASE_RETURN`）库存流水。

### 1.3 生产拆卸 `/disassembly`（权限：`disassemble:list/create`）
- **数据表**：`disassembly_orders`（id, order_no `DSM+时间戳`, warehouse_id, finished_product_id, qty, status `COMPLETED`, remark, operator_id, created_at）+ `disassembly_order_items`（id, order_id, part_product_id, qty）。
- **业务规则**：
  - 选择成品与拆卸数量后调预览接口展开 BOM 退回零件明细；提交时在同一事务内校验并扣减成品可用库存，按 BOM 增加对应零件 `total_stock`，写入 `DISASSEMBLE` 流水。

---

## 模块二：往来档案与商品主数据增强

### 2.1 供应商管理 `/suppliers`（权限：`supplier:list/add/edit/remove`）
- **数据表**：`suppliers`（id, code 唯一, name, contact_name, phone, email, address, payment_terms 账期/结算方式, status 1启用/0禁用, remark, created_at, updated_at）。
- **关联**：`purchase_orders` 新增可选列 `supplier_id`（保留 `supplier_name` 兼容 V1 文本）；新建采购单支持从供应商下拉选择并自动填充名称。有未取消采购单引用的供应商禁止删除。

### 2.2 客户管理 `/customers`（权限：`customer:list/add/edit/remove`）
- **数据表**：`customers`（id, code 唯一, name, level 客户等级 `NORMAL/VIP/WHOLESALE`, contact_name, phone, email, shipping_address, payment_terms, status, remark, created_at, updated_at）。
- **关联**：`sales_orders` 新增可选列 `customer_id`（保留 `customer_name` 兼容 V1）；新建销售单支持从客户下拉选择。有未取消销售单引用的客户禁止删除。

### 2.3 商品增强（分类 + 单品安全库存 + Excel 批量导入/导出）
- **数据表**：`product_categories`（id, parent_id, name, sort_order, created_at）；`products` 表新增可选列 `category_id` 与 `low_stock_threshold`（DECIMAL(14,3) NULL，留空时回退全局系统参数 `low_stock_threshold` 默认 50）。
- **接口与页面**：商品管理页支持按分类筛选、维护分类、设置单品预警阈值、以及 EasyExcel 批量导入模板下载、Excel 批量导入与导出（新增权限 `product:import`、`product:export`、`product:category`）。

---

## 模块三：采购退货与单据物流/打印

### 3.1 采购退货 `/purchase-returns`（权限：`purchase-return:list/create`）
- **数据表**：`purchase_returns`（id, return_no `PRET-+时间戳`, purchase_order_id, warehouse_id, supplier_name, total_amount, status `COMPLETED`, remark, operator_id, created_at）+ `purchase_return_items`（id, purchase_return_id, product_id, qty, unit_price, subtotal）。
- **业务规则**：仅 `INBOUND`（已入库）采购单可退；后端按历史采购退货累计严禁超退，并校验仓库可用库存充足；确认退货在同一事务内扣减 `total_stock` 并写入负向 `PURCHASE_RETURN` 库存流水，同步冲减对应应付账款。

### 3.2 物流信息与单据打印
- `sales_orders` 新增可选字段 `carrier`（快递/物流公司）、`tracking_no`（物流单号），确认发货时支持填写并在详情/列表展示。
- 前端为采购单、销售单、组装单提供整洁的打印预览视图（`@media print` 样式，支持浏览器一键打印/另存 PDF）。

---

## 模块四：简易财务对账（AR/AP）与经营报表

### 4.1 应收应付管理 `/finance/receivables`、`/finance/payables`（权限：`finance:ar:list/pay`、`finance:ap:list/pay`）
- **数据表**：
  - `finance_bills`（id, bill_no `AR-/AP-+时间戳`, bill_type `RECEIVABLE/PAYABLE`, ref_order_type `SALE/PURCHASE`, ref_order_id, ref_order_no, counterparty_name, total_amount, paid_amount, status `UNPAID/PARTIAL/PAID`, due_date, remark, created_at, updated_at）
  - `finance_payments`（id, bill_id, amount, payment_method `BANK/ALIPAY/WECHAT/CASH/OTHER`, paid_at, remark, operator_id, created_at）
- **业务规则**：
  - 采购确认入库自动生成/更新 `PAYABLE` 应付单；销售确认发货（或付款）自动生成/同步 `RECEIVABLE` 应收单；支持分笔登记收款/付款并校验不超应收/应付余额，支持对账单 Excel 导出。

### 4.2 经营与毛利报表 `/reports`（权限：`report:view`、`report:export`）
- **接口与页面**：
  - 进销存汇总月报（按商品统计期初/本期入库/本期出库/期末库存）。
  - 销售毛利分析（按商品/按客户/按月份统计销售额、参考采购成本、估算毛利与毛利率，配 ECharts 柱状/折线图 + Excel 导出）。
  - **数据看板 `/dashboard` 增强**：增加「本月销售额与估算毛利」「待办单据提醒（草稿采购单/待发货销售单/未结应收应付）」「热销商品 Top5」以及「低库存商品列表（一键跳采购补货）」。

---

## 模块五：个人改密、操作审计日志与站内消息通知

### 5.1 个人修改密码
- 新增 `POST /api/v1/auth/change-password`（校验原密码 + 新密码 ≥ 6 位），前端集成进个人菜单「安全设置」弹窗（Tab 1 修改密码 / Tab 2 两步验证 2FA）。

### 5.2 操作审计日志 `/system/audit-logs`（权限：`system:audit:list`）
- **数据表**：`audit_logs`（id, user_id, username, module, action, target_id, summary, request_method, request_path, ip_address, status_code, created_at）。
- 通过 Spring AOP 注解 `@AuditLog` 自动记录登录、登出、所有写操作单据过账、权限/用户/系统设置变更；支持按模块、操作人、时间范围分页检索。

### 5.3 站内消息通知中心
- **数据表**：`notifications`（id, user_id NULL表示全体或指定用户, type `LOW_STOCK/ORDER_TODO/SYSTEM`, title, content, link_path, is_read, created_at）。
- 顶部栏增加通知铃铛与未读数角标，点击展开通知面板（支持单条已读、全部已读、点击跳转对应业务页）；库存变动触发低库存预警时自动生成通知。
