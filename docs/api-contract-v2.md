# Smart ERP（V2 企业级增强版）增量 REST API 契约文档

> 版本：v2.0.0（基于 `api-contract.md` v1.0.0 增量演进，**100% 向后兼容 V1 全部 56 个接口**）  
> 数据库迁移：`V3__erp_v2_enhancements.sql` + `V4__erp_v2_seed.sql`  
> 后端技术栈：Java 17 + Spring Boot 3 + MyBatis-Plus + Flyway + MySQL 8 + EasyExcel

---

## 一、全局继承与 V2 新增约定

1. **基础路径与统一结构**：沿用 V1 的 `/api/v1` 前缀、`Authorization: Bearer <accessToken>` 鉴权、统一响应 `{ "code": 0, "message": "ok", "data": {} }` 及分页结构 `{ "list": [], "total": 0, "page": 1, "pageSize": 10 }`。
2. **仓库数据权限隔离**：
   - `admin` 角色不受仓库限制。
   - 非超管用户在 **仓库调拨** 中必须同时拥有 `fromWarehouseId` 与 `toWarehouseId` 权限（否则返回 `40302`）；在 **盘点/拆卸/采购退货** 中必须拥有对应 `warehouseId` 权限。
3. **V2 新增错误码（与 V1 零冲突）**：

| code | HTTP Status | 含义 | 典型场景 |
|---:|---:|---|---|
| `40002` | 400 | 原密码错误或新密码不合规 | 个人改密原密码不匹配、新密码 < 6 位 |
| `40003` | 400 | Excel 导入校验失败 | 模板列头错误、SKU 重复、类型非法（`data.errors` 返回行号与原因） |
| `40906` | 409 | 调拨源仓与目标仓相同 | `fromWarehouseId === toWarehouseId` |
| `40907` | 409 | 盘点后总库存低于锁定库存 | 审核盘点过账时 `actualQty < lockedStock` |
| `40908` | 409 | 采购退货状态不符或超退 | 原采购单非 `INBOUND`，或本次+历史已退 > 原采购入库量 |
| `40909` | 409 | 收付款超额 | 本次核销金额 > `totalAmount - paidAmount` |
| `40910` | 409 | 档案存在业务引用禁止删除 | 删除有未取消采购单的供应商、有未取消销售单的客户、有商品或子类的分类 |

---

## 二、仓储与生产闭环模块（12 个接口）

### 2.1 仓库调拨（`/transfers`）

1. **`GET /api/v1/transfers`**（权限：`transfer:list`）
   - Query：`page`, `pageSize`, `transferNo?`, `fromWarehouseId?`, `toWarehouseId?`, `status?` (`DRAFT|COMPLETED|CANCELLED`), `startDate?`, `endDate?`
   - 响应：分页列表，每项含 `id, transferNo, fromWarehouseId, fromWarehouseName, toWarehouseId, toWarehouseName, status, itemCount, totalQty, remark, operatorName, confirmedAt, createdAt`。
2. **`GET /api/v1/transfers/{id}`**（权限：`transfer:list`）
   - 响应：调拨单主信息 + `items: [{ id, productId, sku, productName, unit, qty, availableStock }]`。
3. **`POST /api/v1/transfers`**（权限：`transfer:create`）
   - Body：
   ```json
   {
     "fromWarehouseId": 1,
     "toWarehouseId": 2,
     "remark": "产线调拨样机至深圳办公室",
     "items": [{ "productId": 8, "qty": 10.000 }]
   }
   ```
   - 规则：校验 `fromWarehouseId !== toWarehouseId`（否则 `40906`），校验双仓权限，生成 `TRF+时间戳` 草稿单（不改库存）。
4. **`POST /api/v1/transfers/{id}/confirm`**（权限：`transfer:confirm`）
   - 原子事务规则：仅 `DRAFT` 可确认；按 `(warehouse_id, product_id)` 升序加行锁（防死锁），校验源仓 `available_stock >= qty`（否则 `40904`），扣减源仓 `total_stock`、增加目标仓 `total_stock`（无记录自动 upsert），写入源仓 `-qty` 与目标仓 `+qty` 两条 `TRANSFER` 库存流水，若源仓低于安全阈值则生成低库存通知。
5. **`POST /api/v1/transfers/{id}/cancel`**（权限：`transfer:cancel`）
   - 规则：仅 `DRAFT` 状态可取消，置为 `CANCELLED`。

### 2.2 库存盘点与损溢调整（`/stocktakes`）

6. **`GET /api/v1/stocktakes`**（权限：`stocktake:list`）
   - Query：`page`, `pageSize`, `stocktakeNo?`, `warehouseId?`, `status?` (`DRAFT|AUDITED|CANCELLED`), `startDate?`, `endDate?`
7. **`GET /api/v1/stocktakes/{id}`**（权限：`stocktake:list`）
   - 响应：主信息 + `items: [{ id, productId, sku, productName, unit, bookQty, actualQty, diffQty, lockedStock }]`。
8. **`GET /api/v1/stocktakes/warehouse-items`**（权限：`stocktake:create`）
   - Query：`warehouseId`（必填）
   - 作用：一键载入该仓在库商品及当前账面 `totalStock`、`lockedStock`，供新建盘点单快速填充。
9. **`POST /api/v1/stocktakes`**（权限：`stocktake:create`）
   - Body：
   ```json
   {
     "warehouseId": 1,
     "remark": "2026年12月月末盘点",
     "items": [
       { "productId": 1, "actualQty": 495.000 },
       { "productId": 2, "actualQty": 302.000 }
     ]
   }
   ```
   - 规则：后端读取当前 `bookQty = total_stock`，自动计算 `diffQty = actualQty - bookQty`，生成 `STK+时间戳` 草稿单。
10. **`POST /api/v1/stocktakes/{id}/audit`**（权限：`stocktake:audit`）
    - 原子事务规则：仅 `DRAFT` 可审核；行锁校验每条明细 `actualQty >= locked_stock`（否则 `40907`）；对 `diffQty != 0` 的商品按 `diffQty` 调整 `total_stock`，写入 `ADJUST` 库存流水；更新 `status='AUDITED'`, `audited_by`, `audited_at`。
11. **`POST /api/v1/stocktakes/{id}/cancel`**（权限：`stocktake:cancel`）
    - 规则：仅 `DRAFT` 可取消。

### 2.3 生产拆卸（`/disassembly`）

12. **`GET /api/v1/disassembly`**（权限：`disassemble:list`）
    - Query：`page`, `pageSize`, `orderNo?`, `warehouseId?`, `finishedProductId?`, `startDate?`, `endDate?`
13. **`POST /api/v1/disassembly/preview`**（权限：`disassemble:create`）
    - Body：`{ "warehouseId": 1, "finishedProductId": 8, "qty": 5.000 }`
    - 响应：成品当前 `availableStock` 是否充足 + 展开 BOM 预计退回零件列表 `parts: [{ partProductId, sku, name, unit, bomQty, returnQty }]`。
14. **`POST /api/v1/disassembly`**（权限：`disassemble:create`）
    - Body：`{ "warehouseId": 1, "finishedProductId": 8, "qty": 5.000, "remark": "拆解返工" }`
    - 原子事务规则：行锁校验成品 `available_stock >= qty`（否则 `40904`），扣减成品 `total_stock`（写负向 `DISASSEMBLE` 流水），按 BOM 逐项增加零件 `total_stock`（写正向 `DISASSEMBLE` 流水），生成 `DSM+时间戳` `COMPLETED` 拆卸单。

---

## 三、往来档案与商品主数据增强（15 个接口）

### 3.1 供应商管理（`/suppliers`）

15. **`GET /api/v1/suppliers`**（权限：`supplier:list`）
    - Query：`page`, `pageSize`, `keyword?`（编码/名称/联系人/电话）, `status?` (`1|0`)
16. **`GET /api/v1/suppliers/options`**（已登录即可，用于采购单下拉）
    - 返回启用状态的精简列表 `[{ id, code, name, paymentTerms }]`。
17. **`POST /api/v1/suppliers`**（权限：`supplier:add`）
    - Body：`{ "code": "SUP-006", "name": "深圳传感科技", "contactName": "吴工", "phone": "138...", "email": "...", "address": "...", "paymentTerms": "月结30天", "status": 1, "remark": "" }`
18. **`PUT /api/v1/suppliers/{id}`**（权限：`supplier:edit`）
19. **`DELETE /api/v1/suppliers/{id}`**（权限：`supplier:remove`）
    - 规则：存在 `status != 'CANCELLED'` 的采购单引用时返回 `40910`。

### 3.2 客户管理（`/customers`）

20. **`GET /api/v1/customers`**（权限：`customer:list`）
    - Query：`page`, `pageSize`, `keyword?`, `level?` (`NORMAL|VIP|WHOLESALE`), `status?`
21. **`GET /api/v1/customers/options`**（已登录即可，用于销售单/项目立项下拉）
    - 返回启用状态的精简列表 `[{ id, code, name, level, shippingAddress }]`。
22. **`POST /api/v1/customers`**（权限：`customer:add`）
23. **`PUT /api/v1/customers/{id}`**（权限：`customer:edit`）
24. **`DELETE /api/v1/customers/{id}`**（权限：`customer:remove`）
    - 规则：存在 `status != 'CANCELLED'` 的销售单引用时返回 `40910`。

### 3.3 商品分类与商品批量导入/导出

25. **`GET /api/v1/product-categories/tree`**（权限：`product:list`）
    - 响应：树形结构 `[{ id, parentId, name, sortOrder, productCount, children: [...] }]`。
26. **`POST /api/v1/product-categories`**（权限：`product:category`）
    - Body：`{ "parentId": null, "name": "机械结构件", "sortOrder": 10 }`
27. **`PUT /api/v1/product-categories/{id}`**（权限：`product:category`）
28. **`DELETE /api/v1/product-categories/{id}`**（权限：`product:category`）
    - 规则：存在子分类或已被商品引用时返回 `40910`。
29. **`GET /api/v1/products/import-template`**（权限：`product:import`）
    - 响应：EasyExcel 二进制模板流 `products-import-template.xlsx`（列：SKU、商品名称、类型 PART/FINISHED、单位、分类名称、默认供应商、默认采购价、单品安全库存阈值）。
30. **`POST /api/v1/products/import`**（权限：`product:import`，`multipart/form-data`，字段 `file`）
    - 响应：`{ "totalRows": 20, "successCount": 20, "failedCount": 0, "errors": [] }`；整批事务校验失败时返回 `40003` 并附 `errors: [{ row, sku, reason }]`。
31. **`GET /api/v1/products/export`**（权限：`product:export`）
    - Query：沿用 `GET /api/v1/products` 筛选参数（新增 `categoryId?`），返回 Excel 流。

### 3.4 V1 已有接口向后兼容增强字段说明
- **商品模块（`/products`）**：列表查询新增可选 Query `categoryId?`；详情/新增/编辑请求与响应体新增可选字段 `categoryId`、`categoryName`、`lowStockThreshold`（为 `null` 时后端回退全局参数 `inventory_warning_threshold`，默认 `50`）。
- **采购模块（`/purchases`）**：新建/编辑/详情新增可选字段 `supplierId`；若传入 `supplierId` 且未传 `supplier`，后端自动填充供应商档案名称。
- **销售模块（`/sales`）**：新建/详情新增可选字段 `customerId`；**确认发货 `POST /api/v1/sales/{id}/ship`** 支持可选 Body `{ "carrier": "顺丰速运", "trackingNo": "SF1029384756001" }`，并在销售单列表/详情返回 `carrier`、`trackingNo`。

---

## 四、采购退货模块（3 个接口）

32. **`GET /api/v1/purchase-returns`**（权限：`purchase-return:list`）
    - Query：`page`, `pageSize`, `returnNo?`, `purchaseOrderNo?`, `warehouseId?`, `supplierName?`, `startDate?`, `endDate?`
33. **`GET /api/v1/purchase-returns/returnable/{purchaseOrderId}`**（权限：`purchase-return:create`）
    - 响应：原采购单信息 + 各明细 `{ productId, sku, name, inboundQty, returnedQty, remainingQty, unitPrice, currentAvailableStock }`。
34. **`POST /api/v1/purchase-returns`**（权限：`purchase-return:create`）
    - Body：
    ```json
    {
      "purchaseOrderId": 1,
      "remark": "抽检发现5件上盖划痕退回供应商",
      "items": [{ "productId": 1, "qty": 5.000 }]
    }
    ```
    - 原子事务规则：
      1. 校验原采购单状态必须为 `INBOUND`，累计退货量不得超过原入库量（否则 `40908`）。
      2. 行锁校验该仓库 `available_stock >= qty`（否则 `40904`），扣减 `total_stock` 并写入负向 `PURCHASE_RETURN` 库存流水。
      3. 同步冲减对应 `finance_bills`（`PAYABLE`）的 `total_amount`（不低于 `0`），并自动重算账单 `status`（`UNPAID/PARTIAL/PAID`）。

---

## 五、简易财务对账（AR/AP）与经营报表（9 个接口）

### 5.1 应收应付管理（`/finance/receivables` & `/finance/payables`）

35. **`GET /api/v1/finance/bills`**（权限：`finance:ar:list` 或 `finance:ap:list`，按 `billType` 校验）
    - Query：`billType`（必填 `RECEIVABLE|PAYABLE`）, `status?` (`UNPAID|PARTIAL|PAID`), `counterpartyName?`, `refOrderNo?`, `overdueOnly?` (`true|false`), `startDate?`, `endDate?`, `page`, `pageSize`
    - 响应：分页列表 + 汇总头 `summary: { totalAmount, paidAmount, unpaidAmount, overdueCount }`。
36. **`GET /api/v1/finance/bills/{id}`**（权限同上）
    - 响应：账单详情 + `payments: [{ id, amount, paymentMethod, paidAt, remark, operatorName }]`。
37. **`POST /api/v1/finance/bills/{id}/payments`**（权限：`finance:ar:pay` 或 `finance:ap:pay`）
    - Body：
    ```json
    {
      "amount": 17500.00,
      "paymentMethod": "BANK",
      "paidAt": "2026-12-28 16:00:00",
      "remark": "公户转账尾款，回单号 2026122801"
    }
    ```
    - 规则：行锁校验 `amount > 0` 且 `paid_amount + amount <= total_amount`（否则 `40909`）；插入 `finance_payments`，累加 `paid_amount` 并自动更新 `status`（相等置 `PAID`，否则 `PARTIAL`）。
38. **`GET /api/v1/finance/bills/export`**（权限：`finance:ar:list` 或 `finance:ap:list`）
    - Query 同列表接口，返回对账单 Excel 流。
    - **自动联动规则**：采购确认入库（`POST /api/v1/purchases/{id}/inbound`）在同一事务内自动创建/更新 `PAYABLE` 账单；销售确认付款或发货（`/pay`、`/ship`）在同一事务内自动创建/更新 `RECEIVABLE` 账单。

### 5.2 经营与毛利报表（`/reports`）与看板增强

39. **`GET /api/v1/reports/inventory-summary`**（权限：`report:view`）
    - Query：`month`（`yyyy-MM`，默认当月）, `warehouseId?`, `categoryId?`, `keyword?`
    - 响应：按商品汇总 `[{ productId, sku, name, unit, openingQty, inboundQty, outboundQty, closingQty }]`（基于 `inventory_logs` 精确反推期初/期末）。
40. **`GET /api/v1/reports/gross-profit`**（权限：`report:view`）
    - Query：`dimension`（`PRODUCT|CUSTOMER|MONTH`，默认 `PRODUCT`）, `startDate`, `endDate`, `warehouseId?`
    - 响应：`{ summary: { salesAmount, estCostAmount, grossProfit, grossMarginPct }, list: [...], trend: [{ month, salesAmount, estCostAmount, grossProfit }] }`（参考成本优先取 `products.default_purchase_price` 或成品 BOM 零件成本合计）。
41. **`GET /api/v1/reports/export`**（权限：`report:export`）
    - Query：`reportType`（`INVENTORY_SUMMARY|GROSS_PROFIT`）+ 对应筛选条件，返回 Excel 流。
42. **`GET /api/v1/dashboard/v2-overview`**（权限：`dashboard:view`，同时 V1 `GET /api/v1/dashboard/summary` 保持兼容并可选追加以下字段）
    - 响应：
    ```json
    {
      "code": 0,
      "message": "ok",
      "data": {
        "monthSalesAmount": 9960.00,
        "monthEstGrossProfit": 4120.00,
        "monthGrossMarginPct": 41.37,
        "todoCounts": {
          "draftPurchases": 1,
          "pendingShipSales": 1,
          "unpaidReceivables": 1,
          "unpaidPayables": 2
        },
        "topSellingProducts": [
          { "productId": 11, "sku": "FIN-DOG-A01", "name": "Bittle 机器狗整机", "salesQty": 5.000, "salesAmount": 9960.00 }
        ],
        "lowStockItems": [
          { "warehouseId": 1, "warehouseName": "产线", "productId": 5, "sku": "BAT-LI2S", "name": "2S 锂电池组", "availableStock": 32.000, "threshold": 40.000 }
        ]
      }
    }
    ```

---

## 六、个人改密、操作审计日志与站内消息通知（6 个接口）

43. **`POST /api/v1/auth/change-password`**（已登录用户均可调用）
    - Body：`{ "oldPassword": "Admin@123456", "newPassword": "NewPass@2026" }`
    - 规则：校验原密码 BCrypt 匹配且新密码长度 ≥ 6（否则 `40002`）；更新 `password_hash` 并写入审计日志。
44. **`GET /api/v1/system/audit-logs`**（权限：`system:audit:list`）
    - Query：`page`, `pageSize`, `module?`, `username?`, `action?`, `startDate?`, `endDate?`
    - 响应：分页返回 `[{ id, userId, username, module, action, targetId, summary, requestMethod, requestPath, ipAddress, statusCode, createdAt }]`。
45. **`GET /api/v1/notifications`**（已登录用户均可调用）
    - Query：`page`, `pageSize`, `onlyUnread?` (`true|false`), `type?` (`LOW_STOCK|ORDER_TODO|SYSTEM`)
    - 规则：返回 `user_id = currentUserId OR user_id IS NULL` 的通知，同时返回 `unreadCount`。
46. **`GET /api/v1/notifications/unread-count`**（已登录用户均可调用）
    - 响应：`{ "unreadCount": 3 }`（供顶部通知铃铛角标轮询）。
47. **`POST /api/v1/notifications/{id}/read`**（已登录用户均可调用）
    - 将单条通知标记为已读。
48. **`POST /api/v1/notifications/read-all`**（已登录用户均可调用）
    - 将当前用户全部未读通知一键标记为已读。

---

## 七、V2 新增 RBAC 权限码总表（31 个节点 / 30 个权限码）

| 模块 | 页面路由 | 页面权限码 | 新增按钮权限码 |
|---|---|---|---|
| 仓库调拨 | `/transfers` | `transfer:list` | `transfer:create`, `transfer:confirm`, `transfer:cancel` |
| 库存盘点 | `/stocktakes` | `stocktake:list` | `stocktake:create`, `stocktake:audit`, `stocktake:cancel` |
| 生产拆卸 | `/disassembly` | `disassemble:list` | `disassemble:create` |
| 采购退货 | `/purchase-returns` | `purchase-return:list` | `purchase-return:create` |
| 供应商管理 | `/suppliers` | `supplier:list` | `supplier:add`, `supplier:edit`, `supplier:remove` |
| 客户管理 | `/customers` | `customer:list` | `customer:add`, `customer:edit`, `customer:remove` |
| 商品管理（增强） | `/products`（已有） | `product:list`（已有） | `product:import`, `product:export`, `product:category` |
| 操作审计日志 | `/system/audit-logs` | `system:audit:list` | — |
| 应收账款 | `/finance/receivables` | `finance:ar:list` | `finance:ar:pay` |
| 应付账款 | `/finance/payables` | `finance:ap:list` | `finance:ap:pay` |
| 经营与毛利报表 | `/reports` | `report:view` | `report:export` |
