# Smart ERP（Petoi ERP 1:1 复刻版）前后端统一 REST API 契约文档

> 版本：v1.0.0  
> 后端技术栈：Java 17 + Spring Boot 3 + MyBatis-Plus + Flyway + MySQL 8  
> 适用范围：全部 **13 个业务页面**、**登录与 TOTP 两步验证（2FA）**、**Excel 导出**、**AI 智能助手会话与写操作确认卡片**

---

## 一、全局基础约定

### 1.1 Base URL 与通信协议
- Base URL：`/api/v1`（开发环境默认 `http://127.0.0.1:8080/api/v1`，前端 Vite 代理转发）
- Content-Type：默认 `application/json; charset=utf-8`；文件上传使用 `multipart/form-data`；Excel 导出返回二进制流 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`。

### 1.2 鉴权 Header 与数据范围隔离
- 除公开接口（`/auth/login`、`/auth/2fa/verify`、`/settings/public`）外，所有接口均需携带：
  `Authorization: Bearer <accessToken>`
- **RBAC 权限校验**：每个接口标注 `所需权限码`，后端通过 Spring Security + 自定义权限切面校验当前用户角色是否拥有该权限码；`admin`（超级管理员）自动放行所有权限码。
- **仓库数据范围隔离**：
  - `admin` 角色不受仓库限制，可读写全部仓库。
  - 非超级管理员仅可查询/操作 `sys_user_warehouses` 中已分配仓库的数据；若请求参数传入未授权的 `warehouseId`，返回 `40302`（无权访问目标仓库）。

### 1.3 统一响应结构
```json
{
  "code": 0,
  "message": "ok",
  "data": {}
}
```

### 1.4 统一分页与排序规范
- Query 参数：
  - `page`：页码，从 `1` 开始，默认 `1`
  - `pageSize`：每页条数，默认 `10`（库存流水默认 `20`），上限 `200`
  - `sortBy`：排序字段（可选），`sortOrder`：`asc | desc`（默认 `desc`）
- 分页响应 `data` 结构：
```json
{
  "list": [],
  "total": 56,
  "page": 1,
  "pageSize": 10
}
```

### 1.5 日期、数量与金额格式
- 日期时间：`yyyy-MM-dd HH:mm:ss`（时区 `Asia/Shanghai`，UTC+8），筛选日期范围使用 `startDate` / `endDate`（`yyyy-MM-dd`）。
- 数量（库存、采购/组装/销售/退货数量、BOM 用量）：保留 **3 位小数**，JSON 中使用 `number` 或字符串定点数（前端展示保留 3 位小数，组装所需数量按 BOM 用量**向上取整至 3 位小数**）。
- 金额（单价、小计、总金额）：人民币元（¥），保留 **2 位小数**。

### 1.6 全局错误码表
| code | HTTP Status | 含义 | 典型场景 |
|---:|---:|---|---|
| `0` | 200 | 成功 | 正常响应 |
| `40001` | 400 | 参数校验失败 | 必填字段缺失、格式错误、数量 ≤ 0 |
| `40101` | 401 | 未登录或 Token 过期 | 缺少 Bearer Token 或 JWT 失效 |
| `40102` | 401 | 用户名或密码错误 | 登录凭证不匹配 |
| `40103` | 401 | 账号已被禁用 | 用户状态为 `DISABLED` |
| `40104` | 401 | 2FA 动态码错误或临时令牌失效 | TOTP 6 位码校验失败 |
| `40301` | 403 | 无功能权限 | 缺少对应 RBAC 权限码 |
| `40302` | 403 | 无仓库数据权限 | 访问未分配给该用户的仓库 |
| `40401` | 404 | 资源不存在 | 单据/商品/仓库/会话 ID 不存在 |
| `40901` | 409 | 唯一键冲突 | SKU 已存在、用户名/角色编码/仓库名重复 |
| `40902` | 409 | 业务状态不允许该操作 | 非草稿采购单入库、非已发货销售单退货 |
| `40903` | 409 | 存在业务引用禁止修改/删除 | 删除有库存/单据的仓库、修改被引用商品类型、删除内置 admin 角色 |
| `40904` | 409 | 库存不足 | 组装零件可用库存不足、销售付款锁定或发货扣减库存不足 |
| `40905` | 409 | 超退校验失败 | 本次退货数量 + 历史已退数量 > 原销售单发货数量 |
| `42201` | 422 | AI 卡片参数未补全或状态不可执行 | 确认卡片缺少必填项或已执行 |
| `50301` | 503 | AI 服务未启用或上游网关异常 | 系统设置关闭 AI 开关、LLM_API_KEY 鉴权失败或超时 |
| `50000` | 500 | 服务器内部错误 | 未捕获异常 |

---

## 二、认证与 2FA 两步验证模块

### 2.1 获取站点公开品牌信息（登录页驱动）
- **`GET /api/v1/settings/public`**（公开，无需鉴权）
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "siteLogo": "",
    "siteFavicon": "",
    "siteName": "Smart ERP 智能仓储与进销存系统",
    "siteShortName": "Smart ERP",
    "companyName": "Petoi Smart Manufacturing Co., Ltd.",
    "contactEmail": "ops@smart-erp.local",
    "siteDescription": "面向多仓、BOM 生产组装与智能进销存的现代化企业 ERP 平台",
    "loginTitle": "智能 ERP 业务工作台",
    "loginFeatureTags": ["多仓实时库存", "BOM 原子组装", "AI 确认卡片", "TOTP 两步验证"],
    "loginDescription": "统一管理采购、生产组装、销售发货与退货入库，AI 助手辅助查询与确认制写入。",
    "copyright": "© 2026 Smart ERP. All rights reserved.",
    "aiEnabled": true
  }
}
```

### 2.2 账号密码登录（支持 2FA 二段挑战）
- **`POST /api/v1/auth/login`**（公开）
- **Body**：`{ "username": "admin", "password": "Admin@123456" }`
- **响应示例（未开启 2FA，直接签发 Token）**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "requires2fa": false,
    "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
    "expiresIn": 86400,
    "user": {
      "id": 1,
      "username": "admin",
      "displayName": "超级管理员",
      "roleCode": "admin",
      "roleName": "超级管理员",
      "totpEnabled": false,
      "warehouseIds": []
    }
  }
}
```
- **响应示例（已开启 2FA，返回临时令牌进入第 2 步）**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "requires2fa": true,
    "tempToken": "eyJhbGciOiJIUzI1NiJ9...",
    "expiresIn": 300
  }
}
```
- **错误场景**：`40102` 账号或密码错误；`40103` 账号禁用。

### 2.3 登录 2FA 动态码校验
- **`POST /api/v1/auth/2fa/verify`**（公开，需携带 `tempToken`）
- **Body**：`{ "tempToken": "...", "code": "123456" }`
- **响应**：同登录成功结构（返回正式 `accessToken` 与 `user`）。
- **规则**：RFC 6238 TOTP（6 位数字，30 秒步长，允许 ±1 时间窗口漂移）。

### 2.4 获取当前登录用户信息、菜单树与权限码
- **`GET /api/v1/auth/me`**（已登录即可）
- **响应 `data`**：
```json
{
  "user": {
    "id": 1,
    "username": "admin",
    "displayName": "超级管理员",
    "roleId": 1,
    "roleCode": "admin",
    "roleName": "超级管理员",
    "totpEnabled": false,
    "allWarehouses": true,
    "warehouses": [{ "id": 1, "name": "产线" }, { "id": 2, "name": "办公室" }]
  },
  "permissions": ["dashboard:view", "inventory:list", "inventory:export", "..."],
  "menus": [
    {
      "id": 1,
      "parentId": null,
      "type": 2,
      "name": "数据看板",
      "path": "/dashboard",
      "component": "views/Dashboard.vue",
      "permission": "dashboard:view",
      "icon": "Odometer",
      "sort": 1,
      "children": []
    }
  ],
  "aiEnabled": true
}
```

### 2.5 退出登录
- **`POST /api/v1/auth/logout`**（已登录即可）→ 返回 `{ "code": 0, "message": "ok", "data": null }`。

### 2.6 个人安全设置 — 2FA 两步验证管理
1. **查询 2FA 状态**：`GET /api/v1/auth/2fa/status` → `{ "totpEnabled": false }`
2. **生成专属 TOTP 密钥与二维码**：`POST /api/v1/auth/2fa/setup`
   - 响应：`{ "secret": "JBSWY3DPEHPK3PXP", "otpauthUrl": "otpauth://totp/SmartERP:admin?secret=...&issuer=SmartERP", "qrCodeDataUrl": "data:image/png;base64,..." }`
   - 规则：先写入 `totp_pending_secret`（AES-256-GCM 加密），未验证前不启用 2FA。
3. **验证 6 位动态码并开启 2FA**：`POST /api/v1/auth/2fa/enable`
   - Body：`{ "code": "654321" }`
   - 规则：校验通过后将 `totp_pending_secret` 转正写入 `totp_secret`，置 `totp_enabled = 1`。
4. **关闭本人 2FA**：`POST /api/v1/auth/2fa/disable`
   - Body：`{ "code": "654321" }`（校验当前动态码后关闭并清空密钥）。

---

## 三、页面 1：数据看板（`/dashboard`）

### 3.1 获取看板统计与近 7 天销售趋势
- **`GET /api/v1/dashboard/summary`**
- **所需权限码**：`dashboard:view`
- **数据范围**：按当前用户可访问仓库汇总（`admin` 汇总全仓）。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "todayDate": "2026-12-28",
    "todaySalesAmount": 3980.00,
    "todayOrderCount": 1,
    "lowStockProductCount": 4,
    "lowStockThreshold": 50,
    "totalProductCount": 11,
    "sevenDaysSalesTotal": 9960.00,
    "salesTrend": [
      { "date": "2026-12-22", "amount": 0.00, "orderCount": 0 },
      { "date": "2026-12-26", "amount": 5980.00, "orderCount": 1 },
      { "date": "2026-12-28", "amount": 3980.00, "orderCount": 1 }
    ]
  }
}
```
- **业务规则**：
  - `todaySalesAmount` / `salesTrend` 统计非 `CANCELLED` 状态的销售单金额（或已付款/已发货单据，前后端统一口径：`status IN ('PAID', 'SHIPPED')`，今日订单数统计当日创建的所有非取消订单）。
  - `lowStockProductCount` 统计当前用户可见仓库中 `(total_stock - locked_stock) <= inventory_warning_threshold` 的库存记录数。

---

## 四、页面 2：采购管理（`/purchase`）

### 4.1 采购单分页列表
- **`GET /api/v1/purchases`** | 权限：`purchase:list`
- **Query**：`orderNo`、`supplier`、`warehouseId`、`status`（`DRAFT | INBOUND | CANCELLED`）、`page`、`pageSize`
- **响应**：分页列表，每项含 `id, orderNo, supplier, warehouseId, warehouseName, totalAmount, status, remark, itemCount, createdByName, inboundAt, createdAt`。

### 4.2 采购单详情
- **`GET /api/v1/purchases/{id}`** | 权限：`purchase:list`
- **响应**：主表字段 + `items: [{ id, productId, sku, productName, unit, quantity, unitPrice, subtotal }]`。

### 4.3 新建采购单（草稿）
- **`POST /api/v1/purchases`** | 权限：`purchase:create`
- **Body**：
```json
{
  "warehouseId": 1,
  "supplier": "深圳微控舵机",
  "remark": "由新建组装单生成（P1S 金属舵机 ×200）",
  "items": [
    { "productId": 3, "quantity": 200.000, "unitPrice": 48.00 }
  ]
}
```
- **业务规则**：单号自动生成 `PO` + 时间戳（如 `PO20261228103015001`）；状态固定 `DRAFT`；**不修改库存、不写流水**；明细至少 1 行，后端重算每行 `subtotal` 与 `totalAmount`。

### 4.4 编辑采购单（仅草稿）
- **`PUT /api/v1/purchases/{id}`** | 权限：`purchase:edit`
- **Body**：同新建；非 `DRAFT` 状态返回 `40902`。

### 4.5 确认入库（原子事务）
- **`POST /api/v1/purchases/{id}/inbound`** | 权限：`purchase:inbound`
- **事务规则**：
  1. 校验单据为 `DRAFT` 且当前用户有权操作该仓库（否则 `40902` / `40302`）。
  2. 同一数据库事务内：按明细逐项 `UPSERT inventories` 增加 `total_stock`；写入 `inventory_logs`（`biz_type='PURCHASE'`, `change_qty=+quantity`, `ref_order_no=orderNo`, `remark='采购入库'`）；更新采购单 `status='INBOUND'`, `inbound_at=NOW()`。

### 4.6 取消采购单（仅草稿）
- **`POST /api/v1/purchases/{id}/cancel`** | 权限：`purchase:cancel`
- **规则**：仅 `DRAFT` 可取消（置 `status='CANCELLED'`, `cancelled_at=NOW()`），不影响库存。

---

## 五、页面 3 & 4：库存看板（`/inventory`）与库存流水（`/inventory/logs`）

### 5.1 实时库存分页列表与概览卡
- **`GET /api/v1/inventory`** | 权限：`inventory:list`
- **Query**：`warehouseId`、`keyword`（匹配商品名称或 SKU）、`page`（默认 1）、`pageSize`（默认 10）
- **响应 `data`**：
```json
{
  "list": [
    {
      "id": 1,
      "warehouseId": 1,
      "warehouseName": "产线",
      "productId": 1,
      "sku": "SHANGGAI",
      "productName": "上盖",
      "productType": "PART",
      "unit": "件",
      "totalStock": 2900.000,
      "lockedStock": 0.000,
      "availableStock": 2900.000,
      "isLowStock": false,
      "updatedAt": "2026-12-28 10:00:00"
    }
  ],
  "total": 11,
  "page": 1,
  "pageSize": 10,
  "summary": {
    "matchedCount": 11,
    "pageAvailableCount": 11,
    "pageLowStockCount": 4,
    "lowStockThreshold": 50
  }
}
```

### 5.2 导出实时库存 Excel（`.xlsx`）
- **`GET /api/v1/inventory/export`** | 权限：`inventory:export`
- **Query**：同 `GET /api/v1/inventory`（不分页，按筛选条件全量导出，受仓库数据范围约束）
- **响应 Header**：
  - `Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`
  - `Content-Disposition: attachment; filename*=UTF-8''inventory_YYYYMMDD_HHmmss.xlsx`
- **Excel 列定义**：`商品名称 | SKU | 商品类型 | 计量单位 | 仓库 | 总库存 | 锁定库存 | 可用库存 | 库存状态(正常/低库存) | 最后更新时间`。

### 5.3 库存流水列表（Append-Only Ledger）
- **`GET /api/v1/inventory/logs`** | 权限：`inventory:logs`
- **Query**：`warehouseId`、`keyword`（商品名/SKU）、`bizType`（`PURCHASE | ASSEMBLE | DISASSEMBLE | SALE | RETURN | TRANSFER`）、`page`（默认 1）、`pageSize`（默认 20）
- **响应 `data`**：
```json
{
  "list": [
    {
      "id": 6,
      "createdAt": "2026-12-26 16:00:00",
      "warehouseId": 1,
      "warehouseName": "产线",
      "productId": 8,
      "sku": "PTQSLA1",
      "productName": "高跨成品",
      "unit": "件",
      "changeQty": -10.000,
      "beforeStock": 111.000,
      "afterStock": 101.000,
      "bizType": "SALE",
      "refOrderNo": "SO202612260001",
      "remark": "销售出库",
      "operatorName": "张销售"
    }
  ],
  "total": 6,
  "page": 1,
  "pageSize": 20,
  "summary": {
    "totalRecords": 6,
    "pageInboundCount": 3,
    "pageOutboundCount": 3
  }
}
```

---

## 六、页面 5：生产组装（`/assembly`）

### 6.1 组装单分页列表
- **`GET /api/v1/assemble`** | 权限：`assemble:list`
- **Query**：`warehouseId`、`productName`、`orderNo`、`startDate`、`endDate`、`page`、`pageSize`
- **响应**：分页列表 + `summary: { totalCount, pageCompletedCount }`。每项含 `id, orderNo, warehouseId, warehouseName, finishedProductId, sku, productName, unit, quantity, status, remark, createdAt`。

### 6.2 组装 BOM 消耗预览（只读）
- **`POST /api/v1/assemble/preview`** | 权限：`assemble:create`（或 `assemble:list`）
- **Body**：`{ "warehouseId": 1, "finishedProductId": 8, "quantity": 10.000 }`
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "warehouseId": 1,
    "finishedProductId": 8,
    "finishedSku": "PTQSLA1",
    "finishedName": "高跨成品",
    "quantity": 10.000,
    "canAssemble": true,
    "parts": [
      {
        "partProductId": 1,
        "sku": "SHANGGAI",
        "name": "上盖",
        "unit": "件",
        "bomUnitQty": 1.000,
        "requiredQty": 10.000,
        "availableStock": 2900.000,
        "shortageQty": 0.000,
        "sufficient": true,
        "defaultSupplier": "东莞精密塑胶厂",
        "defaultPurchasePrice": 12.50
      }
    ]
  }
}
```
- **核心算法**：`requiredQty = ceil(bomUnitQty * quantity * 1000) / 1000`（向上取整至 3 位小数）；`availableStock = total_stock - locked_stock`；缺料时前端可直接使用 `shortageQty`、`defaultSupplier`、`defaultPurchasePrice` 一键调用 `POST /api/v1/purchases` 生成缺料采购单草稿。

### 6.3 执行生产组装（原子事务）
- **`POST /api/v1/assemble`** | 权限：`assemble:create`
- **Body**：`{ "warehouseId": 1, "finishedProductId": 8, "quantity": 10.000, "remark": "常规批次" }`
- **事务规则**：
  1. 校验成品存在且 `type='FINISHED'` 且已配置至少 1 条 BOM 行。
  2. 行级锁（`SELECT ... FOR UPDATE`）锁定该仓库所有涉及零件的 `inventories` 行，逐项校验 `available_stock >= requiredQty`，任一零件不足回滚并返回 `40904`。
  3. 扣减各零件 `total_stock`，增加成品 `total_stock`。
  4. 生成 `assembly_orders`（单号 `ASM` + 时间戳，状态 `COMPLETED`）及 `assembly_order_items` 快照。
  5. 写入所有零件扣减（`change_qty=-requiredQty`, `remark='组装扣减零件'`）及成品入库（`change_qty=+quantity`, `remark='组装成品入库'`）的 `ASSEMBLE` 流水。

---

## 七、页面 6：销售管理（`/sales`）

### 7.1 销售单分页列表
- **`GET /api/v1/sales`** | 权限：`sales:list`
- **Query**：`keyword`（商品名/客户名）、`sku`、`warehouseId`、`status`（`UNPAID | PAID | SHIPPED | CANCELLED`）、`startDate`、`endDate`、`page`、`pageSize`
- **响应**：分页列表，每项含 `id, orderNo, customerName, warehouseId, warehouseName, totalAmount, status, remark, paidAt, shippedAt, createdAt`。

### 7.2 销售单详情
- **`GET /api/v1/sales/{id}`** | 权限：`sales:list`
- **响应**：主表字段 + `items: [{ id, productId, sku, productName, productType, unit, quantity, unitPrice, subtotal, returnedQty, returnableQty }]`。

### 7.3 新建销售单（待付款，不锁库存）
- **`POST /api/v1/sales`** | 权限：`sales:create`
- **Body**：
```json
{
  "warehouseId": 1,
  "customerName": "杭州智造实验室",
  "remark": "常规订单",
  "items": [
    { "productId": 11, "quantity": 2.000, "unitPrice": 1990.00 }
  ]
}
```
- **规则**：单号 `SO` + 时间戳；状态 `UNPAID`；成品或零件均可；**不锁定库存**。

### 7.4 确认付款（锁定库存）
- **`POST /api/v1/sales/{id}/pay`** | 权限：`sales:pay`
- **事务规则**：仅 `UNPAID` 可付款；行锁校验各明细 `available_stock >= quantity`（不足返回 `40904`）；增加 `locked_stock += quantity`（`total_stock` 不变）；更新 `status='PAID'`, `paid_at=NOW()`。

### 7.5 确认发货（扣减总库存与锁定库存）
- **`POST /api/v1/sales/{id}/ship`** | 权限：`sales:ship`
- **事务规则**：仅 `PAID` 可发货；**只扣减订单商品自身库存，不展开 BOM**；同步扣减 `total_stock -= quantity` 与 `locked_stock -= quantity`；写入 `SALE` 负向流水（`remark='销售出库'`）；更新 `status='SHIPPED'`, `shipped_at=NOW()`。

### 7.6 取消销售单
- **`POST /api/v1/sales/{id}/cancel`** | 权限：`sales:cancel`
- **事务规则**：仅 `UNPAID` 或 `PAID` 可取消（`SHIPPED` 不可取消，返回 `40902`）；若原状态为 `PAID`，须在事务内释放 `locked_stock -= quantity`；置 `status='CANCELLED'`, `cancelled_at=NOW()`。

### 7.7 导出销售单 Excel（`.xlsx`）
- **`GET /api/v1/sales/export`** | 权限：`sales:export`
- **Query**：同 `GET /api/v1/sales`（按筛选与仓库范围全量导出）
- **响应 Header**：`Content-Disposition: attachment; filename*=UTF-8''sales_YYYYMMDD_HHmmss.xlsx`
- **Excel 列定义**：`销售单号 | 客户名称 | 仓库 | 订单金额(元) | 状态 | 商品明细摘要 | 付款时间 | 发货时间 | 创建时间 | 备注`。

---

## 八、页面 7：退货管理（`/returns`）

### 8.1 退货单分页列表
- **`GET /api/v1/returns`** | 权限：`return:list`
- **Query**：`orderNo`（`RET-...`）、`salesOrderNo`、`warehouseId`、`status`（`PENDING | COMPLETED`）、`page`、`pageSize`
- **响应**：分页列表，每项含 `id, orderNo, salesOrderId, salesOrderNo, warehouseId, warehouseName, totalQty, itemCount, status, remark, createdAt`。

### 8.2 查询可退货的已发货销售单列表（新建退货第一步）
- **`GET /api/v1/returns/eligible-sales`** | 权限：`return:create`
- **Query**：`keyword`（原销售单号或客户名）
- **响应**：仅返回当前用户可见仓库中 `status='SHIPPED'` 且仍有可退余量（`returnableQty > 0`）的销售单及其明细（含 `salesOrderItemId, productId, sku, productName, shippedQty, returnedQty, returnableQty`）。

### 8.3 新建退货单并直接完成入库（原子事务）
- **`POST /api/v1/returns`** | 权限：`return:create`
- **Body**：
```json
{
  "salesOrderId": 1,
  "remark": "客户外包装破损退回",
  "items": [
    { "salesOrderItemId": 1, "quantity": 2.000 }
  ]
}
```
- **事务规则**：
  1. 校验原销售单为 `SHIPPED`（否则 `40902`）。
  2. 锁定原销售单明细，汇总历史所有非取消退货单的已退数量，严格校验 `historicalReturned + quantity <= shippedQty`，超退返回 `40905`。
  3. 生成退货单（单号 `RET-` + 时间戳，状态 `COMPLETED`）与明细；直接增加对应仓库商品的 `total_stock += quantity`；写入 `RETURN` 正向流水（`remark='销售退货入库'`）；**不修改原销售单状态，不展开 BOM**。

---

## 九、页面 8：商品管理（`/products`）

### 9.1 商品分页列表
- **`GET /api/v1/products`** | 权限：`product:list`
- **Query**：`keyword`（名称/SKU）、`type`（`PART | FINISHED`）、`page`、`pageSize`
- **响应**：分页列表 + `summary: { totalCount, pagePartCount, pageFinishedCount }`。每项含 `id, sku, name, type, unit, imageUrl, defaultSupplier, defaultPurchasePrice, bomPartCount, isReferenced, createdAt`（`bomPartCount` 严格取自 `product_boms` 实际行数）。

### 9.2 新增商品
- **`POST /api/v1/products`** | 权限：`product:add`
- **Body**：`{ sku, name, type, unit, imageUrl?, defaultSupplier?, defaultPurchasePrice? }`
- **规则**：`sku` 全局唯一（≤64，冲突返 `40901`）；`type` 仅 `PART | FINISHED`。

### 9.3 编辑商品
- **`PUT /api/v1/products/{id}`** | 权限：`product:edit`
- **Body**：`{ name, type, unit, imageUrl?, defaultSupplier?, defaultPurchasePrice? }`
- **规则**：**禁止修改 `sku`**（忽略或报错）；若商品已被 BOM、库存、采购/组装/销售/退货单任一引用（`isReferenced=true`），**禁止修改 `type`**（返回 `40903`）。

### 9.4 删除商品
- **`DELETE /api/v1/products/{id}`** | 权限：`product:remove`
- **规则**：被任意库存、BOM 零件或业务单据引用时禁止删除（`40903`）。

### 9.5 产品图片上传
- **`POST /api/v1/files/upload`** | 权限：已登录（用于商品图、Logo、Favicon）
- **Form-Data**：`file`（PNG/JPG/GIF/WEBP/ICO，≤2MB），`bizType`（`product | site`）
- **响应**：`{ "url": "/uploads/product/20261228_xxx.png" }`。

### 9.6 获取/保存成品 BOM 配置（事务整体替换）
- **`GET /api/v1/products/{id}/bom`** | 权限：`product:bom`（或 `product:list`）
  - 响应：`{ finishedProduct: {...}, items: [{ id, partProductId, sku, name, unit, quantity }] }`。
- **`PUT /api/v1/products/{id}/bom`** | 权限：`product:bom`
  - Body：`{ "items": [{ "partProductId": 1, "quantity": 1.000 }, { "partProductId": 3, "quantity": 4.000 }] }`
  - **事务规则**：仅 `FINISHED` 商品可配置；`partProductId` 必须为 `PART` 类型且不可重复、`quantity > 0`；在同一事务内删除该成品旧 BOM 行并批量写入新 BOM 行，保证列表 `bomPartCount` 与实际明细绝对一致。

---

## 十、页面 9：仓库管理（`/warehouses`）

- **`GET /api/v1/warehouses`** | 权限：`warehouse:list`
  - Query：`keyword`（名称或地址）、`page`、`pageSize`
  - 响应：分页列表（含 `inStockSkuCount` 在库品类数）+ `summary: { totalWarehouses, pageInStockSkuCount }`。
- **`GET /api/v1/warehouses/options`** | 已登录即可（按当前用户仓库数据范围返回下拉选项 `[{ id, name }]`）。
- **`POST /api/v1/warehouses`** | 权限：`warehouse:add` | Body：`{ "name": "上海主仓", "address": "上海市浦东新区" }`（name ≤80 唯一，address ≤255）。
- **`PUT /api/v1/warehouses/{id}`** | 权限：`warehouse:edit` | Body：同新增。
- **`DELETE /api/v1/warehouses/{id}`** | 权限：`warehouse:remove`
  - **删除保护**：若 `inventories`、`inventory_logs`、`purchase_orders`、`assembly_orders`、`sales_orders`、`return_orders` 存在任意引用，禁止物理删除并返回 `40903`。

---

## 十一、页面 10 ~ 13：系统管理（用户 / 角色 / 菜单 / 系统设置）

### 11.1 用户管理（`/system/users`）
- **`GET /api/v1/system/users`** | 权限：`system:user:list` | Query：`username, displayName, roleId, status, page, pageSize`
- **`POST /api/v1/system/users`** | 权限：`system:user:add` | Body：`{ username, password(>=6位), displayName, status, roleId, warehouseIds: [] }`
- **`PUT /api/v1/system/users/{id}`** | 权限：`system:user:edit` | Body：`{ displayName, status }`（用户名不可改）
- **`PUT /api/v1/system/users/{id}/assign`** | 权限：`system:user:assign` | Body：`{ roleId, warehouseIds: [1] }`
- **`POST /api/v1/system/users/{id}/reset-password`** | 权限：`system:user:reset-password` | Body：`{ "newPassword": "..." }`（≥6 位，BCrypt 加密）
- **`POST /api/v1/system/users/{id}/disable-2fa`** | 权限：`system:user:2fa`（管理员强制取消指定用户 2FA）
- **`DELETE /api/v1/system/users/{id}`** | 权限：`system:user:remove`（禁止删除自身及唯一内置 `admin` 账号）

### 11.2 角色管理（`/system/roles`）
- **`GET /api/v1/system/roles`** | 权限：`system:role:list` | Query：`name, code, page, pageSize`（返回每角色 `userCount` 与 `isBuiltin`）
- **`POST /api/v1/system/roles`** | 权限：`system:role:add` | Body：`{ name, code, description }`
- **`PUT /api/v1/system/roles/{id}`** | 权限：`system:role:edit` | Body：`{ name, code, description }`（内置 `admin` 编码不可改）
- **`GET /api/v1/system/roles/{id}/menus`** | 权限：`system:role:assign` → 返回该角色已分配的 `menuIds: number[]`
- **`PUT /api/v1/system/roles/{id}/menus`** | 权限：`system:role:assign` | Body：`{ "menuIds": [1, 2, 21, ...] }`（事务全量替换 `sys_role_menus`）
- **`DELETE /api/v1/system/roles/{id}`** | 权限：`system:role:remove`（`isBuiltin=true` 或已关联用户返回 `40903`）

### 11.3 菜单管理（`/system/menus`）
- **`GET /api/v1/system/menus`** | 权限：`system:menu:list` | Query：`name` → 返回完整树形结构（不分页）
- **`POST /api/v1/system/menus`** | 权限：`system:menu:add`
  - Body：`{ parentId, type(1|2|3), name, path?, component?, permission?, icon?, sort }`
  - 校验规则：`type=2` 必填 `path` 与 `component`；`type=3` 必填 `permission`。
- **`PUT /api/v1/system/menus/{id}`** | 权限：`system:menu:edit`
- **`DELETE /api/v1/system/menus/{id}`** | 权限：`system:menu:remove`（存在子菜单时级联或提示先删子节点，按约定阻止删除并返 `40903`）

### 11.4 系统设置（`/system/settings`）
- **`GET /api/v1/system/settings`** | 权限：`system:setting:view`
  - 响应包含 `site`、`ai`、`params` 三组对象；其中 `ai.apiKeyMasked` 仅返回掩码（如 `sk-****89ab` 或空），`ai.apiKeyConfigured` 为布尔值，`ai.apiKeySource` 为 `database | env | none`，**永不回传明文 Key**。
- **`PUT /api/v1/system/settings/site`** | 权限：`system:setting:edit` | Body：Tab 1 站点信息全部字段。
- **`PUT /api/v1/system/settings/ai`** | 权限：`system:setting:edit`
  - Body：`{ aiEnabled, aiProtocol("chat_completions"|"responses"), aiBaseUrl, aiModel, aiTimeoutMs, apiKey?, clearApiKey?: boolean }`
  - 安全规则：`apiKey` 留空且 `clearApiKey=false` 时保持原密文不变；有值时以 **AES-256-GCM** 加密落库；`clearApiKey=true` 时清空数据库 Key（自动回退环境变量 `LLM_API_KEY`）。
- **`POST /api/v1/system/settings/ai/models`** | 权限：`system:setting:edit`
  - Body：`{ aiBaseUrl, apiKey? }`（若 `apiKey` 留空则使用当前生效 Key），代理请求上游 `GET {baseUrl}/models` 返回模型 ID 列表供前端下拉选择。
- **`PUT /api/v1/system/settings/params`** | 权限：`system:setting:edit`
  - Body：`{ "inventoryWarningThreshold": 50 }`（正整数，保存后立即联动数据看板与库存看板预警统计）。

---

## 十二、AI 智能助手会话与写操作确认卡片模块（`/ai` & 全站右下角抽屉）

> 前置条件：若系统设置 `ai_enabled = false`，所有 `/api/v1/ai/**` 接口统一返回 `50301`（AI 智能助手未启用）。

### 12.1 会话管理（按登录账号隔离）
1. **历史会话列表**：`GET /api/v1/ai/sessions?keyword=`
   - 响应按 `lastMessageAt DESC` 排序，含 `id, title, group("TODAY"|"LAST_7_DAYS"|"EARLIER"), lastMessageAt, createdAt`。
2. **新建会话**：`POST /api/v1/ai/sessions` | Body：`{ "title": "新对话" }`（选填）
3. **重命名会话**：`PATCH /api/v1/ai/sessions/{sessionId}` | Body：`{ "title": "采购与组装核对" }`
4. **删除会话**：`DELETE /api/v1/ai/sessions/{sessionId}`（级联删除消息与卡片）
5. **获取会话消息流（含卡片）**：`GET /api/v1/ai/sessions/{sessionId}/messages`
   - 每条 `ASSISTANT` 消息附带 `actionCards: AiActionCard[]`。

### 12.2 发送对话消息（查询直出 / 写入生成确认卡片）
- **`POST /api/v1/ai/sessions/{sessionId}/chat`**
- **Body**：`{ "content": "帮我把产线的高跨成品组装 5 台" }`（校验长度 `1..30000` 字符）
- **执行机制**：
  - **只读查询工具**（查库存、查商品、查单据、查 BOM）：后端直接执行工具（严格遵循当前用户的 RBAC 权限与仓库范围），将结果交由 LLM 组织为 Markdown / 表格返回。
  - **写操作意图**（创建采购单、执行组装、新增商品含批量与 BOM、创建销售单、创建退货单）：**绝不直接落库**，而是落库一条或多条 `ai_action_cards`（`status='PENDING'`），在响应中随 `assistantMessage` 一并返回。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "userMessage": { "id": 101, "role": "USER", "content": "帮我把产线的高跨成品组装 5 台", "createdAt": "2026-12-28 22:00:00" },
    "assistantMessage": {
      "id": 102,
      "role": "ASSISTANT",
      "content": "已生成 1 张待确认卡片，请核对仓库、成品与数量后点击「确认执行」。",
      "createdAt": "2026-12-28 22:00:02",
      "actionCards": [
        {
          "id": 501,
          "actionType": "EXECUTE_ASSEMBLY",
          "title": "执行组装",
          "summary": "在【产线】组装【高跨成品 (PTQSLA1)】× 5.000 件",
          "status": "PENDING",
          "payload": {
            "warehouseId": 1,
            "warehouseName": "产线",
            "finishedProductId": 8,
            "finishedSku": "PTQSLA1",
            "finishedName": "高跨成品",
            "quantity": 5.000,
            "remark": ""
          },
          "missingFields": [],
          "resultMessage": null,
          "resultRefNo": null
        }
      ]
    }
  }
}
```

### 12.3 确认卡片数据结构与 5 类写操作 `payload` 约定
- 卡片状态枚举：`PENDING`（待确认） / `EXECUTED`（已执行） / `NEEDS_REVIEW`（待核实，如部分冲突或超时需去业务页核对） / `CANCELLED`（已取消）。
- `missingFields` 数组项结构（驱动前端卡片内渲染行内补全控件）：
  `{ "field": "warehouseId", "label": "选择仓库", "inputType": "warehouse_select | product_select | part_select | text | number", "required": true, "hint": "未找到匹配商品，请从现有商品中选择" }`
- 各 `actionType` 对应的 `payload` 结构：
  1. `CREATE_PURCHASE`：`{ warehouseId, supplier, remark?, items: [{ productId, quantity, unitPrice }] }`
  2. `EXECUTE_ASSEMBLY`：`{ warehouseId, finishedProductId, quantity, remark? }`
  3. `CREATE_PRODUCT`：`{ sku, name, type("PART"|"FINISHED"), unit, defaultSupplier?, defaultPurchasePrice?, bomItems?: [{ partProductId, quantity }] }`
  4. `CREATE_SALES`：`{ warehouseId, customerName, remark?, items: [{ productId, quantity, unitPrice }] }`
  5. `CREATE_RETURN`：`{ salesOrderId, remark?, items: [{ salesOrderItemId, quantity }] }`

### 12.4 更新卡片补全参数（行内编辑自动保存）
- **`PATCH /api/v1/ai/cards/{cardId}`**
- **Body**：`{ "payload": { ... } }`
- **规则**：仅 `PENDING` 状态可编辑；后端重新校验必填项并返回最新 `missingFields`。

### 12.5 单张卡片确认执行
- **`POST /api/v1/ai/cards/{cardId}/confirm`**
- **Body**（可选，支持提交时携带最终补全后的 payload）：`{ "payload": { ... } }`
- **规则**：
  - 校验状态必须为 `PENDING`（防止重复提交），校验当前用户具备该写操作对应的业务权限码与仓库范围。
  - 若必填项仍缺失返回 `42201`。
  - 复用对应业务 Service 的事务逻辑真正落库；成功则置 `status='EXECUTED'`, `resultRefNo=单号/SKU`, `resultMessage='组装完成，单号 ASM...' / '商品「X」已创建'`；若遇唯一键冲突（如 SKU 已存在）或不确定异常，置 `status='NEEDS_REVIEW'` 并写入提示文案（如「执行结果待核实，请先到业务页面核对，勿重复提交。SKU『PTARS』已存在」）。

### 12.6 一键确认全部（批量执行同消息下所有待确认卡片）
- **`POST /api/v1/ai/messages/{messageId}/confirm-all`**
- **Body**（可选）：`{ "cardOverrides": { "501": { ... }, "502": { ... } } }`
- **规则**：逐张独立事务执行（单张失败不影响其余卡片），返回每张卡片的最新状态与汇总统计 `{ total, executed, needsReview, skipped, cards: [...] }`。

### 12.7 取消待确认卡片
- **`POST /api/v1/ai/cards/{cardId}/cancel`** → 置 `status='CANCELLED'`，不产生任何业务数据写入。

---

## 十三、完整 RBAC 权限码总表（50 个节点 / 46 个权限码）

| 模块 | 页面路由 | 页面权限码 | 按钮权限码 |
|---|---|---|---|
| 数据看板 | `/dashboard` | `dashboard:view` | — |
| 库存看板 | `/inventory` | `inventory:list` | `inventory:export` |
| 库存流水 | `/inventory/logs` | `inventory:logs` | — |
| 生产组装 | `/assembly` | `assemble:list` | `assemble:create` |
| 采购管理 | `/purchase` | `purchase:list` | `purchase:create`, `purchase:edit`, `purchase:cancel`, `purchase:inbound` |
| 销售管理 | `/sales` | `sales:list` | `sales:create`, `sales:pay`, `sales:ship`, `sales:cancel`, `sales:export` |
| 退货管理 | `/returns` | `return:list` | `return:create` |
| 用户管理 | `/system/users` | `system:user:list` | `system:user:add`, `system:user:edit`, `system:user:remove`, `system:user:reset-password`, `system:user:assign`, `system:user:2fa` |
| 角色管理 | `/system/roles` | `system:role:list` | `system:role:add`, `system:role:edit`, `system:role:remove`, `system:role:assign` |
| 菜单管理 | `/system/menus` | `system:menu:list` | `system:menu:add`, `system:menu:edit`, `system:menu:remove` |
| 系统设置 | `/system/settings` | `system:setting:view` | `system:setting:edit` |
| 商品管理 | `/products` | `product:list` | `product:add`, `product:edit`, `product:remove`, `product:bom` |
| 仓库管理 | `/warehouses` | `warehouse:list` | `warehouse:add`, `warehouse:edit`, `warehouse:remove` |

---

## 十四、默认联调账号与本地环境说明

- **默认联调账号（种子数据预置，BCrypt `$2a$10$`）**：
  - 超级管理员：`admin` / `Admin@123456`（全部权限 + 全部仓库）
  - 仓库管理员：`zq` / `Warehouse@123`（产线仓库）
  - 销售员：`sales01` / `Sales@123`（产线 + 办公室仓库）
- **Windows 本机开发环境（`F:\ERP`）**：
  - 本机 `G:\devenv` 已配备 JDK 17、MySQL 8 与 Redis，运行 `scripts\env.cmd` 可切换至 JDK 17 并加载 MySQL 8 / Maven 环境变量，运行 `scripts\init-mysql.ps1` 可一键初始化数据库。
