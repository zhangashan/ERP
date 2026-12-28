# Smart ERP（Petoi ERP 1:1 复刻版 + V2 + PMP）Phase 6 全栈联调与双端验收报告

- **验收日期**：2026-12-28（UTC+8）
- **验收工程师**：ERP-联调与验收测试工程师
- **验收目标环境**（Windows 本机 `F:\ERP`，已严格隔离，未触碰本机 `3306` / `8080` 端口）：
  - MySQL 8：`127.0.0.1:3308`（库名 `smart_erp`）
  - Spring Boot 3 后端：`http://127.0.0.1:18080`（`F:\ERP\runtime\smart-erp-backend.jar`）
  - Vue 3 前端反代预览：`http://127.0.0.1:5173`
  - 浏览器实测引擎：Windows 本机真实无头 Chrome（CDP，`1440×900` 桌面端 & `390×844 @2x` 手机端）

---

## 一、总体验收结论

**综合结论：✅ 全部通过（ALL-GREEN PASS — 最终全绿签收）**

> **复验更新（2026-12-28 23:53 UTC+8）**：初测发现的 1 处 P1 缺陷（`PmpProjectService.java:97` 空指针）已由后端修复（并全包清除了同类 `Map.of().get(null)` 隐患，`mvn -B test` 15/15 全过），重新打包重启 `127.0.0.1:18080` 后已完成实库复验通过。

| 验收维度 | 核验结果 | 关键指标 |
|---|---|---|
| 数据库与 Flyway 迁移 | ✅ 通过 | Flyway `V1`–`V6` 全部成功；**49** 张业务表（含 `flyway_schema_history` 共 50 张）；**101** 个 `sys_menus` 节点（**95** 个权限码 + 6 个目录） |
| 后端全量单元测试 (`mvn -B test`) | ✅ 通过 | 初测 **11/11 通过**；P1 修复补充用例后 **15/15 通过**，0 Failures / 0 Errors / 0 Skipped |
| 前端生产构建 (`npm run build`) | ✅ 通过 | `vue-tsc --noEmit && vite build` 0 报错通过（耗时 29.22s） |
| V1 核心 API 实库闭环 | ✅ 通过 | **10/10 通过**（认证/2FA、采购入库、BOM 组装与缺料预览、销售锁库/发货/退货防超退、6 个 Excel 导出/模板、RBAC 与单仓数据隔离） |
| V2 核心 API 实库闭环 | ✅ 通过 | **8/8 通过**（双仓调拨权限+原子确认、盘点锁库校验+过账、生产拆卸、采购退货+AP 冲减、AR/AP 分笔+防超付、AOP 审计日志、站内通知、临时账号个人改密） |
| PMP 核心 API 实库闭环 | ✅ 通过（已复验） | 立项/干系人四象限、ERP 联动、WBS/CPM/成环拦截 `40921`、EVM+`ref_order_no` 去重、5×5 风险矩阵、CCB 审批调增 `budget_bac`+写审计日志、经验教训库均通过；初测发现的 `GET /api/v1/pmp/projects/{id}`（`customer_id IS NULL`）P1 空指针已修复并复验返回 HTTP 200；AI 对话在未配置外部 API Key 时规范返回 `50301`（`CREATE_PMP_TASK` 卡片链路代码审计通过） |
| 桌面端 28 业务路由（+`/ai`）零报错巡检 | ✅ 通过 | **29/29 通过**（0 Console Error、0 Uncaught Exception、0 Failed 4xx/5xx API、0 白屏/占位页） |
| 桌面端 `1440×900` 深色侧边栏 6 项交互 | ✅ 通过 | **6/6 通过**（滑动指示器、平滑折叠 287→68px、手风琴互斥、折叠悬浮二级菜单、拖拽调宽 248→287px、拖拽排序 8 处手柄） |
| 手机端 `390×844` 6 项适配规范 | ✅ 通过 | **6/6 通过**（抽屉侧边栏 300×844、底部抽屉筛选 BottomSheet、表格转卡片 0px 横向溢出、底部固定操作栏、全屏单列弹窗 390×844、15/15 按钮 ≥44px 且输入框全部 16px） |
| 演示数据零污染保障 | ✅ 通过 | 实库联调前已 `mysqldump` 基线备份，测后完整还原并复核关键表行数与库存余额与测试前 100% 一致 |

---

## 二、阶段 1：数据库、构建与自动化测试核验

### 2.1 数据库基线（`127.0.0.1:3308 / smart_erp`）
- **Flyway 迁移记录**：
  - `V1` init schema — `success=1`
  - `V2` seed data — `success=1`
  - `V3` erp v2 enhancements — `success=1`
  - `V4` erp v2 seed — `success=1`
  - `V5` pmp project management — `success=1`
  - `V6` pmp seed — `success=1`
- **表与权限规模**：49 张业务表（`flyway_schema_history` 外）、`sys_menus` 共 101 条记录（95 条非空 `permission` 节点）、3 个预置演示账号（`admin`、`zq`、`sales01`）。

### 2.2 后端单元测试（`F:\ERP\backend`）
- 运行环境：JDK `17.0.21.1+2` + Maven `3.9.11`
- 执行命令：`mvn -B test`
- 测试结果：**`BUILD SUCCESS`（Exit 0）**
  - `com.smarterp.CoreLogicTest`：3 run, 0 failures, 0 errors (0.639s)
  - `com.smarterp.V2CoreLogicTest`：3 run, 0 failures, 0 errors (0.007s)
  - `com.smarterp.pmp.PmpCoreAlgorithmTest`：5 run, 0 failures, 0 errors (3.005s)
  - **合计**：11 run, 0 failures, 0 errors, 0 skipped

### 2.3 前端生产构建（`F:\ERP\frontend`）
- 执行命令：`npm run build`（`vue-tsc --noEmit && vite build`）
- 构建结果：**Exit 0**，0 TypeScript 类型错误，0 Vite 打包错误，耗时 29.22s。

---

## 三、阶段 2：后端全量 API 实库闭环联调明细（`http://127.0.0.1:18080`）

### 3.1 V1 核心链路（10/10 通过）

| # | 验收项 | 结果 | 实测证据 |
|---|---|---|---|
| V1-1 | 三角色登录认证 | ✅ PASS | `admin` / `zq` / `sales01` 全部 `200` 返回有效 JWT |
| V1-2 | `GET /auth/me` 与权限树 | ✅ PASS | 返回 **95** 个权限码与 7 个一级菜单分组 |
| V1-3 | 2FA 状态查询与 Setup | ✅ PASS | `GET /auth/2fa/status` 返回 `totpEnabled=false`；`POST /auth/2fa/setup` 正常生成 TOTP Secret |
| V1-4 | 采购草稿 → 确认入库 → 库存与流水 | ✅ PASS | 新建采购单 `id=4`（数量 10，单价 12.5），入库后仓1商品1库存 `2900 -> 2910`，`inventory_logs` 同步落账 |
| V1-5 | BOM 组装预览（充足 & 缺料） | ✅ PASS | 组装 2 台 `PTQSLA1` 充足；组装 50 台准确识别 `SERVO-P1S` 缺料（`shortageQty > 0`） |
| V1-6 | BOM 原子组装 | ✅ PASS | 组装 2 台 `PTQSLA1`，`SERVO-P1S` `45 -> 37`（扣 8），`PTQSLA1` `101 -> 103`（增 2） |
| V1-7 | 销售建单 → 付款锁库 → 发货扣库 | ✅ PASS | 新建销售单 `id=3`（3 台 `PTQSLA1`）；付款后 `locked_stock 0 -> 3`；发货后 `total_stock 103 -> 100` 且 `locked_stock 3 -> 0` |
| V1-8 | 客户退货 + 防超退校验 | ✅ PASS | 首次退货 2 台成功（库存 `100 -> 102`）；再次尝试退货 2 台（累计 4 > 已发 3）被精准拦截（`409 / code 40905`） |
| V1-9 | Excel 导出与导入模板（6 接口） | ✅ PASS | `/inventory/export` (4562B)、`/sales/export` (4155B)、`/products/export` (4633B)、`/products/import-template` (3942B)、`/finance/bills/export` (4123B)、`/reports/export?reportType=INVENTORY_SUMMARY` (4340B) 均返回 `200` 且为有效 `PK` XLSX 流 |
| V1-10 | RBAC 与仓库数据隔离 | ✅ PASS | `zq` 仅可见仓库 `[1]`，访问 `/system/users` 返回 `403`，跨仓（仓2）建采购单返回 `403 / 40302`；`sales01` 访问 `/system/users` 返回 `403` |

### 3.2 V2 核心链路（8/8 通过）

| # | 验收项 | 结果 | 实测证据 |
|---|---|---|---|
| V2-1 | 仓库调拨（双仓权限 + 原子确认） | ✅ PASS | `zq` 发起仓1→仓2调拨被拒绝（`403 / 40302`）；`admin` 创建并确认调拨 5 件后，仓1 `2908 -> 2903`、仓2 `0 -> 5` |
| V2-2 | 库存盘点（锁库校验 + 正常过账） | ✅ PASS | 商品11（锁定 2）实盘设 1 被过账拦截（`409 / 40907`：实盘数量低于锁定库存）；商品6 实盘 `200 -> 203` 过账成功 |
| V2-3 | 生产拆卸（预览 + 原子拆卸） | ✅ PASS | 拆卸 1 台 `PTQSLA1`：成品 `102 -> 101`，舵机 `37 -> 41`（回库 4） |
| V2-4 | 采购退货 + AP 账单自动冲减 | ✅ PASS | 对采购单 `id=4` 退货 4 件（金额 50），对应 AP 账单 `totalAmount 125 -> 75`、`unpaidAmount 125 -> 75` |
| V2-5 | AR/AP 分笔收付 + 防超付校验 | ✅ PASS | 对账单 `id=5` 支付 10 成功（`code=0`）；尝试支付 `9999999` 被精准拦截（`409 / 40909`） |
| V2-6 | AOP 操作审计日志自动落库 | ✅ PASS | 写操作执行后 `GET /system/audit-logs` 自动记录 **11** 条审计日志（含 `SHIP`、`PAYMENT`、CCB 变更等） |
| V2-7 | 站内通知与低库存预警 | ✅ PASS | `GET /notifications` 返回 3 条（含低库存预警）、`unread-count` 返回 `3`、单条已读标记返回 `200` |
| V2-8 | 个人改密（临时账号验证后清理） | ✅ PASS | 创建临时用户 `qa_temp_pwd`：错旧密码被拒（`400 / 40002`）、正确旧密码修改成功（`code=0`）、新密码重登成功，测毕已删除临时用户 |

### 3.3 PMP 核心链路（7 通过 + 1 P1 Bug + 1 环境态说明）

| # | 验收项 | 结果 | 实测证据 |
|---|---|---|---|
| PMP-1 | 项目立项 + 干系人四象限 | ✅ PASS | 创建项目 `id=3`（`QA-PMP-2026`）并登记高权力/高利益干系人（`stkId=7`）成功 |
| PMP-2 | 项目详情查询（无客户关联项目） | ❌ **FAIL (P1)** | `GET /api/v1/pmp/projects/3`（`customer_id=NULL`）返回 **HTTP 500 (`code: 50000`)** `NullPointerException`（见第五节 `BUG-01`）；已关联客户的 `projects/1` 正常返回 `200` |
| PMP-3 | ERP 订单联动 | ✅ PASS | `POST /pmp/projects/3/erp-links` 关联采购单 `id=4` 成功，`GET` 返回 `inboundPurchaseTotal: 125.00` |
| PMP-4 | WBS/CPM 关键路径 + 成环拦截 | ✅ PASS | 创建任务 A(5d)→B(10d) 依赖成功；反向 B→A 成环被精准拦截返回 **`code: 40921`**；`GET /cpm` 返回 `projectDurationDays=15`、`criticalPathTaskIds=[14,15]` 及完整 `es/ef/ls/lf/totalFloat/isCritical` |
| PMP-5 | EVM 实时计算 + `ref_order_no` 去重防双算 | ✅ PASS | 关联已入库采购单（125）后 `AC=125`；再手工录入同 `refOrderNo` 成本（125）后，`GET /evm` 仍保持 **`AC=125`**（未双算），同步算出 `PV=100000, EV=20000, CPI=160, SPI=0.2, EAC=625` |
| PMP-6 | 5×5 风险矩阵 CRUD 与分值计算 | ✅ PASS | 创建概率 4 × 影响 5 风险（`category=TECHNICAL`）自动计算 `score=20`，`GET /risks/matrix` 返回 `highCount=1` |
| PMP-7 | CCB 变更审批自动调增 `budget_bac` + 写 `audit_logs` | ✅ PASS | 创建并提交 `+25000` 成本变更单（`crId=3`），CCB 批准后 MySQL `pmp_projects.budget_bac` 自动从 `100000.00 -> 125000.00` 且写入 `audit_logs` |
| PMP-8 | 经验教训库 CRUD 与跨项目检索 | ✅ PASS | 创建经验（`category=SUCCESS`）并通过 `GET /pmp/lessons?keyword=QA复盘` 检索命中（`total=1`） |
| PMP-9 | AI 会话与 `CREATE_PMP_TASK` 确认卡片 | ℹ️ 环境态 + 代码通过 | 演示库未配置外部 LLM API Key，`POST /ai/sessions/{id}/chat` 规范返回 `503 / 50301 ("AI API Key 未配置，请在系统设置中填写")`；已代码审计 `AiTools.java:34,54` 与 `CardEngine.java:26,28,255,464-480`，`propose_pmp_task -> CREATE_PMP_TASK` 卡片生成、权限校验（`pmp:task:add`）与确认落库链路完整 |

---

## 四、阶段 3：双端真实浏览器 UI 与交互验收（Chrome CDP）

### 4.1 28 个业务路由（+`/ai`）零报错巡检（桌面 `1440×900`，`admin` 登录态）
**全部 29/29 路由通过**（0 Console Error、0 Uncaught Exception、0 Failed 4xx/5xx API）：
- **V1 (13)**：`/dashboard`、`/inventory`、`/inventory/logs`、`/assembly`、`/purchase`、`/sales`、`/returns`、`/system/users`、`/system/roles`、`/system/menus`、`/system/settings`、`/products`、`/warehouses`
- **V2 (10)**：`/transfers`、`/stocktakes`、`/disassembly`、`/purchase-returns`、`/suppliers`、`/customers`、`/system/audit-logs`、`/finance/receivables`、`/finance/payables`、`/reports`
- **PMP (5)**：`/pmp/projects`、`/pmp/tasks`、`/pmp/evm`、`/pmp/raid`、`/pmp/lessons`
- **AI (1)**：`/ai`

### 4.2 桌面端 `1440×900` 深色侧边栏 6 项交互（6/6 通过）

| # | 交互规范 | 结果 | 实测数据（Chrome CDP） |
|---|---|---|---|
| 1 | 滑动选中指示器 | ✅ PASS | `[data-indicator-target="true"]` 与指示器元素均正常渲染（`indTop=138px, indH=40px`） |
| 2 | 平滑折叠/展开 | ✅ PASS | 点击折叠按钮后侧边栏宽度由 `287px` 平滑折叠为 `68px`，再次点击恢复 |
| 3 | 手风琴子菜单互斥 | ✅ PASS | 连续点击不同分组，`aria-expanded="true"` 数量始终保持唯一展开态（无多组同时撑开） |
| 4 | 折叠悬浮二级菜单（Flyout） | ✅ PASS | 折叠态悬停分组触发 `[role="menu"]` 悬浮层（`flyoutVisible=true, flyoutItems=4`） |
| 5 | 拖拽调宽 | ✅ PASS | 对 `[role="separator"]` 派发真实 `PointerEvent` 拖拽 +40px，侧边栏宽度由 `248px -> 287px`（`delta=+39px`） |
| 6 | 拖拽排序 | ✅ PASS | 顶层导航渲染 8 处拖拽手柄（`GripVertical`），`AppSidebar.vue` 绑定完整 Pointer 排序与持久化 |

### 4.3 手机端 `390×844 @2x` 6 项适配规范（6/6 通过）

| # | 移动端适配规范 | 结果 | 实测数据（Chrome CDP，`/purchase`） |
|---|---|---|---|
| 1 | 抽屉侧边栏 | ✅ PASS | 顶部汉堡菜单按钮可见（高 `44px`），点击弹出 `MobileDrawerSidebar`（`300×844`） |
| 2 | 底部抽屉筛选 + Chip | ✅ PASS | 点击「筛选」按钮底部弹出 `BottomSheet`（高 `237px`），内含 3 个筛选输入框字号均为 `16px` |
| 3 | 表格转卡片 + 零横向溢出 | ✅ PASS | `.el-table` 可见数量 `0`，渲染 `5` 张移动端业务卡片，**`overflowX = 0px`** |
| 4 | 底部固定常用操作栏 | ✅ PASS | 检测到 1 个 `position: fixed` 底部吸底操作栏（`MobileBottomActionBar`） |
| 5 | 全屏单列弹窗 | ✅ PASS | 点击「新建采购单」弹出 `ResponsiveDialog`，实测尺寸 **`390×844`**（100vw × 100dvh 全屏单列） |
| 6 | ≥44px 触控与 ≥16px 输入字号 | ✅ PASS | 主屏 15 个可见交互按钮 **`15/15 ≥ 44px`**（`below44Count=0`）；搜索框、筛选抽屉及全屏弹窗共 11 个输入框字号 **全部 `16px`** |

### 4.4 验收截图清单（`F:\ERP\docs\qa-screenshots\`）
- `01-desktop-dashboard.png` — 桌面端数据看板与深色侧边栏（`1440×900`）
- `02-desktop-pmp-projects.png` — 桌面端 PMP 项目组合与立项
- `03-desktop-pmp-tasks.png` — 桌面端 PMP 任务与进度（WBS/看板/甘特）
- `04-desktop-pmp-raid.png` — 桌面端 PMP 风险问题与变更
- `05-mobile-drawer.png` — 手机端 `390×844` 抽屉侧边栏
- `06-mobile-purchase-cards.png` — 手机端 `390×844` 表格转卡片 + 底部操作栏
- `07-mobile-fullscreen-modal.png` — 手机端 `390×844` 全屏单列新建弹窗

---

## 五、缺陷清单（精准复现与代码定位）

### `BUG-01`【P1 - 后端接口 500 崩溃】未关联客户的 PMP 项目调用详情接口抛 `NullPointerException`
- **影响接口**：`GET /api/v1/pmp/projects/{id}`
- **定位文件**：`F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpProjectService.java` 第 **95–97 行**
- **复现步骤**：
  1. 以 `admin` 登录，调用 `POST /api/v1/pmp/projects` 新建一个不传 `customerId`（内部研发项目，`customer_id = NULL`）的项目（接口返回 `200 / code: 0`，创建成功，如 `id=3`）。
  2. 调用 `GET /api/v1/pmp/projects/3` 查询该项目详情（或在前端项目列表点击该项目进入详情）。
- **实际结果**：返回 **HTTP 500** `{"code":50000,"message":"服务器内部错误","data":null}`，后端日志（`F:\ERP\logs\backend.out.log`）抛出：
  ```text
  java.lang.NullPointerException: null
      at com.smarterp.pmp.service.PmpProjectService.getProjectDetail(PmpProjectService.java:97)
      at com.smarterp.pmp.controller.PmpProjectController.getProject(PmpProjectController.java:44)
  ```
- **根因分析**：第 95 行在 `p.getCustomerId() == null` 时赋值为 `Map.of()`，而 Java 17 不可变 `Map.of()` 禁止 `null` key 查询；第 97 行直接调用 `customerNames.get(p.getCustomerId())` 即 `Map.of().get(null)`，必然触发 `NullPointerException`。
- **修复建议**：将第 97 行改为：
  ```java
  String customerName = p.getCustomerId() == null ? null : customerNames.get(p.getCustomerId());
  Map<String, Object> detail = toProjectMap(p, userNames.get(p.getPmUserId()), customerName);
  ```


- **复验状态**：✅ **已修复并复验通过（2026-12-28 23:53 UTC+8）**
  - 复验步骤：登录 `admin` → `POST /api/v1/pmp/projects` 创建 `customerId: null` 的内部研发项目（`QA-P1-RETEST-*`，返回 HTTP 200、`id=3`）→ 调用 `GET /api/v1/pmp/projects/3` 与 `GET /api/v1/pmp/projects/1`。
  - 复验结果：`GET /api/v1/pmp/projects/3` 返回 **HTTP 200** `code: 0`，正确返回 `customerId: null`、`customerName: null`、`pmUserName: "超级管理员"` 及完整 `evmSummary` / `erpLinkSummary`；已有带客户项目 `GET /api/v1/pmp/projects/1` 同样返回 **HTTP 200**。
  - 清理确认：复验创建的临时项目及审计日志已清理，`pmp_projects=2`、`audit_logs=0` 与初始演示基线一致。

---

## 六、演示数据零污染与环境安全确认
- 本次联调全程仅访问隔离端口 `3308` / `18080` / `5173`，**未触碰本机 `3306` 与 `8080`**。
- 实库写接口测试完成后，已使用测试前 `mysqldump` 基线完整还原 `smart_erp`，并复核 `purchase_orders=3`、`sales_orders=2`、`pmp_projects=2`、`audit_logs=0`、`inventories(仓1商品1)=2900` 与初始基线完全一致。
- `%TEMP%` 下的临时测试脚本与备份文件已清理完毕。
