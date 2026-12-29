import type { Component } from 'vue'
import { PERMISSIONS, type PermissionCode } from '@/constants/permissions'

export interface PageModule {
  path: string
  name: string
  title: string
  permission: PermissionCode
  /** 与种子菜单 sys_menus.component 一致，相对 src/ */
  component: string
  icon: string
}

type Loader = () => Promise<{ default: Component }>

const viewFiles = import.meta.glob<{ default: Component }>('../views/**/*.vue')

/** 28 个业务页面（V1: 13 + V2: 10 + PMP: 5），路径、组件名与权限码 1:1 对齐 V1/V4/V6 种子 */
export const PAGE_MODULES: PageModule[] = [
  // V1 (13)
  { path: '/dashboard', name: 'Dashboard', title: '数据看板', permission: PERMISSIONS.DASHBOARD_VIEW, component: 'views/dashboard/index.vue', icon: 'Odometer' },
  { path: '/inventory', name: 'Inventory', title: '库存看板', permission: PERMISSIONS.INVENTORY_LIST, component: 'views/InventoryBoard.vue', icon: 'Box' },
  { path: '/inventory/logs', name: 'InventoryLogs', title: '库存流水', permission: PERMISSIONS.INVENTORY_LOGS, component: 'views/InventoryLogs.vue', icon: 'Document' },
  { path: '/assembly', name: 'Assembly', title: '生产组装', permission: PERMISSIONS.ASSEMBLE_LIST, component: 'views/AssemblyManagement.vue', icon: 'SetUp' },
  { path: '/purchase', name: 'Purchase', title: '采购管理', permission: PERMISSIONS.PURCHASE_LIST, component: 'views/PurchaseManagement.vue', icon: 'ShoppingBag' },
  { path: '/sales', name: 'Sales', title: '销售管理', permission: PERMISSIONS.SALES_LIST, component: 'views/SalesManagement.vue', icon: 'Sell' },
  { path: '/returns', name: 'Returns', title: '退货管理', permission: PERMISSIONS.RETURN_LIST, component: 'views/ReturnManagement.vue', icon: 'RefreshLeft' },
  { path: '/system/users', name: 'SystemUsers', title: '用户管理', permission: PERMISSIONS.SYSTEM_USER_LIST, component: 'views/system/UserManagement.vue', icon: 'User' },
  { path: '/system/roles', name: 'SystemRoles', title: '角色管理', permission: PERMISSIONS.SYSTEM_ROLE_LIST, component: 'views/system/RoleManagement.vue', icon: 'UserFilled' },
  { path: '/system/menus', name: 'SystemMenus', title: '菜单管理', permission: PERMISSIONS.SYSTEM_MENU_LIST, component: 'views/system/MenuManagement.vue', icon: 'Menu' },
  { path: '/system/settings', name: 'SystemSettings', title: '系统设置', permission: PERMISSIONS.SYSTEM_SETTING_VIEW, component: 'views/system/SystemSettings.vue', icon: 'Setting' },
  { path: '/products', name: 'Products', title: '商品管理', permission: PERMISSIONS.PRODUCT_LIST, component: 'views/ProductManagement.vue', icon: 'Goods' },
  { path: '/warehouses', name: 'Warehouses', title: '仓库管理', permission: PERMISSIONS.WAREHOUSE_LIST, component: 'views/WarehouseManagement.vue', icon: 'House' },

  // V2 (10) - 对齐 V4__erp_v2_seed.sql
  { path: '/transfers', name: 'Transfers', title: '仓库调拨', permission: PERMISSIONS.TRANSFER_LIST, component: 'views/TransferManagement.vue', icon: 'Switch' },
  { path: '/stocktakes', name: 'Stocktakes', title: '库存盘点', permission: PERMISSIONS.STOCKTAKE_LIST, component: 'views/StocktakeManagement.vue', icon: 'Checked' },
  { path: '/disassembly', name: 'Disassembly', title: '生产拆卸', permission: PERMISSIONS.DISASSEMBLE_LIST, component: 'views/DisassemblyManagement.vue', icon: 'Scissor' },
  { path: '/purchase-returns', name: 'PurchaseReturns', title: '采购退货', permission: PERMISSIONS.PURCHASE_RETURN_LIST, component: 'views/PurchaseReturnManagement.vue', icon: 'SoldOut' },
  { path: '/suppliers', name: 'Suppliers', title: '供应商管理', permission: PERMISSIONS.SUPPLIER_LIST, component: 'views/SupplierManagement.vue', icon: 'OfficeBuilding' },
  { path: '/customers', name: 'Customers', title: '客户管理', permission: PERMISSIONS.CUSTOMER_LIST, component: 'views/CustomerManagement.vue', icon: 'Avatar' },
  { path: '/system/audit-logs', name: 'SystemAuditLogs', title: '操作审计日志', permission: PERMISSIONS.SYSTEM_AUDIT_LIST, component: 'views/system/AuditLogManagement.vue', icon: 'Tickets' },
  { path: '/finance/receivables', name: 'FinanceReceivables', title: '应收账款', permission: PERMISSIONS.FINANCE_AR_LIST, component: 'views/finance/ReceivablesManagement.vue', icon: 'Wallet' },
  { path: '/finance/payables', name: 'FinancePayables', title: '应付账款', permission: PERMISSIONS.FINANCE_AP_LIST, component: 'views/finance/PayablesManagement.vue', icon: 'CreditCard' },
  { path: '/reports', name: 'Reports', title: '经营与毛利报表', permission: PERMISSIONS.REPORT_VIEW, component: 'views/ReportsManagement.vue', icon: 'TrendCharts' },

  // AI Settings (1) - 对齐 V9__ai_profiles_and_nav_groups.sql
  { path: '/ai/settings', name: 'AiSettings', title: 'AI API 配置', permission: PERMISSIONS.AI_SETTING_VIEW, component: 'views/ai/AiSettings.vue', icon: 'KeyRound' },

  // PMP (5) - 对齐 V6__pmp_seed.sql
  { path: '/pmp/projects', name: 'PmpProjects', title: '项目组合与立项', permission: PERMISSIONS.PMP_PROJECT_LIST, component: 'views/pmp/ProjectPortfolio.vue', icon: 'FolderOpened' },
  { path: '/pmp/tasks', name: 'PmpTasks', title: '任务与进度', permission: PERMISSIONS.PMP_TASK_LIST, component: 'views/pmp/TaskWorkspace.vue', icon: 'Calendar' },
  { path: '/pmp/evm', name: 'PmpEvm', title: '挣值与成本监控', permission: PERMISSIONS.PMP_EVM_VIEW, component: 'views/pmp/EvmDashboard.vue', icon: 'DataLine' },
  { path: '/pmp/raid', name: 'PmpRaid', title: '风险问题与变更', permission: PERMISSIONS.PMP_RISK_MANAGE, component: 'views/pmp/RaidWorkspace.vue', icon: 'Warning' },
  // V10 (2) - 物流与报关，对齐 V10__logistics_and_customs.sql
  { path: '/logistics/shipments', name: 'LogisticsShipments', title: '发货与运单', permission: PERMISSIONS.LOGISTICS_SHIPMENT_VIEW, component: 'views/logistics/ShipmentManagement.vue', icon: 'Ship' },
  { path: '/logistics/customs', name: 'LogisticsCustoms', title: '报关与清关', permission: PERMISSIONS.LOGISTICS_CUSTOMS_VIEW, component: 'views/logistics/CustomsManagement.vue', icon: 'DocumentChecked' },

  // V11 (6) - ERP 与 PMP 功能增强，对齐 V11__erp_pmp_enhancements.sql
  { path: '/sales-quotes', name: 'SalesQuotes', title: '销售报价单', permission: PERMISSIONS.ENHANCEMENT_QUOTE_LIST, component: 'views/enhancement/SalesQuoteManagement.vue', icon: 'Document' },
  { path: '/purchase-requests', name: 'PurchaseRequests', title: '采购申请与补货', permission: PERMISSIONS.ENHANCEMENT_PR_LIST, component: 'views/enhancement/PurchaseRequestManagement.vue', icon: 'ShoppingBag' },
  { path: '/approvals', name: 'Approvals', title: '单据审批中心', permission: PERMISSIONS.ENHANCEMENT_APPROVAL_LIST, component: 'views/enhancement/ApprovalCenter.vue', icon: 'Stamp' },
  { path: '/finance/invoices-aging', name: 'FinanceInvoicesAging', title: '发票与账龄分析', permission: PERMISSIONS.ENHANCEMENT_INVOICE_LIST, component: 'views/enhancement/InvoiceAgingManagement.vue', icon: 'Tickets' },
  { path: '/pmp/templates', name: 'PmpTemplates', title: '项目模板库', permission: PERMISSIONS.PMP_TEMPLATE_LIST, component: 'views/pmp/PmpTemplateManagement.vue', icon: 'Collection' },
  { path: '/pmp/resource-sprint', name: 'PmpResourceSprint', title: '资源负载与迭代', permission: PERMISSIONS.PMP_SPRINT_LIST, component: 'views/pmp/PmpResourceSprint.vue', icon: 'DataBoard' },

  { path: '/pmp/lessons', name: 'PmpLessons', title: '项目复盘与经验库', permission: PERMISSIONS.PMP_LESSON_LIST, component: 'views/pmp/LessonsLearned.vue', icon: 'Reading' }
]

export const PAGE_BY_PATH = new Map(PAGE_MODULES.map((m) => [m.path, m]))

/** 兼容数据库种子与组件命名的别名回退 */
const COMPONENT_ALIASES: Record<string, string> = {
  'views/Dashboard.vue': 'views/dashboard/index.vue',
  'views/pmp/EvmDashboard.vue': 'views/pmp/EvmMonitor.vue',
  'views/pmp/EvmMonitor.vue': 'views/pmp/EvmDashboard.vue',
  'views/pmp/RaidWorkspace.vue': 'views/pmp/RaidControl.vue',
  'views/pmp/RaidControl.vue': 'views/pmp/RaidWorkspace.vue'
}

export function resolveView(component?: string | null): Loader {
  const raw = (component ?? '').replace(/^\/?/, '').replace(/^src\//, '')
  const direct = viewFiles[`../${raw}`]
  if (direct) return direct
  const alias = COMPONENT_ALIASES[raw]
  if (alias && viewFiles[`../${alias}`]) return viewFiles[`../${alias}`]
  return () => import('@/views/placeholder/ModulePlaceholder.vue')
}

