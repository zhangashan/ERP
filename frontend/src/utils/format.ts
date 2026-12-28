import type { Decimal } from '@/types/api'

export function toNumber(v: Decimal | null | undefined): number {
  const n = Number(v ?? 0)
  return Number.isFinite(n) ? n : 0
}

export function formatMoney(v: Decimal | null | undefined): string {
  return toNumber(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

export function formatQty(v: Decimal | null | undefined): string {
  return toNumber(v).toFixed(3)
}

const WEEKDAYS = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']

export function parseDate(value?: string | null): Date {
  if (!value) return new Date()
  const m = /^(\d{4})-(\d{2})-(\d{2})(?:[ T](\d{2}):(\d{2})(?::(\d{2}))?)?/.exec(value)
  if (!m) return new Date(value)
  return new Date(+m[1], +m[2] - 1, +m[3], +(m[4] ?? 0), +(m[5] ?? 0), +(m[6] ?? 0))
}

export function formatTodayGreeting(value?: string | null): string {
  const d = parseDate(value)
  return `今天是 ${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日 ${WEEKDAYS[d.getDay()]}`
}
