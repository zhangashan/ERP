# 智能 ERP（Petoi ERP 1:1 复刻版 + V2 企业级增强 + PMP 项目管理）

> 代码根目录：Windows 本机 `F:\ERP`
> 文档核对时点：2026-12-28 23:59（北京时间，UTC+8）
> 本文是项目总入口。数字均来自对 `F:\ERP` 的只读核对，以及 `docs/qa-report.md`、`docs/security-audit-report.md`。

---

## 一、项目简介

本项目在本机完整交付一套智能 ERP：

1. **V1**：Petoi ERP 功能 1:1 复刻，覆盖登录与 2FA、数据看板、AI 助手、采购、库存与流水、BOM 组装、销售、销售退货、商品与 BOM、仓库、用户/角色/菜单、系统设置。
2. **V2**：企业级增强，覆盖仓库调拨、库存盘点、生产拆卸、供应商与客户档案、商品分类与 Excel 导入导出、采购退货、销售物流单号、A4 单据打印、应收应付、经营与毛利报表、个人改密、操作审计日志、站内通知。
3. **PMP**：项目管理子系统，覆盖项目组合与立项、干系人四象限、ERP 单据联动、WBS/看板/甘特图与 CPM 关键路径、工时、挣值（EVM）、RAID 风险/问题与 CCB 变更、经验教训库。

Phase 6 验收报告结论为 **全部通过（ALL-GREEN PASS）**，复验时间 2026-12-28 23:53。安全审计报告列出 **20 项**风险（严重 2、高危 6、中危 8、低危 4），性质是只读审计与整改建议，**不是 20 项均已整改完成的记录**。详见下文文档导航。

---

## 二、技术栈

| 层次 | 选型 | 核对来源 |
|---|---|---|
| 后端 | Java 17、Spring Boot 3.3.5、MyBatis-Plus 3.5.9、Flyway、Spring Security、JJWT 0.12.6、EasyExcel 4.0.3、ZXing 3.5.3、Springdoc OpenAPI 2.6.0 | `backend/pom.xml` |
| 数据库 | MySQL 8.0.36，库名 `smart_erp`，utf8mb4 | `D:\MySQL\bin\mysql.exe --version` |
| 前端 | Vue 3、TypeScript、Vite、Pinia、Vue Router、Tailwind CSS、Element Plus、ECharts 5.6.0、Lucide | `frontend/package.json` |
| 运行时 | Node v18.20.8（`C:\Program Files\nodejs\node.exe`）、npm 10.8.2 | 本机命令 |

---

## 三、目录树

```text
F:\ERP
├── .env / .env.example          本地环境变量（含密钥，勿外传）
├── .gitignore                   忽略 .env、mysql-data/、logs/、runtime/、构建产物
├── README.md                    本文件
├── 项目交接文档.md
├── 功能说明文档.md
├── backend/
│   ├── pom.xml
│   ├── BACKEND_HANDOVER.md      后端专项交接
│   ├── src/main/java/com/smarterp/
│   │   ├── ai/ audit/ common/ config/ controller/ dto/ entity/ mapper/ security/ service/
│   │   └── pmp/                 PMP 独立包：config/ controller/ dto/ entity/ mapper/ service/
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   ├── application-dev.yml
│   │   └── db/migration/        V1–V6
│   ├── src/test/java/com/smarterp/   4 个测试类，共 15 个 @Test
│   └── target/                  构建产物
├── frontend/
│   ├── package.json
│   ├── vite.config.ts
│   ├── README.md
│   └── src/                     views/、router/、components/、api/ 等
├── database/                    schema.mysql.sql、seed.sql、V3–V6
├── docs/                        规格、契约、开发日志、验收与安全审计报告
├── scripts/
│   ├── env.cmd
│   ├── init-mysql.ps1
│   ├── init-mysql.sh
│   └── preview-server.cjs       5173 静态预览 + /api 代理到 18080
├── runtime/
│   └── smart-erp-backend.jar    当前后端实际运行的隔离副本
├── mysql-data/                  ERP 专用 MySQL 数据目录（3308）
└── logs/                        后端、前端、MySQL 日志
```

根目录另有 `_sec_src_snapshot.zip`（23:56），是安全审计用的源码快照，不是运行必需文件。

**没有**一键 `start.bat` / `stop.bat` / 重打包脚本。启停与重打包按第六节的分步命令执行。

---

## 四、端口与隔离警告

| 端口 | 归属 | 用途 |
|---|---|---|
| **3308** | 本项目 | ERP MySQL，`--datadir=F:\ERP\mysql-data`，库 `smart_erp` |
| **18080** | 本项目 | Spring Boot 后端，当前进程运行 `F:\ERP\runtime\smart-erp-backend.jar` |
| **5173** | 本项目 | `scripts/preview-server.cjs`，托管 `frontend/dist`，把 `/api`、`/uploads` 代理到 18080 |

> **警告：严禁停止、重启、改配置或占用本机 3306 与 8080。**
> 3306 是另一套 MySQL（`F:\mingli-tools\my-mingli.ini`）。8080 是另一个项目的后端（`F:\mingli\backend\target\foresight-backend-0.1.0.jar`）。5174 也是该项目的前端。
> 配置文件里的默认端口仍是 3306 / 8080，本机实际运行必须显式使用 3308 / 18080。

---

## 五、演示账号与 2FA

来源：`database/seed.sql` 文件头注释。三个账号的 `totp_enabled` 初始均为 0。

| 用户名 | 密码 | 角色 | 说明 |
|---|---|---|---|
| `admin` | `Admin@123456` | 超级管理员 | 全部权限，不受仓库限制 |
| `zq` | `Warehouse@123` | 仓库管理员 | 产线仓库 |
| `sales01` | `Sales@123` | 销售员 | 产线 + 办公室 |

这些是本地演示口令。安全审计将其列为默认种子账号风险（CRIT-02），对外或生产环境应更换。

2FA：个人菜单 → 安全设置。实现为 RFC 6238 TOTP（HmacSHA1、6 位、30 秒、±1 窗口），发行方默认 `SmartERP`。开启后登录需再提交动态码。管理员可在用户管理中取消指定用户的 2FA。

---

## 六、启动、停止与重新打包

先在当前终端设置工具路径（`scripts/env.cmd` 只查找 `G:\devenv`，不会指向下面这些路径）：

```bat
set "JAVA_HOME=F:\mingli-tools\jdk\jdk-17.0.21.1+2"
set "PATH=%JAVA_HOME%\bin;F:\mingli-tools\maven\apache-maven-3.9.11\bin;D:\MySQL\bin;%PATH%"
```

### 1. 数据库

确认 3308 在监听。若未启动：

```bat
"D:\MySQL\bin\mysqld.exe" --port=3308 --bind-address=127.0.0.1 --datadir=F:\ERP\mysql-data --default-authentication-plugin=mysql_native_password
```

`scripts/init-mysql.ps1` 默认端口是 3306，且只导入 V1。已有库不要对 3306 执行，也不要随意加 `-Reset`。V1–V6 由后端启动时 Flyway 校验/迁移。

### 2. 重新打包后端

```bat
cd F:\ERP\backend
mvn -B package
```

然后把产物复制到隔离运行目录。**先停止正在运行的 ERP 后端**，否则 Windows 会因文件占用导致复制失败，或覆盖正在使用的 jar：

```bat
copy /Y F:\ERP\backend\target\smart-erp-backend-1.0.0.jar F:\ERP\runtime\smart-erp-backend.jar
```

### 3. 启动后端

```bat
cd F:\ERP
"%JAVA_HOME%\bin\java.exe" -jar F:\ERP\runtime\smart-erp-backend.jar --server.port=18080 --spring.datasource.url="jdbc:mysql://127.0.0.1:3308/smart_erp?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai"
```

数据库账号密码、JWT 与加密密钥从本机 `.env` 或启动参数提供，本文不抄录密钥。

成功标志：日志出现 `Tomcat started on port 18080`。23:52:54 的启动日志为 `Successfully validated 6 migrations`。

### 4. 前端

```bat
cd F:\ERP\frontend
npm install
npm run build
cd F:\ERP
node scripts\preview-server.cjs
```

访问 `http://127.0.0.1:5173/`。

`npm run dev` 的 Vite 代理目标仍是 `http://127.0.0.1:8080`，会打到其他项目。本机联调请用预览服务，不要改 8080 上的进程。

### 5. 停止

只结束命令行包含 `F:\ERP\runtime\smart-erp-backend.jar` 的 Java 进程，以及命令行包含 `F:\ERP\scripts\preview-server.cjs` 的 Node 进程。不要结束 3306、8080、5174 上的进程。

---

## 七、文档导航

### 根目录交接文档

| 文档 | 内容 |
|---|---|
| [README.md](./README.md) | 项目总入口（本文件） |
| [项目交接文档.md](./项目交接文档.md) | 环境、架构、模块索引、运维、验收与安全基线 |
| [功能说明文档.md](./功能说明文档.md) | 面向业务与开发的功能说明 |
| [backend/BACKEND_HANDOVER.md](./backend/BACKEND_HANDOVER.md) | 后端分层、PMP 独立包、迁移、算法、测试与安全 |

### `docs/` 目录

| 文档 | 内容 |
|---|---|
| [docs/ERP_MASTER_SPEC.md](./docs/ERP_MASTER_SPEC.md) | V1 总需求与架构规格 |
| [docs/ERP_V2_GAP_SPEC.md](./docs/ERP_V2_GAP_SPEC.md) | V2 查缺补漏规格 |
| [docs/ERP_PMP_MODULE_SPEC.md](./docs/ERP_PMP_MODULE_SPEC.md) | PMP 模块规格 |
| [docs/api-contract.md](./docs/api-contract.md) | V1 接口契约 |
| [docs/api-contract-v2.md](./docs/api-contract-v2.md) | V2 接口契约 |
| [docs/api-contract-pmp.md](./docs/api-contract-pmp.md) | PMP 接口契约 |
| [docs/DEV_LOG.md](./docs/DEV_LOG.md) | 开发日志 |
| [docs/PROJECT_SUMMARY.md](./docs/PROJECT_SUMMARY.md) | 项目全景摘要 |
| [docs/FEATURE_IMPLEMENTATION.md](./docs/FEATURE_IMPLEMENTATION.md) | 功能实现映射 |
| [docs/DEPLOYMENT_RUNBOOK.md](./docs/DEPLOYMENT_RUNBOOK.md) | 部署运维手册（23:31 版本；其后新增了 `runtime/` 运行方式，以本 README 与交接文档为准） |
| [docs/qa-report.md](./docs/qa-report.md) | Phase 6 全栈联调与双端验收报告 |
| [docs/security-audit-report.md](./docs/security-audit-report.md) | 安全代码审计与防御整改报告 |
| `docs/qa-screenshots/` | 验收截图 7 张 |

其他说明：`frontend/README.md`、`frontend/src/components/mobile/README.md`。

---

## 八、当前规模（实测）

| 项 | 结果 |
|---|---|
| Flyway | 迁移文件为 **V1–V6**。`F:\ERP` 下未找到 `V7` 脚本。启动日志校验的是 **6** 个迁移 |
| 业务表 | **49** 张，另有 `flyway_schema_history` |
| REST 接口 | **25** 个 Controller，**169** 个方法映射 |
| 前端页面路由 | **29** 个：`modules.ts` 的 28 个业务路由 + `/ai`。`/login` 为公开登录页，不计入这 29 个 |
| RBAC | `sys_menus` **101** 个节点，其中非空权限码 **95** 个，目录 **6** 个 |
| 单元测试 | 4 个测试类，`@Test` 共 **15** 个；surefire 报告 3+3+5+4，Failures/Errors/Skipped 均为 0 |
