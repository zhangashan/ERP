# Smart ERP · PMP 项目管理子系统 REST API 契约文档

> 版本：v2.5.0（对标美国 PMI PMP 五大过程组 × 十大知识领域，独立路径前缀 `/api/v1/pmp`）  
> 数据库迁移：`V5__pmp_project_management.sql` + `V6__pmp_seed.sql`（12 张 `pmp_` 表）  
> 原则：与 V1/V2 接口零冲突，复用统一鉴权、响应结构 `{ code, message, data }` 与分页结构 `{ list, total, page, pageSize }`。

---

## 一、PMP 专属错误码（与 V1/V2 零冲突）

| code | HTTP Status | 含义 | 典型场景 |
|---:|---:|---|---|
| `40921` | 409 | 任务依赖存在环路（DAG 校验失败） | 新增任务依赖导致循环依赖，无法执行 CPM 计算 |
| `40922` | 409 | 任务存在子任务禁止直接删除 | 删除带有子节点的父任务且未传 `cascade=true` |
| `40923` | 409 | CCB 变更单状态不允许该操作 | 对非 `SUBMITTED` 状态变更单执行审批，或重复审批 |
| `40924` | 409 | ERP 业务单据关联冲突或不存在 | 同项目重复关联同一 ERP 单据，或单据 ID 不存在 |
| `40925` | 409 | PMP 数值范围非法 | 风险 `probability`/`impact` 不在 `1~5`、工时或成本金额 ≤ 0 |

---

## 二、项目组合、立项、干系人与 ERP 联动（12 个接口）

### 2.1 项目主表 CRUD（`/pmp/projects`）

1. **`GET /api/v1/pmp/projects`**（权限：`pmp:project:list`）
   - Query：`page`, `pageSize`, `keyword?`（编码/名称）, `phase?`, `health?` (`GREEN|YELLOW|RED`), `pmUserId?`, `customerId?`
   - 响应：分页列表 + 组合汇总 `summary: { totalProjects, executingCount, greenCount, yellowCount, redCount, totalBudgetBac }`。
2. **`GET /api/v1/pmp/projects/{id}`**（权限：`pmp:project:list`）
   - 响应：项目完整章程/范围/日期/BAC/进度 + 干系人计数 + 实时 EVM 摘要（`spi, cpi, ev, ac, pv`）+ 关联 ERP 单据汇总。
3. **`POST /api/v1/pmp/projects`**（权限：`pmp:project:add`）
   - Body：
   ```json
   {
     "code": "PRJ-2026-003",
     "name": "欧洲渠道 Bittle 认证与首批交付",
     "customerId": 1,
     "pmUserId": 1,
     "sponsorName": "曹雨生",
     "charterSummary": "完成 CE/FCC 认证并交付首批 100 台整机",
     "scopeStatement": "含认证测试、包装本地化与物流交付",
     "phase": "INITIATING",
     "health": "GREEN",
     "plannedStartDate": "2027-01-10",
     "plannedEndDate": "2027-03-31",
     "budgetBac": 150000.00
   }
   ```
4. **`PUT /api/v1/pmp/projects/{id}`**（权限：`pmp:project:edit`）
5. **`DELETE /api/v1/pmp/projects/{id}`**（权限：`pmp:project:remove`）
   - 规则：级联清理项目下任务/干系人/风险等子表并写入审计日志。

### 2.2 干系人登记册与权力/利益四象限

6. **`GET /api/v1/pmp/projects/{projectId}/stakeholders`**（权限：`pmp:project:list`）
   - 响应：列表 + 四象限分组计数 `quadrants: { manageClosely, keepSatisfied, keepInformed, monitor }`。
7. **`POST /api/v1/pmp/projects/{projectId}/stakeholders`**（权限：`pmp:project:edit`）
   - Body：`{ "name": "刘老师", "roleTitle": "客户负责人", "organization": "深圳创客教育", "powerLevel": "HIGH", "interestLevel": "HIGH", "engagementLevel": "SUPPORTIVE", "communicationPlan": "每周例会", "contactInfo": "139..." }`
8. **`PUT /api/v1/pmp/stakeholders/{id}`**（权限：`pmp:project:edit`）
9. **`DELETE /api/v1/pmp/stakeholders/{id}`**（权限：`pmp:project:edit`）

### 2.3 项目与 ERP 单据联动（采购/组装/销售）

10. **`GET /api/v1/pmp/projects/{projectId}/erp-links`**（权限：`pmp:project:list`）
    - Query：`linkType?` (`PURCHASE|ASSEMBLY|SALE`)
    - 响应：关联列表，每项附实时 ERP 单据最新状态与金额（`liveStatus, liveAmount`）以及已入库采购汇总 `inboundPurchaseTotal`。
11. **`POST /api/v1/pmp/projects/{projectId}/erp-links`**（权限：`pmp:project:edit`）
    - Body：`{ "linkType": "PURCHASE", "refOrderId": 3, "remark": "二批舵机补货采购单" }`
    - 规则：校验 ERP 单据存在且未重复关联（否则 `40924`），自动回填 `refOrderNo` 与 `amount`。
12. **`DELETE /api/v1/pmp/erp-links/{id}`**（权限：`pmp:project:edit`）

---

## 三、WBS 任务、敏捷看板、甘特图、CPM 关键路径与工时（11 个接口）

13. **`GET /api/v1/pmp/projects/{projectId}/tasks`**（权限：`pmp:task:list`）
    - Query：`view?` (`TREE|FLAT|KANBAN`, 默认 `TREE`), `status?`, `assigneeId?`, `priority?`, `onlyCritical?` (`true|false`)
    - 响应：返回 WBS 树/平铺任务列表 + `dependencies: [{ id, predecessorTaskId, successorTaskId, depType, lagDays }]`（前端可直接驱动 WBS 树、Kanban 5 列与 Gantt 时间轴）。
14. **`POST /api/v1/pmp/projects/{projectId}/tasks`**（权限：`pmp:task:add`）
    - Body：`{ "parentId": 5, "wbsCode": "2.4", "title": "出货前抽检", "taskType": "TASK", "status": "TODO", "priority": "HIGH", "assigneeId": 2, "plannedStart": "2027-01-15", "plannedEnd": "2027-01-18", "plannedHours": 12.00, "plannedValuePv": 5000.00, "progressPct": 0 }`
15. **`PUT /api/v1/pmp/tasks/{id}`**（权限：`pmp:task:edit`）
    - 规则：更新任务字段后自动重算父阶段与项目整体 `progress_pct`（按子任务 `plannedValuePv` 或工时加权）。
16. **`PATCH /api/v1/pmp/tasks/{id}/status`**（权限：`pmp:task:edit`，看板拖拽专用）
    - Body：`{ "status": "IN_PROGRESS", "progressPct": 30, "sortOrder": 2 }`
    - 规则：当 `status='DONE'` 且未传 `progressPct` 时自动置为 `100` 并记录 `actual_end = today`；当 `status='IN_PROGRESS'` 且 `actual_start IS NULL` 时自动填充 `actual_start = today`。
17. **`DELETE /api/v1/pmp/tasks/{id}`**（权限：`pmp:task:remove`）
    - Query：`cascade?` (`true|false`, 默认 `false`；有子任务且 `cascade=false` 时返回 `40922`)。
18. **`POST /api/v1/pmp/projects/{projectId}/dependencies`**（权限：`pmp:task:edit`）
    - Body：`{ "predecessorTaskId": 7, "successorTaskId": 10, "depType": "FS", "lagDays": 0 }`
    - 规则：插入前执行 DFS/拓扑排序环检测，成环返回 `40921`。
19. **`DELETE /api/v1/pmp/dependencies/{id}`**（权限：`pmp:task:edit`）
20. **`GET /api/v1/pmp/projects/{projectId}/cpm`**（权限：`pmp:task:list`，**关键路径法核心算法**）
    - Query：`persist?` (`true|false`, 默认 `true`，同步回写 `pmp_tasks.is_critical_path`)
    - 算法：基于有向无环图（DAG）执行前推计算（ES/EF）与后推计算（LS/LF），计算总浮动时间 `totalFloat = LS - ES`，`totalFloat == 0` 判定为关键路径。
    - 响应示例：
    ```json
    {
      "code": 0,
      "message": "ok",
      "data": {
        "projectId": 1,
        "projectDurationDays": 62,
        "criticalPathTaskIds": [2, 3, 4, 6, 7, 10, 11],
        "nodes": [
          { "taskId": 2, "wbsCode": "1.1", "title": "需求确认与项目章程签字", "durationDays": 5, "es": 0, "ef": 5, "ls": 0, "lf": 5, "totalFloat": 0, "isCritical": true },
          { "taskId": 8, "wbsCode": "2.3", "title": "超声波RGB模组集成与72小时老化", "durationDays": 11, "es": 27, "ef": 38, "ls": 38, "lf": 49, "totalFloat": 11, "isCritical": false }
        ]
      }
    }
    ```
21. **`GET /api/v1/pmp/projects/{projectId}/timesheets`**（权限：`pmp:task:list`）
    - Query：`taskId?`, `userId?`, `startDate?`, `endDate?`, `page`, `pageSize`
22. **`POST /api/v1/pmp/tasks/{taskId}/timesheets`**（权限：`pmp:task:log-time`）
    - Body：`{ "workDate": "2026-12-28", "hours": 4.50, "hourlyRate": 160.00, "note": "完成舵机零位校准" }`
    - 规则：校验 `hours > 0`（否则 `40925`），事务内插入 `pmp_timesheets` 并累加更新 `pmp_tasks.actual_hours`。
23. **`DELETE /api/v1/pmp/timesheets/{id}`**（权限：`pmp:task:log-time`）
    - 事务内删除工时并同步扣减 `pmp_tasks.actual_hours`。

---

## 四、EVM 挣值管理与成本监控（5 个接口）

24. **`GET /api/v1/pmp/projects/{projectId}/evm`**（权限：`pmp:evm:view`）
    - 实时计算公式：
      - `PV` = 截止今日应完成工作包计划价值之和（任务跨今日按天数线性分摊）
      - `EV` = `SUM(task.planned_value_pv * task.progress_pct / 100)`
      - `AC` = 人力工时成本 `SUM(timesheets.hours * hourly_rate)` + `SUM(pmp_cost_entries.amount)` + 未重复计入 `pmp_cost_entries` 的已入库关联 ERP 采购单金额（按 `ref_order_no` 去重防重复计算！）
      - `SV = EV - PV`, `CV = EV - AC`, `SPI = PV > 0 ? EV / PV : 1`, `CPI = AC > 0 ? EV / AC : 1`, `EAC = CPI > 0 ? BAC / CPI : BAC`, `ETC = MAX(0, EAC - AC)`, `VAC = BAC - EAC`
    - 响应示例：
    ```json
    {
      "code": 0,
      "message": "ok",
      "data": {
        "bac": 180000.00,
        "pv": 145000.00,
        "ev": 139000.00,
        "ac": 109760.00,
        "sv": -6000.00,
        "cv": 29240.00,
        "spi": 0.96,
        "cpi": 1.27,
        "eac": 142136.49,
        "etc": 32376.49,
        "vac": 37863.51,
        "costBreakdown": [
          { "costType": "LABOR", "amount": 18560.00 },
          { "costType": "MATERIAL", "amount": 79500.00 },
          { "costType": "OUTSOURCE", "amount": 8500.00 },
          { "costType": "OTHER", "amount": 3200.00 }
        ],
        "sCurve": [
          { "snapshotDate": "2026-12-07", "pv": 25000.00, "ev": 22000.00, "ac": 21000.00, "bac": 180000.00 },
          { "snapshotDate": "2026-12-28", "pv": 145000.00, "ev": 139000.00, "ac": 109760.00, "bac": 180000.00 }
        ]
      }
    }
    ```
25. **`POST /api/v1/pmp/projects/{projectId}/evm/snapshot`**（权限：`pmp:evm:cost-add`）
    - 手动留存当日 EVM 快照（upsert `pmp_evm_snapshots`）。
26. **`GET /api/v1/pmp/projects/{projectId}/costs`**（权限：`pmp:evm:view`）
    - Query：`costType?`, `startDate?`, `endDate?`, `page`, `pageSize`
27. **`POST /api/v1/pmp/projects/{projectId}/costs`**（权限：`pmp:evm:cost-add`）
    - Body：`{ "taskId": 7, "costType": "OUTSOURCE", "amount": 2500.00, "incurredDate": "2026-12-28", "refOrderNo": "INV-001", "description": "第三方老化测试费" }`
28. **`DELETE /api/v1/pmp/costs/{id}`**（权限：`pmp:evm:cost-add`）

---

## 五、RAID 风险、问题与 CCB 变更控制（13 个接口）

### 5.1 风险登记册与 5×5 热力矩阵

29. **`GET /api/v1/pmp/projects/{projectId}/risks`**（权限：`pmp:risk:manage` 或 `pmp:project:list`）
    - Query：`category?`, `status?`, `probability?`, `impact?`, `minScore?`, `page`, `pageSize`
30. **`GET /api/v1/pmp/projects/{projectId}/risks/matrix`**（权限：`pmp:risk:manage` 或 `pmp:project:list`）
    - 响应：5×5 矩阵聚合数组 `cells: [{ probability: 4, impact: 5, score: 20, count: 1, level: "HIGH" }]`（`score >= 15` 高危红，`6~14` 中危黄，`1~5` 低危绿）。
31. **`POST /api/v1/pmp/projects/{projectId}/risks`**（权限：`pmp:risk:manage`）
    - Body：`{ "code": "RSK-005", "title": "...", "category": "SUPPLY_CHAIN", "probability": 4, "impact": 4, "responseStrategy": "MITIGATE", "mitigationPlan": "...", "contingencyPlan": "...", "ownerId": 2 }`
    - 规则：校验 `probability`/`impact` ∈ `[1,5]`（否则 `40925`），后端自动计算 `score = probability * impact`。
32. **`PUT /api/v1/pmp/risks/{id}`**（权限：`pmp:risk:manage`）
33. **`DELETE /api/v1/pmp/risks/{id}`**（权限：`pmp:risk:manage`）

### 5.2 问题日志（Issue Log）

34. **`GET /api/v1/pmp/projects/{projectId}/issues`**（权限：`pmp:issue:manage` 或 `pmp:project:list`）
    - Query：`severity?`, `status?`, `ownerId?`, `page`, `pageSize`
35. **`POST /api/v1/pmp/projects/{projectId}/issues`**（权限：`pmp:issue:manage`）
36. **`PUT /api/v1/pmp/issues/{id}`**（权限：`pmp:issue:manage`）
37. **`DELETE /api/v1/pmp/issues/{id}`**（权限：`pmp:issue:manage`）

### 5.3 CCB 变更控制（Change Requests）

38. **`GET /api/v1/pmp/projects/{projectId}/changes`**（权限：`pmp:change:manage` 或 `pmp:project:list`）
    - Query：`status?`, `page`, `pageSize`
39. **`POST /api/v1/pmp/projects/{projectId}/changes`**（权限：`pmp:change:manage`）
    - Body：`{ "title": "增配防护罩", "reason": "...", "scopeImpact": "...", "scheduleImpactDays": 3, "costImpactAmount": 12000.00, "submitNow": true }`（自动生成 `CR-+时间戳`，`submitNow=true` 时直接置为 `SUBMITTED`）。
40. **`PUT /api/v1/pmp/changes/{id}`**（权限：`pmp:change:manage`，仅 `DRAFT` 可编辑或提交 `SUBMITTED`）。
41. **`POST /api/v1/pmp/changes/{id}/review`**（权限：`pmp:change:approve`，**CCB 审批核心接口**）
    - Body：
    ```json
    {
      "decision": "APPROVED",
      "approvalComment": "同意变更并追加预算基线",
      "applyCostToBac": true
    }
    ```
    - 原子事务规则：仅 `SUBMITTED` 状态可审批（否则 `40923`）；当 `decision='APPROVED'` 且 `applyCostToBac=true` 时，在同一事务内将 `cost_impact_amount` 叠加更新至 `pmp_projects.budget_bac`，同步记录 `audit_logs`（`module='PMP', action='CCB_APPROVE'`）。

---

## 六、项目复盘与经验教训库（4 个接口）

42. **`GET /api/v1/pmp/lessons`**（权限：`pmp:lesson:list`，支持跨项目全文检索）
    - Query：`projectId?`, `phase?`, `category?` (`SUCCESS|FAILURE|PROCESS|TECHNICAL`), `tag?`, `keyword?`, `page`, `pageSize`
43. **`POST /api/v1/pmp/lessons`**（权限：`pmp:lesson:add`）
    - Body：`{ "projectId": 1, "phase": "EXECUTING", "category": "SUCCESS", "title": "...", "situation": "...", "recommendation": "...", "tags": "BOM,供应链" }`
44. **`PUT /api/v1/pmp/lessons/{id}`**（权限：`pmp:lesson:edit`）
45. **`DELETE /api/v1/pmp/lessons/{id}`**（权限：`pmp:lesson:remove`）

---

## 七、AI 智能助手 PMP 扩展约定

- **只读查询工具扩展**：支持查询指定项目当前 `SPI/CPI/EAC`、高危风险清单（`score >= 15`）及本周逾期任务。
- **第 6 类写操作确认卡片（`actionType = "CREATE_PMP_TASK"`）**：
  - 对应业务权限码：`pmp:task:add`
  - `payload` 结构：`{ "projectId": 1, "parentId": 5, "wbsCode": "2.4", "title": "出厂前抽检", "taskType": "TASK", "priority": "HIGH", "assigneeId": 2, "plannedStart": "2027-01-15", "plannedEnd": "2027-01-18", "plannedHours": 8.00, "plannedValuePv": 3000.00 }`
  - 确认执行后写入 `pmp_tasks`，返回 `resultRefNo = wbsCode` 与 `resultMessage = "项目任务「...」已创建"`。

---

## 八、PMP RBAC 权限码总表（20 个节点 / 19 个权限码）

| 页面 | 路由 | 页面权限码 | 按钮权限码 |
|---|---|---|---|
| 项目组合与立项 | `/pmp/projects` | `pmp:project:list` | `pmp:project:add`, `pmp:project:edit`, `pmp:project:remove` |
| 任务与进度 | `/pmp/tasks` | `pmp:task:list` | `pmp:task:add`, `pmp:task:edit`, `pmp:task:remove`, `pmp:task:log-time` |
| 挣值与成本监控 | `/pmp/evm` | `pmp:evm:view` | `pmp:evm:cost-add` |
| 风险问题与变更 | `/pmp/raid` | `pmp:risk:manage` | `pmp:issue:manage`, `pmp:change:manage`, `pmp:change:approve` |
| 项目复盘与经验库 | `/pmp/lessons` | `pmp:lesson:list` | `pmp:lesson:add`, `pmp:lesson:edit`, `pmp:lesson:remove` |
