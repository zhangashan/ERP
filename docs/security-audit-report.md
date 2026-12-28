# Smart ERP（V1 + V2 + PMP 全量版本）安全代码审计与防御整改报告

- **审计日期**：2026-12-28（Asia/Shanghai，UTC+8）
- **审计目标**：`F:\ERP\` 全量只读源码快照（Java 后端 158 个源码文件 / 25 个 Controller / 169 个 REST API；Vue 3 前端 108 个源码文件；配置文件与静态代理脚本 `scripts/preview-server.cjs`、`application*.yml`、`.env`、`pom.xml`、`package.json`、`package-lock.json`、Flyway SQL）
- **审计性质**：**严格只读静态源码审计与架构防御评估**（零源码修改、零服务干扰、零破坏性攻击载荷；所有敏感密钥与密码均已脱敏）

---

## 一、执行摘要与审计覆盖矩阵

本次审计覆盖项目经理与用户要求的全部只读安全维度，并对不适合在运行中本地/线上环境直接执行的主动动态测试项给出合规替代评估：

| 安全维度 | 执行方式 | 覆盖范围与核心结论 |
|---|---|---|
| **静态代码扫描（SAST）** | 自动化正则/模式全量扫描 + 关键路径人工追踪 | 扫描全量 158 个 Java 文件、108 个前端文件、6 个 SQL 迁移与脚本。**SQL 注入、命令注入、反序列化、XXE 均为 0 高危命中**；检出 `preview-server.cjs` **严重路径穿越（CRIT-01）**、EasyExcel **高危公式注入与导入 OOM（HIGH-06）**。 |
| **依赖与供应链扫描（SCA）** | `npm audit --json` 离线审计 + `package-lock.json` / `pom.xml` 版本与 CVE 核查 | 前端 `npm audit` 检出 **4 项 Moderate 漏洞**（含运行期依赖 `echarts 5.6.0` XSS `GHSA-fgmj-fm8m-jvvx`）；`package.json` 下限仍指向旧版 `dompurify 3.2.4` / `vite 6.1.0`；后端 `Spring Boot 3.3.5` 已 EOL，`EasyExcel 4.0.3` 停更（MED-07）。 |
| **密钥与提交历史扫描** | 全量源码、配置、`.env`、Flyway SQL 扫描 + Git 仓库检测 | `F:\ERP` 尚未初始化 `.git`（无历史提交泄露，但根目录**缺失 `.gitignore`**）。检出 `application.yml` / `application-dev.yml` / `.env` 硬编码并复用默认弱密钥，以及 `V2__seed_data.sql` 无条件写入默认账号密码（CRIT-02）。 |
| **人工代码审查** | 逐行审查认证/2FA/加密/上传/AI/并发/财务/PMP 核心链路 | 检出 **AI SSRF + LLM API Key 窃取（HIGH-01）**、**登录无暴力破解防护（HIGH-02）**、**角色授权提权（HIGH-04）**、**JWT 改密不失效与内存黑名单（MED-01）**、**PMP CCB 审批并发竞态（MED-02）**。 |
| **接口与权限审计（RBAC / IDOR）** | 全量 25 个 Controller / 169 个 REST API 逐一核对权限与数据范围 | 进销存 V1/V2 仓库隔离总体优秀；检出 **PMP 关联 ERP 单据跨仓 IDOR（HIGH-03）**、**PMP 全量缺项目/记录级隔离（HIGH-05）**、**财务账单缺仓库隔离与全局通知跨用户已读（MED-05）**。 |
| **前端 XSS 与敏感数据暴露** | 审查 `v-html`、`marked`+`DOMPurify`、`print.ts`、Token 存储、异常处理 | Markdown 渲染安全规范；检出 **Token 存 `localStorage` 与 `print.ts` 同源 `iframe` 缺清洗（MED-06）**。 |
| **配置与部署检查** | 审查 `SecurityConfig`、CORS、Actuator、Swagger、`application*.yml`、`preview-server.cjs` | 检出 **Swagger & `/uploads/**` 无条件公开暴露、缺 CSP/HSTS（MED-03）**、**`preview-server.cjs` 502 报错泄露与 dev DEBUG 日志（LOW-04）**。 |
| **边界与解析鲁棒性评估**（替代破坏性 DAST / Fuzzing / IAST） | 静态审查校验注解、金额/数量/工时边界、分页与导出上限、并发锁 | 全量 169 接口 **0 个使用 `@Valid`**（MED-08）；4 处全量导出无 `LIMIT`（MED-04）；核心库存/财务并发锁到位，PMP CCB 审批与工时更新缺锁（MED-02）。*注：为严守只读不干扰运行中 `3308/18080/5173` 服务红线，未向本机运行服务发起主动 DAST/Fuzzing/IAST 插桩流量。* |

---

## 二、风险分级总览表

| 风险等级 | 数量 | 问题编号与摘要 |
|---|---:|---|
| **严重（Critical）** | **2** | `CRIT-01` preview-server.cjs 任意文件读取路径穿越；`CRIT-02` 默认弱密钥硬编码/.env 复用/生产默认种子账号/缺 `.gitignore` |
| **高危（High）** | **6** | `HIGH-01` AI `baseUrl` SSRF 与存储 API Key 窃取；`HIGH-02` 登录接口无暴力破解防护；`HIGH-03` PMP 关联 ERP 单据跨仓 IDOR；`HIGH-04` 角色菜单授权越权提权；`HIGH-05` PMP 全量缺失项目/记录级隔离（IDOR）；`HIGH-06` EasyExcel 导出公式注入与导入 OOM/无魔数校验 |
| **中危（Medium）** | **8** | `MED-01` JWT 内存黑名单且改密不失效；`MED-02` PMP CCB 审批与工时更新并发竞态；`MED-03` Swagger/`/uploads` 公开暴露与缺安全响应头；`MED-04` 全量导出无行数上限（OOM）；`MED-05` 财务账单无仓库隔离与广播通知跨用户已读；`MED-06` 前端 `localStorage` 存 JWT 与 `print.ts` 纵深防御缺失；`MED-07` SCA 依赖漏洞与 EOL 组件；`MED-08` 169 接口零 `@Valid` 与上传限额提示不一致 |
| **低危（Low）** | **4** | `LOW-01` 审计日志盲信 `X-Forwarded-For`；`LOW-02` 调拨单详情泄露调出仓可用库存；`LOW-03` TOTP 防重放仅存内存且关闭 2FA 无密码复核；`LOW-04` `preview-server.cjs` 502 错误信息泄露与 `dev` DEBUG 日志 |
| **安全亮点** | **8** | 参数化 SQL 零拼接、JWT 2FA 临时令牌严格隔离、AES-256-GCM 独立随机 IV、登录防时序枚举、图片上传魔数+随机文件名、跨仓升序 `FOR UPDATE` 防死锁、全局异常脱敏、`marked+DOMPurify` 规范渲染 |

---

## 三、分级问题详情与可直接落地的修复方案

### （一）严重风险（Critical）

#### CRIT-01：`scripts/preview-server.cjs` 静态文件服务存在任意文件读取路径穿越漏洞
- **所属维度**：SAST / 路径穿越 / 部署脚本安全
- **定位**：`F:\ERP\scripts\preview-server.cjs:27, 47-53`
- **问题代码**：
  ```js
  const urlPath = (req.url || '/').split('?')[0];
  ...
  let filePath = path.join(DIST, urlPath === '/' ? 'index.html' : urlPath);
  if (!fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
    filePath = path.join(DIST, 'index.html');
  }
  const ext = path.extname(filePath).toLowerCase();
  res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
  fs.createReadStream(filePath).pipe(res);
  ```
- **防御风险分析**：`path.join(DIST, urlPath)` 会解析 `..` 路径段，且未校验最终路径是否仍位于 `DIST`（`F:\ERP\frontend\dist`）目录内。一旦服务绑定到非回环网卡或被本机其他进程/浏览器跨站访问，包含 `../` 的路径即可读取项目根目录 `.env`（含数据库密码、JWT 密钥、AES 加密密钥）、`application-dev.yml` 或磁盘任意可读文件。
- **修复方案（可直接落地）**：
  ```js
  const DIST_ROOT = path.resolve(DIST);

  // 1. 严格解码与空字节拦截
  let decodedPath;
  try {
    decodedPath = decodeURIComponent(urlPath);
  } catch {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end('Bad Request');
  }
  if (decodedPath.includes('\0')) {
    res.writeHead(400, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end('Bad Request');
  }

  // 2. 规范化并校验路径严格处于 DIST_ROOT 内
  const rel = decodedPath === '/' ? 'index.html' : decodedPath.replace(/^[/\\]+/, '');
  let filePath = path.resolve(DIST_ROOT, rel);
  if (filePath !== DIST_ROOT && !filePath.startsWith(DIST_ROOT + path.sep)) {
    res.writeHead(403, { 'Content-Type': 'text/plain; charset=utf-8' });
    return res.end('Forbidden');
  }

  if (!fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
    filePath = path.join(DIST_ROOT, 'index.html');
  }
  const ext = path.extname(filePath).toLowerCase();
  res.writeHead(200, {
    'Content-Type': MIME[ext] || 'application/octet-stream',
    'X-Content-Type-Options': 'nosniff',
    'X-Frame-Options': 'DENY',
    'Referrer-Policy': 'strict-origin-when-cross-origin'
  });
  fs.createReadStream(filePath).pipe(res);
  ```

#### CRIT-02：配置文件硬编码默认 JWT / AES 密钥与数据库密码、`.env` 复用默认值、Flyway 无条件导入默认口令账号且缺失 `.gitignore`
- **所属维度**：密钥与敏感信息扫描 / 配置与部署安全
- **定位**：
  - `F:\ERP\backend\src\main\resources\application.yml:10, 43, 47`
  - `F:\ERP\backend\src\main\resources\application-dev.yml:4, 6`
  - `F:\ERP\.env:10, 13, 16`
  - `F:\ERP\backend\src\main\resources\db\migration\V2__seed_data.sql:4-6, 130-133`
- **脱敏代码摘要**：
  ```yaml
  # application.yml
  10: active: ${SPRING_PROFILES_ACTIVE:dev}
  43: secret: ${JWT_SECRET:<REDACTED len=76 preview="smar...">}
  47: encryption-key: ${APP_ENCRYPTION_KEY:<REDACTED len=64 preview="0123...">}

  # application-dev.yml
  4:  url: jdbc:mysql://...useSSL=false&allowPublicKeyRetrieval=true...
  6:  password: ${DB_PASSWORD:<REDACTED len=13 preview="Smar...">}
  ```
  - `.env` 中 `JWT_SECRET`、`APP_ENCRYPTION_KEY`（`0123...` 顺序十六进制）、`DB_PASSWORD` 与上述源码硬编码默认值完全一致。
  - `V2__seed_data.sql:4-6` 注释中明文记录 `admin`、`zq`、`sales01` 三个默认账号密码，且 `application.yml:25` 配置 `locations: classpath:db/migration` 无条件执行，生产环境启动时也会自动写入已知口令的超级管理员账号。
  - 当前 `F:\ERP` 未初始化 `.git`，且根目录缺失 `.gitignore`，后续一旦纳入版本控制极易将 `.env` 提交至仓库。
- **防御风险分析**：任何拿到源码或猜测到默认密钥的攻击者，可直接伪造任意 `admin` JWT 令牌接管全系统，并离线解密数据库中所有 AES-256-GCM 密文（AI API Key 与全部用户 TOTP 2FA 密钥）。
- **修复方案（可直接落地）**：
  1. 新建 `application-prod.yml`，**移除所有密钥与数据库密码默认值**（写为 `${JWT_SECRET}`、`${APP_ENCRYPTION_KEY}`、`${DB_PASSWORD}`），开启 `useSSL=true` 并移除 `allowPublicKeyRetrieval=true`；在 `JwtService` 与 `CryptoService` 构造函数中校验生产环境下禁止使用已知默认前缀（如 `01234567`、`smarterp`）。
  2. 为 `.env` 重新生成高熵随机密钥（例如 `openssl rand -hex 32` 生成 64 位十六进制 `APP_ENCRYPTION_KEY` 与 `JWT_SECRET`），并轮换数据库密码。
  3. 将 `V2__seed_data.sql`、`V4__erp_v2_seed.sql`、`V6__pmp_seed.sql` 移至 `classpath:db/seed`，仅在 `application-dev.yml` 中配置 `spring.flyway.locations: classpath:db/migration,classpath:db/seed`；生产首次初始化使用随机密码或强制首次登录改密。
  4. 在 `F:\ERP\.gitignore` 中明确忽略 `.env`、`.env.local`、`uploads/`、`backend/target/`、`frontend/dist/`、`frontend/node_modules/`。

---

### （二）高危风险（High）

#### HIGH-01：AI 助手自定义 `aiBaseUrl` / 拉取 `/models` 存在 SSRF 漏洞与已存储 LLM API Key 窃取风险
- **所属维度**：SSRF / 敏感凭据保护
- **定位**：
  - `F:\ERP\backend\src\main\java\com\smarterp\controller\SystemController.java:105-112`
  - `F:\ERP\backend\src\main\java\com\smarterp\service\SettingService.java:128-140`
  - `F:\ERP\backend\src\main\java\com\smarterp\ai\LlmClient.java:24, 110-146`
- **问题代码**：
  ```java
  // SystemController.java:105-112
  @PostMapping("/settings/ai/models")
  @RequirePerm("system:setting:edit")
  public ApiResponse<List<String>> models(@RequestBody(required = false) ModelsReq r) {
      SettingService.AiConfig c = settings.aiConfig();
      String base = SettingService.normalizeBaseUrl(r == null || V.blank(r.aiBaseUrl()) ? c.baseUrl() : r.aiBaseUrl());
      String key = r == null || V.blank(r.apiKey()) ? c.apiKey() : r.apiKey().trim();
      return ApiResponse.ok(llm.models(base, key, c.timeoutMs()));
  }
  ```
- **防御风险分析**：
  1. **SSRF 内网探测**：`normalizeBaseUrl()` 仅检查协议为 `http/https` 且 `host != null`，未解析 DNS 校验 IP 段。请求可指向 `127.0.0.1`、`::1`、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16`、`169.254.169.254`（云元数据）等内网地址；配合 `LlmClient.java:133-144` 返回的精细状态（HTTP 状态码 / 超时 / 连接失败），可实施内网服务探测。
  2. **明文 API Key 窃取**：当请求传入外部自定义 `aiBaseUrl` 且留空 `apiKey` 时，`SystemController:110` 会将数据库解密出的明文 `c.apiKey()` 填入 `Authorization: Bearer <key>` 发往调用方指定的任意 URL，直接绕过 `CryptoService.mask()` 的脱敏设计。
- **修复方案（可直接落地）**：
  ```java
  // 1. SettingService.normalizeBaseUrl 增加 DNS 解析与内网/保留 IP 段拦截
  public static String normalizeBaseUrl(String url) {
      String u = V.req(url, "Base URL", 512);
      URI uri;
      try {
          uri = URI.create(u);
      } catch (IllegalArgumentException e) {
          throw BizException.bad("Base URL 格式错误");
      }
      String sc = uri.getScheme();
      String host = uri.getHost();
      if (sc == null || !(sc.equalsIgnoreCase("http") || sc.equalsIgnoreCase("https")) || host == null) {
          throw BizException.bad("Base URL 必须是有效的 http/https 地址");
      }
      if (uri.getUserInfo() != null) throw BizException.bad("Base URL 不允许包含认证信息");
      try {
          InetAddress[] addrs = InetAddress.getAllByName(host);
          if (addrs.length == 0) throw BizException.bad("无法解析 Base URL 主机名");
          for (InetAddress addr : addrs) {
              if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                      || addr.isSiteLocalAddress() || addr.isMulticastAddress() || isUniqueLocalIpv6(addr)) {
                  throw BizException.bad("出于安全策略，禁止配置内网、回环或保留地址作为 AI Base URL");
              }
          }
      } catch (UnknownHostException e) {
          throw BizException.bad("无法解析 Base URL 主机名");
      }
      while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
      return u;
  }

  // 2. SystemController.models 禁止将已保存密钥发往新 Base URL
  String reqBase = (r == null || V.blank(r.aiBaseUrl())) ? null : SettingService.normalizeBaseUrl(r.aiBaseUrl());
  boolean baseChanged = reqBase != null && !reqBase.equals(c.baseUrl());
  String base = reqBase != null ? reqBase : SettingService.normalizeBaseUrl(c.baseUrl());
  String key;
  if (r != null && !V.blank(r.apiKey())) {
      key = r.apiKey().trim();
  } else if (baseChanged) {
      throw BizException.bad("更换自定义 Base URL 时必须显式提供 API Key");
  } else {
      key = c.apiKey();
  }

  // 3. LlmClient.java:24 显式禁用 HTTP 重定向
  private final HttpClient http = HttpClient.newBuilder()
          .connectTimeout(Duration.ofSeconds(10))
          .followRedirects(HttpClient.Redirect.NEVER)
          .version(HttpClient.Version.HTTP_1_1)
          .build();
  ```
  *注：若确需连接本机 Ollama 等内网模型，建议通过服务端环境变量 `APP_AI_ALLOW_PRIVATE_HOSTS=127.0.0.1:11434` 配置显式白名单，默认关闭。*

#### HIGH-02：登录接口 `/api/v1/auth/login` 缺失暴力破解防护（无限流、无失败锁定）
- **所属维度**：认证与会话安全
- **定位**：`F:\ERP\backend\src\main\java\com\smarterp\service\AuthService.java:35-51`（对比第 62-81 行仅对 2FA 做了失败节流）
- **防御风险分析**：`AuthService.login()` 没有任何失败计数、账号临时锁定或 IP 限流逻辑；结合 `AuthService.java:159` / `UserService.java:63` 仅要求密码 ≥ 6 位且无复杂度校验，攻击者可对 `admin` 及普通员工账号实施在线字典爆破。
- **修复方案（可直接落地）**：
  - 在 `AuthService` 中新增按「用户名」和「可信客户端 IP」双维度的登录失败窗口（例如 15 分钟内连续失败 5 次锁定 15 分钟，成功后清零），生产环境建议存入 Redis；
  - 将密码策略统一收紧为 8~64 位且至少包含大写字母、小写字母、数字、特殊字符中的 3 类。

#### HIGH-03：PMP 关联 ERP 单据绕过仓库数据范围隔离（跨仓 IDOR）
- **所属维度**：越权访问（IDOR / 数据范围隔离）
- **定位**：`F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpProjectService.java:384-431`
- **问题代码**：
  ```java
  case "PURCHASE" -> {
      PurchaseOrder po = purchaseOrderMapper.selectById(refOrderId);
      if (po == null) throw BizException.of(ErrorCode.PMP_ERP_LINK_CONFLICT, "关联的采购单不存在：" + refOrderId);
      refOrderNo = po.getOrderNo();
      if (po.getTotalAmount() != null) amount = po.getTotalAmount();
  }
  ```
- **防御风险分析**：`PURCHASE`、`ASSEMBLY`、`SALE` 三个分支均未调用 `CurrentUser.checkWarehouse(order.getWarehouseId())`。拥有 `pmp:project:edit` 的普通用户可通过遍历 `refOrderId` 关联无权访问仓库的采购/组装/销售单，直接获取目标单据号与订单金额，打破系统核心的仓库数据隔离边界。
- **修复方案（可直接落地）**：
  ```java
  case "PURCHASE" -> {
      PurchaseOrder po = purchaseOrderMapper.selectById(refOrderId);
      if (po == null) throw BizException.of(ErrorCode.PMP_ERP_LINK_CONFLICT, "关联的采购单不存在：" + refOrderId);
      CurrentUser.checkWarehouse(po.getWarehouseId());
      refOrderNo = po.getOrderNo();
      if (po.getTotalAmount() != null) amount = po.getTotalAmount();
  }
  // ASSEMBLY 与 SALE 分支同理，均在读取前调用 CurrentUser.checkWarehouse(ao.getWarehouseId()) / CurrentUser.checkWarehouse(so.getWarehouseId())
  ```

#### HIGH-04：角色菜单授权缺乏「权限子集校验」，存在垂直提权风险
- **所属维度**：越权访问（RBAC 垂直提权）
- **定位**：`F:\ERP\backend\src\main\java\com\smarterp\service\RoleService.java:83-95`
- **问题代码**：
  ```java
  if ("admin".equals(role.getCode()) && !CurrentUser.get().isAdmin())
      throw BizException.of(ErrorCode.FORBIDDEN, "仅超级管理员可修改内置角色权限");
  // 未校验调用者是否自身拥有 set 中的所有菜单权限，也未禁止修改自身所属角色
  db.update("DELETE FROM sys_role_menus WHERE role_id = ?", id);
  for (Integer m : set) db.update("INSERT INTO sys_role_menus (role_id, menu_id) VALUES (?, ?)", id, m);
  ```
- **防御风险分析**：若系统分配了拥有 `system:role:assign` 但非超级管理员的子管理员角色，该角色可通过 `PUT /api/v1/system/roles/{ownRoleId}/menus` 给自己所属角色授予 `system:setting:edit`、`system:user:assign` 等全部系统权限，完成垂直提权。
- **修复方案（可直接落地）**：
  ```java
  LoginUser me = CurrentUser.get();
  if (!me.isAdmin()) {
      if (Objects.equals(me.roleId(), id)) {
          throw BizException.of(ErrorCode.FORBIDDEN, "禁止修改当前登录账号所属角色的权限");
      }
      if (!set.isEmpty()) {
          List<String> targetPerms = db.strings(
                  "SELECT permission FROM sys_menus WHERE id IN (" + Db.in(set) + ") AND permission IS NOT NULL AND permission <> ''",
                  set.toArray());
          for (String p : targetPerms) {
              if (!me.has(p)) {
                  throw BizException.of(ErrorCode.FORBIDDEN, "不能授予自身未拥有的权限：" + p);
              }
          }
      }
  }
  ```

#### HIGH-05：PMP 模块全量缺失项目级与记录级数据隔离（水平越权 IDOR）
- **所属维度**：越权访问（IDOR）
- **定位**：
  - `F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpProjectService.java:48-285`
  - `F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpTaskService.java:43-483`（`deleteTimesheet` 第 469-472 行未校验 `ts.getUserId()`）
  - `F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpEvmService.java:43-206`（`deleteCost` 第 202-206 行未校验归属）
  - `F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpRaidService.java:45-452`（`reviewChangeRequest` 第 395-411 行未禁止申请人自审）
  - `F:\ERP\backend\src\main\java\com\smarterp\pmp\service\PmpLessonService.java:35-138`（`updateLesson`/`deleteLesson` 未校验 `authorId`）
- **防御风险分析**：PMP 模块全部 45 个接口仅校验功能级 `@RequirePerm`，无任何项目成员/PM 数据范围过滤。任何具备相应 `pmp:*` 权限的普通员工均可跨项目查看、篡改或删除其他项目经理的项目、WBS 任务、成本明细、他人填报的工时记录、RAID 与经验教训；且变更单申请人若同时有审批权限可自我批准追加预算 BAC。
- **修复方案（可直接落地）**：
  1. 新增 `pmp_project_members(project_id, user_id, member_role)` 表或统一在 `PmpAccessGuard` 中封装 `requireProjectAccess(projectId)`（允许 `admin`、`project.pmUserId` 或项目成员）与 `requireProjectManager(projectId)`。
  2. `PmpTaskService.deleteTimesheet(id)` 增加：`if (!me.isAdmin() && !Objects.equals(ts.getUserId(), me.id()) && !isProjectManager(ts.getProjectId(), me.id())) throw BizException.of(ErrorCode.FORBIDDEN, "仅本人、项目经理或管理员可删除该工时");`。
  3. `PmpRaidService.reviewChangeRequest(id, req)` 增加职责分离校验：`if (!CurrentUser.get().isAdmin() && Objects.equals(cr.getRequesterId(), CurrentUser.id())) throw BizException.of(ErrorCode.FORBIDDEN, "变更申请人不能审批自己提交的变更请求");`。

#### HIGH-06：EasyExcel 全量导出缺失公式注入防护 + 批量导入缺失行数/魔数校验与 OOM 风险
- **所属维度**：注入与解析安全（Excel 公式注入 / DoS）
- **定位**：
  - `F:\ERP\backend\src\main\java\com\smarterp\common\Excel.java:17-26`（影响 `FinanceService:143`、`InventoryService:185`、`ProductService:326`、`ReportService:211,229`、`SalesService:189`）
  - `F:\ERP\backend\src\main\java\com\smarterp\service\ProductService.java:207-215`
- **防御风险分析**：
  1. **公式注入（CSV/Excel Formula Injection）**：`Excel.download()` 直接写出业务字符串，若商品名称、客户/供应商名称或备注以 `=`、`+`、`-`、`@`、`\t`、`\r` 开头，财务或运营人员使用 Excel/WPS 打开导出报表时可能触发公式执行或外部链接泄露数据。
  2. **导入 OOM 与异常泄露**：`ProductService.importExcel()` 未校验 Excel 文件魔数（`PK\x03\x04` / `D0CF11E0`），直接 `EasyExcel.read(in).headRowNumber(0).sheet().doReadSync()` 全量加载到堆内存且无最大行数限制；第 213 行将 `e.getMessage()` 直接返回给前端。
- **修复方案（可直接落地）**：
  ```java
  // Excel.java: 对所有导出单元格字符串执行公式前缀转义
  private static Object sanitizeCell(Object v) {
      if (!(v instanceof String s) || s.isEmpty()) return v;
      char c = s.charAt(0);
      if (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') {
          return "'" + s;
      }
      return s;
  }

  public static ResponseEntity<byte[]> download(String prefix, String sheet, List<String> headers, List<List<Object>> rows) {
      List<List<Object>> safeRows = rows.stream()
              .map(r -> r.stream().map(Excel::sanitizeCell).toList())
              .toList();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      List<List<String>> head = headers.stream().map(List::of).toList();
      EasyExcel.write(out).head(head).sheet(sheet).doWrite(safeRows);
      ...
  }
  ```
  - `ProductService.importExcel()`：先校验文件大小（≤ 2MB）与 ZIP/OLE2 文件头魔数；改用 `ReadListener<Map<Integer, String>>` 流式读取，超过 `MAX_IMPORT_ROWS = 2000` 立即抛出 `BizException`；第 213 行仅记录日志，向前端返回固定文案 `"Excel 文件格式无效或已损坏，请使用标准模板重新上传"`。

---

### （三）中危风险（Medium）

#### MED-01：JWT 撤销黑名单仅存内存，且改密/重置密码后旧 Token 不失效
- **定位**：`JwtService.java:25, 57-61`、`AuthService.java:156-170`、`UserService.java:150-153`
- **风险**：`revoked` 为内存 `ConcurrentHashMap`，服务重启即清空且多节点不同步；用户主动改密或管理员重置密码后，旧 JWT 在 24 小时过期前仍然有效。
- **修复**：在 `sys_users` 新增 `token_version INT NOT NULL DEFAULT 1`，签发 JWT 时写入 `ver` claim，`JwtAuthFilter` 校验 `ver == u.getTokenVersion()`；改密、重置密码、强制登出时原子 `token_version = token_version + 1`；登出 `jti` 黑名单迁移至 Redis/数据库。

#### MED-02：PMP CCB 变更审批与工时汇总缺失并发锁，存在 BAC 重复叠加与工时丢失更新风险
- **定位**：`PmpRaidService.java:395-434`、`PmpTaskService.java:441-483`
- **风险**：`reviewChangeRequest()` 未对 `pmp_change_requests` 与 `pmp_projects` 加 `FOR UPDATE` 行锁或条件更新，并发两次 `APPROVED` 可导致 `costImpactAmount` 重复叠加至 `budgetBac`、`plannedEndDate` 重复顺延，且负向变更未校验 `afterBac >= 0`。`logTimesheet`/`deleteTimesheet` 读改写 `task.actualHours` 同样无锁。
- **修复**：审批先执行原子状态流转 `UPDATE pmp_change_requests SET status=?, approver_id=?, approval_comment=?, approved_at=NOW(3) WHERE id=? AND status='SUBMITTED'`，判断返回行数 `== 1` 后再对 `pmp_projects` 加 `FOR UPDATE` 更新 `budget_bac`（并校验 `afterBac >= 0`）；工时汇总改用单条原子 SQL `UPDATE pmp_tasks SET actual_hours = GREATEST(0, COALESCE(actual_hours,0) + ?) WHERE id = ?`。

#### MED-03：Swagger/OpenAPI 与 `/uploads/**` 无条件公开暴露，且缺失 CSP / HSTS 安全响应头
- **定位**：`SecurityConfig.java:50-51`、`application.yml`
- **风险**：生产环境未关闭 `/v3/api-docs/**` 与 `/swagger-ui/**`，完整暴露 169 个接口契约；`/uploads/**` 无需鉴权即可读取全部上传资源；未显式配置 `Content-Security-Policy`、`Strict-Transport-Security`（HTTPS 下）、`Referrer-Policy`。
- **修复**：在 `application-prod.yml` 中配置 `springdoc.api-docs.enabled: false`、`springdoc.swagger-ui.enabled: false`、`management.endpoints.web.exposure.include: health`；在 `SecurityConfig` 中启用 `.headers(h -> h.referrerPolicy(...).contentSecurityPolicy(...))`（HTTPS 生产环境启用 HSTS）。

#### MED-04：4 处业务导出接口无行数上限（`db.all()`），存在大表 OOM / DoS 风险
- **定位**：`FinanceService.java:127`、`InventoryService.java:180`、`ProductService.java:314`、`SalesService.java:174`
- **风险**：未设置 `LIMIT`，在业务数据增长后，单次导出请求即可将数万至数十万行加载到 JVM 堆内存并组装 `byte[]`，触发 OOM。
- **修复**：为导出查询增加安全上限（如 `LIMIT 10000`，超限时提示按日期/仓库筛选）或改为 EasyExcel 流式直写 `HttpServletResponse.getOutputStream()`。

#### MED-05：财务应收/应付账单缺少仓库数据隔离，且全局通知已读状态跨用户共享
- **定位**：`FinanceService.java:36-87`、`NotificationService.java:34-47, 57`
- **风险**：`finance_bills` 未按关联单据仓库过滤，非超管财务人员可跨仓访问/核销账单；`notifications` 表中 `user_id IS NULL` 的低库存预警通知既对无该仓库权限的用户可见，又会在任意用户点击「全部已读」时被全局标记为 `is_read = 1`，导致其他库管错过预警。
- **修复**：若业务要求财务按仓隔离，按 `ref_order_type`/`ref_order_id` 关联过滤 `warehouse_id`；低库存通知按具备对应仓库权限的用户逐条投递，或拆分 `notification_reads(notification_id, user_id)` 表实现每用户独立已读状态。

#### MED-06：前端 JWT 存储于 `localStorage`，且 `print.ts` 同源 `iframe` 写入缺少清洗与转义补全
- **定位**：`frontend/src/stores/auth.ts:11, 37-41`、`frontend/src/utils/print.ts:127-157`
- **风险**：`localStorage` 令牌在任意 XSS（含第三方库漏洞如 ECharts）发生时易被窃取；`printElement()` 将 `el.innerHTML` 直接 `doc.write` 写入同源无 `sandbox` 的 `iframe`，且 `title` 仅转义 `<` 与 `>`（未转义 `&`, `"`, `'`）。
- **修复**：长期规划将 JWT 切换为 `HttpOnly; Secure; SameSite=Lax` Cookie + CSRF 防护；短期立即在 `print.ts` 引入 `DOMPurify.sanitize(el.innerHTML)` 并完整转义 `title` HTML 实体。

#### MED-07：SCA 依赖与供应链风险（ECharts XSS、Spring Boot 3.3.5 EOL、EasyExcel 4.0.3 停更）
- **定位**：`backend/pom.xml:9, 25, 27`、`frontend/package.json:14-18`、`frontend/package-lock.json`
- **详情**：见下方「五、SCA 依赖与供应链检查结果」。
- **修复**：升级 `echarts` 至 `^6.1.0`，抬高 `package.json` 中 `dompurify`(`^3.5.2`) 与 `vite`(`^6.4.6`) 版本下限；后端规划升级至 Spring Boot `3.4.x` / `3.5.x` 最新维护版并评估替换已停更的 `EasyExcel`。

#### MED-08：全量 169 个接口未使用 `@Valid` Bean Validation，且上传限额与错误提示不一致
- **定位**：全部 25 个 Controller（`0 / 169` 使用 `@Valid`）；`application.yml:19`（`5MB`）与 `GlobalExceptionHandler.java:47`（提示「不能超过 2MB」）
- **风险**：完全依赖 Service 手工校验易出现遗漏（如 `PmpTaskService.logTimesheet:444` 未限制单次工时上限，可填报超大数值导致统计失真）；上传限额配置与文案不一致。
- **修复**：在 `Dtos.java` 与 `PmpDtos.java` 的 Record 字段补充 `@NotBlank` / `@Size` / `@DecimalMin` / `@DecimalMax` 注解并在 Controller 统一加 `@Valid`；统一文件上传限额校验与提示文案。

---

### （四）低危风险（Low）

- **LOW-01（`AuditLogService.java:34-35`）**：直接取 `X-Forwarded-For` 首段作为审计日志 `ip_address`，客户端可伪造请求头篡改审计来源 IP。建议交由 Spring Boot `server.forward-headers-strategy=framework`（配合可信代理白名单）处理，代码层统一使用 `req.getRemoteAddr()`。
- **LOW-02（`TransferService.java:52-66`）**：调拨单 `detail()` 对仅具调入仓权限的用户也查询并返回了调出仓的 `available_stock`。建议当 `!u.isAdmin() && !u.canAccess(fromId)` 时不返回该字段或置为 `null`。
- **LOW-03（`TotpService.java:32, 78-82` & `AuthService.java:140-147`）**：TOTP 防重放 `lastStep` 仅存内存（重启失效）；关闭 2FA 仅验 TOTP 未复核账户密码。建议将 `totp_last_step` 持久化到 `sys_users`，关闭 2FA 要求「当前密码 + TOTP 验证码」双校验。
- **LOW-04（`scripts/preview-server.cjs:41` & `application-dev.yml:17`）**：502 响应直接拼接 `err.message` 暴露内部地址/端口；`application-dev.yml` 开启 `com.smarterp: DEBUG`。建议 502 返回固定文案，生产严格使用 `prod` profile 与 `INFO` 日志级别。

---

## 四、全量 Controller（25 个 / 169 接口）权限与数据隔离核查表

| Controller 文件 | 接口数 | `@RequirePerm`（有/无） | `@Valid` 数 | 权限与数据范围隔离审计结论 |
|---|---:|---:|---:|---|
| `controller/AiController.java` | 10 | 0 / 10 | 0 | 会话归属 `owned()` + 卡片 `lockOwned()` + `AiTools`/`CardEngine` 内部 `requirePerm` + `checkWarehouse`（依赖登录态与 `AiEnabledInterceptor`） |
| `controller/AssembleController.java` | 3 | 3 / 0 | 0 | 列表 `CurrentUser.scope`；预览/执行经 `warehouses.require` 校验 `checkWarehouse` |
| `controller/AuditNotificationController.java` | 5 | 2 / 3 | 0 | 审计日志需 `audit:log:list`；通知接口仅登录态，但 `user_id IS NULL` 广播通知跨用户共享已读态（见 MED-05） |
| `controller/AuthController.java` | 10 | 0 / 10 | 0 | 公开接口 3 个（public/login/2fa-verify），其余 7 个为当前登录用户自身操作；`login` 缺暴力破解限流（见 HIGH-02） |
| `controller/CategoryController.java` | 4 | 4 / 0 | 0 | 基础分类主数据（全量 `@RequirePerm`） |
| `controller/DashboardController.java` | 2 | 2 / 0 | 0 | 全部汇总查询均经 `CurrentUser.scope` 按仓库隔离 |
| `controller/DisassemblyController.java` | 3 | 3 / 0 | 0 | 列表 `CurrentUser.scope`；预览/执行经 `warehouses.require` 校验 `checkWarehouse` |
| `controller/FinanceController.java` | 4 | 0 / 4 | 0 | Controller 无 `@RequirePerm`，由 `FinanceService` 按 `billType` 动态 `requirePerm`；但**缺仓库数据隔离**（见 MED-05） |
| `controller/InventoryController.java` | 3 | 3 / 0 | 0 | 列表/流水/导出均经 `CurrentUser.scope` 校验仓库；导出缺行数上限（见 MED-04） |
| `controller/PartnerController.java` | 10 | 10 / 0 | 0 | 客户/供应商主数据（全量 `@RequirePerm`） |
| `controller/ProductController.java` | 10 | 10 / 0 | 0 | 商品主数据（全量 `@RequirePerm`）；Excel 导入缺行数/魔数校验（HIGH-06），导出缺行数上限（MED-04） |
| `controller/PurchaseController.java` | 6 | 6 / 0 | 0 | 列表/详情/增改/入库/取消全链路 `scope` + `checkWarehouse` |
| `controller/PurchaseReturnController.java` | 3 | 3 / 0 | 0 | 列表/可退查询/创建全链路 `scope` + `checkWarehouse` |
| `controller/ReportController.java` | 3 | 3 / 0 | 0 | 进销存月报/毛利分析/导出均经 `CurrentUser.scope` 按仓库隔离；导出缺公式转义（HIGH-06） |
| `controller/ReturnController.java` | 3 | 3 / 0 | 0 | 列表/可退销售单/创建全链路 `scope` + `checkWarehouse` |
| `controller/SalesController.java` | 7 | 7 / 0 | 0 | 列表/详情/创建/付款/发货/取消/导出全链路 `scope` + `checkWarehouse`；导出缺行数上限与公式转义 |
| `controller/StocktakeController.java` | 6 | 6 / 0 | 0 | 列表/详情/仓库商品/创建/审核/取消全链路 `scope` + `checkWarehouse` |
| `controller/SystemController.java` | 22 | 22 / 0 | 0 | 全量 `@RequirePerm`；`saveMenus` 缺权限子集校验（HIGH-04）；`settings/ai/models` 存在 SSRF 与 API Key 窃取（HIGH-01） |
| `controller/TransferController.java` | 5 | 5 / 0 | 0 | 列表/详情支持任一仓可见，创建/确认/取消校验双仓；`detail` 向仅调入仓用户泄露调出仓可用库存（LOW-02） |
| `controller/WarehouseController.java` | 5 | 5 / 0 | 0 | 列表 `scope`；增改删经 `checkWarehouse` 校验 |
| `pmp/controller/PmpEvmController.java` | 5 | 5 / 0 | 0 | 全量 `@RequirePerm`；**缺项目级/操作人数据隔离**（HIGH-05） |
| `pmp/controller/PmpLessonController.java` | 4 | 4 / 0 | 0 | 全量 `@RequirePerm`；**缺项目级/作者数据隔离**（HIGH-05） |
| `pmp/controller/PmpProjectController.java` | 12 | 12 / 0 | 0 | 全量 `@RequirePerm`；**缺项目级数据隔离**（HIGH-05）且 `createErpLink` **绕过仓库隔离**（HIGH-03） |
| `pmp/controller/PmpRaidController.java` | 13 | 13 / 0 | 0 | 全量 `@RequirePerm`；**缺项目级隔离、缺审批人/申请人职责分离、缺 CCB 并发锁**（HIGH-05 / MED-02） |
| `pmp/controller/PmpTaskController.java` | 11 | 11 / 0 | 0 | 全量 `@RequirePerm`；**缺项目级/工时本人校验、缺工时更新并发锁**（HIGH-05 / MED-02） |

---

## 五、SCA 依赖与供应链检查结果

### 1. 前端依赖（`npm audit --json` 实测 + `package-lock.json` 核查）
`npm audit` 共检出 **4 项 Moderate 漏洞**（0 Critical / 0 High）：

| 包名 | 当前版本（lockfile） | 风险等级 | 漏洞编号 / 说明 | 许可证 | 建议版本 |
|---|---|---|---|---|---|
| `echarts` | `5.6.0` | **Moderate（运行期）** | `GHSA-fgmj-fm8m-jvvx`：Apache ECharts XSS 漏洞（影响 `<6.1.0`） | Apache-2.0 | 升级至 `^6.1.0` |
| `vue-tsc` / `@vue/language-core` / `minimatch` | 开发期依赖 | Moderate（构建期） | `GHSA-g3hv-75wg-m249`、`GHSA-c859-jr93-m5j4`（minimatch glob ReDoS/转义缺陷） | MIT | 升级 `vue-tsc` 至 `^3.4.5` |
| `dompurify` | `3.5.2`（`package.json` 下限 `^3.2.4`） | 下限偏旧 | `3.2.4` 含 `CVE-2025-48050`（lockfile 已安全，但下限过低） | MPL-2.0 OR Apache-2.0 | 将 `package.json` 抬高至 `^3.5.2` |
| `vite` | `6.4.6`（`package.json` 下限 `^6.1.0`） | 下限偏旧 | `6.1.0` 含 `CVE-2025-31125`（`server.fs.deny` 绕过，lockfile 已安全） | MIT | 将 `package.json` 抬高至 `^6.4.6` |
| `axios` / `marked` / `vue` / `element-plus` | `1.23.0` / `15.0.12` / `3.5.48` / `2.14.10` | 正常 | 当前无已知高危告警，许可证均为 MIT | MIT | 保持定期更新 |

### 2. 后端依赖（`backend/pom.xml` 核查）

| 依赖坐标 | 当前版本 | 风险与维护状态 | 许可证 | 建议措施 |
|---|---|---|---|---|
| `spring-boot-starter-parent` | `3.3.5` | **3.3.x 开源维护已结束（EOL）**，内嵌 Tomcat / Spring Framework / Spring Security 后续安全补丁不再回移 | Apache-2.0 | 升级至 `3.4.x` 或 `3.5.x` 最新维护补丁版 |
| `com.alibaba:easyexcel` | `4.0.3` | **官方仓库已停止维护**，底层依赖 Apache POI 风险需关注 | Apache-2.0 | 短期做好导入魔数+流式行数限制+导出公式转义；中期评估迁移至活跃维护替代库 |
| `com.baomidou:mybatis-plus-spring-boot3-starter` | `3.5.9` | 较新版本，需持续关注 `jsqlparser` 传递依赖更新 | Apache-2.0 | 定期同步最新 `3.5.x` 补丁 |
| `io.jsonwebtoken:jjwt-*` | `0.12.6` | 较新稳定版，算法与验签用法规范 | Apache-2.0 | 保持关注 |
| `org.springdoc:springdoc-openapi-starter-webmvc-ui` | `2.6.0` | 需在生产环境显式禁用端点暴露（见 MED-03） | Apache-2.0 | 生产关闭，随 Spring Boot 升级同步更新 |

---

## 六、安全亮点（值得肯定的防御实践）

1. **零 SQL 注入的参数化查询体系**：全量 158 个 Java 文件未发现任何 MyBatis `${}` 拼接或 XML 动态拼接；`Db.Where` 全面使用 `?` 绑定、`Db.Where.pattern()` 完整转义 `\` / `%` / `_`、`PageQuery.orderBy()` 采用字段白名单映射。
2. **严谨的 JWT + 2FA 临时令牌作用域隔离**：`JwtService` 通过 `typ="access"` / `typ="2fa"` 严格区分令牌类型，`JwtAuthFilter` 仅放行 `ACCESS` 令牌，`verify2fa()` 验签后立即撤销临时令牌 `jti`，彻底阻断 2FA 绕过与重放。
3. **规范的 AES-256-GCM 加密与 TOTP 常量时间校验**：`CryptoService` 每次加密使用 `SecureRandom` 生成唯一 12 字节 IV 与 128 位认证标签（无 IV 复用），前端配置回显脱敏；`TotpService` 使用 160 位随机密钥 + `MessageDigest.isEqual` 防时序侧信道。
4. **登录防时序枚举设计**：`AuthService.login()` 在账号不存在时仍执行 dummy BCrypt 比对，且禁用提示仅在密码正确后返回。
5. **高标准的图片上传安全**：`FileService` 采用文件头魔数检测（PNG/JPG/GIF/WEBP/ICO）、2MB 限额、`bizType` 严格白名单与随机 UUID 重命名，不信任任何客户端文件名或 Content-Type。
6. **并发库存防超卖与防死锁行锁**：`InventoryService` 跨仓操作严格按 `(warehouse_id, product_id)` 升序加 `FOR UPDATE` 行锁，扣减使用原子条件更新 `total_stock + ? >= locked_stock`；`FinanceService.addPayment` 使用 `FOR UPDATE` 严防超额核销。
7. **健壮的全局异常脱敏与进销存数据隔离**：`GlobalExceptionHandler` 屏蔽堆栈与底层 SQL 细节；进销存核心模块与 AI 会话/工具/卡片确认均落实了仓库隔离与会话归属校验。
8. **前端 Markdown XSS 防护到位**：`frontend/src/utils/markdown.ts` 组合 `marked` 与 `DOMPurify.sanitize(..., { USE_PROFILES: { html: true } })`，并统一为外链附加 `target="_blank" rel="noopener noreferrer"`。

---

## 七、分阶段整改路线图

| 阶段 | 优先项 | 责任归属 | 对应编号 |
|---|---|---|---|
| **P0（立即阻断，上线前必改）** | 修复 `preview-server.cjs` 路径穿越；清除生产配置硬编码默认密钥/弱种子账号并补齐 `.gitignore`；封堵 AI `baseUrl` SSRF 与 API Key 窃取；补齐 `PmpProjectService.createErpLink` 仓库校验与 `RoleService.saveMenus` 权限子集校验 | 后端 + 运维/部署 | `CRIT-01`, `CRIT-02`, `HIGH-01`, `HIGH-03`, `HIGH-04` |
| **P1（短期加固，1 周内）** | 登录接口增加暴力破解限流锁定；PMP 全量落地项目/记录级隔离与审批职责分离；`Excel.download` 统一转义公式前缀 + `ProductService.importExcel` 流式限行与魔数校验；PMP CCB 审批与工时更新加并发锁；实现 `token_version` 改密踢下线；生产关闭 Swagger 与补全安全响应头 | 后端 | `HIGH-02`, `HIGH-05`, `HIGH-06`, `MED-01`, `MED-02`, `MED-03` |
| **P2（持续优化，迭代跟进）** | 导出接口加 `LIMIT` 或流式输出；财务仓库隔离与每用户独立通知已读表；前端升级 `echarts >= 6.1.0` / 抬高 `package.json` 下限 / 加固 `print.ts` / 规划 `HttpOnly` Cookie；DTO 补全 `@Valid`；Spring Boot 升级至 3.4/3.5 维护版；修复 `X-Forwarded-For` 与其余 3 项低危 | 前端 + 后端 | `MED-04` ~ `MED-08`, `LOW-01` ~ `LOW-04` |


---

## 十、20 项安全整改复测验证报告（2026-12-29）

- **复测日期**：2026-12-29 00:14 前后（Asia/Shanghai，UTC+8）
- **复测对象**：整改后的 `F:\ERP` 只读源码快照（`backend/src`、`pom.xml`、`frontend/src`、`package.json`、`package-lock.json`、`scripts/preview-server.cjs`、`scripts/start-backend.ps1`、`.gitignore`、`.env.example`），以及 `.env` 的脱敏核查结果
- **复测方式**：逐项静态源码复核（含绕过边界分析）+ 只读实时响应头/状态码检查 + 云电脑 `npm audit --json` + 新增单元测试质量审阅
- **复测约束**：未修改任何源码、脚本或数据库；未登录、未发起写请求；未构造攻击载荷；密钥仅核对长度、字符集及是否等于开发默认值，全文不出现任何密钥明文
- **快照说明**：本机临时快照与临时文件已在拉取后清理

### 10.1 复测总体结论

| 结论 | 数量 | 编号 |
|---|---:|---|
| **已修复通过（PASS）** | **8** | `CRIT-01`、`HIGH-03`、`MED-02`、`MED-04`、`MED-06`、`LOW-02`、`LOW-03`、`LOW-04` |
| **部分修复（PARTIAL）** | **12** | `CRIT-02`、`HIGH-01`、`HIGH-02`、`HIGH-04`、`HIGH-05`、`HIGH-06`、`MED-01`、`MED-03`、`MED-05`、`MED-07`、`MED-08`、`LOW-01` |
| **未修复（FAIL）** | **0** | — |

完全通过率为 **8/20（40%）**，20 项均有整改动作，没有完全未修复项。但 12 项仍有残留缺口，其中需要优先二次补修的是：

1. **`CRIT-02`**：`.env` 中的 `DB_PASSWORD` 仍与开发默认口令完全一致（脱敏比对结果为 True）；种子迁移仍无条件执行，默认账号口令仍写在注释里；默认 profile 仍是 `dev`，启动脚本也强制 `dev`。
2. **`HIGH-01`**：`PUT /settings/ai` 更换 `aiBaseUrl` 且不重新填写 `apiKey` 时，库中已保存的 Key 会保留，后续 AI 对话会把该 Key 发往新地址，等于绕过了 `/settings/ai/models` 上的修复。
3. **`HIGH-02` / `LOW-01`**：`preview-server.cjs` 原样转发客户端请求头，而后端把回环地址视为可信代理，因此经 `5173` 访问时客户端可以伪造 `X-Forwarded-For`，绕过「用户名 + IP」登录锁定，也可以伪造审计日志 IP。
4. **`HIGH-04`**：`RoleService.saveMenus` 已补上子集校验，但 `UserService.assign` / `create` 仍允许非超管把任意非 `admin` 角色分配给用户（包括自己），可以借此绕过菜单授权限制完成提权。
5. **`HIGH-05`**：PMP 的修改、删除类写操作大多已加记录级校验，但所有读取接口仍不做项目范围过滤；创建类接口（任务、风险、问题、变更、成本、经验、工时）未校验项目归属；`GET /projects/{id}/cpm` 默认 `persist=true`，会写库且不校验权限；`reviewChangeRequest` 只禁止自审，没有校验审批人是否为该项目的项目经理。

### 10.2 20 项逐条复测结果总表

| 编号 | 原等级 | 修复坐标（复测所见） | 复测结论 | 残留风险 / 补充建议 |
|---|---|---|---|---|
| CRIT-01 | 严重 | `scripts/preview-server.cjs:5-6, 28-42, 63-69` | **PASS** | `decodeURIComponent` 失败返回 400，空字节返回 400，`path.resolve` 后用 `DIST + path.sep` 做前缀比较，可防 `dist-other` 这类同前缀目录绕过；Windows 下反斜杠按分隔符处理；绝对路径形式（如 `/C:/...`）解析后也会被前缀校验拦下。残留：未解析符号链接/目录联接（`realpath`），若 `dist` 内存在指向外部的链接仍可能被读取，建议补充 `fs.realpathSync` 校验。服务已绑定 `127.0.0.1`（第 84 行）。 |
| CRIT-02 | 严重 | `.gitignore:1-18`、`.env.example`、`application.yml:33, 71, 76`、`application-dev.yml:7, 31, 33`、`SecurityStartupCheck.java:23-60`、`start-backend.ps1:12` | **PARTIAL** | 已完成：`.gitignore` 忽略 `.env`；`JWT_SECRET` 为 128 位 Hex、`APP_ENCRYPTION_KEY` 为 64 位 Hex，均不等于开发默认值；`application.yml` 中三项密钥默认值为空；非 dev 环境启动校验会拒绝空值、过短值和开发默认值。**未完成**：(1) `.env` 的 `DB_PASSWORD` 仍等于开发默认口令（长度 13，比对为 True）；(2) `V2__seed_data.sql:4-6` 仍在注释中写明默认账号口令，且 `locations: classpath:db/migration` 对所有环境无条件执行种子；(3) `application.yml:10` 默认 profile 仍为 `dev`，`start-backend.ps1:12` 强制 `--spring.profiles.active=dev` 且 `useSSL=false&allowPublicKeyRetrieval=true`，因此生产保护实际不会生效；(4) 开发默认密钥以常量形式保留在 `SecurityStartupCheck.java:23-25` 与 `application-dev.yml` 中（用于比对，可接受，但属于已知值）；(5) 没有 `application-prod.yml`。 |
| HIGH-01 | 高危 | `security/UrlGuard.java:32-124`、`ai/LlmClient.java:26-27, 126-132`、`service/SettingService.java:146-193`、`controller/SystemController.java:106-112` | **PARTIAL** | 已完成：协议白名单、拒绝 userinfo、解析全部 IP 并拦截回环/私网/链路本地/CGNAT/组播/IPv6 ULA/IPv4-mapped/NAT64/6to4；`LlmClient.send` 每次请求前复核；禁用重定向；`/settings/ai/models` 在地址变化且未提供 Key 时拒绝复用已存 Key。**残留**：(1) `saveAi`（`SettingService.java:181-191`）更换 `aiBaseUrl` 时若 `apiKey` 为空，会保留旧的加密 Key，后续对话会把旧 Key 发往新地址；(2) 校验时解析 DNS、实际连接时再次解析，存在 DNS rebinding 时间窗，未固定解析结果；(3) `APP_AI_ALLOW_PRIVATE_URL=true` 会整体放开内网（含元数据地址），不是按主机白名单放行。 |
| HIGH-02 | 高危 | `security/LoginAttemptService.java:33-88`、`service/AuthService.java:40-56`、`security/PasswordPolicy.java` | **PARTIAL** | 已完成：5 次失败锁定 15 分钟，成功清零，单条记录同步更新；超过 10 万条时清理过期记录。**残留**：(1) 计数键是「用户名 + IP」组合，测试 `loginLocksAfterFiveFailuresAndResetsOnSuccess` 明确断言「其他 IP 不受影响」，没有独立的账号维度锁定，攻击者更换 IP 即可继续猜同一账号；(2) 经 `5173` 代理时，后端看到的来源是 `127.0.0.1`（可信代理），客户端自带的 `X-Forwarded-For` 会被采信（`ClientIpResolver.java:44-49`），可伪造 IP 绕过锁定；(3) 锁定状态只存内存，重启即清空；(4) 密码策略为 8~64 位且同时含字母和数字，低于初审建议的「四类中至少三类」；(5) 前端改密提示仍写「至少 6 位字符」（`SecuritySettingsDialog.vue:181`）。 |
| HIGH-03 | 高危 | `pmp/service/PmpProjectService.java:396, 416, 423, 429, 452, 347-351` | **PASS** | 关联采购、组装、销售单三个分支均调用仓库校验，且创建关联要求项目经理或管理员；列表与项目详情汇总对无权仓库的关联单据做了过滤；删除关联时也校验单据仓库。残留：若被关联单据已被物理删除，`checkLinkedOrderWarehouse` 取不到仓库时会跳过校验（影响很小）。 |
| HIGH-04 | 高危 | `service/RoleService.java:85-118` | **PARTIAL** | `saveMenus` 已做到：非超管不能修改自己所属角色；授予的菜单必须是自身菜单子集；不能移除目标角色中自身没有的菜单。**绕过路径**：`UserService.assign`（`UserService.java:145-153`）和 `create`（`107-121`）只阻止非超管操作 `admin` 角色，没有校验目标角色的权限是否为操作者权限的子集，也没有禁止修改自己的角色。拥有 `system:user:assign` 的子管理员可以把一个权限更高的角色分配给自己或其他账号，从而绕过 `saveMenus` 的限制。另外 `RoleService.update` 允许非超管修改角色编码，若把某角色编码改成 `admin`，`UserLoader` 会按 `admin` 赋予全部权限，建议一并禁止。 |
| HIGH-05 | 高危 | `pmp/service/PmpAccessGuard.java` 及五个 PMP Service | **PARTIAL** | 已完成：项目修改/删除、干系人增改删、依赖增删、EVM 快照要求项目经理或管理员；任务修改/状态/删除要求负责人、项目经理或管理员；`deleteTimesheet`（`PmpTaskService.java:476`）、`deleteCost`（`PmpEvmService.java:207`）、风险/问题/变更/经验的修改与删除均校验责任人或项目经理；`reviewChangeRequest` 禁止非超管自审（`PmpRaidService.java:423-426`）。**残留**：(1) 读取接口全部只检查项目存在：项目列表与全量汇总、详情、干系人、任务、CPM、工时、EVM、成本、风险、问题、变更、经验列表均无项目范围过滤；(2) 创建类接口未校验项目归属：`createTask`（136-137）、`logTimesheet`（447-449）、`createCost`（174-175）、`createRisk`（126-127）、`createIssue`（248-249）、`createChangeRequest`（357-358）、`createLesson`（87-89）；(3) `GET /projects/{projectId}/cpm` 默认 `persist=true`（`PmpTaskController.java:93`），任何有 `pmp:task:list` 权限的用户都能触发写库更新关键路径标记，且没有权限校验；(4) `reviewChangeRequest` 未校验审批人是否为该项目项目经理，持有 `pmp:change:approve` 的用户可审批任意项目的变更；(5) 系统没有项目成员表，无法表达「项目成员可读」。 |
| HIGH-06 | 高危 | `common/Excel.java:25-53`、`service/ProductService.java:208-233, 324-332` | **PARTIAL** | 已完成：导出单元格与表头统一中和，覆盖 `= + - @`，并跳过前导空白、控制字符和 BOM 后再判断，`\t`、`\r` 开头也处理；数字类型不受影响；导入校验 5MB 上限与 `.xlsx` 魔数；解析异常只记日志，返回固定文案。**残留**：导入仍使用 `doReadSync()` 全量读入内存（第 221 行），5000 行上限在全部读完之后才检查（第 231 行），没有改成流式读取并在超限时中止；5MB 的 `.xlsx` 是压缩格式，解压后可能远大于 5MB，仍有内存耗尽风险。 |
| MED-01 | 中危 | `V7__security_hardening.sql:19-33`、`JwtService.java:37-57`、`JwtAuthFilter.java:27-29`、`AuthService.java:185`、`UserService.java:137, 160` | **PARTIAL** | 已完成：JWT 写入 `tv`/`ver`，过滤器逐请求比对库中 `token_version`；改密、重置密码、禁用账号都会递增版本，旧 Token 立即失效；禁用后重新启用也不会让旧 Token 复活。**残留**：登出仍只把 `jti` 写入内存黑名单（`JwtService.java:25, 72-76`），重启后或多实例部署时，已登出的 Token 在过期前会重新有效。 |
| MED-02 | 中危 | `PmpRaidService.java:411, 428`、`PmpTaskService.java:448, 478`、`PmpTaskMapper.java:13-17`、`PmpChangeRequestMapper.java:13`、`PmpProjectMapper.java:13` | **PASS** | 审批时先 `FOR UPDATE` 锁定变更单并在锁内复查 `SUBMITTED`，再锁定项目行；变更后 BAC 小于 0 会被拒绝；工时登记与删除先锁定任务行，再用 `SUM(hours)` 重算 `actual_hours`，避免读改写丢失更新。 |
| MED-03 | 中危 | `SecurityConfig.java:43-58`、`UploadsGuardFilter.java`、`application.yml:55-59`、`application-dev.yml:17-21` | **PARTIAL** | 已完成：响应头包含 CSP、`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy`（实时检查已确认）；非 dev 默认关闭 springdoc；`/uploads/**` 只允许图片扩展名，并附加 nosniff、CSP sandbox。**残留**：(1) 当前以 `dev` 运行，实时检查 `/swagger-ui/index.html` 返回 **200**，`/swagger-ui.html` 返回 302，`/v3/api-docs` 返回 **500**（端点仍在，只是生成文档时报错），Swagger 在当前环境并未关闭；(2) `/uploads/**` 仍允许匿名读取图片（`SecurityConfig.java:57`），没有按登录态或归属收紧；(3) 当前为 HTTP，未观察到 HSTS，需在 HTTPS 部署后确认。 |
| MED-04 | 中危 | `Excel.java:19`、`FinanceService.java:160`、`InventoryService.java:181`、`ProductService.java:345`、`SalesService.java:175` | **PASS** | 四处导出均追加 `LIMIT 20000`。残留：超过上限时静默截断，没有提示用户缩小筛选范围；仍以 `byte[]` 整体写入内存，只是有了上限。 |
| MED-05 | 中危 | `FinanceService.java:41-58, 80, 108, 122, 154`、`NotificationService.java:21-24, 54-55, 65-69`、`V7` | **PARTIAL** | 已完成：财务列表、详情、核销、导出均按关联销售/采购单的仓库过滤，取不到仓库时拒绝；广播通知的已读状态改为按用户记录在 `sys_notification_reads`，「全部已读」不再影响其他用户。**残留**：`user_id IS NULL` 的低库存广播仍对所有登录用户可见（`NotificationService.java:31, 46`），内容包含仓库名、商品与可用库存，没有仓库权限的用户仍能看到其他仓库的库存预警。 |
| MED-06 | 中危 | `frontend/src/utils/print.ts:128-136, 159-176`、`utils/storage.ts:21-53, 65-78`、`stores/auth.ts:11, 37-41` | **PASS** | 打印内容经 `DOMPurify.sanitize` 清洗并禁用 `script/iframe/object/embed/form` 等标签，`title` 用完整的 `escapeHtml` 转义；Token 改存 `sessionStorage`，并迁移、删除旧的 `localStorage` 副本。残留：`sessionStorage` 同样可被同源 XSS 读取，根治仍需 `HttpOnly` Cookie 方案；打印 iframe 未设置 `sandbox`，目前依赖 DOMPurify 清洗。 |
| MED-07 | 中危 | `frontend/package.json`、`package-lock.json`、`backend/pom.xml:10, 27` | **PARTIAL** | 前端：lockfile 为 `echarts 6.1.0`、`dompurify 3.5.2`、`vite 6.4.6`，`package.json` 下限已同步抬高；`npm audit` 由初审的 4 项 Moderate 降为 **3 项 Moderate**，剩余均为开发期依赖 `vue-tsc` → `@vue/language-core` → `minimatch`（`GHSA-g3hv-75wg-m249`、`GHSA-c859-jr93-m5j4`），运行期 `echarts` XSS 已消除。后端：Spring Boot 升至 `3.4.13`，但该版本的开源支持已于 2025-12-31 结束，商业支持到 2026-12-31；`EasyExcel 4.0.3` 仍为停更版本。 |
| MED-08 | 中危 | 各 Controller、`dto/Dtos.java`、`pmp/dto/PmpDtos.java`、`GlobalExceptionHandler.java:63-64` | **PARTIAL** | 已完成：非 PMP Controller 的 48 个 `@RequestBody` 已全部加 `@Valid`，`Dtos.java` 有 80 处校验注解；上传超限提示已统一为「文件大小不能超过 5MB」，与配置一致。**残留**：PMP 五个 Controller 的 20 个 `@RequestBody` 全部没有 `@Valid`，`PmpDtos.java` 没有任何校验注解；`logTimesheet` 仍只校验工时大于 0，没有上限。 |
| LOW-01 | 低危 | `security/ClientIpResolver.java:41-52`、`service/AuditLogService.java:35-37` | **PARTIAL** | 直连方不在可信代理名单时已忽略 `X-Forwarded-For`。**残留**：默认可信代理包含 `127.0.0.1`，而 `preview-server.cjs:50` 原样转发客户端请求头，经 `5173` 访问的客户端可以伪造 `X-Forwarded-For` 首段，审计日志 IP 仍可被伪造。另外取的是 XFF 首段，而不是从右向左跳过可信代理。 |
| LOW-02 | 低危 | `service/TransferService.java:66-73` | **PASS** | 非管理员且没有调出仓权限时，明细中的 `availableStock` 置为 `null`，并返回 `fromAvailableStockVisible=false`。 |
| LOW-03 | 低危 | `security/TotpService.java:95-122`、`service/AuthService.java:158-161`、`SecuritySettingsDialog.vue:210-215`、`api/auth.ts:14` | **PASS** | 已用时间片持久化到 `sys_totp_used_codes`，依赖唯一键防并发重复；关闭 2FA 时后端要求当前登录密码并校验；前端已增加密码输入框并随请求提交。残留：数据库写入异常时降级为内存防重放并放行（`TotpService.java:118-120`），属于故障开放。 |
| LOW-04 | 低危 | `scripts/preview-server.cjs:55-57`、`application.yml:61-66`、`application-dev.yml:23-25` | **PASS** | 502 返回固定文案，不再拼接 `err.message`；非 dev 默认 `INFO`。说明：当前以 `dev` 运行，`com.smarterp` 仍为 `DEBUG`，属于开发环境预期行为。 |

### 10.3 关键复测细节

#### 10.3.1 实时只读响应头核查（2026-12-29 00:14，Asia/Shanghai）

| 请求 | 状态码 | 关键响应头 / 说明 |
|---|---:|---|
| `GET http://127.0.0.1:5173/` | 200 | `X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`；无 CSP、无 `Referrer-Policy` |
| `GET http://127.0.0.1:18080/api/v1/auth/me`（未认证） | 401 | `nosniff`、`SAMEORIGIN`、`Content-Security-Policy: default-src 'self'; frame-ancestors 'self'; object-src 'none'; base-uri 'self'`、`Referrer-Policy: strict-origin-when-cross-origin`、`Cache-Control: no-store` |
| `GET http://127.0.0.1:18080/swagger-ui/index.html` | **200** | Swagger UI 仍可访问（当前为 dev profile） |
| `GET http://127.0.0.1:18080/swagger-ui.html` | 302 | 跳转到 `/swagger-ui/index.html` |
| `GET http://127.0.0.1:18080/v3/api-docs` | **500** | 端点未关闭，生成文档时出错 |
| `GET http://127.0.0.1:18080/uploads/` | 404 | 目录请求被 `UploadsGuardFilter` 拦截；响应带 `nosniff`、`CSP: default-src 'none'; ... sandbox`、`Cross-Origin-Resource-Policy: same-site` |
| `GET http://127.0.0.1:18080/actuator` | 401 | 需要认证 |
| `GET http://127.0.0.1:18080/actuator/health` | 200 | 健康检查公开，符合预期 |

#### 10.3.2 `.env` 脱敏核查

| 变量 | 非空 | 长度 | 特征 | 是否等于开发默认值 |
|---|---|---:|---|---|
| `SPRING_PROFILES_ACTIVE` | 是 | 3 | 值为 `dev` | — |
| `DB_PASSWORD` | 是 | 13 | 命中弱口令特征 | **是** |
| `JWT_SECRET` | 是 | 128 | 纯 Hex，16 种字符 | 否 |
| `APP_ENCRYPTION_KEY` | 是 | 64 | 纯 Hex，16 种字符 | 否 |
| `LLM_API_KEY` | 否 | 0 | — | — |

`.env.example` 中三项敏感变量均为占位符，没有真实密钥。

#### 10.3.3 `npm audit` 复测对比

| 项目 | 初审 | 复测 |
|---|---|---|
| 漏洞总数 | 4 Moderate | 3 Moderate（0 Critical / 0 High / 0 Low） |
| 运行期 `echarts` | 5.6.0，`GHSA-fgmj-fm8m-jvvx` | 6.1.0，已消除 |
| `dompurify` 下限 | `^3.2.4` | `^3.5.2`（lockfile 3.5.2） |
| `vite` 下限 | `^6.1.0` | `^6.4.6`（lockfile 6.4.6） |
| 剩余 | — | 开发期 `vue-tsc 2.2.12` / `@vue/language-core` / `minimatch 9.0.9` |

#### 10.3.4 新增单元测试质量评估

- `SecurityHardeningTest.java`：共 16 个 `@Test`。SSRF、登录锁定、密码策略、角色授权、公式中和、魔数、JWT 版本、上传过滤、XFF 解析等用例有真实断言；但 `exportRowLimitIsBounded` 只断言常量等于 20000，`financeScopeSqlUsesOrderWarehouse` 只检查 SQL 字符串包含表名，属于弱断言。登录锁定用例把「其他 IP 不受影响」当作预期，说明设计上没有账号维度锁定。
- `PmpSecurityHardeningTest.java`：共 7 个 `@Test`，使用 Mockito 调用真实 Service 方法并断言 403/409，覆盖 HIGH-03 三个分支与列表过滤、工时/成本删除、自审禁止、行锁调用、记录级写操作，质量较好。但没有覆盖读取接口的数据范围、创建类接口的项目归属、CPM 默认持久化写库，以及非项目经理审批他人变更的情况，而这些正是 HIGH-05 的残留缺口。
- 本次复测没有重新执行测试，38/38 通过是项目经理提供的结果。

### 10.4 二次补修建议

1. **`CRIT-02`**：轮换数据库密码，不再使用开发默认口令；把种子脚本移到独立目录，只在 dev 加载，或增加首次登录强制改密；默认 profile 改为 `prod`，启动脚本不再强制 `dev`，生产数据库连接启用 TLS。
2. **`HIGH-01`**：`saveAi` 在 `aiBaseUrl` 变化且未重新提供 `apiKey`、也未显式清除 Key 时拒绝保存；请求时固定已校验的 IP 或使用自定义 DNS 解析器，防止 rebinding；内网放行改为按主机和端口白名单。
3. **`HIGH-02` / `LOW-01`**：`preview-server.cjs` 转发前删除或覆盖客户端传入的 `X-Forwarded-For`；或者后端只在可信代理确实会重写该头时才采信。增加独立的账号维度失败计数（例如 15 分钟内同一账号失败 10 次锁定），锁定状态持久化或放入 Redis；密码策略可提升到至少三类字符；同步修改前端「至少 6 位」提示。
4. **`HIGH-04`**：`UserService.assign` / `create` 对非超管校验目标角色的菜单是操作者菜单的子集，并禁止修改自己的角色；禁止非超管把角色编码改为 `admin`。
5. **`HIGH-05`**：增加项目成员表或统一的 `requireProjectAccess`，对所有 PMP 读取与创建接口按「管理员 / 项目经理 / 项目成员」过滤；CPM 的 `persist` 默认改为 `false`，持久化时要求项目经理权限；`reviewChangeRequest` 要求审批人为该项目项目经理或管理员。
6. **`HIGH-06`**：导入改为 `ReadListener` 流式读取，超过 5000 行立即中止；限制解压后大小，防范压缩炸弹。
7. **`MED-01`**：登出黑名单持久化到数据库或 Redis。
8. **`MED-03`**：以 `prod` profile 运行后复查 Swagger 是否返回 404；评估 `/uploads/**` 是否需要登录后访问（例如改为带签名的短期 URL）。
9. **`MED-05`**：低库存广播按仓库权限过滤可见用户，或改为按用户逐条投递。
10. **`MED-07`**：升级 `vue-tsc` 以消除开发期 `minimatch` 告警；规划升级到仍受支持的 Spring Boot 版本（4.1 或更新），并评估替换 EasyExcel。
11. **`MED-08`**：为 `PmpDtos` 补充校验注解，PMP Controller 的 `@RequestBody` 加 `@Valid`，并给单次工时设置上限。
12. **`LOW-03`**：TOTP 持久化失败时改为拒绝（故障关闭），而不是降级放行。


## 十一、二轮安全整改只读复测最终报告（2026-12-29）

- **复测时间**：2026-12-29 00:28–00:45（Asia/Shanghai，UTC+8）
- **复测对象**：二次补修后的 `F:\ERP` 只读快照（`backend/src` 含 `db/migration` 与 `src/test`、`pom.xml`、`frontend/src`、`package.json`、`package-lock.json`、`scripts/preview-server.cjs`、`scripts/start-backend.ps1`、`.gitignore`、`.env.example`），以及 `.env` 的脱敏核查结果 `env_redacted_check2.txt`
- **复测方式**：逐项静态源码复核（含边界条件与旁路入口分析）+ 云电脑对快照 `frontend` 目录独立执行 `npm audit --json` + 新增安全单测审阅
- **复测约束**：未修改任何源码、脚本或数据库；未启动 `5173`/`18080`（核查时两端口均未监听）；未发起任何请求；密钥仅核对是否非空、长度、字符类别及是否等于开发默认值，全文不出现任何密钥明文
- **快照说明**：本机 `$env:TEMP\erp_retest2_*` 临时文件已在拉取后清理（复查剩余 0 个）

### 11.1 最终总体结论

| 结论 | 数量 | 编号 |
|---|---:|---|
| **已修复通过（PASS）** | **16** | `CRIT-01`、`HIGH-01`、`HIGH-02`、`HIGH-03`、`HIGH-06`、`MED-01`、`MED-02`、`MED-04`、`MED-05`、`MED-06`、`MED-07`、`MED-08`、`LOW-01`、`LOW-02`、`LOW-03`、`LOW-04` |
| **部分修复（PARTIAL）** | **4** | `CRIT-02`、`HIGH-04`、`HIGH-05`、`MED-03` |
| **未修复（FAIL）** | **0** | — |

本轮复核的 12 项首轮 PARTIAL 中，**9 项转为 PASS**（`HIGH-01`、`HIGH-02`、`HIGH-06`、`MED-01`、`MED-05`、`MED-07`、`MED-08`、`LOW-01`），**3 项仍为 PARTIAL**（`CRIT-02`、`HIGH-04`、`HIGH-05`）；`MED-03` 的安全目标已达成，但收紧 `/uploads/**` 后前端未适配，导致 Logo/Favicon 无法加载，因此仍记为 PARTIAL。`LOW-03` 补充加固复核为 PASS。

**是否建议放行合并推送 GitHub：暂不建议直接放行。** 剩余 4 项中有 2 项高危（`HIGH-04` 重置密码/关闭 2FA 入口可接管更高权限账号；`HIGH-05` AI 卡片确认可绕过项目隔离写入任意项目），另有 1 项严重项的运行配置残留（实际启动仍为 `dev`）和 1 项功能回归（站点 Logo 无法显示）。建议先完成 11.4 所列的小范围补修，再做一次针对性复核后合拢。

### 11.2 本轮逐条复测验证表

| 编号 | 本轮结论 | 代码坐标（本轮所见） | 核查要点与残留说明 |
|---|---|---|---|
| CRIT-02 | **PARTIAL** | `env_redacted_check2.txt`、`application.yml:9-11, 32-34, 72, 77`、`application-prod.yml`、`application-dev.yml:7, 31, 33`、`scripts/start-backend.ps1:2-13`、`SecurityStartupCheck.java:32-53`、`V2__seed_data.sql:4-6, 130-135` | 已完成：`DB_PASSWORD` 非空、长度 26、含大小写字母/数字/符号四类、22 个不同字符，**不再等于开发默认口令**，也不含弱口令词；`JWT_SECRET` 128 位 Hex、`APP_ENCRYPTION_KEY` 64 位 Hex，均不等于开发默认值；`spring.profiles.default: prod`；新增 `application-prod.yml`；`application.yml` 数据库口令默认值为空且 URL 使用 `useSSL=true`；启动脚本不再硬编码 `dev`。**残留**：(1) `.env` 中 `SPRING_PROFILES_ACTIVE=dev`，而 `start-backend.ps1:12` 优先采用该环境变量，因此按当前脚本启动时**实际仍以 `dev` 运行**，`SecurityStartupCheck` 只打印 WARN 而不 fail-fast，`application-dev.yml` 的开发兜底密钥/口令仍可生效；(2) 启动脚本第 13 行通过命令行覆盖数据源 URL 为 `useSSL=false&allowPublicKeyRetrieval=true`，即使切到 `prod` 也会关闭数据库 TLS；(3) `V2__seed_data.sql` 仍在所有环境执行，注释仍写明 `admin`/`zq`/`sales01` 的默认口令，全新库初始化后默认账号仍使用公开的默认口令，且没有首次登录强制改密。`ON DUPLICATE KEY UPDATE` 不覆盖 `password_hash`，已有库中已修改的口令不会被重置。 |
| HIGH-01 | **PASS** | `service/SettingService.java:185-197`、`security/UrlGuard.java:30-46, 87-126`、`application.yml:83-86`、`ai/LlmClient.java:26-27, 126-132` | `saveAi` 在库中已有 Key、`aiBaseUrl` 变化、未提供新 `apiKey` 且 `clearApiKey` 不为 true 时抛出 400「更换 AI 接口地址时必须重新填写 API Key」，且发生在任何写入之前；显式 `clearApiKey=true` 时允许换址并清空 Key；`/settings/ai/models` 的同类限制保持有效。`allowed-private-hosts` 白名单：主机名命中直接放行，否则仅当解析 IP 命中白名单 IP（或白名单主机名的解析结果）时放行，未列入的内网与元数据地址仍被拒绝；`allow-private-url=true` 仍会整体放开内网，默认 false。**残留（纵深防御，演进项）**：校验时解析 DNS、`HttpClient` 连接时再次解析，DNS rebinding 时间窗仍存在；白名单按主机名直接放行时不复核其解析结果。 |
| HIGH-02 | **PASS** | `security/LoginAttemptService.java:18-22, 45-50, 66-71, 93-97`、`service/AuthService.java:41-56`、`security/PasswordPolicy.java:13-25`、`frontend/src/utils/passwordPolicy.ts:1-12` | 新增账号维度计数：同一账号 15 分钟内跨 IP 累计失败 10 次锁定 15 分钟，与「用户名+IP」5 次锁定并行；`checkLocked` 同时检查两种维度；登录成功同时清除两种计数。密码策略前后端一致为 8~64 位、四类字符至少三类（后端另限制 UTF-8 ≤ 72 字节）。**残留（低）**：锁定状态仍只存内存，重启后清空；账号维度锁定可被用于对已知用户名实施锁定型拒绝服务。 |
| LOW-01 | **PASS** | `scripts/preview-server.cjs:5, 44-51, 83-88`、`security/ClientIpResolver.java:41-57` | 预览代理转发 `/api`、`/uploads` 前删除 `x-forwarded-for`、`x-real-ip`、`forwarded`，再写入 `req.socket.remoteAddress`；静态文件在 `path.resolve` 前缀校验之后，再用 `fs.realpathSync` 解析真实路径并复核前缀，符号链接/目录联接越界被拦截，`DIST` 本身也在启动时取真实路径。`ClientIpResolver` 从右向左跳过受信任代理，取第一个非受信任项：空头时回退 `remoteAddr`；多级代理时跳过右侧受信任代理；全部为受信任代理时回退 `remoteAddr`；直连方不受信任时忽略 XFF。**残留（低）**：若客户端直接访问后端 `18080` 且来源为回环地址，仍可自行构造 XFF（后端默认信任回环）；候选项未校验是否为合法 IP 格式。 |
| HIGH-04 | **PARTIAL** | `service/UserService.java:76-86, 119-135, 138-155, 157-173, 176-195`、`service/RoleService.java:48-83` | 已完成：`create`（127）与 `assign`（166）对非超管校验目标角色菜单为操作者子集；`assign` 禁止非超管修改自身角色（164-165），并校验被调整账号当前角色也在自身范围内（168）；`RoleService.create`（54-55）与 `update`（77-78）禁止非超管将角色编码设为 `admin`（大小写不敏感），`admin` 角色编码不可改名。**残留**：`resetPassword`（176-180）、`disable2fa`（183-187）、`delete`（190-195）以及 `update`（禁用账号）只通过 `lockTarget`→`guardRole` 保护 `admin` 角色账号，**没有校验目标账号当前角色的权限是否为操作者子集**。拥有 `system:user:reset-password` 的子管理员可以重置一个权限更高的非 admin 角色账号的密码，然后以该账号登录，从而完成垂直提权；`disable2fa` 可关闭更高权限账号的两步验证。 |
| HIGH-05 | **PARTIAL** | `pmp/service/PmpAccessGuard.java:62-145`、`PmpProjectService.java:52, 61, 68, 99, 241, 332, 512-516`、`PmpTaskService.java:47, 139, 368-370, 410, 461`、`PmpEvmService.java:50, 132, 178`、`PmpRaidService.java:50, 72, 130, 219, 254, 323, 365, 426-435`、`PmpLessonService.java:39-41, 55-57, 99`、`PmpTaskController.java:93-95`、`ai/CardEngine.java:382-391, 464-480` | 已完成：项目列表与汇总、项目详情、干系人、ERP 关联、任务、CPM、工时、EVM、成本、风险、风险矩阵、问题、变更、经验列表均调用 `requireProjectReadAccess` 或按 `accessibleProjectIds` 过滤；7 个创建接口（任务、工时、成本、风险、问题、变更、经验）均调用 `requireProjectWriteAccess`；`GET /projects/{id}/cpm` 默认 `persist=false`，`persist=true` 时要求项目经理或管理员；`reviewChangeRequest` 同时禁止非超管自审，并要求审批人为该项目项目经理或管理员。**残留**：(1) **AI 助手旁路**：AI 卡片确认 `CREATE_PMP_TASK` 直接 `INSERT INTO pmp_tasks`（`CardEngine.java:464-480`），`authorize`（382-391）只校验 `pmp:task:add` 权限和仓库，不校验项目访问权；卡片生成阶段（255-260）还会按项目名模糊查询任意项目。拥有 AI 使用权限和 `pmp:task:add` 的用户可向无权访问的项目写入任务，若把负责人设为自己，还会因此成为该项目「参与人」并获得读取权限；(2) 项目参与人判定包含干系人姓名等于当前用户显示名/用户名，或联系方式包含用户名（`PmpAccessGuard.java:135-144`）。显示名可由拥有 `system:user:edit` 的用户修改，且不保证唯一；`contains` 子串匹配在用户名较短时可能误匹配。 |
| HIGH-06 | **PASS** | `service/ProductService.java:211-259, 350-355, 371-413` | 导入改为 EasyExcel `ReadListener` 流式读取，累计到第 5001 条数据行时立即抛出异常中止；读取前将文件落到临时文件并用 `ZipFile` 遍历条目，条目数 > 200 拒绝，逐条**实际读取解压流并按字节计数**（不使用 `ZipEntry.getSize()`），单条目或总解压量 > 30MB 立即中止；临时文件在 `finally` 中删除；魔数校验与固定错误文案保持有效。 |
| MED-01 | **PASS** | `service/AuthService.java:124-129`、`security/JwtAuthFilter.java:28-29` | `logout` 在写入内存 `jti` 黑名单之外，递增 `sys_users.token_version`，过滤器逐请求比对，因此重启或多实例后已登出的 Token 仍失效。**预期影响**：`token_version` 是用户级的，任一端登出会使该用户**所有设备/标签页**的 Token 同时失效；如需仅登出当前会话，需要改为按会话维度记录。 |
| MED-03 | **PARTIAL** | `application.yml:55-60`、`application-dev.yml:16-21`、`application-prod.yml:10-14`、`config/SecurityConfig.java:54-60`、`config/UploadsGuardFilter.java:16`、`frontend/src/components/layout/BrandLogo.vue:11`、`frontend/src/stores/site.ts:48`、`frontend/src/views/system/SystemSettings.vue:369, 493` | 已完成：三个配置文件中 springdoc 的 `api-docs` 与 `swagger-ui` 均默认 `enabled: false`（可用 `SPRINGDOC_ENABLED=true` 显式开启）；`SecurityConfig` 的 `permitAll` 列表已移除 `/uploads/**`，落入 `anyRequest().authenticated()`。**残留（功能回归）**：前端仍用 `<img :src="site.settings.siteLogo">` 和 `link.href = siteFavicon` 直接加载 `/uploads/...`，浏览器发起的图片请求不会携带 `Authorization` 头（Token 存在 `sessionStorage`），登录页本身也处于未登录状态，因此**站点 Logo 与 Favicon 将返回 401 无法显示**。`UploadsGuardFilter` 第 16 行注释仍写「保持匿名可读」。本轮因服务未启动，未做实时请求验证，结论来自代码路径分析。 |
| MED-05 | **PASS** | `service/NotificationService.java:73-111` | 新的低库存预警按仓库权限逐用户投递（启用状态的超管，或在 `sys_user_warehouses` 中被分配该仓库的用户），并按用户去重，不再写入 `user_id IS NULL` 广播；历史遗留的 `user_id IS NULL` 低库存广播仅对超管，或 link_path 中 `warehouseId` 属于本人仓库的用户可见，无法解析仓库时对非超管不可见；列表、未读数、单条已读均使用同一可见性条件。**残留（低）**：`markAllRead` 会对所有广播写入已读记录，包括本人不可见的记录，但不泄露内容。 |
| MED-07 | **PASS（后端保留长期演进项）** | `frontend/package.json`、`frontend/package-lock.json`、`backend/pom.xml:10, 27` | 云电脑独立执行 `npm audit --json`：**total 0**。lockfile 为 `echarts 6.1.0`、`dompurify 3.5.2`、`minimatch 11.0.28`（overrides 锁定）。后端 `Spring Boot 3.4.13` 开源支持已结束，`EasyExcel 4.0.3` 仍为停更版本；当前导入已有 5MB、魔数、解压量与行数限制，风险可控，**可作为长期演进项放行**。 |
| MED-08 | **PASS** | `pmp/dto/PmpDtos.java`、`pmp/controller/*.java` | 5 个 PMP Controller 共 20 个 `@RequestBody`，**20 个均带 `@Valid`**；`PmpDtos` 共 68 处校验注解；`TimesheetReq.hours` 为 `@NotNull @DecimalMin("0.1") @DecimalMax("24.0")`。非 PMP Controller 48 个 `@RequestBody` 仍全部带 `@Valid`。 |
| LOW-03 | **PASS** | `security/TotpService.java:95-123` | 写入 `sys_totp_used_codes` 遇到 `DuplicateKeyException` 返回 false；其他 `RuntimeException`（数据库异常）记录错误并**返回 false，故障关闭**。`db == null` 时退回内存防重放，但 `Db` 通过 `@Autowired(required = false)` 注入，正常运行时存在，仅影响纯单测。 |

首轮已 PASS 的 `CRIT-01`、`HIGH-03`、`MED-02`、`MED-04`、`MED-06`、`LOW-02`、`LOW-04` 本轮抽查未见回归：预览服务保留 `decodeURIComponent`、空字节与前缀校验并新增 `realpath` 校验；4 处导出仍带 `LIMIT` + `MAX_EXPORT_ROWS`；`print.ts` 仍使用 `DOMPurify.sanitize`；Token 仍存 `sessionStorage`；调拨明细仍对无调出仓权限用户隐藏 `availableStock`。

### 11.3 `npm audit` 独立实测与单测审阅

| 项目 | 首轮复测 | 二轮复测（云电脑独立执行） |
|---|---|---|
| `npm audit` 漏洞总数 | 3 Moderate | **0**（`metadata.vulnerabilities.total = 0`） |
| `minimatch` | 9.0.9（开发期告警） | 11.0.28（`overrides` 锁定） |
| `echarts` / `dompurify` | 6.1.0 / 3.5.2 | 6.1.0 / 3.5.2 |

单测审阅（未重新执行；云电脑没有 JDK/Maven，58/58 通过为项目经理提供的结果）：

- `SecurityHardeningTest.java`：30 个 `@Test`。新增用例质量较好：`saveAiRejectsBaseUrlChangeWithoutNewKey` 断言 400 且未发生写入；`accountLocksAfterTenFailuresAcrossIps` 覆盖跨 IP 累计、其他账号不受影响、到期解锁与成功清零；`forwardedForIsParsedRightToLeft` 断言取右侧第一个非受信任 IP；`nonAdminCannotGrantStrongerRoleOrChangeOwnRole`、`nonAdminCannotRenameRoleCodeToAdmin` 断言 403；`importStopsAfterFiveThousandRowsAndRejectsZipBomb` 真实生成 5001 行文件与约 31MB 解压量的压缩包并调用导入逻辑；`logoutIncrementsTokenVersion` 用 Mockito 验证 SQL；`totpFailsClosedWhenDatabaseWriteFails` 断言数据库异常时返回 false。
- 原两条弱断言：新增 `exportSqlCarriesLimitAndFinanceListIsWarehouseScoped` 捕获实际 SQL，断言包含 `LIMIT 20000`，并以非管理员身份断言财务查询条件包含仓库范围，属于真实行为断言；旧的 `exportRowLimitIsBounded`（只断言常量）与 `financeScopeSqlUsesOrderWarehouse`（只检查字符串包含表名）仍保留，但已被新用例补充。
- 仍偏弱的用例：`uploadsRequireAuthentication` 只读取 `SecurityConfig.java` 源码文本做字符串判断，且 `assertTrue(src.contains("/uploads/**"))` 会被注释满足，不能证明运行时返回 401，也没有发现前端图片加载回归。
- `PmpSecurityHardeningTest.java`：13 个 `@Test`。新增读取范围、列表过滤、创建归属、CPM 默认值、审批人资格与 MED-08 校验用例，补上了首轮指出的缺口，使用真实 Service 调用并断言 403，质量扎实。**没有覆盖 AI 卡片确认 `CREATE_PMP_TASK` 的项目访问校验**。
- 建议补充：`resetPassword`/`disable2fa` 对更高权限目标账号的拒绝用例；AI 卡片创建 PMP 任务的项目访问用例；`/uploads/**` 的 MockMvc 集成用例。

### 11.4 剩余补修清单（建议合拢前完成）

1. **`HIGH-04`**：`UserService.resetPassword`、`disable2fa`、`delete`、`update` 对非超管增加「目标账号当前角色权限 ⊆ 操作者权限」校验。
2. **`HIGH-05`**：`CardEngine` 执行 `CREATE_PMP_TASK` 前调用 `requireProjectWriteAccess(projectId)`，卡片生成时的项目查询按可访问项目过滤；干系人参与判定改为用户 ID 关联，或至少改为精确匹配并保证显示名唯一。
3. **`CRIT-02`**：将 `.env` 的 `SPRING_PROFILES_ACTIVE` 改为 `prod`，或让启动脚本默认 prod 且不被 `.env` 中的 dev 覆盖；移除启动脚本中的 `useSSL=false&allowPublicKeyRetrieval=true` 覆盖；种子默认账号增加首次登录强制改密，或仅在 dev 导入。
4. **`MED-03`**：修复 Logo/Favicon 加载回归（例如 `/uploads/site/**` 保持公开，其余上传文件改为鉴权 Blob 或签名 URL），并同步更新 `UploadsGuardFilter` 注释。
5. **长期演进项**：DNS rebinding 固定解析结果；登录锁定持久化；Spring Boot 升级到仍受支持版本；评估替换 EasyExcel；`sessionStorage` 改为 `HttpOnly` Cookie。


## 十二、三轮定向收口复测与最终放行结论（2026-12-29）

- **复测时间**：2026-12-29 00:39–00:50（Asia/Shanghai，UTC+8）
- **复测对象**：第三轮收口补修后的 `F:\ERP` 只读快照（`backend/src` 含 `db/migration` 与全部 `src/test`、`pom.xml`、`frontend/src`、`scripts/`、`.gitignore`、`.env.example`），以及 `.env` 的脱敏核查结果 `env_redacted_check3.txt`
- **复测方式**：逐项静态源码与配置复核（含边界条件、旁路入口与前端调用链），并与二轮快照（`/workspace/erp-audit/retest2`）及原始快照比对改动范围；本轮未运行单元测试，单测结论来自对测试源码的审阅
- **复测约束**：未修改任何源码、脚本或数据库；未启动 `5173`/`18080`（核查时两端口监听数均为 0）；未发起任何请求；密钥仅核对非空、长度、字符类别、是否为十六进制及是否等于已知默认值，全文不出现任何密钥明文
- **快照与基线**：本机报告复核前为 80,034 字节，SHA-256 `75fe4463cd47feb4dee10f4fe31c70ce73725997a7c9f39907e54d08dbfbd7ca`，与云电脑副本一致；`runtime/smart-erp-backend.jar` 修改时间为 2026-12-29 00:39:00（UTC+8）；本机 `$env:TEMP\erp_retest3_*` 临时文件已在拉取后清理

### 12.1 本轮 4 项逐条核查结论

| 编号 | 本轮结论 | 代码坐标（本轮所见） | 核查要点与残留说明 |
|---|---|---|---|
| HIGH-04 | **PASS** | `service/UserService.java:77-86, 92-97, 99-108, 149-152, 170-180, 188-189, 195-196, 202-208`、`controller/SystemController.java:36-49`、`V1__init_schema.sql:60, 70`、`SecurityHardeningTest.java:549-579` | 新增 `checkManageScope(id, target)`：非超管时先拒绝 `id == 当前用户`（禁止操作自身），再对**目标账号当前角色**调用 `checkRoleGrantScope`，要求目标角色菜单集合 ⊆ 操作者菜单集合，且目标角色为 `admin` 时直接拒绝。`update`（152）、`resetPassword`（189）、`disable2fa`（196）、`delete`（207）均在 `lockTarget` 之后调用该方法；`delete` 另在 204-205 行重复拦截删除自身。`assign`（176-180）继续禁止非超管修改自身角色，并同时校验新角色与目标账号当前角色均在自身范围内。边界：`sys_users.role_id` 为 `NOT NULL` 且有外键，不存在“无角色”账号；模型为单角色，不存在多角色叠加；角色记录缺失时 `role()` 抛 404，属于故障关闭；非超管不能通过这些入口修改自身（包括自我降权），个人改密走 `/auth/change-password`，不受影响。单测 `subAdminCannotManageSelfOrStrongerAccounts` 对自身与更高权限目标分别断言 `resetPassword`/`disable2fa`/`delete`/`update` 返回 403，并验证未执行删除与改密 SQL，同时验证权限不高于自身的其他账号可正常重置。 |
| HIGH-05 | **PASS** | `ai/CardEngine.java:48-49, 54-82, 90-99, 310-317, 414-419, 436-441, 448-460, 519-523`、`pmp/service/PmpAccessGuard.java:85-116, 136-152`、`SecurityHardeningTest.java:582-620`、`pmp/PmpSecurityHardeningTest.java:605-656` | 卡片生成与编辑阶段：`CREATE_PMP_TASK` 通过 `findAccessibleProject` 查询项目，非管理员的 SQL 追加 `AND id IN (accessibleProjectIds)`；无可访问项目或 guard 未注入时直接返回空，不会退化为无范围查询；无权项目不回显名称。确认落库阶段：`confirm` 在 `apply`（允许前端覆盖 `projectId`）之后调用 `authorize`，其中对 `CREATE_PMP_TASK` 调用 `requirePmpProjectWrite` → `requireProjectWriteAccess(projectId)`；`execute` 在 `INSERT INTO pmp_tasks` 之前再次调用同一校验；guard 未注入时非管理员一律 403。`confirmAll` 逐张调用 `confirm`，同样受控。`matchesStakeholder` 已改为 trim 后严格 `equals`（姓名等于非空用户名或非空完整姓名，联系方式等于非空用户名），不再使用 `contains` 子串匹配，空串不会匹配。单测覆盖生成阶段范围过滤、确认阶段 403 且不执行 INSERT、子串不授权而精确匹配授权。**残留（低风险，列入长期演进）**：`display_name` 无唯一约束，干系人仍按姓名/联系方式文本关联而非用户 ID；不过非超管已被 `checkManageScope` 禁止修改自身资料，普通用户无法自行把姓名改成某个干系人姓名，剩余风险主要是同名用户的误匹配。 |
| CRIT-02 | **PASS** | `env_redacted_check3.txt`、`scripts/start-backend.ps1:12-14`、`application.yml:9-11, 32-34, 72, 77`、`application-prod.yml:6-8, 24-26`、`application-dev.yml:4-7, 31-33`、`SecurityStartupCheck.java:32-60`、`V2__seed_data.sql:3-6, 130-136` | `.env` 中 `SPRING_PROFILES_ACTIVE=prod`；`DB_PASSWORD` 非空、长度 26、含大小写字母/数字/符号四类、22 个不同字符，不等于开发默认口令且不含弱口令词；`JWT_SECRET` 为 128 位十六进制，`APP_ENCRYPTION_KEY` 为 64 位十六进制，均不等于开发默认值；`.env` 未设置 `DB_URL`。`start-backend.ps1` 优先采用 `SPRING_PROFILES_ACTIVE`，缺省为 `prod`，因此按脚本启动即以 `prod` 运行；第 13 行默认数据源 URL 改为 `useSSL=true`，已移除 `useSSL=false&allowPublicKeyRetrieval=true`。`spring.profiles.default: prod`；`application.yml` 与 `application-prod.yml` 的数据库口令、JWT、加密密钥默认值均为空，开发兜底值仅保留在 `application-dev.yml`；非 dev 环境 `SecurityStartupCheck` 对缺失、过短或开发默认密钥 fail-fast。**运维说明（不阻断放行）**：`V2__seed_data.sql` 属于已落库的历史演示迁移，仍会在所有环境执行，注释中写明 `admin`/`zq`/`sales01` 的默认口令，且尚无首次登录强制改密；`ON DUPLICATE KEY UPDATE` 不覆盖 `password_hash`，已有库中已修改的口令不会被重置。生产环境**全新部署**时应作为上线规范：初始化完成后立即修改三个种子账号口令，或改用独立的生产初始化库。 |
| MED-03 | **PARTIAL** | `config/SecurityConfig.java:57-63`、`config/UploadsGuardFilter.java:16, 19, 26-39`、`service/FileService.java:23-35`、`controller/ProductController.java:66-67`、`config/WebConfig.java:30-34`、`frontend/src/api/system.ts:206`、`frontend/src/api/product.ts:98`、`frontend/src/utils/request.ts:41, 142-145`、`frontend/src/views/system/SystemSettings.vue:236`、`frontend/src/components/layout/BrandLogo.vue:11`、`frontend/src/stores/site.ts:48`、`frontend/src/views/ProductManagement.vue:794, 890, 1036, 1321`、`SecurityHardeningTest.java:623-651` | 已完成：`SecurityConfig` 仅对 `GET`/`HEAD /uploads/site/**` 匿名放行，其余 `/uploads/**` 落入 `anyRequest().authenticated()`；`UploadsGuardFilter` 仅允许 `png/jpg/jpeg/gif/webp/ico` 扩展名，拒绝 `..`、`\` 与 `%2e`，并设置 `nosniff`、`CSP sandbox`、`Cross-Origin-Resource-Policy: same-site`；`FileService` 将 `bizType` 限定为 `product`/`site` 白名单（缺省 `product`），文件名由日期 + UUID + 魔数识别出的扩展名生成，写入 `uploads/<biz>/`，不存在路径穿越；前端站点 Logo/Favicon 上传经 `uploadSiteImage` → `uploadFile(file, 'site')` 传入 `bizType=site`，返回 `/uploads/site/...`，因此 `<img src>` 与 favicon `link` 可匿名加载，Logo/Favicon 回归已修复。**残留（功能回归，非安全暴露）**：商品图片上传使用 `bizType=product`，落在 `/uploads/product/...`，现在需要登录才能读取；但 `ProductManagement.vue` 仍用 `<img :src="row.imageUrl">` 直接加载，浏览器图片请求不会携带 `sessionStorage` 中的 Bearer Token，因此**登录后的商品列表、卡片与大图预览中的商品图片会返回 401 无法显示**。该问题自第一轮整改收紧 `/uploads/**` 起即存在，前两轮未单独指出。11.4 第 4 条建议的“其余上传文件改为鉴权 Blob 或签名 URL”尚未实现。建议前端通过带 `Authorization` 的请求获取 Blob 并转为 `objectURL` 显示（或使用短期签名 URL）。另：`UploadsGuardFilter.java:16` 注释仍写“保持匿名可读”，与当前规则不符，仅属注释过期。`siteUploadsArePublicButOtherUploadsRequireLogin` 仍以读取 `SecurityConfig.java` 源码文本的方式断言放行规则，未覆盖前端图片加载。 |

### 12.2 全量 20 项最终汇总

| 结论 | 数量 | 编号 |
|---|---:|---|
| **已修复通过（PASS）** | **19** | `CRIT-01`、`CRIT-02`、`HIGH-01`、`HIGH-02`、`HIGH-03`、`HIGH-04`、`HIGH-05`、`HIGH-06`、`MED-01`、`MED-02`、`MED-04`、`MED-05`、`MED-06`、`MED-07`、`MED-08`、`LOW-01`、`LOW-02`、`LOW-03`、`LOW-04` |
| **部分修复（PARTIAL）** | **1** | `MED-03`（安全收口已完成，Logo/Favicon 已恢复；商品图片显示回归未适配） |
| **未修复（FAIL）** | **0** | — |

本轮 4 项中 `CRIT-02`、`HIGH-04`、`HIGH-05` 转为 PASS，`MED-03` 仍为 PARTIAL（原因由 Logo/Favicon 回归变为商品图片回归）。二轮已通过的 16 项所涉及文件本轮未见影响其结论的改动。

### 12.3 最终放行结论（针对合拢推送 `https://github.com/zhangashan/ERP.git`）

**结论：有条件放行。**

- 严重与高危项（`CRIT-01`、`CRIT-02`、`HIGH-01`~`HIGH-06`）已全部 PASS，二轮指出的提权路径（子管理员重置更高权限账号密码/关闭其 2FA）与 AI 卡片绕过项目隔离写入任务的路径均已关闭；运行配置已切换为 `prod` 且数据库连接默认启用 TLS。从安全角度看，可以合拢并推送。
- 放行条件：
  1. 将 `MED-03` 商品图片显示回归登记为已知功能缺陷，并在下一迭代改为带 Token 的 Blob 加载或短期签名 URL；该项不影响匿名访问面，不构成安全阻断。
  2. 生产环境全新部署时，初始化后立即修改 `V2` 种子账号（`admin`/`zq`/`sales01`）的默认口令，或改用独立生产初始化库。
  3. 推送前确认 `.env`、`runtime/`、`uploads/`、`mysql-data/` 等仍被 `.gitignore` 排除，避免密钥随仓库提交。

### 12.4 后续整改与长期演进清单

1. **`MED-03` 功能回归**：`ProductManagement.vue` 商品图片改为鉴权 Blob 加载；同步修正 `UploadsGuardFilter.java:16` 的过期注释；补充 MockMvc 集成测试验证 `/uploads/product/**` 匿名 401、`/uploads/site/**` 匿名 200。
2. **`CRIT-02` 运维项**：种子账号首次登录强制改密，或将演示种子限定在 dev 环境。
3. **`HIGH-05` 演进项**：干系人与用户改为用户 ID 关联，或为 `display_name` 增加唯一约束。
4. **长期演进项**：AI 出站请求固定 DNS 解析结果以防 DNS rebinding；登录锁定状态持久化；Spring Boot 升级到仍受支持版本；评估替换已停更的 EasyExcel；Token 存储由 `sessionStorage` 迁移到 `HttpOnly` Cookie。

## 十三、四轮终审复测：`MED-03` 收口核查与最终放行结论（2026-12-29）

- **复测时间**：2026-12-29 00:52–01:00（Asia/Shanghai，UTC+8）
- **复测对象**：`MED-03` 收口改动后的只读快照：`frontend/src/components/common/AuthImage.vue`（新增，00:50:27）、`frontend/src/views/ProductManagement.vue`（00:50:20）、`frontend/src/views/system/SystemSettings.vue`、`frontend/src/components/layout/BrandLogo.vue`、`frontend/src/stores/site.ts`、`frontend/src/stores/auth.ts`、`frontend/src/utils/storage.ts`、`frontend/src/api/system.ts`、`backend/.../config/UploadsGuardFilter.java`（00:51:32）、`config/SecurityConfig.java`、`service/FileService.java`，以及 `frontend/src` 全量图片引用扫描结果 `frontend_uploads_scan.txt`
- **复测方式**：静态源码与调用链复核；因按要求不启动服务，未做浏览器实时加载验证
- **复测约束**：未修改任何源码、脚本或数据库；未启动 `5173`/`18080`（两次核查两端口监听数均为 0）；未发起任何请求；本机 `$env:TEMP\erp_retest4_*` 临时文件已在拉取后清理
- **基线**：追加前两份报告均为 90,934 字节，SHA-256 `7ce81f15a3b38f4fdd0c3c97bfa5b4e40f0cecd6525304ebe55a61248859640d`，内容一致

### 13.1 `MED-03` 逐项核查

| 核查点 | 结论 | 代码坐标 | 说明 |
|---|---|---|---|
| 私有上传图片带 Token 拉取 | **通过** | `AuthImage.vue:32-51, 82-107` | 相对路径 `/uploads/`（非 `/uploads/site/`）及同源绝对 URL 下的同类路径判定为私有，通过 `fetch` 携带 `Authorization: Bearer <token>` 拉取，校验响应成功且 Blob 类型为图片（或 `application/octet-stream`/空类型）后用 `URL.createObjectURL` 渲染；`<img>` 实际 `src` 为 `blob:` URL，不再直连 `/uploads/product/...`。`uploads/` 无前导斜杠的写法会先补 `/`。 |
| 外链 Token 保护 | **通过** | `AuthImage.vue:37-57, 92-95` | `/uploads/site/`、第三方外链、`data:`、`blob:` 直接作为 `<img src>` 输出，不经过 `fetch`，不携带 Token。绝对 URL 只有在 `url.origin === window.location.origin` 且路径属于私有 `/uploads/` 时才带 Token，因此 **Token 不会被发送到第三方外链**。协议相对地址 `//host/...` 不满足私有判定，按直出处理，同样不带 Token。 |
| 竞态与内存释放 | **通过** | `AuthImage.vue:27-28, 64-76, 83-115, 117-131, 137-141` | `src` 或 `auth.token` 变化时先递增 `requestSeq`、`abort()` 旧请求并 `revokeObjectURL`；`loadPrivate` 在 `await` 之后按 `seq !== requestSeq` 丢弃过期结果，过期分支不会创建新的 object URL；组件卸载（`onBeforeUnmount`）时同样中止请求并释放 object URL；`AbortError` 不会被当作加载失败。 |
| Token 来源 | **通过** | `AuthImage.vue:4-5, 78-80`、`stores/auth.ts:11`、`utils/storage.ts:20-21, 56-57` | 优先取 `auth.token`（Pinia），为空时回退 `readStorage(STORAGE_KEYS.token)`；该键属于 `SESSION_TOKEN_KEYS`，从 `sessionStorage` 读取，与 `MED-06` 的 Token 存储策略一致。 |
| 商品图片 4 处替换 | **通过** | `ProductManagement.vue:39, 795, 891, 1037, 1322` | 列表缩略图（795）、卡片视图（891）、编辑表单上传预览（1037）、大图预览弹窗（1322）均已改为 `<AuthImage>`。大图预览是自定义 `ResponsiveDialog`，`openPreview` 只把原始 `imageUrl` 传给 `previewUrl`，由 `AuthImage` 自行鉴权拉取，**未使用 `el-image` 或 `preview-src-list`**，不存在预览大图绕过鉴权直连的情况。全文件已无商品图 `<img>` 直连。 |
| 其他页面私有图片直连 | **通过** | `frontend_uploads_scan.txt` | 全量扫描 `<img`、`el-image`、`/uploads/`、`imageUrl`、`avatar`、`logoUrl`、`faviconUrl`、`background-image`：其余 `<img>` 仅为 `SecuritySettingsDialog.vue:202` 的 TOTP 二维码（本地生成的 data URL）、`BrandLogo.vue:11` 与 `SystemSettings.vue:369, 406, 493` 的站点 Logo/Favicon；用户头像为文字首字母，无图片直连；`print.ts` 无图片引用。未发现其他页面直连非 `site` 的 `/uploads/` 私有图片。 |
| 站点 Logo/Favicon 公开加载 | **通过** | `api/system.ts:206`、`SystemSettings.vue:236`、`FileService.java:25, 32-35`、`SecurityConfig.java:57-60`、`site.ts:48` | 站点图片上传传 `bizType=site`，后端白名单校验后写入 `uploads/site/` 并返回 `/uploads/site/...`；`GET`/`HEAD /uploads/site/**` 匿名放行，因此登录页、侧边栏 Logo 与 favicon `link` 可正常匿名加载。 |
| 后端注释 | **通过** | `UploadsGuardFilter.java:16` | 已更新为“仅 `/uploads/site/**`（站点 Logo/Favicon）匿名只读，其余 `/uploads/**`（如商品图）须登录鉴权后由前端带 Bearer Token 拉取 Blob 展示”，与 `SecurityConfig` 规则及前端实现一致。过滤器仍保留图片扩展名白名单、`nosniff`、`CSP sandbox`、`Cross-Origin-Resource-Policy: same-site`。 |

**`MED-03` 结论：PASS。**

非阻断的细节说明（不影响结论）：
1. 商品图片按“已登录即可读取”控制，与后端 `/uploads/**` 仅要求登录的策略一致；若后续需要按仓库或数据范围限制商品图可见性，需另行设计。
2. `AuthImage` 使用 `fetch` 默认的重定向跟随策略；若后端对上传路径返回跨域重定向，现代浏览器会在跨域重定向时移除 `Authorization` 头，当前静态资源映射不存在此类重定向。
3. 第三轮提到的 `siteUploadsArePublicButOtherUploadsRequireLogin` 仍是源码文本断言，且未覆盖前端 `AuthImage` 行为；建议后续补充 MockMvc 集成测试与前端组件测试。
4. `frontend/dist` 最新产物时间为 00:51:12（UTC+8），晚于 `AuthImage.vue` 与 `ProductManagement.vue` 的修改时间，且产物中包含 `uploads/site/` 判定逻辑，说明收口后已重新构建。

### 13.2 全量 20 项最终统计

| 结论 | 数量 | 编号 |
|---|---:|---|
| **已修复通过（PASS）** | **20** | `CRIT-01`、`CRIT-02`、`HIGH-01`、`HIGH-02`、`HIGH-03`、`HIGH-04`、`HIGH-05`、`HIGH-06`、`MED-01`、`MED-02`、`MED-03`、`MED-04`、`MED-05`、`MED-06`、`MED-07`、`MED-08`、`LOW-01`、`LOW-02`、`LOW-03`、`LOW-04` |
| **部分修复（PARTIAL）** | **0** | — |
| **未修复（FAIL）** | **0** | — |

### 13.3 最终放行结论

**结论：20/20 PASS，放行合拢并推送 `https://github.com/zhangashan/ERP.git`。** 三轮遗留的商品图片显示回归已通过 `AuthImage` 鉴权 Blob 加载解决，`MED-03` 转为 PASS。

沿用三轮的上线与推仓注意事项（非代码阻断项）：
1. 生产环境全新部署后，立即修改 `V2` 种子账号 `admin`/`zq`/`sales01` 的默认口令，或改用独立的生产初始化库。
2. 推送前确认 `.env`、`runtime/`、`mysql-data/` 仍被 `.gitignore` 排除（本轮 `git check-ignore` 已确认三者均被忽略，`git ls-files` 未列出这些路径）；当前 `.gitignore` 未包含 `uploads/`，如上传目录中存在业务图片且不希望入库，建议补充 `uploads/` 忽略规则后再提交。
