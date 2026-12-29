import { PERMISSIONS } from '@/constants/permissions'
import type { MenuNode } from '@/types/api'
import { PAGE_BY_PATH, PAGE_MODULES } from './modules'

export interface NavItem {
  key: string
  title: string
  path: string | null
  icon: string | null
  permission: string | null
  children: NavItem[]
}

export const NAV_GROUP_KEYS = {
  AI: 'group:ai',
  ERP: 'group:erp',
  PMP: 'group:pmp'
} as const

function page(id: number, parentId: number | null, path: string, sort: number): MenuNode {
  const m = PAGE_BY_PATH.get(path)!
  return { id, parentId, type: 2, name: m.title, path, component: m.component, permission: m.permission, icon: m.icon, sort, children: [] }
}

function dir(id: number, name: string, path: string, icon: string, sort: number, children: MenuNode[]): MenuNode {
  return { id, parentId: null, type: 1, name, path, component: null, permission: null, icon, sort, children }
}

/** 默认完整菜单兜底，结构与 V2/V4/V6/V8/V9/V10/V11 迁移脚本一致 */
export const DEFAULT_MENUS: MenuNode[] = [
  dir(8, 'AI 智能助手', '/ai-hub', 'Sparkles', 0, [
    page(81, 8, '/ai/settings', 2)
  ]),
  page(1, null, '/dashboard', 1),
  dir(4, '进销存', '/trade', 'ShoppingCart', 2, [
    page(41, 4, '/purchase', 1),
    page(42, 4, '/sales', 2),
    page(43, 4, '/returns', 3),
    page(44, 4, '/purchase-returns', 4),
    page(45, 4, '/suppliers', 5),
    page(46, 4, '/customers', 6),
    page(47, 4, '/sales-quotes', 7),
    page(48, 4, '/purchase-requests', 8),
    page(49, 4, '/approvals', 9)
  ]),
  dir(2, '库存管理', '/inventory-management', 'DataAnalysis', 3, [
    page(21, 2, '/inventory', 1),
    page(22, 2, '/inventory/logs', 2),
    page(23, 2, '/transfers', 3),
    page(24, 2, '/stocktakes', 4)
  ]),
  dir(3, '生产管理', '/production', 'Operation', 4, [
    page(31, 3, '/assembly', 1),
    page(32, 3, '/disassembly', 2)
  ]),
  dir(6, '财务与报表', '/finance', 'Money', 5, [
    page(61, 6, '/finance/receivables', 1),
    page(62, 6, '/finance/payables', 2),
    page(63, 6, '/reports', 3),
    page(64, 6, '/finance/invoices-aging', 4)
  ]),
  dir(5, '系统管理', '/system', 'Tools', 6, [
    page(51, 5, '/system/users', 1),
    page(52, 5, '/system/roles', 2),
    page(53, 5, '/system/menus', 3),
    page(55, 5, '/products', 5),
    page(56, 5, '/warehouses', 6),
    page(57, 5, '/system/audit-logs', 7)
  ]),
  page(54, null, '/system/settings', 7),
  dir(10, '物流与报关', '/logistics', 'Van', 10, [
    page(101, 10, '/logistics/shipments', 1),
    page(102, 10, '/logistics/customs', 2)
  ]),
  dir(7, '项目管理', '/pmp', 'Briefcase', 8, [
    page(71, 7, '/pmp/projects', 1),
    page(72, 7, '/pmp/tasks', 2),
    page(73, 7, '/pmp/evm', 3),
    page(74, 7, '/pmp/raid', 4),
    page(75, 7, '/pmp/lessons', 5),
    page(76, 7, '/pmp/templates', 6),
    page(77, 7, '/pmp/resource-sprint', 7)
  ])
]

export function flattenPages(menus: MenuNode[]): MenuNode[] {
  const out: MenuNode[] = []
  const walk = (nodes: MenuNode[]) => {
    for (const n of nodes) {
      if (n.type === 2 && n.path) out.push(n)
      if (n.children?.length) walk(n.children)
    }
  }
  walk(menus)
  return out
}

/** 递归判断导航节点（任意层级）是否包含目标路由路径 */
export function containsPath(item: NavItem, path: string): boolean {
  if (item.path === path) return true
  return item.children.some((c) => containsPath(c, path))
}

const ERP_ORDER = [
  '/dashboard',
  '/trade',
  '/inventory-management',
  '/production',
  '/logistics',
  '/finance',
  '/system',
  '/system/settings'
]

function isAiNode(item: NavItem): boolean {
  return item.key === '/ai-hub' || item.key === '/ai' || item.key === '/ai/settings' || (item.path?.startsWith('/ai') ?? false)
}

function isPmpNode(item: NavItem): boolean {
  return item.key === '/pmp' || (item.path?.startsWith('/pmp') ?? false)
}

export function buildNavItems(menus: MenuNode[], can: (code: string) => boolean, aiEnabled: boolean): NavItem[] {
  const source = menus.length ? menus : DEFAULT_MENUS
  const canAiSettings = can(PERMISSIONS.AI_SETTING_VIEW) || can(PERMISSIONS.SYSTEM_SETTING_VIEW)

  const convert = (nodes: MenuNode[]): NavItem[] =>
    [...nodes]
      .filter((n) => n.type !== 3)
      .sort((a, b) => (a.sort ?? 0) - (b.sort ?? 0))
      .flatMap((n): NavItem[] => {
        const children = convert(n.children ?? [])
        const key = n.path || `menu-${n.id}`
        if (n.type === 1 || children.length) {
          if (!children.length) return []
          return [{ key, title: n.name, path: null, icon: n.icon, permission: n.permission, children }]
        }
        if (!n.path || n.path === '/ai') return []
        if (n.path === '/ai/settings') {
          if (!canAiSettings) return []
          return [{ key: '/ai/settings', title: n.name || 'AI API 配置', path: '/ai/settings', icon: n.icon || 'KeyRound', permission: PERMISSIONS.AI_SETTING_VIEW, children: [] }]
        }
        const permission = n.permission || PAGE_BY_PATH.get(n.path)?.permission || null
        if (permission && !can(permission)) return []
        return [{ key, title: n.name, path: n.path, icon: n.icon, permission, children: [] }]
      })

  const converted = convert(source)

  // 1. AI 智能助手（排第一）
  const aiChildren: NavItem[] = []
  if (aiEnabled) {
    aiChildren.push({ key: '/ai', title: 'AI 对话', path: '/ai', icon: 'Bot', permission: null, children: [] })
  }
  const extraAi: NavItem[] = []
  const erpChildren: NavItem[] = []
  const pmpChildren: NavItem[] = []

  for (const item of converted) {
    if (isAiNode(item)) {
      if (item.children.length) extraAi.push(...item.children)
      else extraAi.push(item)
    } else if (isPmpNode(item)) {
      if (item.children.length) pmpChildren.push(...item.children)
      else pmpChildren.push(item)
    } else {
      erpChildren.push(item)
    }
  }

  // 补齐 AI API 配置入口（去重）
  const existingAiSettings = extraAi.find((c) => c.path === '/ai/settings')
  if (existingAiSettings) {
    aiChildren.push(existingAiSettings)
  } else if (canAiSettings) {
    aiChildren.push({
      key: '/ai/settings',
      title: 'AI API 配置',
      path: '/ai/settings',
      icon: 'KeyRound',
      permission: PERMISSIONS.AI_SETTING_VIEW,
      children: []
    })
  }
  for (const c of extraAi) {
    if (c.path !== '/ai' && c.path !== '/ai/settings' && !aiChildren.some((x) => x.key === c.key)) {
      aiChildren.push(c)
    }
  }

  // 2. ERP 业务系统：按标准业务顺序排列，确保系统设置与系统管理同级紧邻
  const erpRank = new Map(ERP_ORDER.map((k, i) => [k, i]))
  erpChildren.sort((a, b) => {
    const ra = erpRank.get(a.key) ?? ERP_ORDER.length + 1
    const rb = erpRank.get(b.key) ?? ERP_ORDER.length + 1
    return ra - rb
  })

  const groups: NavItem[] = []
  if (aiChildren.length) {
    groups.push({
      key: NAV_GROUP_KEYS.AI,
      title: 'AI 智能助手',
      path: null,
      icon: 'Sparkles',
      permission: null,
      children: aiChildren
    })
  }
  if (erpChildren.length) {
    groups.push({
      key: NAV_GROUP_KEYS.ERP,
      title: 'ERP 业务系统',
      path: null,
      icon: 'Layers',
      permission: null,
      children: erpChildren
    })
  }
  if (pmpChildren.length) {
    groups.push({
      key: NAV_GROUP_KEYS.PMP,
      title: '项目管理',
      path: null,
      icon: 'Briefcase',
      permission: null,
      children: pmpChildren
    })
  }
  return groups
}

/** 登录默认进入 /ai（当 AI 启用时）；AI 关闭时回退到第一个有权限业务页 */
export function firstAllowedPath(can: (code: string) => boolean, aiEnabled: boolean): string {
  if (aiEnabled) return '/ai'
  const hit =
    PAGE_MODULES.find((m) => m.path !== '/ai/settings' && can(m.permission)) ??
    PAGE_MODULES.find((m) => can(m.permission))
  return hit ? hit.path : '/403'
}
