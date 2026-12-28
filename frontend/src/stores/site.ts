import { defineStore } from 'pinia'
import { ref } from 'vue'
import { fetchPublicSettings } from '@/api/auth'
import type { SiteSettings } from '@/types/api'
import { readStorage, STORAGE_KEYS, writeStorage } from '@/utils/storage'

export const DEFAULT_SITE: SiteSettings = {
  siteLogo: '',
  siteFavicon: '',
  siteName: 'Smart ERP 智能仓储与进销存系统',
  siteShortName: 'Smart ERP',
  companyName: 'Petoi Smart Manufacturing Co., Ltd.',
  contactEmail: 'ops@smart-erp.local',
  siteDescription: '面向多仓、BOM 生产组装与智能进销存的现代化企业 ERP 平台',
  loginTitle: '智能 ERP 业务工作台',
  loginFeatureTags: ['多仓实时库存', 'BOM 原子组装', 'AI 确认卡片', 'TOTP 两步验证'],
  loginDescription: '统一管理采购、生产组装、销售发货与退货入库，AI 助手辅助查询与确认制写入。',
  copyright: '© 2026 Smart ERP. All rights reserved.',
  aiEnabled: true
}

const DEFAULT_FAVICON =
  'data:image/svg+xml,' +
  encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32"><rect width="32" height="32" rx="8" fill="#6366F1"/><path d="M9 11h14M9 16h10M9 21h14" stroke="#fff" stroke-width="2.5" stroke-linecap="round"/></svg>')

function normalize(data: Partial<SiteSettings> | null | undefined): SiteSettings {
  const merged = { ...DEFAULT_SITE, ...(data ?? {}) }
  const tags = merged.loginFeatureTags as unknown
  if (typeof tags === 'string') merged.loginFeatureTags = tags.split(/[,，]/).map((s) => s.trim()).filter(Boolean)
  else if (!Array.isArray(tags)) merged.loginFeatureTags = []
  return merged
}

export const useSiteStore = defineStore('site', () => {
  const settings = ref<SiteSettings>(normalize(readStorage<Partial<SiteSettings>>(STORAGE_KEYS.site, {})))
  const pageTitle = ref('')
  let pending: Promise<void> | null = null

  function applyDocument() {
    const base = settings.value.siteName || DEFAULT_SITE.siteName
    document.title = pageTitle.value ? `${pageTitle.value} - ${settings.value.siteShortName || base}` : base
    let link = document.querySelector<HTMLLinkElement>('link[rel="icon"]')
    if (!link) {
      link = document.createElement('link')
      link.rel = 'icon'
      document.head.appendChild(link)
    }
    link.href = settings.value.siteFavicon || DEFAULT_FAVICON
  }

  function setPageTitle(title?: string) {
    pageTitle.value = title ?? ''
    applyDocument()
  }

  function update(data: Partial<SiteSettings>) {
    settings.value = normalize({ ...settings.value, ...data })
    writeStorage(STORAGE_KEYS.site, settings.value)
    applyDocument()
  }

  function load() {
    pending ??= fetchPublicSettings()
      .then((data) => {
        settings.value = normalize(data)
        writeStorage(STORAGE_KEYS.site, settings.value)
        applyDocument()
      })
      .catch(() => applyDocument())
      .finally(() => (pending = null))
    return pending
  }

  return { settings, load, update, setPageTitle, applyDocument }
})
