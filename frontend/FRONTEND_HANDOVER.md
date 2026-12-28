# Smart ERP 前端项目交接文档与功能说明

> 文档位置：`F:\ERP\frontend\FRONTEND_HANDOVER.md`
> 编写依据：`F:\ERP\frontend` 当前真实代码（含 V1 进销存、V2 企业增强、PMP 项目管理、AI 助手与系统管理），以及 `F:\ERP\scripts\preview-server.cjs`、`F:\ERP\docs\DEPLOYMENT_RUNBOOK.md`；已包含 2026-12-29 00:00（UTC+8）左右落地的前端安全加固改动。
> 适用范围：前端二次开发、前后端联调、部署与维护交接。文中所有路径、版本号、路由、权限码均以代码为准。

---

## 目录

1. [技术栈、本地开发与生产构建、反向代理说明](#1-技术栈本地开发与生产构建反向代理说明)
2. [目录结构与核心基础设施](#2-目录结构与核心基础设施)
3. [全部页面路由清单与业务功能说明](#3-全部页面路由清单与业务功能说明)
4. [桌面端侧边栏 6 项强制交互与移动端 6 项适配](#4-桌面端侧边栏-6-项强制交互与移动端-6-项适配)
5. [ECharts 图表、A4 打印工具与二次开发 / 联调交接指引](#5-echarts-图表a4-打印工具与二次开发--联调交接指引)

---

## 1. 技术栈、本地开发与生产构建、反向代理说明

### 1.1 技术栈与版本

项目名 `smart-erp-frontend`，版本 `1.0.0`，ESM（`"type": "module"`），要求 Node `>= 18.0.0`（本机实测 Node v18.20.8、npm 10.8.2）。

| 类别 | 依赖 | package.json 声明 | 本机已安装版本（package-lock） |
|---|---|---|---|
| 框架 | vue | ^3.5.13 | 3.5.48 |
| 路由 | vue-router | ^4.5.0 | 4.6.5 |
| 状态 | pinia | ^2.3.1 | 2.3.1 |
| UI 组件库 | element-plus | ^2.9.5 | 2.14.10 |
| 图标 | lucide-vue-next | ^0.475.0 | 0.475.0 |
| 请求 | axios | ^1.7.9 | 1.23.0 |
| 图表 | echarts | ^6.1.0 | 6.1.0 |
| Markdown | marked | ^15.0.6 | 15.0.12 |
| XSS 过滤 | dompurify | ^3.5.2 | 3.5.2 |
| 二维码（2FA） | qrcode | ^1.5.4 | 1.5.4 |
| 构建 | vite | ^6.4.6 | 6.4.6 |
| Vue 插件 | @vitejs/plugin-vue | ^5.2.1 | 5.2.4 |
| 类型检查 | typescript / vue-tsc | ~5.7.3 / ^2.2.2 | 5.7.3 / 2.2.12 |
| 样式 | tailwindcss / postcss / autoprefixer | ^3.4.17 / ^8.5.2 / ^10.4.20 | 3.4.19 / 8.5.35 / 10.7.1 |

另外 `package.json` 通过 `overrides` 将 `@vueuse/core`、`@vueuse/shared`、`@vueuse/metadata` 固定为 `10.11.1`（Element Plus 的间接依赖），升级依赖时不要随意删除。

语言与规范：TypeScript `strict: true`，目标 `ES2022`，模块解析 `bundler`，路径别名 `@` → `src/`（`tsconfig.json` 与 `vite.config.ts` 同时配置）。组件统一使用 `<script setup lang="ts">`。

### 1.2 常用命令

在 `F:\ERP\frontend` 下执行：

```bash
npm install        # 安装依赖
npm run dev        # Vite 开发服务器：http://localhost:5173（--host 0.0.0.0 --port 5173）
npm run type-check # vue-tsc --noEmit
npm run build      # vue-tsc --noEmit && vite build，产物输出到 dist/
npm run preview    # vite preview --host 0.0.0.0 --port 4173（无 /api 代理，一般不用于联调）
```

构建分包（`vite.config.ts` → `build.rollupOptions.output.manualChunks`）：`vue-vendor`（vue / vue-router / pinia）、`element-plus`、`echarts`、`markdown`（marked / dompurify）；`chunkSizeWarningLimit: 1200`。

### 1.3 开发代理与端口注意事项

`vite.config.ts` 的开发代理：

```ts
server: {
  port: 5173,
  proxy: {
    '/api':     { target: 'http://127.0.0.1:8080', changeOrigin: true },
    '/uploads': { target: 'http://127.0.0.1:8080', changeOrigin: true }
  }
}
```

**重要**：本机 ERP 后端实际以 `--server.port=18080` 启动，`8080` 被其他项目（mingli/foresight）后端占用。因此直接运行 `npm run dev` 时，`/api` 与 `/uploads` 会被代理到 8080，接口会失败或打到别的系统。开发联调 ERP 时有两种做法：
- 推荐：使用 `npm run build` 后通过 `preview-server.cjs` 访问（已代理到 18080）；
- 或临时把 `vite.config.ts` 代理目标改为 `http://127.0.0.1:18080`（改动需经项目负责人确认，避免影响他人）。

同时 5173 端口与预览服务共用，二者不能同时监听。

### 1.4 生产预览与反向代理：`F:\ERP\scripts\preview-server.cjs`

该脚本是一个零依赖的 Node `http` 服务，用于托管前端构建产物并反向代理后端：

| 项目 | 实现 |
|---|---|
| 监听地址 | `127.0.0.1:5173`（常量 `PORT = 5173`） |
| 静态目录 | `DIST = F:\ERP\frontend\dist` |
| 后端上游 | `127.0.0.1:18080`（`BACKEND_HOST` / `BACKEND_PORT`） |
| 代理路径 | `/api`、`/api/...`、`/uploads/...` 原样转发（保留 query、method、headers，并重写 `host`） |
| SPA 回退 | 请求的文件不存在或是目录时返回 `dist/index.html`，支持前端 history 路由刷新 |
| 上游不可用 | 返回 502，JSON `{ "code": 50200, "message": "上游服务暂不可用，请稍后重试" }` |
| 安全处理 | URL 解码失败或含 `\0` 返回 400；解析后路径越出 `dist/` 返回 403（防目录穿越）；静态响应带 `X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN` |
| MIME | html / js / css / json / svg / png / jpg / jpeg / webp / ico / woff2 / woff / ttf，其余 `application/octet-stream` |

启动方式（在 `F:\ERP` 下）：

```bat
cd /d F:\ERP\frontend
npm run build
cd /d F:\ERP
node scripts\preview-server.cjs
```

启动成功后控制台输出 `Smart ERP hardened preview listening on http://127.0.0.1:5173 -> backend 18080`，浏览器访问 `http://127.0.0.1:5173/`。修改前端代码后必须重新 `npm run build`，预览服务才会提供新产物。

---

## 2. 目录结构与核心基础设施

### 2.1 目录结构

```text
F:\ERP\frontend\
├─ index.html                 入口 HTML（lang=zh-CN，viewport-fit=cover）
├─ package.json / package-lock.json
├─ vite.config.ts             别名 @、开发代理、构建分包
├─ tsconfig.json / tsconfig.node.json
├─ tailwind.config.ts / postcss.config.js
├─ README.md
├─ dist/                      构建产物（由 preview-server.cjs 托管）
└─ src\
   ├─ main.ts                 创建应用；注册 Pinia、Element Plus、路由、v-permission；注入 401 处理
   ├─ App.vue                 el-config-provider（zh-cn）+ RouterView
   ├─ env.d.ts
   ├─ api\                    业务接口模块（见 2.2）
   │  ├─ ai.ts                AI 会话、消息、确认卡片
   │  ├─ assembly.ts          生产组装（列表 / BOM 预览 / 执行）
   │  ├─ auditLog.ts          操作审计日志
   │  ├─ auth.ts              登录、2FA、/auth/me、公开站点设置、修改密码
   │  ├─ customer.ts          客户档案
   │  ├─ dashboard.ts         数据看板汇总与 V2 概览
   │  ├─ disassembly.ts       生产拆卸（列表 / 反向预览 / 执行）
   │  ├─ finance.ts           应收 / 应付账单、分笔收付款、对账单导出
   │  ├─ inventory.ts         库存看板、库存导出、库存流水
   │  ├─ lookup.ts            通用下拉：仓库选项、商品检索、BOM、可退销售单
   │  ├─ notification.ts      通知中心（列表、未读数、已读）
   │  ├─ pmp.ts               PMP 项目、干系人、ERP 关联、任务、依赖、CPM、工时、EVM、成本、风险、问题、变更、经验库
   │  ├─ product.ts           商品、BOM、图片上传、分类、导入模板 / 导入 / 导出
   │  ├─ purchase.ts          采购单（草稿、编辑、入库、取消、供应商选项）
   │  ├─ purchaseReturn.ts    采购退货（列表、可退明细、创建）
   │  ├─ report.ts            进销存月报、毛利分析、报表导出
   │  ├─ returns.ts           销售退货
   │  ├─ sales.ts             销售单（创建、支付、发货含物流、取消、导出、客户选项）
   │  ├─ stocktake.ts         库存盘点（列表、详情、载入账面、创建、审核、取消）
   │  ├─ supplier.ts          供应商档案
   │  ├─ system.ts            用户、角色、菜单、系统设置（站点 / AI / 参数）
   │  ├─ transfer.ts          仓库调拨
   │  └─ warehouse.ts         仓库
   ├─ components\
   │  ├─ ai\                  AiAssistantDrawer（全局悬浮入口）、AiChatPanel、AiConfirmCardGroup、AiSessionList、ProductSelect、lookups.ts、payload.ts
   │  ├─ auth\                OtpInput（6 位动态码输入）、SecuritySettingsDialog（安全设置 / 2FA 绑定）
   │  ├─ layout\              AppSidebar（桌面侧边栏 6 项交互）、BrandLogo、MenuIcon、NotificationCenter、UserMenu
   │  ├─ mobile\              移动端适配组件库（见 4.2）+ README.md
   │  └─ pmp\                 RiskHeatMatrix、StakeholderMatrix、TaskGanttChart
   ├─ composables\useBreakpoint.ts   断点与触屏判断
   ├─ constants\permissions.ts       95 个权限码常量
   ├─ directives\permission.ts       v-permission 指令
   ├─ layouts\AppLayout.vue          主布局：侧边栏 / 抽屉、顶栏、内容区、AI 抽屉、安全设置弹窗
   ├─ router\
   │  ├─ index.ts             路由实例、动态注册、beforeEach / afterEach 守卫
   │  ├─ modules.ts           PAGE_MODULES（28 个业务页面登记）与 resolveView
   │  └─ menu.ts              DEFAULT_MENUS 兜底菜单、buildNavItems、firstAllowedPath
   ├─ stores\                 auth / site / theme / sidebar / ai
   ├─ styles\                 index.css（Tailwind + 设计变量 + 通用类）、mobile.css（移动端触控规范）
   ├─ types\                  api.ts、ai.ts、pmp.ts
   ├─ utils\
   │  ├─ request.ts           Axios 实例、拦截器、Result 解包、上传、Excel 下载
   │  ├─ print.ts             A4 单据打印
   │  ├─ storage.ts           浏览器存储封装（token 存 sessionStorage）与 STORAGE_KEYS
   │  ├─ format.ts            金额 / 数量 / 日期格式化
   │  └─ markdown.ts          marked + DOMPurify 渲染 AI 回复
   └─ views\
      ├─ dashboard\index.vue          数据看板
      ├─ login\index.vue              登录 + 2FA 校验
      ├─ ai\index.vue                 AI 助手整页
      ├─ error\ErrorPage.vue          403 / 404
      ├─ placeholder\ModulePlaceholder.vue  未匹配组件时的占位页
      ├─ PurchaseManagement.vue / InventoryBoard.vue / InventoryLogs.vue / AssemblyManagement.vue
      ├─ SalesManagement.vue / ReturnManagement.vue / ProductManagement.vue / WarehouseManagement.vue
      ├─ TransferManagement.vue / StocktakeManagement.vue / DisassemblyManagement.vue
      ├─ SupplierManagement.vue / CustomerManagement.vue / PurchaseReturnManagement.vue / ReportsManagement.vue
      ├─ finance\ReceivablesManagement.vue / finance\PayablesManagement.vue
      ├─ pmp\ProjectPortfolio.vue / TaskWorkspace.vue / EvmDashboard.vue（包装 EvmMonitor.vue）/ RaidWorkspace.vue（包装 RaidControl.vue）/ LessonsLearned.vue
      └─ system\UserManagement.vue / RoleManagement.vue / MenuManagement.vue / SystemSettings.vue / AuditLogManagement.vue
```

### 2.2 请求层 `src/utils/request.ts`

- Axios 实例 `http`：`baseURL: '/api/v1'`，`timeout: 30000`，默认 JSON 头。所有 API 模块中的路径都相对 `/api/v1`。
- **请求拦截器**：通过 `readStorage` 读取 `smart-erp:token`（安全加固后 token 存放在 `sessionStorage`，见 2.4），除公开接口 `/auth/login`、`/auth/2fa/verify`、`/settings/public` 外，统一加 `Authorization: Bearer <token>`。
- **响应拦截器与统一 `Result<T>` 解包**：后端统一返回 `{ code, message, data }`。`code === 0` 放行；否则进入 `handleBusinessError`。导出的 `request<T>()` 直接返回 `res.data.data`，业务代码拿到的就是 `data`。
- **错误码处理**：
  - `40101` 或 HTTP 401：视为登录过期，提示「登录已过期，请重新登录」并调用 `setUnauthorizedHandler` 注入的处理函数；用 `handlingUnauthorized` 做 1 秒去重，避免并发请求重复弹窗。
  - `40102` / `40103` / `40104`（凭证或动态码错误）**不会**清除登录态，只按普通错误提示。
  - `40301` / `40302` 或 HTTP 403：提示「无功能权限」/「无权访问目标仓库」。
  - 无响应：区分超时（`ECONNABORTED`）与网络失败；有响应但无业务体时按 HTTP 状态给出 401/403/404/500/502/503/504 文案。
  - 错误统一包装为 `ApiError`（含 `code`、`status`），页面可 `catch` 后读取 `err.message`。
  - 请求配置支持 `silent: true` 关闭全局错误提示（如 `fetchPublicSettings`）。
- **Token 刷新**：当前代码**没有** refresh token / 自动续期逻辑。登录时 `auth.setToken` 按 `expiresIn` 写入 `smart-erp:token-expires-at`，路由守卫在跳转前用 `auth.isTokenExpired()` 判断本地过期；接口返回 401 时统一清会话并跳登录页。
- **401 处理落点**（`main.ts`）：`clearSession()` → `useAiStore().reset()` → `resetLookups()` → `resetDynamicRoutes()` → 跳 `/login?redirect=<原路径>`。
- **文件上传** `uploadFile(file, bizType)`：`POST /files/upload`，`bizType` 为 `'product' | 'site'`，返回 `{ url }`。
- **Blob 下载** `downloadExcel(url, params, fallbackName)`：`responseType: 'blob'`，超时 120 秒；若返回的 Blob 是 JSON（后端以 JSON 报错），会解析并按业务错误处理；文件名优先取 `Content-Disposition` 的 `filename*` / `filename`，否则用 `fallbackName`；通过临时 `<a download>` 触发下载并释放对象 URL。
- **例外**：`api/product.ts` 的 `importProductsExcel` 直接使用 `axios.post('/api/v1/products/import', form)` 并手动附加 token，不经过 `http` 拦截器的统一错误处理，维护导入功能时需注意。

### 2.3 API 模块一览（`src/api/`）

| 模块 | 主要接口 | 使用页面 |
|---|---|---|
| `auth.ts` | `/settings/public`、`/auth/login`、`/auth/2fa/verify`、`/auth/me`、`/auth/logout`、`/auth/change-password`、`/auth/2fa/status\|setup\|enable\|disable` | 登录、站点、安全设置 |
| `dashboard.ts` | `/dashboard/summary`、`/dashboard/v2-overview` | 数据看板 |
| `inventory.ts` | `/inventory`、`/inventory/export`、`/inventory/logs` | 库存看板、库存流水 |
| `assembly.ts` | `/assemble`、`/assemble/preview` | 生产组装 |
| `disassembly.ts` | `/disassembly`、`/disassembly/preview` | 生产拆卸 |
| `purchase.ts` | `/purchases`、`/purchases/{id}`、`/purchases/{id}/inbound`、`/purchases/{id}/cancel`、供应商选项 | 采购管理 |
| `sales.ts` | `/sales`、`/sales/{id}`、`/sales/{id}/pay\|ship\|cancel`、`/sales/export`、客户选项 | 销售管理 |
| `returns.ts` | `/returns`、`/returns/eligible-sales` | 退货管理 |
| `purchaseReturn.ts` | `/purchase-returns`、`/purchase-returns/returnable/{purchaseOrderId}` | 采购退货 |
| `transfer.ts` | `/transfers`、`/transfers/{id}`、`/transfers/{id}/confirm\|cancel` | 仓库调拨 |
| `stocktake.ts` | `/stocktakes`、`/stocktakes/{id}`、`/stocktakes/warehouse-items`、`/stocktakes/{id}/audit\|cancel` | 库存盘点 |
| `product.ts` | `/products`、`/products/{id}`、`/products/{id}/bom`、`/product-categories`、`/product-categories/tree`、`/products/import-template`、`/products/import`、`/products/export` | 商品管理 |
| `warehouse.ts` | `/warehouses`、`/warehouses/options`、`/warehouses/{id}` | 仓库管理 |
| `supplier.ts` | `/suppliers`、`/suppliers/options`、`/suppliers/{id}` | 供应商管理、采购下拉 |
| `customer.ts` | `/customers`、`/customers/options`、`/customers/{id}` | 客户管理、销售下拉 |
| `finance.ts` | `/finance/bills`、`/finance/bills/{id}`、`/finance/bills/{id}/payments`、`/finance/bills/export` | 应收 / 应付 |
| `report.ts` | `/reports/inventory-summary`、`/reports/gross-profit`、`/reports/export` | 经营与毛利报表 |
| `auditLog.ts` | `/system/audit-logs` | 操作审计日志 |
| `system.ts` | `/system/users`（含 `assign`、`reset-password`、`disable-2fa`）、`/system/roles`（含 `/{id}/menus`）、`/system/menus`、`/system/settings`、`/system/settings/site\|ai\|params`、`/system/settings/ai/models` | 系统管理 |
| `notification.ts` | `/notifications`、`/notifications/unread-count`、`/notifications/{id}/read`、`/notifications/read-all` | 顶栏通知中心 |
| `lookup.ts` | `/warehouses/options`、`/products`、`/products/{id}/bom`、`/returns/eligible-sales` | 多页面下拉 |
| `ai.ts` | `/ai/sessions`、`/ai/sessions/{id}`、`/ai/sessions/{id}/messages`、`/ai/sessions/{id}/chat`、`/ai/cards/{cardId}`、`/ai/cards/{cardId}/confirm\|cancel`、`/ai/messages/{messageId}/confirm-all` | AI 助手 |
| `pmp.ts` | `/pmp/projects`、`/pmp/projects/{id}/stakeholders\|erp-links\|tasks\|dependencies\|cpm\|timesheets\|evm\|evm/snapshot\|costs\|risks\|risks/matrix\|issues\|changes`、`/pmp/lessons` 等 | PMP 页面 |

### 2.4 状态管理 `src/stores/`

| Store | 文件 | 主要状态与职责 | 持久化键（`STORAGE_KEYS`） |
|---|---|---|---|
| `auth` | `stores/auth.ts` | `token`、`user`、`permissions`、`menus`、`aiEnabled`、`loaded`、`tempToken`（2FA 临时令牌）；`login`（返回是否需要 2FA）、`verify2fa`、`loadProfile`、`logout`、`clearSession`、`isTokenExpired`；计算属性 `isSuperAdmin`、`allWarehouses`、`warehouses`、`warehouseIds`；`hasPermission(code, mode)` 对 `admin` 角色直接放行 | `smart-erp:token`、`smart-erp:token-expires-at` |
| `site` | `stores/site.ts` | 站点设置（名称、短名称、Logo、Favicon、公司名、登录页文案、版权、`aiEnabled`）；`load()` 拉取 `/settings/public`，`update()` 本地合并，`applyDocument()` 更新标题与 favicon，`setPageTitle()` 供路由 afterEach 调用 | `smart-erp:site` |
| `theme` | `stores/theme.ts` | `mode`（light / dark）、`isDark`；`apply()` 切换 `html.dark` 与 `colorScheme`；`toggle()` | `smart-erp:theme` |
| `sidebar` | `stores/sidebar.ts` | `collapsed`、`width`、`resizing`、`order`（一级菜单自定义顺序）、`mobileOpen`（移动抽屉）、`securityOpen`（安全设置弹窗）；`items` 为按权限过滤并应用自定义排序后的导航；常量 `SIDEBAR_MIN=200`、`SIDEBAR_MAX=360`、`SIDEBAR_DEFAULT=248`、`SIDEBAR_COLLAPSED=68` | `smart-erp:sidebar-collapsed`、`smart-erp:sidebar-width`、`smart-erp:menu-order` |
| `ai` | `stores/ai.ts` | 会话列表、当前会话、消息、草稿、发送状态；`send`、`saveCard`、`confirmCard`、`confirmAll`、`cancelCard`、`renameSession`、`removeSession`、`reset` | `smart-erp:ai-session`（记住上次打开的会话，退出时清除） |

`utils/storage.ts` 做了 JSON 序列化与异常兜底（隐私模式或存储不可用时不抛错）。安全加固后：**Access Token 与过期时间（`smart-erp:token`、`smart-erp:token-expires-at`）只保存在 `sessionStorage`**，同一标签页刷新可保持登录，关闭标签页即失效；读取时若发现旧版 `localStorage` 中的令牌会一次性迁移到 `sessionStorage` 并删除持久化副本。其余键仍存 `localStorage`。`clearSensitiveStorage()` 在退出登录 / 401 时同时清除两种存储中的令牌、过期时间与 AI 会话缓存，`auth.clearSession()` 调用它。因此新开标签页需要重新登录，这是预期行为。

### 2.5 路由 `src/router/`

- **历史模式**：`createWebHistory()`，因此静态服务器必须支持 SPA 回退（`preview-server.cjs` 已实现）。
- **静态路由**：`/login`（公开）、布局路由 `/`（`AppLayout`）及其子路由 `403`。
- **动态注册** `setupDynamicRoutes()`：登录并加载 `/auth/me` 后执行。
  1. 注册 `/ai`（`meta.requiresAi`、`meta.fullBleed`）。
  2. 遍历 `PAGE_MODULES`（28 个页面）注册到 `Layout` 下，标题优先取后端菜单名，权限取 `PAGE_MODULES.permission`。
  3. 后端菜单中存在、但未在 `PAGE_MODULES` 登记的页面，按菜单的 `component` 通过 `resolveView` 动态加载；找不到组件时回退到 `placeholder/ModulePlaceholder.vue`。
  4. 最后注册 404 兜底路由。
  - 注册返回的移除函数保存在 `removers`，`resetDynamicRoutes()` 在退出、401、token 过期时调用，防止切换账号后残留旧路由。
- **组件解析** `resolveView(component)`：使用 `import.meta.glob('../views/**/*.vue')`，并提供别名兼容：`views/Dashboard.vue` → `views/dashboard/index.vue`；`views/pmp/EvmDashboard.vue` ↔ `views/pmp/EvmMonitor.vue`；`views/pmp/RaidWorkspace.vue` ↔ `views/pmp/RaidControl.vue`。
- **导航菜单**：`menu.ts` 的 `buildNavItems()` 过滤按钮类型（`type === 3`）、按 `sort` 排序、按权限隐藏无权限页面，并在 `aiEnabled` 时把「AI 助手」置于首位；后端菜单为空时使用 `DEFAULT_MENUS`（结构与 V1 seed + `V4__erp_v2_seed.sql` + `V6__pmp_seed.sql` 一致）。
- **守卫 `beforeEach`**：
  1. 已登录但本地 token 过期 → 清会话并重置动态路由；
  2. 公开页：已登录访问 `/login` 跳 `/`；
  3. 未登录 → `/login?redirect=`；
  4. 未加载用户信息 → `loadProfile()`，失败则回登录；
  5. 动态路由未就绪 → 注册后以 `replace` 重新进入目标地址；
  6. `/` → `homePath()`（第一个有权限的页面，否则 AI 或 `/403`）；
  7. `meta.permission` 不满足 → `/403`；`meta.requiresAi` 且 AI 关闭 → 首页。
- **`afterEach`**：调用 `site.setPageTitle(to.meta.title)`，页面标题格式为「页面名 - 站点短名称」。

### 2.6 RBAC 权限指令与权限码

- 指令注册：`main.ts` 中 `app.directive('permission', vPermission)`。
- 用法：
  - `v-permission="'purchase:create'"`
  - `v-permission="['sales:pay', 'sales:ship']"`（任一命中即显示）
  - `v-permission.all="[...]"`（全部命中才显示）
- 实现（`directives/permission.ts`）：用 `watchEffect` 响应权限变化，无权限时把元素 `display` 设为 `none` 并加 `data-permission-denied="true"`，有权限时恢复原 display；卸载时停止监听。**它是隐藏而非移除节点**，不要依赖 DOM 移除做逻辑判断。
- `MobileBottomActionBar` 的 `ActionItem.permission` 会在组件内部用 `auth.hasPermission` 过滤，无需再写 `v-permission`。
- `constants/permissions.ts`：共 **95** 个权限码（V1 46 + V2 30 + PMP 19），与 `api-contract.md`、`api-contract-v2.md`、`api-contract-pmp.md` 对齐；`SUPER_ADMIN_ROLE = 'admin'`。前端权限只控制展示，后端仍会做鉴权。

### 2.7 A4 打印工具 `src/utils/print.ts`

- 导出 `printElement(el: HTMLElement | null, title = '单据打印')`。
- 原理：创建隐藏 iframe（0×0、fixed、`aria-hidden`），写入独立 HTML 文档，内含 `PRINT_CSS` 与经 `DOMPurify.sanitize` 清洗后的 `el.innerHTML`（禁用 `script`、`iframe`、`object`、`embed`、`form`、`link`、`meta`、`base` 与 `srcdoc`），再调用 iframe 的 `window.print()`。这样打印内容不包含侧边栏、顶栏和弹窗遮罩。
- `PRINT_CSS`：`@page { size: A4; margin: 14mm; }`，提供统一的单据样式类：`.print-sheet`、`.print-header`、`.print-company`、`.print-doc-title`、`.print-meta` / `.print-meta-item` / `.print-meta-label` / `.print-meta-val`、`.print-table`（`.num` 右对齐、`.center` 居中）、`.print-total-row`、`.print-remark`、`.print-signs` / `.print-sign-item`（四栏签字）、`.print-footer-note`、`.no-print`，并开启 `print-color-adjust: exact`。
- 清理：`onafterprint` 后 300ms 移除 iframe，另有 60 秒兜底移除；iframe 不可用时退回 `window.print()`。
- 另导出 `escapeHtml(value)`，用于严格转义 `& < > " '`；打印文档标题通过它转义。
- 当前调用方：采购管理（采购订单）、销售管理（销售发货单）、生产组装（生产组装单）。

### 2.8 布局与其他基础设施

- `layouts/AppLayout.vue`：桌面（≥768px）渲染 `AppSidebar`，移动端渲染 `MobileDrawerSidebar` 并在顶栏显示汉堡按钮；顶栏含面包屑（站点短名称 / 所属目录 / 当前页）、仓库范围标签、`NotificationCenter`、明暗主题切换；内容区 `<main id="main-content">` 带页面切换过渡；全局挂载 `AiAssistantDrawer`（AI 开启且不在 `/ai`、`/login` 时）与 `SecuritySettingsDialog`（由 `sidebar.securityOpen` 控制，入口在 `UserMenu` 的「安全设置」）。
- `components/auth/SecuritySettingsDialog.vue`：基于 `ResponsiveDialog`，使用 `qrcode` 生成 TOTP 绑定二维码，支持启用 / 关闭 2FA；安全加固后关闭 2FA 需同时输入**当前登录密码**与 6 位动态码（`disable2fa(code, password)` → `POST /auth/2fa/disable`，请求体 `{ code, password }`）。
- `utils/markdown.ts`：`marked`（GFM）渲染后经 `DOMPurify` 清洗，链接强制 `target="_blank" rel="noopener noreferrer"`。
- `styles/index.css`：Tailwind 指令、浅色 / 深色 CSS 变量（`--erp-bg`、`--erp-surface`、`--erp-primary: #6366f1` 等）、通用类 `.erp-card`、`.erp-btn`、`.erp-icon-btn`、`.erp-input`，以及 `prefers-reduced-motion` 降级。

---

## 3. 全部页面路由清单与业务功能说明

### 3.1 路由数量核对

| 类别 | 数量 | 说明 |
|---|---|---|
| `PAGE_MODULES` 登记的业务页面 | 28 | V1 13 + V2 10 + PMP 5（`router/modules.ts` 注释） |
| AI 助手 `/ai` | 1 | 在 `setupDynamicRoutes()` 中单独注册，受 `aiEnabled` 控制 |
| **业务页面合计** | **29** | 即交接要求覆盖的 29 个页面 |
| 登录页 `/login` | 1 | 公开路由，含 2FA 第二步 |
| 错误页 | 2 | `/403`（静态）、404 兜底（动态注册） |

### 3.2 V1 进销存与生产核心

| # | 路由 | 页面 | 组件文件 | 页面权限码 | 业务功能说明 |
|---|---|---|---|---|---|
| 1 | `/dashboard` | 数据看板 | `src/views/dashboard/index.vue` | `dashboard:view` | 经营概览核心指标、本月销售额与估算毛利、待办单据提醒、近 7 天销售趋势折线图（ECharts）、热销商品 Top 5、低库存明细 |
| 2 | `/purchase` | 采购管理 | `src/views/PurchaseManagement.vue` | `purchase:list` | 按单号 / 供应商 / 仓库 / 状态筛选；新建采购单（选商品自动带出常用供应商与参考单价）；草稿可编辑、确认入库（`purchase:inbound`）、取消（`purchase:cancel`）；详情弹窗。**V2 增强**：新建支持「选择供应商档案」下拉（`supplierId`，同时保留手工输入供应商名称）；「采购订单」A4 打印预览 |
| 3 | `/inventory` | 库存看板 | `src/views/InventoryBoard.vue` | `inventory:list` | 3 张概览卡（匹配库存记录、本页有可用、本页低库存）；可用库存 = 总库存 − 锁定库存；可用 ≤ 预警阈值高亮；导出 Excel（`inventory:export`）；行操作跳转 `/inventory/logs` 并带 `warehouseId`、`keyword`（`inventory:logs`） |
| 4 | `/inventory/logs` | 库存流水 | `src/views/InventoryLogs.vue` | `inventory:logs` | 只增不改的流水台账；3 张概览卡（流水记录、本页入库笔数、本页出库笔数）；按仓库与 6 种业务类型筛选：采购入库 `PURCHASE`、组装 `ASSEMBLE`、拆卸 `DISASSEMBLE`、销售出库 `SALE`、退货 `RETURN`、仓库调拨 `TRANSFER`；展示关联单号与说明；可返回库存看板 |
| 5 | `/assembly` | 生产组装 | `src/views/AssemblyManagement.vue` | `assemble:list` | 3 张概览卡；新建弹窗选择仓库、成品与数量后实时调用 `POST /assemble/preview` 展开 BOM 零件消耗预览；缺料项高亮并显示缺口，「生成采购单」（`purchase:create`）把缺料明细写入 `sessionStorage['erp_purchase_prefill']` 并跳转 `/purchase?from=assembly`，采购页自动打开新建弹窗并预填；执行组装（`assemble:create`）在同一事务扣零件、入成品、写流水。**V2 增强**：「生产组装单」A4 打印预览 |
| 6 | `/sales` | 销售管理 | `src/views/SalesManagement.vue` | `sales:list` | 状态流转说明条：`UNPAID` 待付款（不锁库存）→ `PAID` 支付锁定（`sales:pay`）→ `SHIPPED` 发货扣减（`sales:ship`），可取消（`sales:cancel`）；新建销售单含多行明细；导出 Excel（`sales:export`）。**V2 增强**：新建支持「选择客户档案」下拉（`customerId`，保留文本输入）；确认发货可填写快递 / 物流公司 `carrier` 与物流单号 `trackingNo`，列表展示物流信息；「销售发货单」A4 打印预览 |
| 7 | `/returns` | 退货管理 | `src/views/ReturnManagement.vue` | `return:list` | 退货记录列表；新建销售退货：第一步选择已发货原销售单，第二步展开可退明细（已发 / 已退 / 可退），校验本次退货不超过可退数量；提交即退货入库并写 `RETURN` 流水（`return:create`） |
| 8 | `/products` | 商品管理 | `src/views/ProductManagement.vue` | `product:list` | 零件 / 成品档案；产品图上传 ≤ 2MB（PNG/JPG/GIF/WEBP）；SKU 创建后不可修改；被引用商品不可改类型；成品「配置 BOM」整体替换（`product:bom`）；常用供应商与参考采购单价。**V2 增强**：商品分类维护弹窗与分类筛选（`product:category`）、单品安全库存预警阈值（留空回退全局阈值）、下载导入模板 / 批量导入（`product:import`）/ 导出 Excel（`product:export`） |
| 9 | `/warehouses` | 仓库管理 | `src/views/WarehouseManagement.vue` | `warehouse:list` | 概览统计卡（仓库总数、本页在库品类、删除保护）；新增（`warehouse:add`）、编辑（`warehouse:edit`）、删除（`warehouse:remove`）；有库存或业务历史的仓库受删除保护，失败时弹出「删除受限」提示 |

### 3.3 V2 企业增强

| # | 路由 | 页面 | 组件文件 | 页面权限码 | 业务功能说明 |
|---|---|---|---|---|---|
| 10 | `/transfers` | 仓库调拨 | `src/views/TransferManagement.vue` | `transfer:list` | 状态：草稿 `DRAFT` / 已调拨 `COMPLETED` / 已取消 `CANCELLED`；新建（`transfer:create`）选择调出 / 调入仓库（不可相同），展示源仓可用库存并提示超量；草稿可确认调拨（`transfer:confirm`）或取消（`transfer:cancel`）；详情弹窗 |
| 11 | `/stocktakes` | 库存盘点 | `src/views/StocktakeManagement.vue` | `stocktake:list` | 状态：草稿待审 / 已审核过账 / 已取消；新建（`stocktake:create`）选仓后「一键载入账面库存」（`/stocktakes/warehouse-items`）或手动加行，自动计算 差异 = 实盘 − 账面；审核过账（`stocktake:audit`）按盘盈 / 盘亏调整账面库存；取消（`stocktake:cancel`）；详情展示损溢差异 |
| 12 | `/disassembly` | 生产拆卸 | `src/views/DisassemblyManagement.vue` | `disassemble:list` | 拆卸单列表与详情（回库零件明细）；「执行生产拆卸」（`disassemble:create`）选择仓库、成品与数量后调用 `/disassembly/preview` 做 BOM 反向展开预览，成品未配置 BOM 时禁止拆卸；执行后成品出库、零件退回入库 |
| 13 | `/suppliers` | 供应商管理 | `src/views/SupplierManagement.vue` | `supplier:list` | 按编码 / 名称 / 联系人 / 电话与状态筛选；新增（`supplier:add`）、编辑（`supplier:edit`）、删除（`supplier:remove`）；维护编码、联系人、电话、邮箱、结算方式 / 账期、地址、启用状态 |
| 14 | `/customers` | 客户管理 | `src/views/CustomerManagement.vue` | `customer:list` | 按等级（普通 / VIP / 批发）与状态筛选；新增（`customer:add`）、编辑（`customer:edit`）、删除（`customer:remove`）；维护结算方式、默认收货地址等 |
| 15 | `/purchase-returns` | 采购退货 | `src/views/PurchaseReturnManagement.vue` | `purchase-return:list` | 按退货单号、原采购单号、供应商、仓库、日期筛选；新建（`purchase-return:create`）：选择已入库（INBOUND）采购单，加载可退明细与当前可用库存，本次退货数量不得超过「剩余可退」与「当前可用」，支持一键填满 / 清零，显示预计冲减应付；详情弹窗 |
| 16 | `/finance/receivables` | 应收账款 | `src/views/finance/ReceivablesManagement.vue` | `finance:ar:list` | `billType = RECEIVABLE`；按客户、关联销售单、核销状态（未结清 / 部分核销 / 已结清）、逾期、日期筛选；收款登记（`finance:ar:pay`）支持分笔收款，金额不可超过剩余未结余额，可「全额结清」，记录支付方式、收款时间、备注 / 回单号；账单详情含收款流水；对账单 Excel 导出 |
| 17 | `/finance/payables` | 应付账款 | `src/views/finance/PayablesManagement.vue` | `finance:ap:list` | `billType = PAYABLE`；按供应商、关联采购单等筛选；付款登记（`finance:ap:pay`）支持分笔付款与全额结清；详情含付款流水；对账单 Excel 导出 |
| 18 | `/reports` | 经营与毛利报表 | `src/views/ReportsManagement.vue` | `report:view` | 两个页签：「销售毛利分析」（按商品 / 客户 / 月份维度，销售额、参考采购成本、估算毛利、毛利率）与「进销存月报」（期初、本期入库、本期出库、期末）；ECharts 柱状 + 折线组合图 / Top 10 图；Excel 导出（`report:export`） |
| 19 | `/system/audit-logs` | 操作审计日志 | `src/views/system/AuditLogManagement.vue` | `system:audit:list` | 只增不改；按操作人、业务模块、操作动作、日期区间筛选；列表展示时间、操作人、模块、动作、变更摘要、请求接口、状态、来源 IP；详情展示目标对象 ID、HTTP 状态码与请求参数快照 |

> 4 个 V1 页面的 V2 增强点已在 3.2 表中以「**V2 增强**」标注：商品管理、采购管理、销售管理、生产组装。

### 3.4 PMP 项目管理

| # | 路由 | 页面 | 组件文件 | 页面权限码 | 业务功能说明 |
|---|---|---|---|---|---|
| 20 | `/pmp/projects` | 项目组合与立项 | `src/views/pmp/ProjectPortfolio.vue` | `pmp:project:list` | 项目列表（编码、名称、过程组阶段、健康灯、BAC、整体进度、计划周期）；立项 / 编辑 / 删除（`pmp:project:add\|edit\|remove`）；章程与详情（章程、范围说明书、SPI / CPI）；干系人登记册与权力 / 利益四象限（`StakeholderMatrix`）；项目与 ERP 单据关联 |
| 21 | `/pmp/tasks` | 任务与进度 | `src/views/pmp/TaskWorkspace.vue` | `pmp:task:list` | 按项目查看 WBS 树形列表、敏捷看板、交互甘特图（`TaskGanttChart`）；CPM 关键路径与总工期、仅看关键路径；任务新增 / 编辑 / 删除（`pmp:task:add\|edit\|remove`）；前置依赖（类型、提前 / 滞后）；工时记录与工时台账（`pmp:task:log-time`） |
| 22 | `/pmp/evm` | 挣值与成本监控 | `src/views/pmp/EvmDashboard.vue` → 实际实现 `src/views/pmp/EvmMonitor.vue` | `pmp:evm:view` | PV / EV / AC 挣值趋势 S 曲线、项目实际成本构成图（ECharts）；项目成本明细台账；录入项目成本（`pmp:evm:cost-add`），可关联单号 / 发票号与 WBS 任务 |
| 23 | `/pmp/raid` | 风险问题与变更 | `src/views/pmp/RaidWorkspace.vue` → 实际实现 `src/views/pmp/RaidControl.vue` | `pmp:risk:manage` | 风险台账与风险热力矩阵（`RiskHeatMatrix`，概率 × 影响，高危 ≥ 15、中高危 ≥ 6，`pmp:risk:manage`）；问题台账（严重度、根因、解决方案，`pmp:issue:manage`）；变更申请（`pmp:change:manage`）与审批（`pmp:change:approve`） |
| 24 | `/pmp/lessons` | 项目复盘与经验库 | `src/views/pmp/LessonsLearned.vue` | `pmp:lesson:list` | 全文搜索；按项目、经验分类、过程组、标签筛选；详情全文（情景与问题描述、改进建议）；新增 / 编辑 / 删除（`pmp:lesson:add\|edit\|remove`） |

### 3.5 AI 助手、登录 / 安全 2FA 与系统管理

| # | 路由 | 页面 | 组件文件 | 页面权限码 | 业务功能说明 |
|---|---|---|---|---|---|
| 25 | `/ai` | AI 助手 | `src/views/ai/index.vue` | 无权限码，要求 `auth.aiEnabled` | 会话列表（搜索、新建、重命名、删除）、对话面板（Markdown 渲染）、AI 确认卡片（单张保存 / 确认 / 取消、整组确认）；移动端会话列表改为顶部按钮打开的历史会话弹层。其他页面右下角有「打开 AI」悬浮抽屉 `AiAssistantDrawer` |
| 26 | `/system/users` | 用户管理 | `src/views/system/UserManagement.vue` | `system:user:list` | 按用户名、姓名、角色、状态筛选；新增（`system:user:add`）、编辑（`system:user:edit`）、分配角色与多选可访问仓库（`system:user:assign`）、重置密码（`system:user:reset-password`）、强制取消 2FA（`system:user:2fa`）、删除（`system:user:remove`） |
| 27 | `/system/roles` | 角色管理 | `src/views/system/RoleManagement.vue` | `system:role:list` | 角色新增 / 编辑 / 删除（`system:role:add\|edit\|remove`）；内置 `admin` 角色受保护（不可删除、编码不可改、默认全权限无需分配）；权限分配（`system:role:assign`）使用 `el-tree` 复选框（`check-strictly=false`，父子联动），保存时合并全选与半选节点 `getHalfCheckedKeys()`，保证父级目录一并授权 |
| 28 | `/system/menus` | 菜单管理 | `src/views/system/MenuManagement.vue` | `system:menu:list` | 树表维护目录（type 1）/ 菜单（type 2）/ 按钮（type 3）；字段：上级菜单、类型、名称（≤ 60 字）、路由地址、组件路径、权限标识、图标、排序；校验规则：页面菜单必填路由地址与组件路径，按钮必填权限标识；新增 / 编辑 / 删除（`system:menu:add\|edit\|remove`） |
| 29 | `/system/settings` | 系统设置 | `src/views/system/SystemSettings.vue` | `system:setting:view` | 3 个 Tab：① 站点信息（Logo、Favicon、站点名称 / 短名称、公司、邮箱、描述、登录页标题 / 标签 / 说明、版权）+ 实时品牌预览；② AI 接口（启用开关、接口协议如 OpenAI Responses API、Base URL、模型名称、「获取模型」、请求超时、API Key 仅显示掩码，留空不修改）；③ 系统参数（库存预警阈值，须为正整数）。保存需 `system:setting:edit` |
| — | `/login` | 登录 | `src/views/login/index.vue` | 公开 | 用户名密码登录；若返回 `requires2fa` 则进入第二步，使用 `OtpInput` 输入动态码并调用 `/auth/2fa/verify`；支持返回账号登录、主题切换、站点品牌展示；登录后按 `redirect` 回跳 |
| — | `/403`、404 | 错误页 | `src/views/error/ErrorPage.vue` | — | 无权访问 / 页面不存在 |

安全设置（2FA 绑定 / 关闭、修改密码）以弹窗形式由 `src/components/auth/SecuritySettingsDialog.vue` 提供，不属于独立路由。

---

## 4. 桌面端侧边栏 6 项强制交互与移动端 6 项适配

### 4.1 桌面端侧边栏 6 项强制交互

实现主体：`src/components/layout/AppSidebar.vue`（仅桌面端由 `AppLayout` 渲染），状态：`src/stores/sidebar.ts`，菜单数据：`src/router/menu.ts`。

| # | 交互 | 代码落点 | 关键实现 | 维护注意事项 |
|---|---|---|---|---|
| 1 | 滑动式选中指示器 | `AppSidebar.vue` 中 `indicator`、`measureIndicator()`、`trackIndicator()`、`offsetWithin()`、`isTopTarget()`、`isChildTarget()`；模板 `.sb-indicator`；样式 `.sb-indicator.is-ready` | 通过 `[data-indicator-target="true"]` 找到当前选中项（子项展开时定位到子项，折叠或父级收起时定位到父级），用 `offsetTop` 链计算相对 `.sb-list` 的位置，以 `transform: translateY()` + `height` 平滑滑动；展开 / 折叠动画期间用 `requestAnimationFrame` 连续跟踪约 420ms；`ResizeObserver` 监听列表尺寸变化 | 不要删除 `data-indicator-target`、`data-top-key` 属性；修改菜单项高度或 padding 后需确认指示器仍对齐；`.sb-list` 必须保持 `position: relative`；首次定位前 `ready=false` 不加过渡，避免从顶部飞入 |
| 2 | 平滑折叠 / 展开 | `sidebar.toggleCollapsed()` / `setCollapsed()`；样式 `.sb { transition: width .32s var(--erp-ease) }`、`.sb-fade` | 展开宽度取 `sidebar.width`，折叠宽度固定 `SIDEBAR_COLLAPSED = 68`；文字、品牌副标题、分区标题通过 `.sb-fade` 淡出并左移；折叠状态持久化到 `smart-erp:sidebar-collapsed`；折叠时关闭子菜单并关闭 flyout | 折叠按钮在侧边栏底部 `.sb-collapse`；拖拽调宽时加 `.is-resizing` 关闭宽度过渡，避免拖动滞后，勿移除该规则 |
| 3 | 手风琴二级菜单 | `expanded`（单值 `string \| null`）、`toggleGroup()`；模板 `.sb-sub` / `.sb-sub.is-open`；样式 `grid-template-rows: 0fr → 1fr` | 同一时间只展开一个目录；路由变化时自动展开当前页所属目录；子项按 `--i` 递增延迟依次出现；箭头 `.sb-arrow.is-open` 旋转 90° | 若改为允许多个目录同时展开，需要同步修改指示器定位与键盘导航逻辑 |
| 4 | 折叠态悬浮二级导航（Flyout） | `flyout`、`openFlyout()`、`closeFlyout()`、`scheduleCloseFlyout()`、`onTopEnter()`、`onFlyoutKey()`；`<Teleport to="body">` 的 `.sb-flyout` | 仅在折叠态生效：鼠标进入目录项打开（`pointerenter`），离开后延迟 180ms 关闭，移入浮层取消关闭；点击折叠态目录也会打开；触屏或 `clickOnly` 时不响应 hover，改为点击；支持方向键、Esc、点击外部关闭；无子项时以 tooltip 形式显示标题 | 浮层挂到 `body`，位置按 `aside` 右边缘 + 8px 计算并限制在视口内；滚动导航或窗口 resize 时关闭；不要把 hover 作为唯一入口 |
| 5 | 拖拽调整宽度 | `startResize()`、`onResizeKey()`、双击复位；模板 `.sb-resizer`；`sidebar.setWidth()` | Pointer Events + `setPointerCapture`；范围 `SIDEBAR_MIN=200` ~ `SIDEBAR_MAX=360`，默认 248；拖动中不持久化，松手时 `setWidth(width, true)` 写入 `smart-erp:sidebar-width`；键盘 ←/→ 每次 10px（Shift 40px），Home 或双击恢复默认；折叠态不渲染拖拽条 | 读取的历史宽度会经 `clamp` 限制；`resizing` 状态用于禁用过渡 |
| 6 | 拖拽排序一级菜单 | `startDrag()`、`moveByKeyboard()`、`dragOrder`、`suppressClick`、`DRAG_THRESHOLD = 6`；`<TransitionGroup name="sb-sort">`；`sidebar.setOrder()` / `resetOrder()` | 在一级菜单按钮上 `pointerdown` 开始，移动超过 6px 才进入拖拽，避免误触点击；按各项 `offsetTop` 中点计算落点并实时重排，被拖项用 `translateY` 跟随指针；其他项通过 `.sb-sort-move` 平滑移动；结束后保存一级菜单 key 顺序到 `smart-erp:menu-order`；`Alt + ↑/↓` 可键盘排序；有自定义顺序时显示「重置排序」 | 触摸指针（`pointerType === 'touch'`）不启用拖拽；拖拽结束后用 `suppressClick` 吞掉随后的 click，勿删除；排序只作用于一级项，新增一级菜单后旧顺序中不存在的 key 会排在后面 |

通用注意：
- 侧边栏菜单来自 `sidebar.items`（RBAC 过滤 + 自定义排序），修改菜单结构请改 `router/menu.ts` 或后端菜单数据，不要在 `AppSidebar.vue` 中硬编码。
- 组件在卸载时会断开 `ResizeObserver`、取消 `requestAnimationFrame`、移除全局事件监听，新增监听时同样要在 `onBeforeUnmount` 清理。
- 业务模块开发原则上不修改 `src/components/layout/` 与 `src/layouts/`。

### 4.2 移动端 6 项适配

断点：`src/composables/useBreakpoint.ts` 中 `MOBILE_BREAKPOINT = 768`，`isMobile = width < 768`；CSS 使用 `@media (max-width: 767.98px)`。`clickOnly = isMobile || 触屏（(hover: none), (pointer: coarse)）`，`hoverTrigger` 在此情况下为 `'click'`。

组件统一入口：`import { MobileFilterBar, ResponsiveDataView, MobileBottomActionBar, ResponsiveDialog, MobileDrawerSidebar, BottomSheet, AdaptiveTooltip, useBreakpoint } from '@/components/mobile'`。

| # | 适配项 | 代码落点 | 关键实现 | 维护检查点 |
|---|---|---|---|---|
| 1 | 抽屉式侧边栏 | `src/components/mobile/MobileDrawerSidebar.vue`，由 `src/layouts/AppLayout.vue` 在 `isMobile` 时挂载；开关状态 `sidebar.mobileOpen`，顶栏汉堡按钮打开 | `Teleport` 到 body，左侧滑入，宽度 `min(84vw, 300px)`；点击遮罩、关闭按钮、Esc、路由变化时关闭；打开时锁定 `body` 滚动并聚焦面板，关闭后恢复焦点；目录手风琴展开，菜单项 `min-height: 44px`；底部 `UserMenu` | 业务页无需重复引入；`AppLayout` 监听 `isMobile` 变为 false 时关闭抽屉 |
| 2 | 搜索 + 底部筛选抽屉 + 可关闭标签 | `src/components/mobile/MobileFilterBar.vue` + `BottomSheet.vue` | 移动端：搜索框 + 「筛选」按钮（角标显示 `chips.length`），筛选控件放入 `BottomSheet` 底部弹层，底部「重置 / 确定」；已选条件以 `chips: { key, label }[]` 展示为可关闭标签，点击触发 `remove-chip(key)`，页面需清除对应条件并重新查询；桌面端：搜索 + `filters` 插槽内联 + 「查询 / 重置」+ `extra` 插槽 | `filters` 插槽同时用于桌面与移动，插槽参数 `{ mobile }` 可用于区分；移动端弹层内 `el-select / el-input / el-date-editor` 自动 100% 宽 |
| 3 | 表格转卡片 | `src/components/mobile/ResponsiveDataView.vue` | 桌面渲染 `#table="{ data, loading }"` 插槽（`el-table`），移动端渲染 `#card="{ row, index }"` 插槽的卡片列表；内置空状态；分页：桌面 `el-pagination`，移动端「上一页 / 下一页」；支持 `v-model:page`、`v-model:pageSize`、`@change` | 新增列表必须同时提供 `table` 与 `card` 两个插槽，卡片中保留关键字段与行操作按钮 |
| 4 | 底部固定常用操作 + 更多 | `src/components/mobile/MobileBottomActionBar.vue` | 移动端 `Teleport` 固定在屏幕底部（含安全区），按权限过滤后的 `actions` 取前 `primaryCount`（默认 2）个作为主按钮，其余收入「更多」底部弹层；自动插入占位高度；设置 `--erp-bottom-bar: 64px`，使「打开 AI」悬浮按钮上移避免遮挡；桌面端渲染为普通按钮组（`showOnDesktop`） | `ActionItem.permission` 用于权限控制；卸载时会移除 `--erp-bottom-bar`；内容区底部已预留 `padding-bottom: 88px` |
| 5 | 全屏单列弹窗 + 底部固定保存 | `src/components/mobile/ResponsiveDialog.vue` | 基于 `el-dialog`，移动端 `:fullscreen="isMobile"` 并加 `is-mobile-dialog`：`100vw × 100dvh`，头部固定、内容区滚动、底部按钮固定（含安全区）且等宽；`el-form-item` 标签置顶，`el-row/el-col` 与 `.grid` 强制单列，选择器 / 日期 / 数字输入 100% 宽；默认 `destroy-on-close`、点击遮罩不关闭；事件 `confirm` / `cancel` / `closed`，`footer` 插槽可自定义 | 详情类弹窗可设 `showFooter=false` 或自定义 footer（如「关闭」「打印」）；不要在弹窗内部再写固定宽度的多列布局 |
| 6 | 触控尺寸、输入字号与点击触发 | `src/styles/mobile.css`、`useBreakpoint.ts`、`src/components/mobile/AdaptiveTooltip.vue` | 移动端 `button`、`[role=button]`、`.el-button`、分页、下拉项、Tab、复选 / 单选 / 开关、弹窗关闭按钮、数字输入加减按钮等 `min-height/min-width: 44px`；`input / textarea / select` 及 Element Plus 输入类 `font-size: 16px !important`（防止 iOS 聚焦自动放大）；`.hover-reveal` 在移动端常驻显示；`@media (hover: none)` 禁用 hover 位移；`AdaptiveTooltip` 按 `hoverTrigger` 切换 hover / click | 自定义可点击元素加 `erp-tap` 类以获得 44px 触控区；仅 hover 出现的操作加 `hover-reveal`；提示类交互优先使用 `AdaptiveTooltip` 或点击触发 |

覆盖情况：27 个列表 / 管理类视图使用了 `MobileFilterBar`、`ResponsiveDataView`、`MobileBottomActionBar`；`ResponsiveDialog` 用于各业务弹窗及安全设置弹窗。数据看板、系统设置、AI 助手、登录页为非标准列表页，通过各自的 `@media (max-width: 767.98px)` 样式适配（系统设置使用了 `MobileBottomActionBar`；AI 助手在移动端将会话列表改为弹层）。

移动端维护清单：
- [ ] 新页面使用 `MobileFilterBar` + `ResponsiveDataView` + `MobileBottomActionBar` + `ResponsiveDialog`，不直接裸用 `el-table` / `el-dialog` 作为唯一展示。
- [ ] 在 375px 宽度下检查：无横向滚动、按钮可点区域 ≥ 44px、输入框字号 ≥ 16px、底部操作栏不遮挡内容与 AI 按钮。
- [ ] 筛选 chips 的 `key` 与清除逻辑一一对应，关闭标签后列表刷新。
- [ ] 所有 hover 交互在触屏下有点击等价入口。

---

## 5. ECharts 图表、A4 打印工具与二次开发 / 联调交接指引

### 5.1 ECharts 使用情况

| 页面 | 文件 | 引入方式 | 图表 | 自适应 | 深色模式 | 卸载清理 |
|---|---|---|---|---|---|---|
| 数据看板 | `src/views/dashboard/index.vue` | 按需：`echarts/core` + `LineChart` + `GridComponent`、`TooltipComponent` + `CanvasRenderer` | 近 7 天销售趋势折线图 | `ResizeObserver` → `chart.resize()` | `watch(() => theme.isDark, renderChart)`，按 `theme.isDark` 选择坐标轴 / 网格颜色 | `ro.disconnect()`、`chart.dispose()` |
| 经营与毛利报表 | `src/views/ReportsManagement.vue` | 按需：`echarts/core` + `BarChart`、`LineChart` + `GridComponent`、`LegendComponent`、`TooltipComponent` + `CanvasRenderer` | 毛利分析：柱状（销售额、估算成本）+ 折线（估算毛利）；进销存月报：商品出入库与期末库存 Top 10 | `ResizeObserver` | 同上，tooltip 背景 / 边框 / 文字随主题切换 | 同上 |
| 挣值与成本监控 | `src/views/pmp/EvmMonitor.vue` | 全量：`import * as echarts from 'echarts'` | PV / EV / AC 挣值趋势 S 曲线、项目实际成本构成图 | `ResizeObserver` 同时 resize 两个图 | 当前代码未监听 `theme.isDark` | `resizeObserver.disconnect()`、`sCurveChart.dispose()`、`pieChart.dispose()` |

构建时 `echarts` 被单独拆包（`manualChunks.echarts`）。

新增图表建议：
1. 优先使用按需引入（`echarts/core` + `use([...])`），减小包体。
2. 容器必须有明确高度；在 `onMounted` + `nextTick` 后 `echarts.init`。
3. 使用 `ResizeObserver` 监听容器尺寸（侧边栏拖拽调宽、折叠、窗口变化都会改变容器宽度），不要只监听 `window.resize`。
4. 监听 `useThemeStore().isDark`，在主题变化时重新 `setOption`。
5. 在 `onBeforeUnmount` 中 `disconnect()` 与 `dispose()`，避免内存泄漏。
6. 移动端可结合 `useBreakpoint().isMobile` 调整图例位置、grid 边距与字号。

### 5.2 新增可打印单据

1. 在页面中准备打印内容：一个带 `ref` 的容器，内部使用 `print.ts` 约定的类名（`.print-header`、`.print-doc-title`、`.print-meta`、`.print-table`、`.print-total-row`、`.print-remark`、`.print-signs`、`.print-footer-note`）。可参考 `PurchaseManagement.vue`、`SalesManagement.vue`、`AssemblyManagement.vue` 的「打印预览」弹窗。
2. 用 `ResponsiveDialog` 做打印预览，footer 放「关闭」与「打印」按钮，打印按钮按对应权限控制。
3. 引入并调用：

```ts
import { printElement } from '@/utils/print'

const printSheetRef = ref<HTMLElement>()
function doPrint() {
  if (!printOrder.value) return
  printElement(printSheetRef.value ?? null, `调拨单-${printOrder.value.transferNo}`)
}
```

4. 公司抬头使用 `useSiteStore().settings.companyName`。
5. 预览弹窗内如需屏幕样式，可在页面 scoped 样式中补充，并在 `@media print` 中去掉边框与内边距；真正打印时使用的是 iframe 内的 `PRINT_CSS`，页面样式不会带入 iframe，因此打印专用样式应优先复用 `PRINT_CSS` 中的类名。若需要新增打印类，需修改 `src/utils/print.ts`（属于公共工具，修改前请与架构负责人确认）。
6. 打印内容通过 `innerHTML` 复制，动态表单控件的当前值不会体现在 `innerHTML` 中，打印区域应使用纯文本展示。

### 5.3 新增业务页面步骤

1. **确认契约**：查阅 `F:\ERP\docs` 下对应的接口契约与规格，确认接口路径、字段、权限码。
2. **API 模块**：在 `src/api/<module>.ts` 中使用 `get / post / put / patch / del / downloadExcel / uploadFile`（来自 `@/utils/request`）封装接口并定义类型；返回值已解包为 `data`。
3. **页面组件**：在 `src/views/` 下新建 `.vue`，使用 `@/components/mobile` 组件满足移动端 6 项适配；操作按钮使用 `v-permission` 或 `ActionItem.permission` 绑定权限码（优先引用 `PERMISSIONS` 常量）。
4. **权限码与菜单种子**：新增权限码需同步到 `src/constants/permissions.ts`，并在数据库菜单 / 权限种子（如 `V4__erp_v2_seed.sql`、`V6__pmp_seed.sql` 或后续迁移）中登记菜单的 `path`、`component`（相对 `src/`，如 `views/XxxManagement.vue`）与 `permission`。`permissions.ts` 与路由由架构负责人统一维护时，业务开发者提交需求由其合并。
5. **路由注册**：在 `src/router/modules.ts` 的 `PAGE_MODULES` 中登记 `path / name / title / permission / component / icon`，必要时在 `router/menu.ts` 的 `DEFAULT_MENUS` 中加入兜底菜单。即使未登记，后端菜单返回的页面也会经 `resolveView` 动态加载，但标题、权限与兜底菜单可能不完整，建议显式登记。
6. **构建校验**：在 `F:\ERP\frontend` 执行 `npm run build`，确保 `vue-tsc` 与 `vite build` 零报错；然后通过 `node F:\ERP\scripts\preview-server.cjs` 在桌面与 375px 移动宽度下验证。

### 5.4 联调与常见问题

| 现象 | 可能原因 | 处理 |
|---|---|---|
| `npm run dev` 下接口 404 / 返回其他系统数据 | Vite 代理目标为 `127.0.0.1:8080`，而 ERP 后端在 18080 | 使用构建产物 + `preview-server.cjs`，或经确认后调整代理目标 |
| 页面能打开但接口返回 502「上游服务暂不可用」 | 18080 上的 ERP 后端未启动 | 按 `DEPLOYMENT_RUNBOOK.md` 启动后端并确认 `/api/v1/settings/public` 可访问 |
| 5173 端口被占用 | 开发服务器与预览服务共用 5173 | `netstat -ano \| findstr :5173` 查看占用进程 |
| 修改代码后预览无变化 | 预览服务托管 `dist/`，未重新构建 | 重新执行 `npm run build` |
| 刷新子路由出现 404 | 静态服务器不支持 SPA 回退 | 使用 `preview-server.cjs` 或配置回退到 `index.html` |
| 登录后立即被踢回登录页 | token 过期或接口返回 `40101` / 401 | 重新登录；检查本地时间与 `smart-erp:token-expires-at` |
| 菜单点击后显示「该业务页面正在开发中」 | 菜单 `component` 与实际文件路径不一致且无别名 | 核对 `component` 是否相对 `src/`，必要时补充 `COMPONENT_ALIASES` |
| 按钮不显示 | 当前角色缺少对应权限码 | 在角色管理中分配权限；`admin` 角色默认放行 |
| 访问页面跳到 `/403` | 路由 `meta.permission` 不满足 | 检查角色权限与 `PAGE_MODULES.permission` |
| Excel 导出提示业务错误 | 后端以 JSON 返回错误，`downloadExcel` 已解析提示 | 根据提示检查筛选条件或权限 |
| 移动端弹窗 / 底部栏被遮挡 | 自定义固定定位元素未考虑 `--erp-bottom-bar` 与安全区 | 参考 `AiAssistantDrawer` 使用 `bottom: calc(... + var(--erp-bottom-bar) + env(safe-area-inset-bottom))` |

### 5.5 协作边界

- 业务模块开发只修改业务 `views` 与业务 `api` 模块。
- `src/router/`、`src/constants/permissions.ts`、`src/components/layout/`、`src/layouts/`、`src/components/mobile/` 等公共基础设施由前端架构负责人统一维护。
- 后端代码与数据库迁移不在前端交接范围内，接口变更需先更新接口契约再同步前端。
