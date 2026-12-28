import type { Component } from 'vue'

export interface FilterChip {
  key: string
  label: string
}

export interface ActionItem {
  key: string
  label: string
  icon?: Component
  type?: 'primary' | 'default' | 'danger'
  disabled?: boolean
  loading?: boolean
  /** 权限码，无权限时自动隐藏 */
  permission?: string | string[]
  onClick?: () => void
}
