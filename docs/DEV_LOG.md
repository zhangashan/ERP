# 智能 ERP（Smart ERP · Petoi ERP 1:1 复刻 + V2 企业级增强 + PMP 项目管理）开发日志

> **项目根目录**：`F:\ERP`（Windows 本机 USER-20251203UL）
> **项目经理**：ERP系统项目经理
> **文档维护**：ERP-项目文档与知识库工程师
> **本文核对时点**：2026-12-28 23:28（北京时间，UTC+8）。源码、迁移脚本、运行日志与端口均为该时点的只读核对结果；Phase 5B/5C 仍在推进，后续以 Phase 6 验收记录为准。
> **开发团队（侧边栏「ERP项目」分组）**：
> - `@ERP-架构与数据库工程师`
> - `@ERP-后端开发工程师`
> - `@ERP-前端架构与交互工程师`
> - `@ERP-前端业务模块工程师`
> - `@ERP-联调与验收测试工程师`
> - `@ERP-项目文档与知识库工程师`（Phase 5B/5C 资源拆分后新增，负责本文档体系）

---

## 一、项目总览与核心技术选型

| 维度 | 选型与说明（以 `F:\ERP` 实际文件为准） |
|---|---|
| 后端技术栈 | Java 17 + Spring Boot 3.3.5 + Maven + MyBatis-Plus 3.5.9 + Flyway（`flyway-core` + `flyway-mysql`）+ Spring Security + JJWT 0.12.6 + EasyExcel 4.0.3 + ZXing core 3.5.3（TOTP 二维码）+ Springdoc OpenAPI 2.6.0 + Actuator + Lombok。`pom.xml`：`smart-erp-backend` 1.0.0，`java.version` 17 |
| 数据库 | MySQL 8.0（本机实测 `D:\MySQL\bin\mysql.exe` 为 8.0.36；InnoDB / `utf8mb4_unicode_ci`）。Flyway 版本化迁移 `V1`–`V6`。Phase 1 曾在 MariaDB 11.8.9 上做幂等验库 |
| 前端技术栈 | Vue 3 + TypeScript + Vite + Pinia + Vue Router + Tailwind CSS + Element Plus + ECharts + Lucide。`package.json` 声明 Vue ^3.5.13、Vite ^6.1.0、Element Plus ^2.9.5；本机 `node_modules` 实测 vue 3.5.48、vite 6.4.6、element-plus 2.14.10、pinia 2.3.1、vue-router 4.6.5、tailwindcss 3.4.19、echarts 5.6.0、typescript 5.7.3。Node v18.20.8 / npm 10.8.2（`C:\Program Files\nodejs\node.exe`） |
| UI/UX 设计标准 | 现代 SaaS 深色侧边栏 + 浅色内容区 + 蓝紫强调色。桌面 6 项交互 + 手机端 6 项强制适配，详见 `PROJECT_SUMMARY.md` |
| 安全与一致性 | JWT + RFC 6238 TOTP 两步验证 + RBAC 菜单/按钮权限 + 用户仓库数据范围 + AES-256-GCM 加密敏感密钥 + 事务内 `SELECT ... FOR UPDATE` 行锁 |
| 缓存 | `pom.xml` 未引入 Redis 依赖，当前后端不依赖 Redis |

---

## 二、开发历程时间线（2026-12-28）

### Phase 0：原系统全量只读调研与需求定稿（已完成）
- **21:49 – 21:57**：分三轮只读巡检目标系统 Petoi ERP（`https://64.118.135.252/`），盘点业务与系统页面、个人 2FA 安全设置、RBAC 权限树、AI 会话与二次确认卡片机制。
- **发现并记录原系统缺陷**：成品 `PTAUS` 列表「BOM 配置」显示「1 个零件」，打开「配置 BOM」弹窗却是空 BOM（0 项）。`batch-b-admin.md` 原文判断为「可能为测试数据不一致」。新系统规格要求：保存 BOM 时事务整体替换，并保证列表「N 个零件」计数与实际 BOM 行一致。
- **其他原系统观察**：原测试库存在用户名/姓名均为「123」的超级管理员弱账号，且 `admin` 未开启 2FA。
- **产出文档**：`batch-a-core.md`、`batch-b-admin.md`、`ERP_MASTER_SPEC.md`。
- **关键变更决策**：
  - 22:03：按用户要求，后端技术栈由 Node.js 切换为 **Java 17 + Spring Boot 3 + MySQL 8 + Flyway**。
  - 22:08：按用户要求，代码根目录统一落盘至用户 Windows 本机 **`F:\ERP`**。

### Phase 1：V1 数据库建模、Spring Boot 3 骨架与接口契约（已完成）
- **负责人**：`@ERP-架构与数据库工程师`
- **完成时间**：2026-12-28 22:14
- **核心交付物**：
  1. `F:\ERP\database\schema.mysql.sql`：22 张 V1 表。与 Flyway `V1__init_schema.sql` 文件哈希一致。
  2. `F:\ERP\database\seed.sql`：幂等初始数据，与 `V2__seed_data.sql` 哈希一致。文件头注释写明默认账号；角色 3 个（`admin` / `warehouse` / `sales`）。
  3. `F:\ERP\backend\` Spring Boot 3.3.5 骨架 + Flyway `V1`、`V2`。
  4. 接口契约 `api-contract.md`。按文档中反引号包裹的「方法 + 路径」去重统计为 **76** 个接口。
  5. 环境脚本：`.env`、`.env.example`、`scripts/env.cmd`、`scripts/init-mysql.ps1`、`scripts/init-mysql.sh`。
- **验证结果（阶段记录）**：在本地 MariaDB 11.8.9 实测重置建表与二次幂等导入通过。
- **脚本注意**：`scripts/env.cmd` 只在 `G:\devenv` 下查找 JDK 17 / MySQL / Maven；`init-mysql.ps1` 默认连接 `127.0.0.1:3306`，且只执行 `schema.mysql.sql` + `seed.sql`，不执行 V3–V6。本机当前 ERP 库实际跑在 **3308**。

### Phase 2：V1 前端底座与核心交互（已完成）
- **负责人**：`@ERP-前端架构与交互工程师`
- **完成时间**：2026-12-28 22:28
- **核心交付物（`F:\ERP\frontend\`）**：
  1. 工程底座：Axios 封装、Pinia、动态路由、`v-permission`、深浅色主题、`SecuritySettingsDialog.vue`。
  2. 深色侧边栏 `src/components/layout/AppSidebar.vue`：滑动选中指示器、平滑折叠、手风琴子菜单、收起态 Flyout、右边缘调宽（`SIDEBAR_MIN = 200`、`SIDEBAR_MAX = 360`，宽度与菜单顺序经 storage 持久化）、一级菜单指针拖拽排序（`DRAG_THRESHOLD = 6`）及键盘相关处理；含 `aria-expanded`、`aria-current`。
  3. 移动端组件 `src/components/mobile/`：`MobileDrawerSidebar`、`MobileFilterBar`、`ResponsiveDataView`、`MobileBottomActionBar`、`ResponsiveDialog`、`BottomSheet`、`AdaptiveTooltip`；`src/styles/mobile.css` 在 `< 768px` 约束按钮最小 44px、输入框字号 16px。
  4. 核心页面：`/login`、`/dashboard`、`/ai` 与右下角 `AiAssistantDrawer`。
- **验证结果（阶段记录）**：本机 `npm run build` 退出码 0；浏览器冒烟零控制台报错。

### Phase 3：V1 前端业务与系统管理页面（已完成）
- **负责人**：`@ERP-前端业务模块工程师`
- **完成时间**：2026-12-28 22:42
- **页面**：`PurchaseManagement.vue`、`InventoryBoard.vue`、`InventoryLogs.vue`、`AssemblyManagement.vue`、`SalesManagement.vue`、`ReturnManagement.vue`、`ProductManagement.vue`、`WarehouseManagement.vue`、`system/UserManagement.vue`、`system/RoleManagement.vue`、`system/MenuManagement.vue`、`system/SystemSettings.vue`。
- **验证结果（阶段记录）**：`vue-tsc --noEmit && vite build` 退出码 0。

### Phase 4：V1 Spring Boot 3 后端 76 个接口（已完成）
- **负责人**：`@ERP-后端开发工程师`
- **完成时间**：2026-12-28 22:51
- **阶段记录**：覆盖 76/76 REST API；`@Transactional` + `READ_COMMITTED` + 按 `productId` 升序 `SELECT ... FOR UPDATE`；AI Key 与 TOTP 密钥 AES-256-GCM。本机 `mvn -B package` 为 `BUILD SUCCESS`，产物 `target/smart-erp-backend-1.0.0.jar`；核心单测 3/3；实库 76 接口冒烟 + 并发压测 `FAILS 0`。
- **本次代码复核**：V1 控制器仍在。认证控制器现为 10 个映射（V1 的 9 个 + V2 `POST /api/v1/auth/change-password`）。

### Phase 5：V2 查缺补漏 + PMP 项目管理子系统（进行中）

#### 需求触发（22:49 – 22:51）
1. `ERP_V2_GAP_SPEC.md`：仓库调拨、库存盘点、生产拆卸、供应商/客户档案、商品分类与导入导出、采购退货、销售物流单号与打印、应收应付、经营报表与看板增强、个人改密、审计日志、站内通知。
2. `ERP_PMP_MODULE_SPEC.md`：项目管理一级模块，覆盖立项与干系人、WBS/看板/甘特与 CPM、EVM、RAID 与 CCB、经验教训库。

#### Phase 5A：增量数据库与契约（已完成 · 23:01 · `@ERP-架构与数据库工程师`）
- `V3__erp_v2_enhancements.sql`：新增 15 张表。
- `V4__erp_v2_seed.sql`：V2 RBAC 增量。脚本头注释写「31 个节点」；按 `sys_menus` 插入行的 type 统计为目录 1 + 页面 10 + 按钮 20 = 31。
- `V5__pmp_project_management.sql`：新增 12 张 `pmp_` 表。
- `V6__pmp_seed.sql`：PMP RBAC。脚本头注释写「20 个节点」；按 type 统计为目录 1 + 页面 5 + 按钮 14 = 20。
- 迁移脚本合计 **22 + 15 + 12 = 49** 张业务表。`database/` 与 `backend/src/main/resources/db/migration/` 对应文件哈希一致。
- 契约：`api-contract-v2.md`、`api-contract-pmp.md`。
- 阶段记录：本地 MariaDB `V1 → V6` 全量迁移与二次幂等验库通过。

#### Phase 5B / 5C：资源拆分决策与实现进展
- **PM 决策（文档任务下达时记录）**：Phase 5B/5C 做资源拆分，新增专职 bot 加速 PMP 实现与项目文档。本文档工程师即其中承担文档与知识库的角色。原 DEV_LOG 在 23:01 版本中记录的并行分工仍是：后端负责 V2+PMP 接口，前端架构负责通知中心/改密/看板 V2/AI 与 PMP 页面，前端业务负责 V2 新增页与 V1 页面增强。
- **本次源码核对（23:23–23:28）**：
  - 后端 `*Controller.java` 共 **25** 个，方法级映射（`@GetMapping/@PostMapping/@PutMapping/@DeleteMapping/@PatchMapping`）合计 **169**。其中 PMP 为 5 个控制器、**45** 个映射，文件时间 23:21:56。V1 76 + V2 新增 48 + PMP 45 = 169。
  - 主代码 Java 文件 155 个，测试 3 个。
  - 前端 `src/router/modules.ts` 注册 **28** 条页面路由：V1 业务/系统页、V2 新增页、PMP 5 页。
  - PMP 前端：`ProjectPortfolio.vue`、`TaskWorkspace.vue`、`EvmMonitor.vue`、`RaidControl.vue`、`LessonsLearned.vue` 已是实质页面（约 18–50 KB），并引用 `@/api/pmp`。路由登记的 `EvmDashboard.vue`、`RaidWorkspace.vue` 是薄包装，分别渲染 `EvmMonitor`、`RaidControl`。`src/api/pmp.ts`、`src/types/pmp.ts` 以及 `components/pmp/` 下 `StakeholderMatrix.vue`、`RiskHeatMatrix.vue`、`TaskGanttChart.vue` 已存在。`views` 下已无 `ModulePlaceholder` 引用。
  - `frontend/dist` 于 **23:27:37** 重新构建，产物中可见 PMP 页面 chunk（如 `ProjectPortfolio-*.js`、`TaskWorkspace-*.js`、`EvmMonitor-*.js`、`RaidControl-*.js`、`LessonsLearned-*.js`）。这只说明构建产物包含这些页面，不等于浏览器验收通过。
- **运行态**：
  - 23:15 启动的后端进程日志显示当时只应用到 Flyway **v2**，数据目录当时只有 V1 的 22 张业务表 + `flyway_schema_history`。
  - 该进程随后停止。`logs/backend.err.log` 曾出现 `NoClassDefFoundError`（`ch.qos.logback.classic.spi.ThrowableProxy`、`com.mysql.cj.protocol.ExportControlled`），时间上与 jar 被重新打包重叠；23:27:38 日志被清空。
  - `target/smart-erp-backend-1.0.0.jar` 于 **23:26:27** 重建，大小 67,237,396 字节（此前 23:17 的包约 417 KB，不是可独立运行的 fat jar）。
  - 新进程 PID 10116：Flyway「Successfully validated 6 migrations」，继续执行 V3–V6，「Successfully applied 4 migrations ... now at version v6」，**23:28:32** Tomcat 在 **18080** 启动。
  - 23:28 数据目录 `F:\ERP\mysql-data\smart_erp` 有 50 个 `.ibd`：49 张业务表 + `flyway_schema_history`。
  - 23:28:39 探测：`GET http://127.0.0.1:18080/api/v1/settings/public` 返回 200；`http://127.0.0.1:5173/` 返回 200。未做登录后的业务接口回归，也未做桌面/移动端验收。

#### Phase 6：全栈联调与验收（未开始 / 待验收）
- 计划产出 `F:\ERP\docs\qa-report.md`。核对时该文件尚不存在。
- 待补：169 个接口的联调结果、PMP 前后端闭环、桌面 6 项与移动 6 项的真实浏览器截图验收。

---

## 三、已记录的技术问题、差异与处理依据

| 编号 | 问题 | 依据 | 处理或现状 |
|---|---|---|---|
| 1 | 原版 `PTAUS` 列表显示「1 个零件」，BOM 弹窗为 0 项 | `batch-b-admin.md` | 规格要求保存 BOM 时整体替换并保持计数一致。本次未重新打开原系统复核，也未做该商品的专项回归 |
| 2 | 后端栈从 Node.js 改为 Java 17 + Spring Boot 3 | 既有 DEV_LOG，22:03 | 已按 Java 栈落地 |
| 3 | 代码根目录定为 `F:\ERP` | 既有 DEV_LOG，22:08 | 已落盘 |
| 4 | `scripts/env.cmd` 与 `init-mysql.ps1` 面向 `G:\devenv`，默认 MySQL 端口 3306 | 脚本原文 | 本机实际工具在 `F:\mingli-tools\jdk\jdk-17.0.21.1+2`、`F:\mingli-tools\maven\apache-maven-3.9.11`、`D:\MySQL\bin`。ERP 数据目录 `F:\ERP\mysql-data` 监听 **3308**。3306 上是另一套 `mysqld`（`F:\mingli-tools\my-mingli.ini`） |
| 5 | 直接执行 Maven 时 `JAVA_HOME` 未设置 | 本次 `mvn -version` 输出 | 需先设置 `JAVA_HOME=F:\mingli-tools\jdk\jdk-17.0.21.1+2`。`env.cmd` 不会自动指向该目录 |
| 6 | 配置默认端口 8080，Vite 代理也指向 8080 | `application.yml`、`vite.config.ts`、`frontend/README.md` | 8080 被 `F:\mingli\backend\target\foresight-backend-0.1.0.jar` 占用。ERP 后端以 `--server.port=18080` 启动。`scripts/preview-server.cjs` 在 5173 提供 `dist`，并把 `/api`、`/uploads` 代理到 18080 |
| 7 | `init-mysql.ps1` 只初始化 V1 的 schema + seed | 脚本原文 | V3–V6 依赖后端启动时的 Flyway。23:28 的启动日志确认已迁到 v6 |
| 8 | V2 契约写「向后兼容 V1 全部 56 个接口」 | `api-contract-v2.md` 文首 | V1 契约按「方法+路径」去重是 76。56 与 76 不一致，契约原文未解释 56 的口径 |
| 9 | V2 契约文件中可提取到 51 个「方法+路径」，阶段记录写 48 | `api-contract-v2.md` | 其中 `GET /api/v1/products`、`POST /api/v1/sales/{id}/ship`、`POST /api/v1/purchases/{id}/inbound` 是对 V1 接口的兼容增强说明。51 − 3 = 48 个新增接口 |
| 10 | `seed.sql` 注释写「32 个按钮」，按 type=3 统计为 33 | `seed.sql` | V1 菜单节点合计仍为 50（目录 4 + 页面 13 + 按钮 33）。注释中的「5 个顶级节点」= 数据看板页面 + 4 个目录 |
| 11 | 运行中的旧 jar 被覆盖后出现类找不到 | `logs/backend.err.log`（随后被清空） | 重新打包后的进程已在 23:28:32 启动成功。运维上不要在进程运行时覆盖正在使用的 jar |

---

## 四、里程碑清单

- [x] Phase 0：原系统调研与 V1 规格定稿
- [x] Phase 1：V1 MySQL 8 DDL + Flyway `V1/V2` + 接口契约
- [x] Phase 2：V1 前端工程底座 + 桌面 6 项侧边栏 + 手机 6 项组件 + 登录/看板/AI
- [x] Phase 3：V1 前端业务与系统管理页面
- [x] Phase 4：V1 后端 76 个接口 + 阶段记录中的实库并发测试
- [x] Phase 5A：V2 + PMP 增量迁移 `V3`–`V6` 与接口契约（脚本口径 49 张业务表）
- [ ] Phase 5B：V2 + PMP 后端。**源码已出现 25 个 Controller、169 个映射，运行库已到 Flyway v6，服务在 18080 可响应公开接口。尚未形成 Phase 6 验收结论，故不勾选为验收完成。**
- [ ] Phase 5C：V2 + PMP 前端。**V2 页面与 PMP 5 个页面源码已落地，dist 于 23:27 含 PMP chunk。尚未浏览器验收，故不勾选为验收完成。**
- [ ] Phase 6：全栈端到端联调 + 桌面端/移动端验收报告（`F:\ERP\docs\qa-report.md` 尚未生成）

---

## 五、本次文档建档核对摘要（2026-12-28 23:28）

| 核对项 | 结果 |
|---|---|
| SQL 文件 | `database/` 6 个：`schema.mysql.sql`、`seed.sql`、`V3`–`V6`；Flyway 目录 6 个：`V1`–`V6`。内容两两一致 |
| 业务表 | 脚本 `CREATE TABLE`：V1 22 + V2 15 + PMP 12 = **49**。运行库 `.ibd` 50 个，含 `flyway_schema_history` |
| 契约接口 | V1 76；V2 新增 48（文件内去重路径 51，含 3 个 V1 兼容增强）；PMP 45。合计 **169** |
| 后端实况 | 25 个 Controller，169 个方法映射 |
| 前端路由 | `modules.ts` 28 条页面路由；另有 `/login`、`/ai` 及错误页 |
| RBAC 节点 | V1 50 + V2 31 + PMP 20 = **101**（与 Phase 5A 记录一致） |
| 默认账号 | 见 `DEPLOYMENT_RUNBOOK.md`，来源 `seed.sql` 文件头与用户插入语句；三个账号 `totp_enabled = 0` |

---

## 阶段七：全量 20 项安全审计加固、三轮复测与 GitHub 正式归档（2026-12-29 00:43 UTC+8）

- **功能与双端验收**：`F:\ERP\docs\qa-report.md` 达成 **Phase 6 ALL-GREEN PASS（全绿签收）**（29/29 路由 0 报错，桌面端 6/6 侧边栏交互通过，移动端 6/6 适配通过，PMP 无客户详情空指针 P1 已修复复验）。
- **安全审计三轮复测闭环**（`F:\ERP\docs\security-audit-report.md` 第十二章）：
  - 全量 20 项安全发现达成 **19 PASS / 1 PARTIAL / 0 FAIL**，**全部 2 项严重（Critical）与 6 项高危（High）100% 关闭**，获得安全测试放行推仓。
  - 后端升级至 Spring Boot `3.4.13`，新增 Flyway `V7__security_hardening.sql`（`sys_users.token_version`、`sys_notification_reads`、`sys_totp_used_codes`），全量单元测试 **62/62 PASS（0 Failures / 0 Errors）**。
  - 前端升级 `echarts@6.1.0`、`dompurify@3.5.2`、`vite@6.4.6` 并锁定 `minimatch@11.0.28`，`npm audit` 清零至 **0 vulnerabilities**，`npm run build` 0 报错。
  - **唯一登记待后续迭代项（`MED-03`）**：`/uploads/site/**` 已分离匿名只读保障站点 Logo/Favicon 正常展示；`/uploads/product/**` 收紧为需登录鉴权，前端 `ProductManagement.vue` 现有 `<img :src>` 直链需在下一迭代改为带 Bearer Token 的 Blob 加载或短期签名 URL。
- **交接文档落盘**：根目录 `README.md`、`项目交接文档.md`、`功能说明文档.md` 与 `backend/BACKEND_HANDOVER.md`、`frontend/FRONTEND_HANDOVER.md` 全部完成并归档入库。

- **四轮终审达成 20/20 FULL PASS（2026-12-29 00:55 UTC+8）**：前端新增 `AuthImage.vue` 将 `ProductManagement.vue` 全部 4 处商品图改为带 Bearer Token 的 Blob 鉴权加载，`UploadsGuardFilter.java` 注释已同步修正，安全审计 20 项最终达成 **20 PASS / 0 PARTIAL / 0 FAIL** 并全部推送至 GitHub `main` 分支。

