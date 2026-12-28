# 智能 ERP · PMP 项目管理子系统整合规格书（V2.5 / PMP Module）

> 定位：将 **美国 PMI PMP（五大过程组 × 十大知识领域）** 与主流现代项目管理软件（Jira / Linear / MS Project / Asana / 禅道）的核心实践深度整合进智能 ERP，打通「**项目 → WBS 任务 → 物料采购/生产组装 → 挣值成本(EVM) → 销售回款**」全链路。
> 迁移版本：Flyway `V5__pmp_project_management.sql` 与 `V6__pmp_seed.sql`（独立表前缀 `pmp_`，零破坏 V1/V2）。
> 所有前端页面必须严格遵守桌面端 6 项 SaaS 深色侧边栏交互（新增一级目录「项目管理」）与手机端 6 项适配规范（复用 `@/components/mobile`）。

---

## 一、导航与 RBAC 菜单结构（新增一级目录「项目管理」）

在侧边栏新增一级目录 **项目管理**（`/pmp`，图标 `Briefcase`），下设 5 个核心二级页面：
1. **项目组合与立项**（`/pmp/projects`，`pmp:project:list/add/edit/remove`）
2. **任务与进度（WBS / 看板 / 甘特图）**（`/pmp/tasks`，`pmp:task:list/add/edit/remove/log-time`）
3. **挣值与成本监控（EVM）**（`/pmp/evm`，`pmp:evm:view/cost-add`）
4. **风险、问题与变更（RAID & CCB）**（`/pmp/raid`，`pmp:risk:manage`, `pmp:issue:manage`, `pmp:change:manage`, `pmp:change:approve`）
5. **项目复盘与经验库**（`/pmp/lessons`，`pmp:lesson:list/add/edit/remove`）

---

## 二、核心功能模块（对标 PMP 5 大过程组 & 10 大知识领域）

### 1. 项目立项与项目组合（启动过程组 · 整合 & 干系人管理）
- **数据表 `pmp_projects`**：
  - `id`, `code`（唯一，如 `PRJ-2026-001`）, `name`, `customer_id`（可选关联 ERP `customers`）, `pm_user_id`（项目经理，关联 `users`）, `sponsor_name`（发起人）, `charter_summary`（项目章程/目标）, `scope_statement`（范围说明书）
  - `phase`（PMP 五大过程组：`INITIATING` 启动 / `PLANNING` 规划 / `EXECUTING` 执行 / `MONITORING` 监控 / `CLOSING` 收尾 / `CLOSED` 已结项 / `ON_HOLD` 暂停）
  - `health`（红黄绿健康灯：`GREEN` / `YELLOW` / `RED`）
  - `planned_start_date`, `planned_end_date`, `actual_start_date`, `actual_end_date`
  - `budget_bac`（完工预算 BAC，DECIMAL(14,2)）, `progress_pct`（整体进度 0–100）, `created_at`, `updated_at`
- **数据表 `pmp_stakeholders`（干系人登记册）**：
  - `id`, `project_id`, `name`, `role_title`, `organization`, `power_level`（`HIGH/LOW`）, `interest_level`（`HIGH/LOW`）, `engagement_level`（`UNAWARE/RESISTANT/NEUTRAL/SUPPORTIVE/LEADING`）, `communication_plan`, `contact_info`
  - 前端提供 **权力/利益四象限矩阵视图**（重点管理 / 令其满意 / 随时告知 / 监督）。
- **与 ERP 业务联动表 `pmp_erp_links`**：
  - `id`, `project_id`, `link_type`（`PURCHASE` / `ASSEMBLY` / `SALE`）, `ref_order_id`, `ref_order_no`, `amount`（DECIMAL(14,2)）, `remark`, `created_at`
  - 支持在项目详情页关联或查看该项目的 ERP 采购单、生产组装单、销售单，采购单入库金额可自动汇总计入项目实际成本（AC）！

### 2. WBS 任务分解、敏捷看板、甘特图与工时（规划 & 执行过程组 · 范围/进度/资源）
- **数据表 `pmp_tasks`**：
  - `id`, `project_id`, `parent_id`（支持多级 WBS 树）, `wbs_code`（如 `1.1.2`）, `title`, `description`, `task_type`（`PHASE` 阶段 / `TASK` 任务 / `MILESTONE` 里程碑）
  - `status`（`TODO` 待办 / `IN_PROGRESS` 进行中 / `REVIEW` 评审中 / `DONE` 已完成 / `BLOCKED` 已阻塞）
  - `priority`（`LOW/MEDIUM/HIGH/CRITICAL`）, `assignee_id`（负责人）, `planned_start`, `planned_end`, `actual_start`, `actual_end`
  - `planned_hours`, `actual_hours`, `planned_value_pv`（该工作包计划价值）, `progress_pct`（0–100）, `is_critical_path`（是否关键路径）, `sort_order`
- **数据表 `pmp_task_dependencies`**：
  - `id`, `project_id`, `predecessor_task_id`, `successor_task_id`, `dep_type`（`FS`/`SS`/`FF`/`SF`）, `lag_days`（提前/滞后天数）。
- **数据表 `pmp_timesheets`（工时日志）**：
  - `id`, `project_id`, `task_id`, `user_id`, `work_date`, `hours`（DECIMAL(6,2)）, `hourly_rate`（人天/时薪费率，用于计算人力实际成本）, `note`, `created_at`。
- **后端核心算法**：
  - 提供 **关键路径法（CPM）计算接口** `GET /api/v1/pmp/projects/{id}/cpm`，根据工期与依赖关系自动计算 ES/EF/LS/LF/总浮动时间（Float=0 即关键路径）并标记关键路径任务。
- **前端三大视图自由切换**：
  1. **WBS 树形列表视图**：展开/折叠子任务、行内快改状态/进度、显示 WBS 编码与关键路径标记。
  2. **敏捷看板视图（Kanban）**：按 5 列状态拖拽流转、按负责人/优先级筛选、卡片显示截止日与工时。
  3. **交互式甘特图视图（Gantt）**：按天/周/月缩放时间轴、展示任务横条/进度填充/里程碑菱形/依赖连线提示/关键路径高亮/逾期标红。

### 3. PMP 挣值管理（EVM）与项目成本监控（监控过程组 · 成本 & 绩效）
- **数据表 `pmp_cost_entries`**：
  - `id`, `project_id`, `task_id`（可选）, `cost_type`（`LABOR` 人力 / `MATERIAL` 物料采购 / `OUTSOURCE` 外包 / `OTHER` 其他）, `amount`（DECIMAL(14,2)）, `incurred_date`, `ref_order_no`（可关联 ERP 采购单号）, `description`, `operator_id`, `created_at`。
- **数据表 `pmp_evm_snapshots`**（按周/节点留存趋势快照，也可实时计算）：
  - `id`, `project_id`, `snapshot_date`, `pv`, `ev`, `ac`, `bac`。
- **核心 EVM 公式（后端实时计算 `GET /api/v1/pmp/projects/{id}/evm`）**：
  - `PV` = 截止当前日期应完成工作包的计划价值之和（按时间进度线性分摊）
  - `EV` = `SUM(task.planned_value_pv * task.progress_pct / 100)`
  - `AC` = 人工工时成本（`SUM(hours * hourly_rate)`）+ `pmp_cost_entries` + 关联已入库 ERP 采购单金额
  - `SV = EV - PV`、`CV = EV - AC`
  - `SPI = PV > 0 ? EV / PV : 1`（< 1 进度滞后，≥ 1 进度超前）
  - `CPI = AC > 0 ? EV / AC : 1`（< 1 成本超支，≥ 1 成本节约）
  - `EAC = CPI > 0 ? BAC / CPI : BAC`、`ETC = MAX(0, EAC - AC)`、`VAC = BAC - EAC`
- **前端展示**：8 张核心 EVM 指标卡（红绿预警）+ ECharts **PV / EV / AC 挣值 S 曲线** + 成本构成饼图 + 成本录入/关联 ERP 采购单明细表。

### 4. RAID 风险、问题与变更控制（CCB）（风险 / 质量 / 整合管理）
- **数据表 `pmp_risks`（风险登记册）**：
  - `id`, `project_id`, `code`, `title`, `category`（`TECHNICAL/SCHEDULE/COST/SUPPLY_CHAIN/RESOURCE/EXTERNAL`）, `probability`（1–5）, `impact`（1–5）, `score`（`probability * impact`）, `response_strategy`（`AVOID` 规避 / `TRANSFER` 转移 / `MITIGATE` 减轻 / `ACCEPT` 接受）, `mitigation_plan`, `contingency_plan`, `owner_id`, `status`（`OPEN/MITIGATING/CLOSED/OCCURRED`）。
  - 前端展示 **5×5 风险概率-影响热力矩阵图**，点击格子即可筛选对应风险！
- **数据表 `pmp_issues`（问题日志）**：
  - `id`, `project_id`, `task_id`（可选）, `code`, `title`, `severity`（`LOW/MEDIUM/HIGH/BLOCKER`）, `owner_id`, `due_date`, `root_cause`, `resolution`, `status`（`OPEN/IN_PROGRESS/RESOLVED/CLOSED`）。
- **数据表 `pmp_change_requests`（CCB 变更控制）**：
  - `id`, `project_id`, `cr_no`（`CR-+时间戳`）, `title`, `reason`, `scope_impact`, `schedule_impact_days`, `cost_impact_amount`, `status`（`DRAFT/SUBMITTED/APPROVED/REJECTED`）, `requester_id`, `approver_id`, `approval_comment`, `approved_at`, `created_at`。
  - 审批通过时可选择自动将 `cost_impact_amount` 叠加更新到项目 `budget_bac` 并写入操作审计日志！

### 5. 项目收尾与经验教训库（收尾过程组 · 组织过程资产）
- **数据表 `pmp_lessons_learned`**：
  - `id`, `project_id`, `phase`, `category`（`SUCCESS` 成功经验 / `FAILURE` 教训改进 / `PROCESS` 流程优化 / `TECHNICAL` 技术沉淀）, `title`, `situation`, `recommendation`, `tags`, `author_id`, `created_at`。
- 支持按分类/标签/项目跨项目全文检索，沉淀组织过程资产（OPA）。

---

## 三、AI 智能助手联动（可选扩展）
- 支持通过 AI 助手查询「某项目当前 SPI/CPI 和高风险清单」「本周逾期任务」，并支持生成 **「创建项目任务」** 二次确认卡片。
