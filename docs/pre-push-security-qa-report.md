# 智能 ERP（F:\ERP）代码推送前安全审计与全量测试验收报告

- **审计时间**：2026-12-29 22:33–22:55（UTC+8，Asia/Shanghai）
- **目标环境**：Windows 本机（`F:\ERP`），分支 `main`（基线提交 `158bf59` + 待推送 V8–V11 变更）
- **审计方式**：
  - **第一阶段（离线静态安全审计）**：SAST 静态源码审查、SCA 依赖检查（`npm audit` / `pom.xml`）、代码/配置/Git 历史密钥扫描、核心业务逻辑人工审查（鉴权/RBAC/数据隔离/金额库存/上传/2FA/日志）、配置与部署安全检查。
  - **第二阶段（隔离本机动态验收）**：短时启动隔离测试栈（MySQL `3308` + 后端 `18080` + 前端预览 `5173`），严格未触碰 `3306 / 8080 / 5174`；完成 Flyway V8–V11 迁移核验、多角色（`admin` / `zq` / `sales01`）RBAC 与数据隔离验证、SSRF 防护实测、畸形与边界输入健壮性测试、安全响应头与运行日志检查；测后立即停止三项服务并复核端口全部 `DOWN`。
- **保密说明**：报告中所有密钥、密码与令牌均已脱敏处理，未输出任何明文凭据。

---

## 一、推送准入结论（Push Readiness Verdict）

> **最终结论：✅ GO — 可以推送（第三轮验证于 2026-12-29 23:17 左右完成，UTC+8）。** CRIT-01、HIGH-01～HIGH-03、MED-01～MED-05 均已修复并通过第二、三轮回归，当前无阻塞项。详见第八节。第一、二轮的 NO-GO 结论作为历史记录保留在后文。

**首次审计时的阻塞项（现均已关闭）：**
1. **`[CRIT-01 / QA-P0]`** V11 多处 SQL 引用不存在的 `sys_users.real_name` 列及错误类型 `sys_users.status = 1`（实际列为 `display_name` 与 `enum('ENABLED','DISABLED')`），导致 PMP 任务协作、PMP 资源负荷、PMP 冲刺看板及审批流程在运行时直接抛出 **HTTP 500 `BadSqlGrammarException`**。
2. **`[HIGH-01]`** `InvoiceAgingService`（发票与账龄分析）完全缺失仓库数据权限隔离，单仓角色可跨仓读写全库账单与发票。
3. **`[HIGH-02]`** `PmpTaskCollabService` 与 `PmpResourceSprintService` 缺失项目级访问控制（`PmpAccessGuard`），存在水平越权（IDOR）。
4. **`[HIGH-03]`** `ApprovalService`（审批中心）缺失仓库数据隔离、业务单据归属校验与并发审批行锁。
5. **`[MED-05]`** 清理工作区未忽略的临时目录 `_integration/`（或加入 `.gitignore`），避免误提交临时脚本与构建日志。

---

## 二、项目与技术栈概览

| 维度 | 详情 |
| --- | --- |
| 后端技术栈 | Java 17 + Spring Boot `3.4.13` + Spring Security + MyBatis-Plus `3.5.9` + Flyway + MySQL `8.0.36` + JJWT `0.12.6` + EasyExcel `4.0.3` + Springdoc `2.6.0` |
| 前端技术栈 | Vue `3.5.13` + TypeScript `~5.7.3` + Vite `6.4.6` + Element Plus `2.9.5` + Pinia `2.3.1` + ECharts `6.1.0` + Marked `15.0.6` + DOMPurify `3.5.2` |
| 待推送变更 | 18 个修改文件 + V8–V11 迁移脚本、`AiProfileController/Service`、`logistics/`、`enhancement/`、`pmp/`（协作/模板/冲刺）及对应前端视图 |
| 风险汇总（首次审计） | **严重 (Critical) 1（运行时 P0 故障）\| 高危 (High) 3 \| 中危 (Medium) 5 \| 低危 (Low) 4** |

---

## 三、第一阶段与第二阶段综合发现（按严重级别）

### 严重 (Critical / P0 阻断级 — 1 项)

#### `[CRIT-01]` V11 新增服务 SQL 字段名与枚举类型错误，导致 4 个核心模块运行时 HTTP 500 崩溃
- **实测复现（Phase 2 动态验证）**：
  - `GET /api/v1/pmp/tasks/12/collab` → **HTTP 500**（`admin` / `zq` / `sales01` 全部崩溃）
  - `GET /api/v1/pmp/resources/workload` → **HTTP 500**（`admin` / `zq` / `sales01` 全部崩溃）
  - `GET /api/v1/pmp/sprints/board?projectId=2` → **HTTP 500**（`admin` / `zq` / `sales01` 全部崩溃）
- **根因定位**：实库 `SHOW COLUMNS FROM sys_users` 确认用户表显示名字段为 `display_name`（无 `real_name` 列），状态字段为 `enum('ENABLED','DISABLED')`（非整数 `1`）。但 V11 代码多处误写：
  - `backend/src/main/java/com/smarterp/pmp/service/PmpResourceSprintService.java:56`：`u.real_name` 且 `WHERE u.status = 1`（及 L188/L216 等关联用户查询）；
  - `backend/src/main/java/com/smarterp/pmp/service/PmpTaskCollabService.java:53,60,71`：`u.real_name`；
  - `backend/src/main/java/com/smarterp/enhancement/service/ApprovalService.java:178`：`SELECT real_name, username FROM sys_users WHERE id = ?`（发起/审批/撤回审批单时必触发 500）。
- **安全说明**：`GlobalExceptionHandler` 正确兜底返回通用错误码，**未向客户端泄露 SQL 与堆栈**；但功能完全不可用，属于推送阻塞级缺陷。
- **整改建议**：全局将 V11 新增代码中的 `u.real_name` / `real_name` 替换为 `u.display_name` / `display_name`，并将 `u.status = 1` 替换为 `u.status = 'ENABLED'`，重新构建 `smart-erp-backend.jar` 并回归验证。

---

### 高危 (High — 3 项)

#### `[HIGH-01]` 发票与账龄分析模块缺失仓库数据权限隔离（跨仓越权读写）
- **位置**：`backend/src/main/java/com/smarterp/enhancement/service/InvoiceAgingService.java`（L37–51 `listInvoices`、L55–63 `listBillOptions`、L65–110 `create/update/void/deleteInvoice`、L114–126 `agingAnalysis`）
- **风险说明**：底座 `FinanceService.java`（L41–57）对 `finance_bills` 严格按 `BILL_WAREHOUSE_EXPR` 隔离仓库数据，但 V11 新增的 `InvoiceAgingService` 查询 `finance_bills` 与 `erp_invoices` 时**未调用任何 `CurrentUser.scope` / `checkWarehouse`**。Phase 2 动态实测亦确认 `sales01` 可直接拉取 `/api/v1/enhancement/invoices-aging/bill-options` 及应收/应付全部账龄汇总（含 `PAYABLE`），无仓库过滤。
- **整改建议**：复用 `FinanceService.BILL_WAREHOUSE_EXPR` 为列表/选项/账龄查询补齐仓库范围过滤，并在发票增改作废删操作中按 `billId` 执行 `CurrentUser.checkWarehouse`；同时确认销售角色是否应具备 `PAYABLE` 账龄查看权限。

#### `[HIGH-02]` PMP 任务协作与资源/冲刺模块缺失项目级访问控制（水平越权 IDOR）
- **位置**：
  - `backend/src/main/java/com/smarterp/pmp/service/PmpTaskCollabService.java`：`requireTask()`（L249–253）仅校验任务存在，未调用 `PmpAccessGuard`，导致 `getTaskCollab`（L49）、`addComment`（L87）、`addChecklist`（L112）、`toggleChecklist`（L126）、`deleteChecklist`（L137）、`addAttachmentLink`（L147）、`uploadAttachment`（L167）均缺少项目读/写权限校验。
  - `backend/src/main/java/com/smarterp/pmp/service/PmpResourceSprintService.java`：全类**零处**调用 `PmpAccessGuard`，所有冲刺读写/启停/删除与资源负荷查询均未校验项目成员身份。
- **风险说明**：拥有 `pmp:task:list/edit` 或 `pmp:sprint:list/manage` 的普通用户可遍历 `taskId` / `projectId` / `sprintId` 越权读取或篡改他人私有项目数据。
- **整改建议**：为所有读操作补充 `guard.requireProjectReadAccess(projectId)`，写操作补充 `guard.requireProjectWriteAccess(projectId)`；`resourceWorkload` 仅聚合当前用户有读权限的项目任务。

#### `[HIGH-03]` 审批中心缺失仓库数据隔离、业务单据归属校验与并发审批锁
- **位置**：`backend/src/main/java/com/smarterp/enhancement/service/ApprovalService.java`（L40–65 `list`、L68–78 `detail`、L80–105 `submit`、L141–165 `doReview`）
- **风险说明**：
  1. `list` / `detail` 无仓库隔离，跨仓审批单全部可见；
  2. `submit` 直接按前端 `req.bizId()` 更新 `erp_purchase_requests` 状态（L101），未校验用户对该单据所属仓库的权限；
  3. `doReview` 未使用 `SELECT ... FOR UPDATE` 行锁（存在并发审批竞态），且未禁止非超管“自审”本人申请。
- **整改建议**：按 `bizType`+`bizId` 反查业务单据 `warehouse_id` 并校验 `CurrentUser.checkWarehouse`；在 `doReview` 加 `FOR UPDATE` 行锁或条件更新 `WHERE id = ? AND status = 'PENDING'`；限制非超管自审。

---

### 中危 (Medium — 5 项)

#### `[MED-01]` 静态 `/uploads/**` 可绕过 PMP/报关图片附件的 RBAC 与隔离校验，且 PMP 删除未清理磁盘文件
- **位置**：`WebConfig.java:33`、`UploadsGuardFilter.java:19`、`PmpTaskCollabService.java:184,194,210`、`CustomsDeclarationService.java:349`
- **风险说明**：`WebConfig` 将整个 `${app.upload.dir}` 暴露为静态 `/uploads/**`，`UploadsGuardFilter` 对任意已登录用户放行图片扩展名。PMP 附件（`pmp/`）与报关附件（`logistics-customs/`）均落盘其下，导致任意登录用户知晓路径即可绕过控制器权限直连图片附件；此外 `PmpTaskCollabService.deleteAttachment`（L210）仅删库不删盘。
- **整改建议**：将受控附件移出静态映射根目录（或仅将 `/uploads/site/**` 与 `/uploads/product/**` 暴露为静态资源），全部经鉴权下载接口输出；`deleteAttachment` 同步删除物理文件。

#### `[MED-02]` 销售报价转销售单、采购请购转采购单缺少并发锁（防重复转换）
- **位置**：`SalesQuoteService.java:162`（`convertToSalesOrder`）、`PurchaseRequestService.java:166`（`convertToPurchaseOrder`）
- **风险说明**：普通 `selectById` 校验状态后创建下游单据，无 `FOR UPDATE` 行锁也无原子条件更新，并发请求可能生成重复正式单据。
- **整改建议**：事务内加 `SELECT ... FOR UPDATE` 或先执行原子状态流转 `WHERE id = ? AND status <> 'CONVERTED'` 并校验受影响行数 `== 1`。

#### `[MED-03]` AI 上游 SSRF 存在 DNS Rebinding（TOCTOU）残余风险及响应体无上限
- **位置**：`UrlGuard.java:62-108`、`LlmClient.java:26-27,142,169,228,239`
- **风险说明**：`UrlGuard` 在 Phase 2 实测中成功拦截 `127.0.0.1`、`169.254.169.254`、`[::ffff:127.0.0.1]`（均返回 HTTP 400），且已禁重定向、防更换 URL 窃取已存 API Key；但 DNS 校验与 `HttpClient.send` 分属两次解析（存在短 TTL DNS Rebinding 窗口），且 `BodyHandlers.ofString()` 未限制最大响应字节数（8GB 主机存在 OOM 风险）。
- **整改建议**：生产侧配合出口防火墙禁止后端访问内网/元数据段，并在 `LlmClient` 限制单次上游响应体上限（如 4MB）。

#### `[MED-04]` 报关与 PMP 附件上传缺少文件魔数（Magic Bytes）校验，且 10MB 与全局 5MB 限制冲突
- **位置**：`CustomsDeclarationService.java:329,340`、`PmpTaskCollabService.java:170,178`、`application.yml:20`
- **风险说明**：两处上传仅校验扩展名白名单（未校验文件头魔数）；同时 `application.yml` 限制 `max-file-size: 5MB`，业务代码却校验 `10MB`，导致 5–10MB 文件在进入业务前即被框架拒绝。
- **整改建议**：增加文件头魔数校验，并统一全局 multipart 上限与业务层上限。

#### `[MED-05]` 工作区存在未忽略的临时目录 `_integration/`
- **位置**：`F:\ERP\_integration\`（`fix*.py`、`patch*.py`、`mvn.log`、`npm.log`）
- **整改建议**：推送前删除 `_integration/` 或将其加入 `.gitignore`。

---

### 低危 (Low — 4 项)

1. **`[LOW-01]` 协议相对 URL 未拦截**（`PmpTaskCollabService.java:150`）：`url.startsWith("/")` 会放行 `//evil.example`，建议增加 `&& !url.startsWith("//")`。
2. **`[LOW-02]` 往来单位下拉选项接口无 `@RequirePerm`**（`PartnerController.java:30,64`）：任意登录用户可调用 `/api/v1/suppliers/options`、`/api/v1/customers/options`，建议补充并集权限注解。
3. **`[LOW-03]` 后端依赖维护/兼容提示**（`backend/pom.xml`）：`com.alibaba:easyexcel:4.0.3` 上游已停更（需关注传递依赖 `poi` CVE，长期建议评估迁移 FastExcel/Apache Fesod）；`springdoc 2.6.0` 配合 Spring Boot `3.4.13` 建议升至 `2.8.x`（当前默认关闭）；`mysql-connector-j` 为 GPLv2 + FOSS Exception。
4. **`[LOW-04]` 前端预览服务缺少 `CSP` / `Referrer-Policy` 响应头**（`scripts/preview-server.cjs`）：Phase 2 实测 `5173` 仅返回 `X-Content-Type-Options: nosniff` 与 `X-Frame-Options: SAMEORIGIN`（后端 `18080` 响应头齐全）；生产 Nginx 部署时应补齐 `CSP` 与 `Referrer-Policy`。

---

## 四、SCA 依赖与密钥扫描汇总

- **前端 `npm audit`**：**0 漏洞**（`critical: 0, high: 0, moderate: 0, low: 0`）。
- **后端 `pom.xml`**：无 Fastjson / Log4j / 高危反序列化组件；Spring Boot `3.4.13`、MyBatis-Plus `3.5.9`、JJWT `0.12.6`、ZXing `3.5.3` 版本健康。
- **密钥扫描（代码 / 配置 / Git 历史）**：
  - Git 历史中**未检出** `.env`、`.pem`、`.key`、`sk-`、私钥或云 AK/SK；
  - `.env` 已被 `.gitignore` 忽略且未入库，本地值均为强随机串（脱敏：`DB_PASSWORD=Erp#***[LEN=26]`、`JWT_SECRET=0f99***[LEN=128]`、`APP_ENCRYPTION_KEY=939a***[LEN=64]`）；
  - `application-dev.yml` 的本地开发兜底值仅在 `dev` profile 生效，默认 profile 为 `prod` 且 `SecurityStartupCheck` 强制 Fail-Closed。

---

## 五、第二阶段动态验收记录（3308 / 18080 / 5173）

### 5.1 服务启停与端口隔离核验
- **启动进程**：MySQL `3308`（`--datadir=F:\ERP\mysql-data`）、后端 `18080`（`-Xms128m -Xmx512m`，`smart-erp-backend.jar`）、前端预览 `5173`（`scripts/preview-server.cjs`）。
- **健康检查**：`GET http://127.0.0.1:18080/actuator/health` → `200 {"status":"UP"}`；`GET http://127.0.0.1:5173/` → `200`。
- **测后关闭核验**：已通过 `try / finally` 精准终止本次启动的 `5173 / 18080 / 3308` 进程，**全程未触碰 `3306 / 8080 / 5174`**，最终复核三端口状态：**`5173: DOWN`、`18080: DOWN`、`3308: DOWN`**。

### 5.2 Flyway V8–V11 与账号角色核验
- `flyway_schema_history` 确认 **V1–V11 全部迁移成功（`success = 1`）**：
  - `V8`（promote system settings menu）、`V9`（ai profiles and nav groups）、`V10`（logistics and customs）、`V11`（erp pmp enhancements）均正常落库；`sys_menus` 总计 **128** 条。
- 实库账号与仓库范围：`admin`（`admin`，全仓）、`zq`（`warehouse`，仓 1 产线）、`sales01`（`sales`，仓 1+2 产线+办公室）。

### 5.3 多角色 API 与 RBAC 实测矩阵

| 接口 | 匿名 | `admin` | `zq`（仓管） | `sales01`（销售） | 评估 |
| --- | --- | --- | --- | --- | --- |
| `GET /api/v1/system/users` | 401 | 200 (3) | 403 | 403 | PASS |
| `GET /api/v1/system/roles` | 401 | 200 (3) | 403 | 403 | PASS |
| `GET /api/v1/ai/profiles` | 401 | 200 (1) | 403 | 403 | PASS |
| `GET /api/v1/logistics/shipments` | 401 | 200 (1) | 200 (1) | 200 (1) | PASS |
| `GET /api/v1/logistics/customs` | 401 | 200 (1) | 200 (1) | 200 (1) | PASS |
| `GET /api/v1/enhancement/sales-quotes` | 401 | 200 (0) | 403 | 200 (0) | PASS |
| `GET /api/v1/enhancement/purchase-requests` | 401 | 200 (0) | 200 (0) | 403 | PASS |
| `GET /api/v1/enhancement/approvals` | 401 | 200 (0) | 200 (0) | 200 (0) | 见 HIGH-03（缺仓库隔离） |
| `GET /api/v1/enhancement/invoices-aging/invoices` | 401 | 200 (0) | 403 | 200 (0) | 见 HIGH-01（缺仓库隔离） |
| `GET /api/v1/enhancement/invoices-aging/aging?billType=PAYABLE` | 401 | 200 | 403 | 200 | 见 HIGH-01（跨仓+应付暴露） |
| `GET /api/v1/finance/bills?billType=RECEIVABLE` | 401 | 200 (2) | 403 | 200 (2) | PASS |
| `GET /api/v1/pmp/templates` | 401 | 200 (3) | 200 (3) | 200 (3) | PASS |
| `GET /api/v1/pmp/tasks/12/collab` | 401 | **500** | **500** | **500** | **FAIL（CRIT-01 + HIGH-02）** |
| `GET /api/v1/pmp/sprints/board?projectId=2` | 401 | **500** | **500** | **500** | **FAIL（CRIT-01 + HIGH-02）** |
| `GET /api/v1/pmp/resources/workload` | 401 | **500** | **500** | **500** | **FAIL（CRIT-01 + HIGH-02）** |

### 5.4 SSRF 防护与畸形/边界输入健壮性实测
- **SSRF 防护（`POST /api/v1/ai/profiles/test`）**：`http://127.0.0.1:80`、`http://169.254.169.254/latest/meta-data/`、`http://[::ffff:127.0.0.1]:80` 全部被 `UrlGuard` 拦截，返回 **HTTP 400（`code=40001`）**。
- **畸形与边界输入（15+ 组用例）**：
  - 超长字符串（5000 字符）：`sales-quotes` / `ai/profiles` / `pmp/templates` 均返回 **HTTP 400**（明确字段长度或必填校验提示）；
  - 负金额/负数量：`sales-quotes`（`-5 / -100`）、`invoices`（`-100 / -13`）、`shipments`（非法枚举/负运费）均返回 **HTTP 400**；
  - 非法状态流转（`INVALID_XYZ`）、畸形 JSON（`{bad`）、非法路径参数（`/abc`、`/-1`、`/999999999`）：全部返回规范 **HTTP 400 / 404**，**0 处 HTTP 500，0 处 Java 堆栈或 SQL 信息泄露**。

### 5.5 响应头与运行日志检查
- **后端 `18080` 安全响应头（PASS）**：`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Content-Security-Policy: default-src 'self'; frame-ancestors 'self'; object-src 'none'; base-uri 'self'`、`Referrer-Policy: strict-origin-when-cross-origin`。
- **前端预览 `5173` 响应头**：`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`（见 LOW-04）。
- **后端运行日志**：除上述 `CRIT-01` 的 `BadSqlGrammarException` 外，无其他未捕获异常；**未检出任何明文密码、JWT 密钥或 API Key 泄露**；Flyway 迁移日志仅含 MySQL 8 语法弃用提示（`VALUES()` / integer display width，非错误）。

---

## 六、已通过的安全基线（Passed）
1. **SQL 注入**：0 处 MyBatis `${...}`；动态排序统一走 `PageQuery.orderBy` 白名单；业务 SQL 全量参数化。
2. **命令注入 / XXE / 不安全反序列化**：全量源码 0 命中。
3. **前端 XSS / 打印 / ECharts**：`AiChatPanel.vue`（`markdown.ts`）与 `print.ts` 均经 `DOMPurify.sanitize` 清洗；`ShipmentManagement.vue` 打印模板全部经 `escapeHtml()` 转义；ECharts `formatter` 无未转义用户输入注入。
4. **Excel 公式注入**：`Excel.java:25-36` 中和前导 `= + - @ \t \r`（含前导空白/BOM），单次导出上限 `20,000` 行。
5. **认证 / 2FA / 会话 / 防爆破**：`BCryptPasswordEncoder(10)`、`token_version` 改密全端失效、`LoginAttemptService` 双维度防爆破、TOTP 密钥 AES-256-GCM 加密存储、前端 Token 仅存 `sessionStorage`。
6. **核心库存与财务并发**：`SalesService`、`PurchaseService`、`InventoryService`、`FinanceService`、`LogisticsShipmentService`、`CustomsDeclarationService`、`TransferService`、`StocktakeService` 全量使用 `BigDecimal` 与 `FOR UPDATE` 行锁。
7. **部署与默认关闭**：Actuator 仅暴露 `/actuator/health`，Swagger 默认关闭（`SPRINGDOC_ENABLED=false`），CORS 默认仅允许 `localhost / 127.0.0.1`。


---

## 七、第二轮回归验证（Round 2 Regression Verification）

- **验证时间**：2026-12-29 23:05–23:20（UTC+8）
- **对象**：开发方声明已修复 CRIT-01、HIGH-01~03、MED-01~05 后重新构建的 `F:\ERP\runtime\smart-erp-backend.jar`（2026-12-29 23:03:43，源码无晚于 JAR 的修改）
- **方式**：静态复核修复点 + 短时启动隔离栈（MySQL `3308`、后端 `18080`、前端预览 `5173`），测后仅停止本次启动的进程。未修改源码，未执行 `git push`，未触碰 `3306 / 8080 / 5174`（`3306` 仍为其他项目实例，保持运行）。
- **结论**：**NO-GO**。CRIT-01 与 HIGH-02、MED-01~05 已通过；**HIGH-01 仅部分修复**：发票台账列表与发票写操作仍未按 `finance:ar:list` / `finance:ap:list` 隔离应收/应付。

### 7.1 逐项结果

| 编号 | 静态复核 | 动态证据 | 结果 |
| --- | --- | --- | --- |
| CRIT-01 | 业务源码中已无 `real_name`；`PmpResourceSprintService.java:68-71` 使用 `display_name` 且 `u.status = 'ENABLED'`。残留的 `status = 1` 仅在 `PartnerService.java:30,84`，作用于 `suppliers` / `customers`，不是 `sys_users`。 | `GET /api/v1/pmp/tasks/12/collab` admin/zq **200**；`GET /api/v1/pmp/sprints/board?projectId=2` admin/zq **200**；`GET /api/v1/pmp/resources/workload` 三角色 **200**；`GET /api/v1/enhancement/approvals` 三角色 **200**。响应无 SQL 泄露。后端日志 `ERROR` **0**，`BadSqlGrammar` / `Unknown column` **0**。Flyway V1–V11 `success = 1`。 | **PASS** |
| HIGH-01 | 列表/账龄/账单选项已加仓库范围；账龄与指定 `billType` 的账单选项调用 `checkBillTypePerm`（`InvoiceAgingService.java:84-86,121,198`）。但 `listInvoices`（L88-98）只做仓库范围，不按应收/应付权限过滤发票类型；`createInvoice` / `updateInvoice` / `voidInvoice` / `deleteInvoice`（L136-191）只校验仓库，不校验 `finance:ar:list` / `finance:ap:list`，也不校验发票类型与账单类型是否匹配。 | `zq` 无发票权限，发票/账龄/选项全部 **403**。`sales01` 有 `finance:ar:list`、无 `finance:ap:list`：`aging?billType=PAYABLE` **403**，`bill-options?billType=PAYABLE` **403**，应收接口 **200**。但 `sales01` `POST /api/v1/enhancement/invoices-aging/invoices` 关联应付账单 `billId=1`（`AP-202612200001`）并提交 `invoiceType=INPUT`，返回 **HTTP 200**，落库 `erp_invoices.id=1`、`invoice_no=R2QA-S-AP`、`created_by=3`。测试记录已删除，复查 `invoices_left = 0`。 | **FAIL（部分修复）** |
| HIGH-02 | `PmpTaskCollabService` 读操作调用 `requireProjectReadAccess`，写操作调用 `requireProjectWriteAccess`；`PmpResourceSprintService` 的看板、负荷、冲刺写操作均调用项目访问守卫。 | `sales01` 不是项目 2 参与人：协作详情、冲刺看板、`workload?projectId=2` 均为 **403 无权访问该项目**；对任务 12 发表评论 **403 无权在该项目下执行写操作**。`sales01` 可访问其参与的项目 1（任务负责人），返回 200，符合参与人规则。无项目过滤的 `workload` 中，`sales01` 仅出现项目 1，未出现项目 2。冲刺创建接口对 `zq` / `sales01` 因缺少 `pmp:sprint:manage` 返回 403，权限注解先于项目守卫生效。 | **PASS** |
| HIGH-03 | `ApprovalService` 列表与汇总调用 `scopeApprovalWarehouse`；详情/提交/撤回/审批调用 `checkApprovalAccess` / `checkBizWarehouse`；`doReview` 使用 `lockById`（`SELECT ... FOR UPDATE`）且条件更新 `WHERE status = 'PENDING'`；非超管审批本人单据被拒绝（L244-245）。 | 审批表当前 0 条。`sales01` 提交不存在的采购申请 `bizId=999999` 返回 **404 关联的业务单据不存在**，未写入审批单（复查 `approvals_left = 0`）。跨仓审批与非超管自审未能用现有三角色做写路径动态复现：仅 `admin` 拥有 `enhancement:approval:review`，且现有账单/报关均属仓库 1。静态实现已覆盖这两项。 | **PASS（静态确认；跨仓/自审写路径未动态复现）** |
| MED-01 | `UploadsGuardFilter` 仅放行 `/uploads/site/` 与 `/uploads/product/` 图片；PMP 附件写入 `private/pmp/`，报关附件写入 `private/customs/`；删除附件调用 `deletePhysicalFileQuietly`。 | 匿名与 admin 访问 `/uploads/pmp/probe.png`、`/uploads/private/pmp/probe.png`、`/uploads/private/customs/probe.png`、`/uploads/logistics-customs/probe.png` 均为 **404**。admin 上传合法 PNG 后，存储路径 `private/pmp/20261229_a718a17c00b04406.png`，鉴权下载 **200**（`application/octet-stream`，attachment）；`sales01` 下载该外项目附件 **403**；匿名下载 **401**；按存储路径静态访问 **404**。删除后 `F:\ERP\uploads` 下无残留文件。 | **PASS** |
| MED-02 | `SalesQuoteService.java:163`、`PurchaseRequestService.java:167` 使用 `lockById`（`FOR UPDATE`），并在已转换时拒绝；更新带 `status <> 'CONVERTED'`。 | 本轮未做并发双提交压测。 | **PASS（静态）** |
| MED-03 | `LlmClient.MAX_RESPONSE_BYTES = 4MB`，响应改为受限流读取；仍禁用重定向。 | 本轮未重复 SSRF 动态用例。上一轮已验证回环、元数据与 IPv4 映射地址被拦截。 | **PASS（静态）** |
| MED-04 | 新增 `FileMagicValidator`，PMP 与报关上传均调用；`application.yml` 调整为 `max-file-size: 10MB`、`max-request-size: 12MB`，与业务 10MB 一致。 | 纯文本伪装 `.png` / `.pdf` 上传到任务 12：**400**「文件内容与扩展名不匹配」。报关单 1 伪装 `.pdf`：**400**。合法 PNG 上传成功。 | **PASS** |
| MED-05 | `F:\ERP\_integration` 不存在。 | — | **PASS** |

### 7.2 仍需修复的阻塞项

1. **HIGH-01 残留（阻塞推送）**：`InvoiceAgingService.listInvoices` 未按 `finance:ar:list` / `finance:ap:list` 限制销项/进项发票；`createInvoice`、`updateInvoice`、`voidInvoice`、`deleteInvoice` 未校验对应应收/应付权限。实测仅有应收权限的 `sales01` 可以对应付账单创建进项发票（HTTP 200）。
   - 建议：列表按权限限制 `invoice_type`（仅应收 → `OUTPUT`，仅应付 → `INPUT`）；写操作根据发票类型或关联账单的 `bill_type` 调用 `checkBillTypePerm`，并拒绝发票类型与账单类型不一致的关联。

### 7.3 清理与端口

- 回归写入的发票 `R2QA-S-AP` 已删除，发票与审批表计数均为 0；合法 PNG 附件已通过删除接口清理，上传目录无残留。
- 本次启动：第一轮动态检查 MySQL 启动 PID `13636`（实际监听子进程 `6212`），后端 `8864`，前端 `13428`；第二轮 MySQL `15648`（子进程 `12024`），后端 `16464`，前端 `16048`。第一轮结束时 MySQL 子进程仍在监听，已按 ERP `mysql-data` + `port=3308` 命令行确认后停止。
- 最终复核：**5173 DOWN，18080 DOWN，3308 DOWN**。

### 7.4 第二轮推送准入结论

**NO-GO。** 在 `InvoiceAgingService` 的发票列表与新增/修改/作废/删除补齐 `finance:ar:list` / `finance:ap:list` 隔离，并回归确认 `sales01` 不能对应付账单开具或改动进项发票之前，不建议 `git push`。


---

## 八、第三轮最终验证与结论（Round 3 Final Verification & Verdict）

- **验证时间**：2026-12-29 23:16–23:18（UTC+8）
- **对象**：`F:\ERP\runtime\smart-erp-backend.jar`（2026-12-29 23:15:42 构建，已确认包含修复方法 `checkInvoiceBillMatch`）。开发方报告自动化测试 67/67 通过，本轮未重新运行该测试集。
- **环境**：仅启动 MySQL `3308`（`--datadir=F:\ERP\mysql-data`）与后端 `18080`；未启动 `5173`；未触碰 `3306 / 8080 / 5174`。
- **结论**：**GO**。HIGH-01 遗留的应收/应付权限隔离问题已关闭，全部 22 项动态检查通过。

### 8.1 静态复核

`backend/src/main/java/com/smarterp/enhancement/service/InvoiceAgingService.java`：
- L64–88：发票类型与权限映射（`OUTPUT` → `finance:ar:list`，`INPUT` → `finance:ap:list`），列表范围同时校验发票类型与关联账单类型。
- L90–133：关联账单同时校验应收/应付权限和仓库范围；强制 `OUTPUT` ↔ `RECEIVABLE`、`INPUT` ↔ `PAYABLE`。
- L135–175：`listInvoices` 的列表、销项合计、进项合计和税额合计均应用权限范围；无权限指定 `INPUT` 时返回 403。
- L200、L217、L235、L245 起：新增、修改、作废、删除均执行发票类型权限及已有发票/关联账单权限校验；新增和修改还会校验新关联账单的权限与类型匹配。

### 8.2 动态验证（`sales01` 有 `finance:ar:list`，无 `finance:ap:list`）

| # | 账号 | 操作 | 结果 | 判定 |
| --- | --- | --- | --- | --- |
| 1 | admin | `GET /invoices` | 200 | PASS |
| 2 | admin | `GET /aging?billType=RECEIVABLE` | 200 | PASS |
| 3 | admin | `GET /aging?billType=PAYABLE` | 200 | PASS |
| 4 | admin | 创建关联应付账单 1 的 INPUT 测试发票（113 元） | 200 | PASS |
| 5 | sales01 | 创建关联应收账单 3 的合法 OUTPUT 测试发票（113 元） | 200 | PASS |
| 6 | sales01 | `GET /invoices?invoiceType=INPUT` | 403，缺少 `finance:ap:list` | PASS |
| 7 | sales01 | `GET /invoices`（默认列表及汇总） | 200；仅 1 条 OUTPUT；outputTotal=113，inputTotal=0，taxTotal=13 | PASS |
| 8 | admin | `GET /invoices`（对照） | 200；OUTPUT、INPUT 各 1 条；outputTotal=113，inputTotal=113，taxTotal=26 | PASS |
| 9 | sales01 | `GET /bill-options` | 200；仅返回应收账单 3、4 | PASS |
| 10 | sales01 | `GET /aging?billType=RECEIVABLE` | 200 | PASS |
| 11 | sales01 | `GET /aging?billType=PAYABLE` | 403 | PASS |
| 12 | sales01 | 修改 admin 的 INPUT 发票 | 403 | PASS |
| 13 | sales01 | 将 admin 的 INPUT 发票改为 OUTPUT | 403 | PASS |
| 14 | sales01 | 作废 admin 的 INPUT 发票 | 403 | PASS |
| 15 | sales01 | 删除 admin 的 INPUT 发票 | 403 | PASS |
| 16 | sales01 | 将自己的 OUTPUT 发票改关联到应付账单 1 | 403 | PASS |
| 17 | sales01 | 将自己的发票改为关联应付账单 1 的 INPUT | 403 | PASS |
| 18 | sales01 | `POST /invoices`，INPUT，`billId=1`（应付） | 403，未保存 | PASS |
| 19 | sales01 | `POST /invoices`，OUTPUT，`billId=1`（应付） | 403，未保存 | PASS |
| 20 | sales01 | `POST /invoices`，INPUT，不关联账单 | 403，未保存 | PASS |
| 21 | admin | `POST /invoices`，OUTPUT，`billId=1`（类型不匹配） | 400，类型不匹配，未保存 | PASS |
| 22 | admin | `POST /invoices`，INPUT，`billId=3`（类型不匹配） | 400，类型不匹配，未保存 | PASS |

表中路径省略前缀 `/api/v1/enhancement/invoices-aging`。所有请求执行后，数据库中仅有对照用的 2 张合法测试发票，且 admin 的 INPUT 发票仍为 `ISSUED` 原状态。后端日志未出现 `ERROR`、`BadSqlGrammar` 或 `Unknown column`。

### 8.3 清理与关闭

- 测试前 `erp_invoices` 为 0 条；测试后已删除本轮 `R3QA-*` 测试发票及对应的 2 条发票审计日志，复查 `erp_invoices` 为 **0** 条。
- 本次启动并停止的进程：后端 PID `13092`；MySQL 子进程 PID `18524`、父进程 PID `6248`（均已核对数据目录 `F:\ERP\mysql-data`）。
- 最终复核：**18080 DOWN，3308 DOWN**。未触碰 `3306`、`8080`、`5174`。

### 8.4 最终推送准入结论

**GO — 可以推送。** 无剩余阻塞项。首轮记录的低危项（LOW-01～LOW-04）未纳入本轮复核，可作为后续加固事项处理。本轮未修改源代码，未执行 `git push`。
