# 智能 ERP 功能实现映射清单

> 核对时点：2026-12-28 23:28（北京时间，UTC+8）
> 路由来源：`F:\ERP\frontend\src\router\modules.ts`（28 条页面路由），登录与 AI 另由 `router/index.ts` 注册。
> 状态用语：
> - **已落地**：对应页面文件与后端映射在源码中存在。
> - **未验收**：尚未经过 Phase 6 端到端验收。下文「已落地」均附带「未验收」，除非另有说明。
> - **契约就绪**：只在契约/规格中定义。本次核对时，PMP 后端 45 个映射与 PMP 前端页面均已在源码中出现，因此 PMP 不再标为「仅契约」。

前端路径均相对 `F:\ERP\frontend\src\`。

---

## 第一篇：V1 进销存核心

| 功能 | 菜单路由 | 前端页面 | 核心接口 | 关联表 | 状态 |
|---|---|---|---|---|---|
| 登录与站点品牌 | `/login` | `views/login/index.vue` | `GET /api/v1/settings/public`；`POST /api/v1/auth/login`；`POST /api/v1/auth/2fa/verify` | `sys_users`、`system_settings` | 已落地，未验收 |
| 当前用户与退出 | 登录后全局 | `stores/auth.ts` | `GET /api/v1/auth/me`；`POST /api/v1/auth/logout` | `sys_users`、`sys_roles`、`sys_menus`、`sys_user_warehouses` | 已落地，未验收 |
| 个人 2FA | 右上角用户菜单 | `components/auth/SecuritySettingsDialog.vue`、`components/auth/OtpInput.vue` | `GET /api/v1/auth/2fa/status`；`POST /api/v1/auth/2fa/setup`；`POST /api/v1/auth/2fa/enable`；`POST /api/v1/auth/2fa/disable` | `sys_users` | 已落地，未验收 |
| 数据看板 | `/dashboard` | `views/dashboard/index.vue` | `GET /api/v1/dashboard/summary` | `sales_orders`、`inventories`、`products`、`system_settings` | 已落地，未验收 |
| AI 助手 | `/ai` + 右下角抽屉 | `views/ai/index.vue`、`components/ai/AiAssistantDrawer.vue`、`AiChatPanel.vue`、`AiConfirmCardGroup.vue`、`AiSessionList.vue` | `GET/POST /api/v1/ai/sessions`；`PATCH/DELETE /api/v1/ai/sessions/{sessionId}`；`GET /api/v1/ai/sessions/{sessionId}/messages`；`POST /api/v1/ai/sessions/{sessionId}/chat`；`PATCH /api/v1/ai/cards/{cardId}`；`POST /api/v1/ai/cards/{cardId}/confirm`；`POST /api/v1/ai/messages/{messageId}/confirm-all`；`POST /api/v1/ai/cards/{cardId}/cancel` | `ai_sessions`、`ai_messages`、`ai_action_cards` | 已落地，未验收 |
| 采购管理 | `/purchase` | `views/PurchaseManagement.vue` | `GET /api/v1/purchases`；`GET /api/v1/purchases/{id}`；`POST /api/v1/purchases`；`PUT /api/v1/purchases/{id}`；`POST /api/v1/purchases/{id}/inbound`；`POST /api/v1/purchases/{id}/cancel` | `purchase_orders`、`purchase_order_items`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 库存看板 | `/inventory` | `views/InventoryBoard.vue` | `GET /api/v1/inventory`；`GET /api/v1/inventory/export` | `inventories`、`products`、`warehouses` | 已落地，未验收 |
| 库存流水 | `/inventory/logs` | `views/InventoryLogs.vue` | `GET /api/v1/inventory/logs` | `inventory_logs` | 已落地，未验收 |
| 生产组装 | `/assembly` | `views/AssemblyManagement.vue` | `GET /api/v1/assemble`；`POST /api/v1/assemble/preview`；`POST /api/v1/assemble` | `assembly_orders`、`assembly_order_items`、`product_boms`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 销售管理 | `/sales` | `views/SalesManagement.vue` | `GET /api/v1/sales`；`GET /api/v1/sales/{id}`；`POST /api/v1/sales`；`POST /api/v1/sales/{id}/pay`；`POST /api/v1/sales/{id}/ship`；`POST /api/v1/sales/{id}/cancel`；`GET /api/v1/sales/export` | `sales_orders`、`sales_order_items`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 销售退货 | `/returns` | `views/ReturnManagement.vue` | `GET /api/v1/returns`；`GET /api/v1/returns/eligible-sales`；`POST /api/v1/returns` | `return_orders`、`return_order_items`、`sales_orders`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 商品与 BOM | `/products` | `views/ProductManagement.vue` | `GET/POST /api/v1/products`；`PUT/DELETE /api/v1/products/{id}`；`POST /api/v1/files/upload`；`GET/PUT /api/v1/products/{id}/bom` | `products`、`product_boms` | 已落地，未验收。BOM 整体替换用于避免列表零件数与明细不一致 |
| 仓库管理 | `/warehouses` | `views/WarehouseManagement.vue` | `GET /api/v1/warehouses`；`GET /api/v1/warehouses/options`；`POST /api/v1/warehouses`；`PUT/DELETE /api/v1/warehouses/{id}` | `warehouses` | 已落地，未验收 |
| 用户管理 | `/system/users` | `views/system/UserManagement.vue` | `GET/POST /api/v1/system/users`；`PUT /api/v1/system/users/{id}`；`PUT /api/v1/system/users/{id}/assign`；`POST /api/v1/system/users/{id}/reset-password`；`POST /api/v1/system/users/{id}/disable-2fa`；`DELETE /api/v1/system/users/{id}` | `sys_users`、`sys_user_warehouses`、`sys_roles` | 已落地，未验收 |
| 角色管理 | `/system/roles` | `views/system/RoleManagement.vue` | `GET/POST /api/v1/system/roles`；`PUT/DELETE /api/v1/system/roles/{id}`；`GET/PUT /api/v1/system/roles/{id}/menus` | `sys_roles`、`sys_role_menus`、`sys_menus` | 已落地，未验收 |
| 菜单管理 | `/system/menus` | `views/system/MenuManagement.vue` | `GET/POST /api/v1/system/menus`；`PUT/DELETE /api/v1/system/menus/{id}` | `sys_menus` | 已落地，未验收 |
| 系统设置 | `/system/settings` | `views/system/SystemSettings.vue` | `GET /api/v1/system/settings`；`PUT /api/v1/system/settings/site`；`PUT /api/v1/system/settings/ai`；`POST /api/v1/system/settings/ai/models`；`PUT /api/v1/system/settings/params` | `system_settings` | 已落地，未验收 |

---

## 第二篇：V2 企业级增强

| 功能 | 菜单路由 | 前端页面 | 核心接口 | 关联表 | 状态 |
|---|---|---|---|---|---|
| 仓库调拨 | `/transfers` | `views/TransferManagement.vue` | `GET /api/v1/transfers`；`GET /api/v1/transfers/{id}`；`POST /api/v1/transfers`；`POST /api/v1/transfers/{id}/confirm`；`POST /api/v1/transfers/{id}/cancel` | `warehouse_transfers`、`warehouse_transfer_items`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 库存盘点 | `/stocktakes` | `views/StocktakeManagement.vue` | `GET /api/v1/stocktakes`；`GET /api/v1/stocktakes/{id}`；`GET /api/v1/stocktakes/warehouse-items`；`POST /api/v1/stocktakes`；`POST /api/v1/stocktakes/{id}/audit`；`POST /api/v1/stocktakes/{id}/cancel` | `stocktakes`、`stocktake_items`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 生产拆卸 | `/disassembly` | `views/DisassemblyManagement.vue` | `GET /api/v1/disassembly`；`POST /api/v1/disassembly/preview`；`POST /api/v1/disassembly` | `disassembly_orders`、`disassembly_order_items`、`product_boms`、`inventories`、`inventory_logs` | 已落地，未验收 |
| 供应商 | `/suppliers` | `views/SupplierManagement.vue` | `GET /api/v1/suppliers`；`GET /api/v1/suppliers/options`；`POST /api/v1/suppliers`；`PUT/DELETE /api/v1/suppliers/{id}` | `suppliers`、`purchase_orders` | 已落地，未验收 |
| 客户 | `/customers` | `views/CustomerManagement.vue` | `GET /api/v1/customers`；`GET /api/v1/customers/options`；`POST /api/v1/customers`；`PUT/DELETE /api/v1/customers/{id}` | `customers`、`sales_orders` | 已落地，未验收 |
| 商品分类、导入导出 | `/products`（增强） | `views/ProductManagement.vue` | `GET /api/v1/product-categories/tree`；`POST /api/v1/product-categories`；`PUT/DELETE /api/v1/product-categories/{id}`；`GET /api/v1/products/import-template`；`POST /api/v1/products/import`；`GET /api/v1/products/export` | `product_categories`、`products` | 已落地，未验收 |
| 采购退货 | `/purchase-returns` | `views/PurchaseReturnManagement.vue` | `GET /api/v1/purchase-returns`；`GET /api/v1/purchase-returns/returnable/{purchaseOrderId}`；`POST /api/v1/purchase-returns` | `purchase_returns`、`purchase_return_items`、`purchase_orders`、`inventories`、`inventory_logs`、`finance_bills` | 已落地，未验收 |
| 销售物流单号 | `/sales`（增强） | `views/SalesManagement.vue` | 发货 `POST /api/v1/sales/{id}/ship` 支持可选 `carrier`、`trackingNo`（契约兼容增强，不另计新增接口） | `sales_orders` | 页面含 `trackingNo`，未验收 |
| 单据打印 | 采购 / 销售 / 组装 | `utils/print.ts`，上述三页引用打印 | 浏览器打印，无独立后端接口 | 对应单据表 | 已落地，未验收 |
| 应收账款 | `/finance/receivables` | `views/finance/ReceivablesManagement.vue` | `GET /api/v1/finance/bills`；`GET /api/v1/finance/bills/{id}`；`POST /api/v1/finance/bills/{id}/payments`；`GET /api/v1/finance/bills/export` | `finance_bills`、`finance_payments` | 已落地，未验收 |
| 应付账款 | `/finance/payables` | `views/finance/PayablesManagement.vue` | 同上，按 `bill_type` 区分应收/应付 | `finance_bills`、`finance_payments` | 已落地，未验收 |
| 经营与毛利报表 | `/reports` | `views/ReportsManagement.vue` | `GET /api/v1/reports/inventory-summary`；`GET /api/v1/reports/gross-profit`；`GET /api/v1/reports/export` | `inventory_logs`、`sales_orders`、`products` 等 | 已落地，未验收 |
| 看板增强 | `/dashboard` | `views/dashboard/index.vue` | `GET /api/v1/dashboard/v2-overview` | 多业务表汇总 | 已落地，未验收 |
| 个人改密 | 安全设置弹窗 | `components/auth/SecuritySettingsDialog.vue` | `POST /api/v1/auth/change-password` | `sys_users` | 已落地，未验收 |
| 操作审计日志 | `/system/audit-logs` | `views/system/AuditLogManagement.vue` | `GET /api/v1/system/audit-logs` | `audit_logs` | 已落地，未验收 |
| 站内通知 | 顶部栏铃铛 | `components/layout/NotificationCenter.vue` | `GET /api/v1/notifications`；`GET /api/v1/notifications/unread-count`；`POST /api/v1/notifications/{id}/read`；`POST /api/v1/notifications/read-all` | `notifications` | 已落地，未验收 |

---

## 第三篇：PMP 项目管理

路由均已在 `modules.ts` 注册。页面实现文件：

| 路由 | 路由登记组件 | 实际实现 |
|---|---|---|
| `/pmp/projects` | `views/pmp/ProjectPortfolio.vue` | 同文件，约 42 KB，含干系人矩阵组件 |
| `/pmp/tasks` | `views/pmp/TaskWorkspace.vue` | 同文件，约 41 KB，引用 `components/pmp/TaskGanttChart.vue` |
| `/pmp/evm` | `views/pmp/EvmDashboard.vue` | 包装组件，渲染 `views/pmp/EvmMonitor.vue` |
| `/pmp/raid` | `views/pmp/RaidWorkspace.vue` | 包装组件，渲染 `views/pmp/RaidControl.vue`，引用 `components/pmp/RiskHeatMatrix.vue` |
| `/pmp/lessons` | `views/pmp/LessonsLearned.vue` | 同文件，约 18 KB |

前端 API 封装：`src/api/pmp.ts`。后端：`/api/v1/pmp` 下 5 个 Controller，45 个映射。状态：**源码已落地，未验收**。

### 3.1 按功能页映射

| 功能 | 路由 | 页面 | 核心接口 | 关联表 | 状态 |
|---|---|---|---|---|---|
| 项目组合与立项 | `/pmp/projects` | `ProjectPortfolio.vue` | `GET/POST /api/v1/pmp/projects`；`GET/PUT/DELETE /api/v1/pmp/projects/{id}` | `pmp_projects`、`customers`、`users` | 已落地，未验收 |
| 干系人登记册与权力/利益矩阵 | 项目详情内 | `ProjectPortfolio.vue`、`components/pmp/StakeholderMatrix.vue` | `GET/POST /api/v1/pmp/projects/{projectId}/stakeholders`；`PUT/DELETE /api/v1/pmp/stakeholders/{id}` | `pmp_stakeholders` | 已落地，未验收 |
| 项目关联 ERP 单据 | 项目详情内 | `ProjectPortfolio.vue` | `GET/POST /api/v1/pmp/projects/{projectId}/erp-links`；`DELETE /api/v1/pmp/erp-links/{id}` | `pmp_erp_links`、采购/组装/销售单 | 已落地，未验收 |
| WBS / 看板 / 甘特 / CPM / 工时 | `/pmp/tasks` | `TaskWorkspace.vue`、`TaskGanttChart.vue` | `GET/POST /api/v1/pmp/projects/{projectId}/tasks`；`PUT/DELETE /api/v1/pmp/tasks/{id}`；`PATCH /api/v1/pmp/tasks/{id}/status`；`POST /api/v1/pmp/projects/{projectId}/dependencies`；`DELETE /api/v1/pmp/dependencies/{id}`；`GET /api/v1/pmp/projects/{projectId}/cpm`；`GET /api/v1/pmp/projects/{projectId}/timesheets`；`POST /api/v1/pmp/tasks/{taskId}/timesheets`；`DELETE /api/v1/pmp/timesheets/{id}` | `pmp_tasks`、`pmp_task_dependencies`、`pmp_timesheets` | 已落地，未验收 |
| 挣值与成本 | `/pmp/evm` | `EvmDashboard.vue` → `EvmMonitor.vue` | `GET /api/v1/pmp/projects/{projectId}/evm`；`POST /api/v1/pmp/projects/{projectId}/evm/snapshot`；`GET/POST /api/v1/pmp/projects/{projectId}/costs`；`DELETE /api/v1/pmp/costs/{id}` | `pmp_cost_entries`、`pmp_evm_snapshots`、`pmp_tasks`、`pmp_timesheets`、`pmp_erp_links` | 已落地，未验收 |
| 风险登记册与 5×5 矩阵 | `/pmp/raid` | `RaidWorkspace.vue` → `RaidControl.vue`、`RiskHeatMatrix.vue` | `GET/POST /api/v1/pmp/projects/{projectId}/risks`；`GET /api/v1/pmp/projects/{projectId}/risks/matrix`；`PUT/DELETE /api/v1/pmp/risks/{id}` | `pmp_risks` | 已落地，未验收 |
| 问题日志 | `/pmp/raid` | 同上 | `GET/POST /api/v1/pmp/projects/{projectId}/issues`；`PUT/DELETE /api/v1/pmp/issues/{id}` | `pmp_issues` | 已落地，未验收 |
| CCB 变更 | `/pmp/raid` | 同上 | `GET/POST /api/v1/pmp/projects/{projectId}/changes`；`PUT /api/v1/pmp/changes/{id}`；`POST /api/v1/pmp/changes/{id}/review` | `pmp_change_requests`、`pmp_projects.budget_bac` | 已落地，未验收 |
| 经验教训库 | `/pmp/lessons` | `LessonsLearned.vue` | `GET/POST /api/v1/pmp/lessons`；`PUT/DELETE /api/v1/pmp/lessons/{id}` | `pmp_lessons_learned` | 已落地，未验收 |

### 3.2 十大知识领域对照

| 知识领域 | 系统落点 | 页面 / 接口 | 表 | 状态 |
|---|---|---|---|---|
| 整合管理 | 项目章程、范围说明书、阶段、变更控制 | `/pmp/projects`、`/pmp/raid`；项目 CRUD、变更审批 | `pmp_projects`、`pmp_change_requests` | 已落地，未验收 |
| 范围管理 | WBS 编码与多级任务树 | `/pmp/tasks`；任务接口 | `pmp_tasks` | 已落地，未验收 |
| 进度管理 | 依赖、CPM、甘特、看板状态 | `/pmp/tasks`；`GET .../cpm`、依赖、状态 PATCH | `pmp_tasks`、`pmp_task_dependencies` | 已落地，未验收 |
| 成本管理 | BAC、成本明细、EVM | `/pmp/evm`；evm / costs / snapshot | `pmp_cost_entries`、`pmp_evm_snapshots`、`pmp_projects` | 已落地，未验收 |
| 质量管理 | 规格将问题日志归入风险/质量/整合；问题严重级别与根因 | `/pmp/raid` 问题日志 | `pmp_issues` | 已落地，未验收。没有单独的质量检查表 |
| 资源管理 | 任务负责人、工时与费率 | `/pmp/tasks` 工时接口 | `pmp_timesheets`、`pmp_tasks.assignee_id` | 已落地，未验收 |
| 沟通管理 | 干系人沟通计划；站内通知属于 ERP V2，不是 PMP 专表 | 干系人接口 | `pmp_stakeholders.communication_plan` | 已落地，未验收 |
| 风险管理 | 风险登记册、应对策略、5×5 矩阵 | `/pmp/raid` | `pmp_risks` | 已落地，未验收 |
| 采购管理 | 项目关联 ERP 采购单，采购金额可计入 AC（规格描述） | erp-links；成本明细可带 `ref_order_no` | `pmp_erp_links`、`pmp_cost_entries`、`purchase_orders` | 已落地，未验收。AC 自动汇总规则未在本次做接口实测 |
| 干系人管理 | 权力/利益四象限、参与程度 | `StakeholderMatrix.vue` | `pmp_stakeholders` | 已落地，未验收 |

### 3.3 五大过程组对照

| 过程组 | 系统落点 | 页面 | 主要表 | 状态 |
|---|---|---|---|---|
| 启动 | 立项、章程、发起人、干系人识别、`phase = INITIATING` | `/pmp/projects` | `pmp_projects`、`pmp_stakeholders` | 已落地，未验收 |
| 规划 | 范围说明书、WBS、依赖、计划价值、风险识别与应对 | `/pmp/projects`、`/pmp/tasks`、`/pmp/raid` | `pmp_tasks`、`pmp_task_dependencies`、`pmp_risks` | 已落地，未验收 |
| 执行 | 任务执行、工时填报、关联采购/组装、`phase = EXECUTING` | `/pmp/tasks`、`/pmp/projects` | `pmp_timesheets`、`pmp_erp_links` | 已落地，未验收 |
| 监控 | EVM（PV/EV/AC/SPI/CPI）、风险与问题跟踪、CCB 审批、健康灯 | `/pmp/evm`、`/pmp/raid` | `pmp_evm_snapshots`、`pmp_cost_entries`、`pmp_issues`、`pmp_change_requests` | 已落地，未验收 |
| 收尾 | 经验教训沉淀为组织过程资产，`phase = CLOSING/CLOSED` | `/pmp/lessons` | `pmp_lessons_learned` | 已落地，未验收 |

项目阶段枚举以规格为准：`INITIATING` / `PLANNING` / `EXECUTING` / `MONITORING` / `CLOSING` / `CLOSED` / `ON_HOLD`。

---

## 四、前端路由数量

`modules.ts` 中的 28 条页面路由：

- V1：`/dashboard`、`/inventory`、`/inventory/logs`、`/assembly`、`/purchase`、`/sales`、`/returns`、`/products`、`/warehouses`、`/system/users`、`/system/roles`、`/system/menus`、`/system/settings`（13）
- V2：`/transfers`、`/stocktakes`、`/disassembly`、`/purchase-returns`、`/suppliers`、`/customers`、`/system/audit-logs`、`/finance/receivables`、`/finance/payables`、`/reports`（10）
- PMP：`/pmp/projects`、`/pmp/tasks`、`/pmp/evm`、`/pmp/raid`、`/pmp/lessons`（5）

另有 `/login`、`/ai`，以及 403/404 错误页，不计入这 28 条。
