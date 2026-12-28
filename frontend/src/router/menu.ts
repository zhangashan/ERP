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

function page(id: number, parentId: number | null, path: string, sort: number): MenuNode {
  const m = PAGE_BY_PATH.get(path)!
  return { id, parentId, type: 2, name: m.title, path, component: m.component, permission: m.permission, icon: m.icon, sort, children: [] }
}

function dir(id: number, name: string, path: string, icon: string, sort: number, children: MenuNode[]): MenuNode {
  return { id, parentId: null, type: 1, name, path, component: null, permission: null, icon, sort, children }
}

/** 默认完整菜单兜底，结构与 V1 seed + V4__erp_v2_seed + V6__pmp_seed 一致 */
export const DEFAULT_MENUS: MenuNode[] = [
  page(1, null, '/dashboard', 1),
  dir(2, '库存管理', '/inventory-management', 'DataAnalysis', 2, [
    page(21, 2, '/inventory', 1),
    page(22, 2, '/inventory/logs', 2),
    page(23, 2, '/transfers', 3),
    page(24, 2, '/stocktakes', 4)
  ]),
  dir(3, '生产管理', '/production', 'Operation', 3, [
    page(31, 3, '/assembly', 1),
    page(32, 3, '/disassembly', 2)
  ]),
  dir(4, '进销存', '/trade', 'ShoppingCart', 4, [
    page(41, 4, '/purchase', 1),
    page(42, 4, '/sales', 2),
    page(43, 4, '/returns', 3),
    page(44, 4, '/purchase-returns', 4),
    page(45, 4, '/suppliers', 5),
    page(46, 4, '/customers', 6)
  ]),
  dir(5, '系统管理', '/system', 'Tools', 5, [
    page(51, 5, '/system/users', 1),
    page(52, 5, '/system/roles', 2),
    page(53, 5, '/system/menus', 3),
    page(54, 5, '/system/settings', 4),
    page(55, 5, '/products', 5),
    page(56, 5, '/warehouses', 6),
    page(57, 5, '/system/audit-logs', 7)
  ]),
  dir(6, '财务与报表', '/finance', 'Money', 6, [
    page(61, 6, '/finance/receivables', 1),
    page(62, 6, '/finance/payables', 2),
    page(63, 6, '/reports', 3)
  ]),
  dir(7, '项目管理', '/pmp', 'Briefcase', 7, [
    page(71, 7, '/pmp/projects', 1),
    page(72, 7, '/pmp/tasks', 2),
    page(73, 7, '/pmp/evm', 3),
    page(74, 7, '/pmp/raid', 4),
    page(75, 7, '/pmp/lessons', 5)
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

export function buildNavItems(menus: MenuNode[], can: (code: string) => boolean, aiEnabled: boolean): NavItem[] {
  const source = menus.length ? menus : DEFAULT_MENUS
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
        const permission = n.permission || PAGE_BY_PATH.get(n.path)?.permission || null
        if (permission && !can(permission)) return []
        return [{ key, title: n.name, path: n.path, icon: n.icon, permission, children: [] }]
      })

  const items = convert(source)
  if (aiEnabled) items.unshift({ key: '/ai', title: 'AI 助手', path: '/ai', icon: 'Sparkles', permission: null, children: [] })
  return items
}

export function firstAllowedPath(can: (code: string) => boolean, aiEnabled: boolean): string {
  const hit = PAGE_MODULES.find((m) => can(m.permission))
  if (hit) return hit.path
  return aiEnabled ? '/ai' : '/403'
}
