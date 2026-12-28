# 智能 ERP Windows 本机启动与运维手册

> 适用目录：`F:\ERP`
> 核对时点：2026-12-28 23:28（北京时间，UTC+8）
> 本手册只描述仓库里实际存在的脚本、配置和当时的运行方式。`F:\ERP` 根目录没有一键 `start.bat` / `stop.bat`。所谓「启动」是按下面的分步命令完成。

---

## 一、环境清单

| 组件 | 路径或版本 | 核对结果 |
|---|---|---|
| JDK 17 | `F:\mingli-tools\jdk\jdk-17.0.21.1+2` | 存在。`java -version`：OpenJDK Temurin 17.0.21.1+2 |
| Maven 3.9.11 | `F:\mingli-tools\maven\apache-maven-3.9.11` | `mvn.cmd` 存在。未设置 `JAVA_HOME` 时执行会报 `JAVA_HOME environment variable is not defined correctly` |
| MySQL 8 | `D:\MySQL\bin\mysql.exe`、`mysqld.exe` | 存在。客户端版本 `8.0.36` |
| Node.js | `C:\Program Files\nodejs\node.exe` | Node v18.20.8，npm 10.8.2。前端 `engines` 要求 Node >= 18 |
| 项目脚本 | `F:\ERP\scripts\env.cmd`、`init-mysql.ps1`、`init-mysql.sh`、`preview-server.cjs` | `env.cmd` 只搜索 `G:\devenv`，不会自动使用 `F:\mingli-tools` |

### 端口（核对时）

| 端口 | 用途 | 说明 |
|---|---|---|
| 3308 | ERP 自己的 MySQL | `mysqld --port=3308 --bind-address=127.0.0.1 --datadir=F:\ERP\mysql-data` |
| 3306 | 另一套 MySQL | 使用 `F:\mingli-tools\my-mingli.ini`，不是 ERP 数据目录 |
| 18080 | ERP 后端 | 启动参数 `--server.port=18080`。配置文件默认端口仍是 8080 |
| 8080 | 其他项目后端 | `F:\mingli\backend\target\foresight-backend-0.1.0.jar`，不要当成 ERP |
| 5173 | ERP 前端 | `node F:\ERP\scripts\preview-server.cjs`，托管 `frontend/dist`，代理到 18080 |
| 5174 | 其他项目前端 | `F:\mingli\frontend` 的 Vite，`--port 5174` |

---

## 二、准备当前终端环境

在 `cmd` 中：

```bat
set "JAVA_HOME=F:\mingli-tools\jdk\jdk-17.0.21.1+2"
set "PATH=%JAVA_HOME%\bin;F:\mingli-tools\maven\apache-maven-3.9.11\bin;D:\MySQL\bin;%PATH%"
java -version
mvn -version
mysql --version
```

不要指望 `scripts\env.cmd` 完成本机这套路径切换：它查找的是 `G:\devenv`。

数据库连接参数在 `F:\ERP\.env` 与 `F:\ERP\.env.example`。键包括 `SERVER_PORT`、`DB_HOST`、`DB_PORT`、`DB_NAME`、`DB_USER`、`DB_PASSWORD`、`JWT_SECRET`、`JWT_EXPIRATION_MS`、`APP_ENCRYPTION_KEY`、`TOTP_ISSUER`、`LLM_API_KEY`。密码和密钥以本机文件为准，本文不复制密钥值。

初始化脚本里的默认库用户是 `smart_erp_user`，默认库名 `smart_erp`。`init-mysql.ps1` 的默认端口是 **3306**，在本机需要改成 **3308**，否则会连到另一套实例。

---

## 三、数据库初始化与迁移

### 3.1 确认 ERP 的 MySQL 在 3308

```bat
mysql -h 127.0.0.1 -P 3308 -u smart_erp_user -p -e "SELECT VERSION(); SHOW DATABASES;"
```

若 3308 未监听，可用已有数据目录启动（不要改数据目录）：

```bat
"D:\MySQL\bin\mysqld.exe" --port=3308 --bind-address=127.0.0.1 --datadir=F:\ERP\mysql-data --default-authentication-plugin=mysql_native_password
```

### 3.2 脚本能做什么、不能做什么

`scripts\init-mysql.ps1`：

- 创建库 `smart_erp`（utf8mb4 / utf8mb4_unicode_ci）。
- 导入 `database\schema.mysql.sql` 与 `database\seed.sql`，即 V1 的 22 张表和 V1 种子。
- `-Reset` 会先 `DROP DATABASE`，会清空数据，日常不要加。
- **不会**执行 `V3`–`V6`。

示例（注意端口）：

```powershell
cd F:\ERP
.\scripts\init-mysql.ps1 -DbPort 3308
```

`scripts\init-mysql.sh` 是给 bash 环境的同类脚本，同样只覆盖 schema + seed，并会读取 `.env`。

### 3.3 用 Flyway 升到 V6（推荐）

后端 `application.yml`：

- `spring.flyway.enabled: true`
- `locations: classpath:db/migration`
- `validate-on-migrate: true`
- `baseline-on-migrate: true`

迁移文件：

| 版本 | 文件 | 作用 |
|---|---|---|
| V1 | `V1__init_schema.sql` | 22 张表 |
| V2 | `V2__seed_data.sql` | V1 种子 |
| V3 | `V3__erp_v2_enhancements.sql` | +15 张表 |
| V4 | `V4__erp_v2_seed.sql` | V2 权限与演示数据 |
| V5 | `V5__pmp_project_management.sql` | +12 张 `pmp_` 表 |
| V6 | `V6__pmp_seed.sql` | PMP 权限与演示项目 |

这些脚本使用 `CREATE TABLE IF NOT EXISTS`、`ON DUPLICATE KEY UPDATE` 或 `INSERT IGNORE`，按阶段记录可重复执行。已执行过的版本由 `flyway_schema_history` 记录，不会重复应用。

23:28 的实际日志：

- `Successfully validated 6 migrations`
- 从已有的 v2 继续执行 V3、V4、V5、V6
- `Successfully applied 4 migrations to schema smart_erp, now at version v6`
- 数据目录中 49 张业务表 + `flyway_schema_history`

日志里有 MySQL 警告：整数显示宽度弃用（1681），以及 `VALUES()` 函数弃用（1287）。当时迁移仍成功完成。

### 3.4 只读核对版本

```sql
SELECT installed_rank, version, description, success
FROM smart_erp.flyway_schema_history
ORDER BY installed_rank;

SELECT COUNT(*) AS biz_tables
FROM information_schema.tables
WHERE table_schema = 'smart_erp'
  AND table_type = 'BASE TABLE'
  AND table_name <> 'flyway_schema_history';
```

期望：最新成功版本为 6；业务表 49。

---

## 四、后端启动

### 4.1 编译

```bat
cd F:\ERP\backend
mvn -B package
```

产物：`F:\ERP\backend\target\smart-erp-backend-1.0.0.jar`。
23:26:27 的包大小为 67,237,396 字节，是可运行包。更早 23:17 的同名文件只有约 417 KB，不能按 fat jar 使用。

不要在后端进程仍在运行时覆盖这个 jar。此前 `logs\backend.err.log` 出现过 `NoClassDefFoundError`（logback、MySQL 驱动类），随后进程退出。

### 4.2 启动（当前本机实际用法）

配置默认 `SERVER_PORT=8080`，但 8080 已被其他项目占用。ERP 使用 18080，并显式指向 3308：

```bat
cd F:\ERP\backend
"%JAVA_HOME%\bin\java.exe" -jar target\smart-erp-backend-1.0.0.jar --server.port=18080 --spring.datasource.url="jdbc:mysql://127.0.0.1:3308/smart_erp?useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai"
```

数据库用户名、密码以及 JWT、加密密钥通过环境变量或启动参数提供，值从本机 `.env` 读取，不要写进共享文档。

开发方式也可以：

```bat
cd F:\ERP\backend
mvn -B spring-boot:run -Dspring-boot.run.arguments="--server.port=18080"
```

前提是数据源端口指向 3308。

### 4.3 启动成功的标志

日志出现：

```text
Tomcat started on port 18080 (http)
Started SmartErpApplication
```

检查：

```bat
curl http://127.0.0.1:18080/api/v1/settings/public
```

23:28:39 该地址返回 HTTP 200。

---

## 五、前端启动

### 5.1 当前本机实际访问方式：预览服务

`F:\ERP\scripts\preview-server.cjs`：

- 监听 `127.0.0.1:5173`
- 静态目录 `F:\ERP\frontend\dist`
- `/api`、`/uploads` 代理到 `127.0.0.1:18080`

```bat
cd F:\ERP
node scripts\preview-server.cjs
```

浏览器打开：`http://127.0.0.1:5173/`

若页面是旧的，先重新构建：

```bat
cd F:\ERP\frontend
npm install
npm run build
```

`npm run build` 即 `vue-tsc --noEmit && vite build`。
23:27:37 的 `dist` 已包含 PMP 页面构建产物。

### 5.2 Vite 开发服务器

```bat
cd F:\ERP\frontend
npm run dev
```

`package.json`：`vite --host 0.0.0.0 --port 5173`。
`vite.config.ts` 把 `/api` 和 `/uploads` 代理到 `http://127.0.0.1:8080`。
当前 8080 不是 ERP 后端。若要用 `npm run dev` 联调 ERP，需要先把代理目标改成 18080，或让 ERP 后端改回 8080 并释放该端口。本次文档任务没有修改该配置。

`npm run preview` 使用 4173，且不包含 `preview-server.cjs` 里写死的 18080 代理。

---

## 六、访问地址、默认账号与 2FA

| 项 | 值 |
|---|---|
| 前端 | `http://127.0.0.1:5173/` |
| 后端 | `http://127.0.0.1:18080/` |
| 公开品牌接口 | `GET /api/v1/settings/public` |

默认账号来自 `F:\ERP\database\seed.sql` 文件头注释，密码以 BCrypt 存储：

| 用户名 | 密码 | 姓名 | 角色 | 仓库范围（种子说明） | 初始 2FA |
|---|---|---|---|---|---|
| `admin` | `Admin@123456` | 超级管理员 | `admin` 超级管理员 | 全部权限 + 全部仓库 | 未开启（`totp_enabled = 0`） |
| `zq` | `Warehouse@123` | 曾琦 | `warehouse` 仓库管理员 | 产线仓库 | 未开启 |
| `sales01` | `Sales@123` | 张销售 | `sales` 销售员 | 产线 + 办公室 | 未开启 |

登录说明：

1. 打开登录页，输入用户名和密码。
2. 若该账号已开启 2FA，登录会先返回临时令牌，再要求 6 位动态码：`POST /api/v1/auth/2fa/verify`。
3. 个人开启 2FA：右上角用户菜单 → 安全设置 → 两步验证。流程为查询状态、生成密钥与二维码、输入 6 位动态码确认开启。
4. 实现参数：RFC 6238，HmacSHA1，6 位，30 秒周期，允许 ±1 个时间窗口。发行方默认 `SmartERP`。
5. 同一弹窗的另一个 Tab 是修改密码（V2，`POST /api/v1/auth/change-password`）。
6. 管理员可通过用户管理的「取消 2FA」关闭指定用户的两步验证（`POST /api/v1/system/users/{id}/disable-2fa`）。

角色权限增量：

- V4：`admin` 获得 V2 新增节点；`warehouse` 侧重调拨、盘点、拆卸、采购退货、供应商与商品导入导出分类；`sales` 获得部分财务/客户/报表相关节点。
- V6：`admin` 获得 PMP 目录与页面按钮；`warehouse`、`sales` 获得部分查看与执行权限。具体菜单 ID 见对应种子脚本。

---

## 七、常见问题排查

| 现象 | 可能原因 | 处理 |
|---|---|---|
| `mvn` 提示 JAVA_HOME 不正确 | 当前终端没有指向 JDK 17 | `set JAVA_HOME=F:\mingli-tools\jdk\jdk-17.0.21.1+2`，并把 `%JAVA_HOME%\bin` 放到 PATH 前面 |
| 执行了 `scripts\env.cmd` 仍找不到工具 | 该脚本只查 `G:\devenv` | 按第二节手工设置 `F:\mingli-tools` 与 `D:\MySQL\bin` |
| 初始化脚本连错库 | 脚本默认 3306，ERP 库在 3308 | 使用 `-DbPort 3308`，先确认 3308 的 datadir 是 `F:\ERP\mysql-data` |
| 库里只有 22 张业务表 | 只跑了 schema + seed，后端尚未用含 V3–V6 的包启动 | 用 23:26 之后的 jar 启动，查看日志是否到 v6 |
| 前端能打开但接口失败 | `preview-server.cjs` 代理的 18080 没有后端；或 `npm run dev` 仍代理到 8080 | 确认 18080 在监听；开发模式检查 `vite.config.ts` 代理目标 |
| 访问 8080 得到别的系统 | 8080 是 mingli/foresight 后端 | ERP 后端看 18080 |
| 5173 被占用 | 预览服务已在运行，或端口冲突 | `netstat -ano | findstr :5173`，确认进程命令行是否为 `F:\ERP\scripts\preview-server.cjs` |
| 后端启动后立刻出现类找不到 | 运行中覆盖了 jar | 先停掉旧进程，再启动新 jar |
| 中文乱码 | 客户端字符集不是 utf8mb4 | 导入时使用 `--default-character-set=utf8mb4`；JDBC URL 已带 `useUnicode=true&characterEncoding=utf8` |
| 2FA 动态码总是失败 | 手机与电脑时间偏差超过约一个 30 秒窗口 | 校准系统时间后重试；确认使用的是当前密钥，而不是尚未 enable 的旧密钥 |
| 登录后看不到 V2/PMP 菜单 | 角色未分配对应菜单，或前端仍是旧 dist | 用 `admin` 验证；重新 `npm run build` 后再开预览服务 |
| 跨域 | 后端 CORS 默认允许 `http://localhost:*` 与 `http://127.0.0.1:*` | 通过 5173 同源代理访问时通常不直接跨域；若用其他来源，检查 `app.cors.allowed-origins` |
| Flyway 警告 1681 / 1287 | MySQL 8.0 对显示宽度和 `VALUES()` 的弃用提示 | 当时未导致迁移失败。不要把警告当成失败，以 `success` 字段和最终版本为准 |

---

## 八、停止

本仓库没有统一停止脚本。在任务管理器或按 PID 结束对应进程即可：

- ERP 后端：监听 18080 的 `java.exe`，命令行包含 `smart-erp-backend-1.0.0.jar`
- ERP 前端预览：监听 5173 的 `node.exe`，命令行包含 `F:\ERP\scripts\preview-server.cjs`
- ERP MySQL：监听 3308、datadir 为 `F:\ERP\mysql-data` 的 `mysqld.exe`

不要结束 8080、5174、3306 上的其他项目进程。

---

## 九、验收状态

截至 23:28：

- 后端已在 18080 启动，Flyway 到 v6，公开接口返回 200。
- 前端 5173 返回 200。
- Phase 6 的登录后全接口联调、桌面 6 项与移动端 6 项浏览器验收尚未写入 `qa-report.md`。
