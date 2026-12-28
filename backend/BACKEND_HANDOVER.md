# 后端交接文档（BACKEND HANDOVER）

> 工程：`F:\ERP\backend`
> 核对时点：2026-12-28 23:59（北京时间，UTC+8）
> 运行副本：`F:\ERP\runtime\smart-erp-backend.jar`

---

## 一、技术基线

| 项 | 值 |
|---|---|
| 构件 | `smart-erp-backend` 1.0.0 |
| Spring Boot | 3.3.5 |
| Java | 17 |
| MyBatis-Plus | 3.5.9 |
| 迁移 | Flyway，`classpath:db/migration` |
| 本机 JDK | `F:\mingli-tools\jdk\jdk-17.0.21.1+2`（Temurin 17.0.21.1+2） |
| 本机 Maven | `F:\mingli-tools\maven\apache-maven-3.9.11`（3.9.11） |
| 运行端口 | 18080（配置默认 8080，本机 8080 属于其他项目） |
| 数据库 | `127.0.0.1:3308/smart_erp`（配置默认 3306，本机 3306 属于其他项目） |

---

## 二、分层与包结构

主代码 Java 文件 156 个。

```text
com.smarterp
├── SmartErpApplication.java     @SpringBootApplication @EnableTransactionManagement
│                                @MapperScan("com.smarterp.mapper")
├── ai/                          4  AI 工具与确认卡片引擎
├── audit/                       2  @AuditLog、AuditLogAspect
├── common/                     10  统一响应、错误码、分页、校验、Excel、全局异常
├── config/                      4  Security、Web、Jackson、MyBatis-Plus
├── controller/                 20  V1 + V2 控制器
├── dto/                         1
├── entity/                     20
├── mapper/                     20
├── security/                   10  JWT、TOTP、AES、权限拦截、当前用户
├── service/                    25  V1 + V2 业务服务
└── pmp/                            PMP 独立包
    ├── config/                  1  PmpMybatisConfig
    ├── controller/              5
    ├── dto/                     1
    ├── entity/                 12
    ├── mapper/                 12
    └── service/                 8  含 PmpCpmCalculator、PmpEvmCalculator
```

控制器合计 25 个，方法映射 169 个。其中 PMP 5 个控制器、45 个映射。

---

## 三、`com.smarterp.pmp` 独立包

`PmpMybatisConfig` 注释写明：隔离扫描 PMP 子系统 Mapper，**不修改主启动类** `SmartErpApplication`。

- 主启动类只扫描 `com.smarterp.mapper`。
- `PmpMybatisConfig` 单独 `@MapperScan("com.smarterp.pmp.mapper")`。
- PMP 表使用 `pmp_` 前缀，由 `V5` 创建，`V6` 写入权限与演示数据。
- 接口前缀 `/api/v1/pmp`。

这是当前代码里能直接看到的零侵入扩展方式：PMP 的 Mapper 扫描与表前缀独立，主启动类保持原扫描范围。

PMP 服务文件：`PmpProjectService`、`PmpTaskService`、`PmpRaidService`、`PmpEvmService`、`PmpLessonService`、`PmpCpmCalculator`、`PmpEvmCalculator`、`PmpMaps`。

---

## 四、Flyway V1–V7

| 版本 | 文件 | 作用 |
|---|---|---|
| V1 | `V1__init_schema.sql` | 22 张表 |
| V2 | `V2__seed_data.sql` | V1 种子 |
| V3 | `V3__erp_v2_enhancements.sql` | +15 张表 |
| V4 | `V4__erp_v2_seed.sql` | V2 权限与种子 |
| V5 | `V5__pmp_project_management.sql` | +12 张 `pmp_` 表 |
| V6 | `V6__pmp_seed.sql` | PMP 权限与演示项目 |
| V7 | 无 | 迁移目录与 `database/` 均无 V7。当前运行日志校验 6 个迁移 |

幂等约定：

- 建表使用 `CREATE TABLE IF NOT EXISTS`。
- 种子使用 `ON DUPLICATE KEY UPDATE` 或 `INSERT IGNORE`。
- 已成功的版本记录在 `flyway_schema_history`，再次启动只校验、不重复执行。
- `scripts/init-mysql.ps1` 只导入 V1 的 schema 与 seed，且默认端口 3306。完整 V1–V6 以应用启动时的 Flyway 为准。

业务表 49 张。`sys_menus` 101 个节点，非空权限码 95 个。

---

## 五、核心业务、算法与事务

### 5.1 并发库存锁

`InventoryService`：

- 单仓按 `productId` 升序 `SELECT ... FOR UPDATE`。
- 跨仓按 `(warehouse_id, product_id)` 升序加锁，注释说明用于防止并发死锁。
- 锁方法传播级别为 `MANDATORY`，必须处在调用方事务中。
- 开发数据源隔离级别为 `READ_COMMITTED`。

调拨、盘点、采购退货、销售退货、财务服务中也有 `FOR UPDATE`。

### 5.2 BOM 组装与拆卸

- 组装预览按 BOM 展开零件，所需数量向上取整到 3 位小数。
- 组装提交在同一事务中扣零件、增成品、写 `ASSEMBLE` 流水。
- 拆卸反向处理，写 `DISASSEMBLE` 流水。
- `ProductService` 保存 BOM 时先 `DELETE FROM product_boms WHERE finished_product_id = ?`，再写入新明细，即整体替换。

### 5.3 财务 AR/AP

`FinanceService`：

- 采购确认入库时，同事务创建或更新应付。
- 销售付款或发货时，同事务创建或更新应收。
- 采购退货时，同事务冲减应付，金额不低于 0，并重算状态。
- 分笔收付款使用行锁，防止超过余额。Phase 6 的 V2 财务用例通过。

### 5.4 CPM

`pmp/service/PmpCpmCalculator.java`：

- 拓扑排序并检测依赖环，成环抛出 `40921`。
- 支持 FS / SS / FF / SF 与 `lagDays`。
- 前推计算 ES/EF，后推计算 LS/LF。
- `totalFloat = LS - ES`，`totalFloat == 0` 为关键路径。

Phase 6 实测：项目工期 15 天，关键路径任务可返回，反向依赖成环被拦截。

### 5.5 EVM

`pmp/service/PmpEvmCalculator.java`：

- AC = 人工工时成本 + `pmp_cost_entries` + 已入库关联采购单。
- 已入库采购单按 `ref_order_no` 去重，并与成本明细中的同一单号去重，防止双算。
- 计算 SV、CV、SPI、CPI、EAC、ETC、VAC、TCPI。
- 快照接口：`POST /api/v1/pmp/projects/{projectId}/evm/snapshot`，落表 `pmp_evm_snapshots`。

Phase 6 实测：关联采购 125 后再录入相同单号成本 125，AC 仍为 125。

### 5.6 AOP 审计

- 注解：`audit/AuditLog.java`。
- 切面：`audit/AuditLogAspect.java`，`@AfterReturning`，仅在目标方法成功返回后记录。
- 写入：`AuditLogService.record`。记录失败只打警告，不回滚业务。
- 查询：`GET /api/v1/system/audit-logs`。

### 5.7 已修复的 P1

Phase 6 初测：无客户项目详情在 `PmpProjectService.getProjectDetail` 因 `Map.of().get(null)` 空指针返回 500。修复后新增 `PmpNullSafeLookupTest`（4 个用例），复验详情接口返回 200。

---

## 六、单元测试

| 测试类 | `@Test` 数 | surefire（23:51） |
|---|---:|---|
| `com.smarterp.CoreLogicTest` | 3 | Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 |
| `com.smarterp.V2CoreLogicTest` | 3 | Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 |
| `com.smarterp.pmp.PmpCoreAlgorithmTest` | 5 | Tests run: 5, Failures: 0, Errors: 0, Skipped: 0 |
| `com.smarterp.pmp.PmpNullSafeLookupTest` | 4 | Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 |
| 合计 | **15** | 与 Phase 6 复验的 15/15 一致 |

运行命令：

```bat
set "JAVA_HOME=F:\mingli-tools\jdk\jdk-17.0.21.1+2"
set "PATH=%JAVA_HOME%\bin;F:\mingli-tools\maven\apache-maven-3.9.11\bin;%PATH%"
cd /d F:\ERP\backend
mvn -B test
```

未设置 `JAVA_HOME` 时，本机 Maven 会报 JAVA_HOME 未正确定义。

---

## 七、安全加固对照

`SecurityConfig` 现状：

- 无状态会话，关闭 CSRF、HTTP Basic、表单登录。
- 公开：`POST /api/v1/auth/login`、`POST /api/v1/auth/2fa/verify`、`GET /api/v1/settings/public`、`/uploads/**`、`/actuator/health`、`/v3/api-docs/**`、`/swagger-ui/**`。
- 密码编码器：`BCryptPasswordEncoder(10)`。
- CORS 来源默认 `http://localhost:*`、`http://127.0.0.1:*`。
- JWT 由 `JwtAuthFilter` 处理。敏感字段加密由 `CryptoService` 使用 AES-256-GCM。TOTP 由 `TotpService` 实现。

安全审计报告共 20 项：CRIT-01、CRIT-02、HIGH-01 至 HIGH-06、MED-01 至 MED-08、LOW-01 至 LOW-04。

本次能直接核对到的变化：

- `scripts/preview-server.cjs` 已限制静态文件不能解析到 `dist` 之外，并增加 `nosniff`、`SAMEORIGIN`。对应 CRIT-01 的修复方向。
- 该脚本的 502 响应改为固定文案，不再回传异常消息。对应 LOW-04 的一部分。
- 根目录已有 `.gitignore`。对应 CRIT-02 中「缺少 .gitignore」这一项。

仍能直接看到、与审计建议不一致的现状：

- Swagger 与 `/uploads/**` 仍在放行名单中。
- 未检索到 `@Valid`、登录限流、`token_version`。
- Spring Boot 仍为 3.3.5。
- `AuditLogService` 仍引用 `X-Forwarded-For`。

因此后端交接时应把 20 项当作整改基线，而不是已关闭清单。逐项状态见 `项目交接文档.md` 第七节与 `docs/security-audit-report.md`。

---

## 八、运行与打包注意

1. 不要在进程占用 jar 时覆盖它。当前运行文件是 `F:\ERP\runtime\smart-erp-backend.jar`。
2. 重新打包后，先停 ERP 后端，再复制到 `runtime`，再启动。
3. 启动参数使用 `--server.port=18080`，数据源指向 3308。
4. 严禁操作 3306 与 8080。
