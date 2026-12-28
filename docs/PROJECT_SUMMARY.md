# 智能 ERP 项目全景摘要

> 核对时点：2026-12-28 23:28（北京时间，UTC+8）
> 范围：`F:\ERP` 源码、迁移脚本、运行日志，以及 `/workspace/smart-erp-analysis/` 规格与契约。
> 状态口径：区分「规格/契约规划」「源码已落地」「运行态观察」「Phase 6 验收」。本文不把尚未验收的实现写成验收完成。

---

## 一、项目定位与目标

智能 ERP 在用户 Windows 本机 `F:\ERP` 交付，目标分三层：

1. **V1**：Petoi ERP 的功能 1:1 复刻（认证与 2FA、看板、AI 助手、采购、库存与流水、组装、销售、退货、商品与 BOM、仓库、用户/角色/菜单、系统设置），界面改为现代 SaaS 侧边栏，并满足移动端 6 项适配。
2. **V2**：企业级增强，包括调拨、盘点、拆卸、供应商/客户、商品分类与导入导出、采购退货、物流与打印、应收应付、经营报表、改密、审计、站内通知。
3. **PMP**：把 PMI 五大过程组与十大知识领域落到项目管理模块，并与 ERP 采购、组装、销售单据关联。

---

## 二、技术栈选型

| 层次 | 选型 | 核对来源 |
|---|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、Maven、MyBatis-Plus 3.5.9、Flyway、Spring Security、JJWT 0.12.6、EasyExcel 4.0.3、ZXing 3.5.3、Springdoc 2.6.0 | `backend/pom.xml` |
| 数据库 | MySQL 8.0.36，库名 `smart_erp`，utf8mb4 | `D:\MySQL\bin\mysql.exe --version`、数据源配置、Flyway 日志 |
| 前端 | Vue 3、TypeScript、Vite、Pinia、Vue Router、Tailwind CSS 3、Element Plus、ECharts、Lucide、Axios、marked、DOMPurify、qrcode | `frontend/package.json` |
| 本机运行库 | Node v18.20.8、npm 10.8.2 | 本机命令 |
| 持久化 | 无 Redis 依赖 | `pom.xml` 无 redis |

---

## 三、系统模块架构

```mermaid
flowchart TB
  subgraph FE["前端 frontend（Vue 3 + Vite）"]
    Login["登录 /login<br/>站点品牌 + 2FA"]
    Layout["AppLayout<br/>深色侧边栏 6 项交互<br/>通知铃铛 NotificationCenter"]
    Mobile["移动端适配层 components/mobile<br/>抽屉 / 筛选弹层 / 卡片列表 / 底部操作 / 全屏弹窗"]
    V1P["V1 页面<br/>看板 采购 库存 流水 组装 销售 退货<br/>商品 BOM 仓库 用户 角色 菜单 设置 AI"]
    V2P["V2 页面<br/>调拨 盘点 拆卸 采购退货 供应商 客户<br/>应收 应付 报表 审计日志"]
    PMPP["PMP 页面 /pmp/*<br/>组合立项 任务 挣值 RAID 经验库"]
  end

  subgraph BE["后端 backend（Spring Boot 3.3.5，当前运行端口 18080）"]
    Sec["安全过滤<br/>JwtAuthFilter + SecurityConfig<br/>RBAC 权限码 + 仓库数据范围"]
    Crypto["CryptoService<br/>AES-256-GCM"]
    Totp["TotpService<br/>RFC 6238 TOTP"]
    Audit["AuditLogAspect<br/>@AuditLog"]
    Lock["InventoryService<br/>FOR UPDATE 行锁"]
    V1C["V1 业务接口"]
    V2C["V2 增强接口"]
    PMPC["PMP 接口 /api/v1/pmp<br/>5 个 Controller / 45 个映射"]
  end

  subgraph DB["MySQL 8 · smart_erp · 127.0.0.1:3308"]
    FW["Flyway V1–V6"]
    T1["V1 22 表"]
    T2["V2 15 表"]
    T3["PMP 12 表"]
  end

  Login --> Sec
  Layout --> V1P
  Layout --> V2P
  Layout --> PMPP
  Mobile -.-> V1P
  Mobile -.-> V2P
  Mobile -.-> PMPP
  V1P --> Sec
  V2P --> Sec
  PMPP --> Sec
  Sec --> V1C
  Sec --> V2C
  Sec --> PMPC
  V1C --> Lock
  V2C --> Lock
  V1C --> Crypto
  Sec --> Totp
  V1C --> Audit
  V2C --> Audit
  PMPC --> Audit
  V1C --> T1
  V2C --> T2
  PMPC --> T3
  FW --> T1
  FW --> T2
  FW --> T3
```

访问链路（核对时的实际进程）：浏览器 → `127.0.0.1:5173`（`scripts/preview-server.cjs` 托管 `frontend/dist`）→ `/api` 与 `/uploads` 代理到 `127.0.0.1:18080` → MySQL `127.0.0.1:3308`。

---

## 四、数据库表全景（49 张业务表）

统计口径：各脚本中的 `CREATE TABLE`。运行库另有 Flyway 自己的 `flyway_schema_history`，不计入 49。

### 4.1 V1：22 张（`database/schema.mysql.sql` = `db/migration/V1__init_schema.sql`）

| 表名 | 用途（表注释） |
|---|---|
| `sys_roles` | 系统角色表 |
| `sys_menus` | RBAC 菜单与按钮权限树 |
| `sys_role_menus` | 角色-菜单权限关联表 |
| `sys_users` | 系统用户表 |
| `warehouses` | 仓库节点表 |
| `sys_user_warehouses` | 用户可访问仓库范围表 |
| `products` | 商品主数据表 |
| `product_boms` | 成品 BOM 物料清单表 |
| `inventories` | 实时库存表（可用库存 = total_stock − locked_stock） |
| `inventory_logs` | 库存流水账本表（Append-Only） |
| `purchase_orders` | 采购订单主表 |
| `purchase_order_items` | 采购订单明细表 |
| `assembly_orders` | 生产组装单主表 |
| `assembly_order_items` | 生产组装零件消耗快照表 |
| `sales_orders` | 销售订单主表 |
| `sales_order_items` | 销售订单明细表 |
| `return_orders` | 销售退货单主表 |
| `return_order_items` | 销售退货明细表 |
| `system_settings` | 系统设置键值表 |
| `ai_sessions` | AI 助手会话表 |
| `ai_messages` | AI 助手消息表 |
| `ai_action_cards` | AI 写操作确认卡片表 |

种子：`database/seed.sql` = `V2__seed_data.sql`。

### 4.2 V2：15 张（`V3__erp_v2_enhancements.sql`）

| 表名 | 用途（表注释） |
|---|---|
| `product_categories` | 商品分类表 |
| `suppliers` | 供应商档案表 |
| `customers` | 客户档案表 |
| `warehouse_transfers` | 仓库调拨单主表 |
| `warehouse_transfer_items` | 仓库调拨单明细表 |
| `stocktakes` | 库存盘点单主表 |
| `stocktake_items` | 库存盘点单明细表 |
| `disassembly_orders` | 生产拆卸单主表 |
| `disassembly_order_items` | 生产拆卸退回零件明细表 |
| `purchase_returns` | 采购退货单主表 |
| `purchase_return_items` | 采购退货单明细表 |
| `finance_bills` | 财务应收应付账款表（AR/AP） |
| `finance_payments` | 财务收付款核销流水表 |
| `audit_logs` | 系统操作审计日志表 |
| `notifications` | 站内消息通知表 |

种子与权限：`V4__erp_v2_seed.sql`。

### 4.3 PMP：12 张（`V5__pmp_project_management.sql`）

| 表名 | 用途（表注释） |
|---|---|
| `pmp_projects` | PMP 项目立项与组合主表 |
| `pmp_stakeholders` | PMP 项目干系人登记册 |
| `pmp_erp_links` | PMP 项目与 ERP 业务单据关联表 |
| `pmp_tasks` | PMP 项目 WBS 任务与里程碑表 |
| `pmp_task_dependencies` | PMP 任务依赖关系表 |
| `pmp_timesheets` | PMP 项目工时日志表 |
| `pmp_cost_entries` | PMP 项目实际成本明细表 |
| `pmp_evm_snapshots` | PMP 挣值管理（EVM）周期快照表 |
| `pmp_risks` | PMP 项目风险登记册 |
| `pmp_issues` | PMP 项目问题日志表 |
| `pmp_change_requests` | PMP 变更控制委员会（CCB）变更请求表 |
| `pmp_lessons_learned` | PMP 项目复盘与经验教训库（OPA） |

种子与权限：`V6__pmp_seed.sql`。

### 4.4 运行库

23:28，`F:\ERP\mysql-data\smart_erp` 下 50 个 `.ibd`，名称覆盖上述 49 张表，外加 `flyway_schema_history`。启动日志：校验 6 个迁移，应用 4 个迁移后版本为 **v6**。

---

## 五、REST API 全景统计

| 范围 | 契约口径 | 后端源码实况（方法级映射） |
|---|---|---|
| V1 | `api-contract.md` 去重 **76** | 含在总计中。V1 阶段记录为 76/76 |
| V2 | 新增 **48**。文件内去重「方法+路径」为 51，多出的 3 个是 V1 接口兼容增强：`GET /api/v1/products`、`POST /api/v1/sales/{id}/ship`、`POST /api/v1/purchases/{id}/inbound` | 与 48 个新增相对应 |
| PMP | `api-contract-pmp.md` **45** | 5 个控制器共 45：`PmpProjectController` 12、`PmpTaskController` 11、`PmpEvmController` 5、`PmpRaidController` 13、`PmpLessonController` 4 |
| 合计 | **76 + 48 + 45 = 169** | **25 个 Controller，169 个映射** |

控制器清单（映射数）：

| Controller | 映射数 | 归属 |
|---|---:|---|
| `AuthController` | 10 | V1 认证/2FA 9 + V2 改密 1 |
| `DashboardController` | 2 | V1 summary + V2 v2-overview |
| `PurchaseController` | 6 | V1 |
| `InventoryController` | 3 | V1 |
| `AssembleController` | 3 | V1 |
| `SalesController` | 7 | V1 |
| `ReturnController` | 3 | V1 |
| `ProductController` | 10 | V1 商品/BOM/上传 7 + V2 导入模板/导入/导出 3 |
| `WarehouseController` | 5 | V1 |
| `SystemController` | 22 | V1 |
| `AiController` | 10 | V1 |
| `TransferController` | 5 | V2 |
| `StocktakeController` | 6 | V2 |
| `DisassemblyController` | 3 | V2 |
| `PartnerController` | 10 | V2 供应商 + 客户 |
| `CategoryController` | 4 | V2 |
| `PurchaseReturnController` | 3 | V2 |
| `FinanceController` | 4 | V2 |
| `ReportController` | 3 | V2 |
| `AuditNotificationController` | 5 | V2 |
| `PmpProjectController` | 12 | PMP |
| `PmpTaskController` | 11 | PMP |
| `PmpEvmController` | 5 | PMP |
| `PmpRaidController` | 13 | PMP |
| `PmpLessonController` | 4 | PMP |

说明：`api-contract-v2.md` 文首写「向后兼容 V1 全部 56 个接口」，与 V1 契约去重得到的 76 不一致。本文以 76 为准，并保留该差异。

接口数量一致不等于联调通过。23:28 仅确认公开接口 `/api/v1/settings/public` 返回 200。

---

## 六、桌面端 6 项交互

规格见 `ERP_MASTER_SPEC.md`。实现主要在 `frontend/src/components/layout/AppSidebar.vue` 与 `frontend/src/stores/sidebar.ts`。

| # | 规格要求 | 代码实况 |
|---|---|---|
| 1 | 滑动式选中指示器 | `AppSidebar.vue` 含 indicator 相关实现 |
| 2 | 平滑折叠侧边栏 | 含 collapse 相关实现 |
| 3 | 手风琴子菜单 | 侧边栏子菜单展开/收起 |
| 4 | 收起态悬浮 Flyout | 源码中 flyout 相关标识较多；收起且非拖拽、非触摸时处理悬浮 |
| 5 | 拖拽调整宽度 | `SIDEBAR_MIN = 200`，`SIDEBAR_MAX = 360`，宽度写入本地存储 |
| 6 | 一级菜单拖拽排序 | 指针拖拽，阈值 `DRAG_THRESHOLD = 6`，顺序持久化；并有 `keydown`、`aria-expanded`、`aria-current` |

以上是源码存在性核对，不是浏览器交互验收。Phase 6 仍需截图确认动画与持久化。

---

## 七、手机端 6 项适配

组件目录：`frontend/src/components/mobile/`。样式：`frontend/src/styles/mobile.css`（注释写明 `< 768px`）。

| # | 规格要求 | 代码实况 |
|---|---|---|
| 1 | 抽屉式侧边菜单 | `MobileDrawerSidebar.vue`，由 `layouts/AppLayout.vue` 在移动端使用 |
| 2 | 外部保留搜索 + 筛选，其余进底部弹层，已选条件为可关闭标签 | `MobileFilterBar.vue`、`BottomSheet.vue` |
| 3 | 表格转卡片，避免横向铺列 | `ResponsiveDataView.vue` |
| 4 | 底部固定常用操作，低频操作进「更多」 | `MobileBottomActionBar.vue` |
| 5 | 全屏单列弹窗，保存按钮在底部 | `ResponsiveDialog.vue` |
| 6 | 点击目标 ≥ 44px，输入框字号 ≥ 16px，hover 改为点击 | `mobile.css`：`min-height/min-width: 44px`，输入字号 `16px`，`.hover-reveal` 在移动端常驻显示 |

V1/V2 业务页以及 PMP 实质页面均引用了移动端组件。`dashboard`、`ai`、`login` 未按列表页方式引用这些组件。是否全部达标留给 Phase 6。

---

## 八、安全与架构设计

| 设计 | 实况 | 路径 |
|---|---|---|
| JWT | 请求鉴权过滤器与令牌服务；过期时间配置 `JWT_EXPIRATION_MS` 默认 86400000 | `security/JwtAuthFilter.java`、`security/JwtService.java`、`application.yml` 的 `app.jwt` |
| TOTP 2FA | 注释：RFC 6238，HmacSHA1，6 位，30 秒，±1 窗口；ZXing 生成二维码。发行方配置 `TOTP_ISSUER` 默认 `SmartERP` | `security/TotpService.java` |
| AES-256-GCM | 注释：密文格式 `base64(iv[12] \|\| ciphertext \|\| tag[16])`，算法 `AES/GCM/NoPadding`。用于 AI API Key 与 TOTP 密钥 | `security/CryptoService.java` |
| RBAC | 用户 → 角色 → 菜单/按钮权限；前端 `v-permission` | `sys_roles` / `sys_menus` / `sys_role_menus`，`directives/permission.ts` |
| 仓库数据范围 | `sys_user_warehouses`；超级管理员不限仓库 | V1 模型 |
| 并发锁 | `InventoryService.lockStocks` 按 `productId` 升序 `FOR UPDATE`；跨仓 `lockStocksMulti` 按 `(warehouse_id, product_id)` 升序。调拨、盘点、采购退货、销售退货、财务服务中也有 `FOR UPDATE` | `service/InventoryService.java` 等 |
| 事务隔离 | 开发配置 Hikari `transaction-isolation: TRANSACTION_READ_COMMITTED` | `application-dev.yml` |
| AOP 审计 | `@AuditLog` + `AuditLogAspect`（`@AfterReturning`）。源码中 `@AuditLog` 出现 26 处（含注解定义本身的统计口径，以检索命中数为准） | `audit/AuditLog.java`、`audit/AuditLogAspect.java`、`service/AuditLogService.java` |
| 审计查询与通知 | `GET /api/v1/system/audit-logs`，通知 4 个接口 | `AuditNotificationController` |
| 个人改密 | `POST /api/v1/auth/change-password`；前端安全设置弹窗含「修改密码」Tab | `AuthController`、`SecuritySettingsDialog.vue` |

默认演示账号初始均未开启 2FA（`totp_enabled = 0`）。

---

## 九、阶段状态（截至 23:28）

| 阶段 | 状态 |
|---|---|
| Phase 0–4 | 已完成（沿用既有开发日志的阶段结论） |
| Phase 5A | 已完成：V3–V6 与 V2/PMP 契约 |
| Phase 5B | 源码与运行库已推进到 V2+PMP 后端可启动、库版本 v6；未验收 |
| Phase 5C | V2 与 PMP 前端源码已落地，dist 含 PMP 页面；未验收 |
| Phase 6 | 未完成，`qa-report.md` 不存在 |
