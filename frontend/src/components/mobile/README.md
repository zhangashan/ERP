# 移动端适配组件库

统一入口：`import { MobileFilterBar, ResponsiveDataView, MobileBottomActionBar, ResponsiveDialog, MobileDrawerSidebar, BottomSheet, AdaptiveTooltip, useBreakpoint } from '@/components/mobile'`

断点：`< 768px` 为移动端（`useBreakpoint().isMobile`）。

## MobileDrawerSidebar
布局 `AppLayout` 已挂载，业务页一般无需再引入。

| 类型 | 名称 | 说明 |
|---|---|---|
| Prop | `modelValue?: boolean` | 不传时绑定 `useSidebarStore().mobileOpen` |
| Prop | `items?: NavItem[]` | 默认使用 RBAC 菜单 |
| Event | `update:modelValue`、`navigate(path)` | |
| Slot | `default="{ items, close }"`、`footer` | 自定义菜单 / 底部 |

## MobileFilterBar

| 类型 | 名称 | 说明 |
|---|---|---|
| Prop | `modelValue` (v-model) | 搜索关键字 |
| Prop | `placeholder`、`title`、`showSearch`、`showDesktopActions` | |
| Prop | `chips: FilterChip[]` | `{ key, label }`，移动端展示为可关闭标签，并作为角标数量 |
| Event | `search(keyword)` | 搜索框回车 |
| Event | `confirm` | 桌面「查询」/ 移动「确定」 |
| Event | `reset`、`remove-chip(key)` | |
| Slot | `filters="{ mobile }"` | 其余筛选控件 |
| Slot | `extra` | 仅桌面端右侧操作区 |

```vue
<MobileFilterBar v-model="q.orderNo" placeholder="采购单号" :chips="chips"
  @search="reload" @confirm="reload" @reset="reset" @remove-chip="clearChip">
  <template #filters>
    <el-select v-model="q.status" placeholder="状态" style="width: 160px" />
  </template>
</MobileFilterBar>
```

## ResponsiveDataView

| 类型 | 名称 | 说明 |
|---|---|---|
| Prop | `data: T[]`、`loading`、`rowKey`、`emptyText` | |
| Prop | `total`、`page`、`pageSize`、`pageSizes`、`pagination` | 支持 `v-model:page`、`v-model:pageSize` |
| Event | `change({ page, pageSize })` | |
| Slot | `table="{ data, loading }"` | 桌面端表格 |
| Slot | `card="{ row, index }"` | 移动端卡片 |
| Slot | `empty`、`toolbar` | |

```vue
<ResponsiveDataView :data="list" :loading="loading" :total="total" v-model:page="q.page" v-model:page-size="q.pageSize" @change="load">
  <template #table="{ data }"><el-table :data="data">...</el-table></template>
  <template #card="{ row }">{{ row.orderNo }}</template>
</ResponsiveDataView>
```

## MobileBottomActionBar

| 类型 | 名称 | 说明 |
|---|---|---|
| Prop | `actions: ActionItem[]` | `{ key, label, icon?, type?, disabled?, loading?, permission?, onClick? }`，按顺序取前 `primaryCount` 个为主操作 |
| Prop | `primaryCount = 2`、`showOnDesktop = true`、`moreTitle` | |
| Event | `action(key, item)` | |

移动端固定在屏幕底部，并自动抬高「打开 AI」按钮。

## ResponsiveDialog

| 类型 | 名称 | 说明 |
|---|---|---|
| Prop | `modelValue` (v-model)、`title`、`width = '560px'` | |
| Prop | `confirmText = '保存'`、`cancelText`、`loading`、`confirmDisabled`、`showFooter` | |
| Event | `confirm`、`cancel`、`closed` | |
| Slot | `default="{ mobile }"`、`header`、`footer="{ close }"` | |

移动端自动全屏（100vw × 100dvh），`el-form`、`el-row/el-col`、`.grid` 自动单列，底部按钮固定。

## 触控规范
- `src/styles/mobile.css`：移动端按钮及交互目标 ≥ 44×44px，输入框字号 16px。自定义可点击元素加 `erp-tap` 类。
- `useBreakpoint()` 返回 `isMobile`、`isDesktop`、`clickOnly`、`hoverTrigger`（移动端为 `'click'`）。
- `AdaptiveTooltip`：桌面 hover、移动端点击。
- 桌面 hover 才显示的行操作加 `hover-reveal` 类，移动端常驻显示。
- `BottomSheet`：通用底部弹层，`v-model`、`title`、`maxHeight`，插槽 `default` / `footer`。
