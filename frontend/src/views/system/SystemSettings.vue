<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import {
  Bot,
  Globe,
  KeyRound,
  RefreshCw,
  RotateCcw,
  Save,
  ShieldCheck,
  Sliders,
  Sparkles,
  Upload
} from 'lucide-vue-next'
import {
  fetchAiModels,
  getSystemSettings,
  saveAiSettings,
  saveSiteSettings,
  saveSystemParams,
  uploadSiteImage,
  type AiProtocol,
  type ApiKeySource
} from '@/api/system'
import { MobileBottomActionBar, type ActionItem } from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import { DEFAULT_SITE, useSiteStore } from '@/stores/site'

type TabKey = 'site' | 'ai' | 'params'

const ALLOWED_SITE_IMAGES = ['image/png', 'image/jpeg', 'image/gif', 'image/webp', 'image/x-icon', 'image/vnd.microsoft.icon', 'image/svg+xml']
const MAX_IMAGE_SIZE = 2 * 1024 * 1024

const siteStore = useSiteStore()
const activeTab = ref<TabKey>('site')
const loading = ref(false)

// --- Tab 1: Site Info ---
const siteFormRef = ref<FormInstance>()
const siteSaving = ref(false)
const logoInputRef = ref<HTMLInputElement>()
const faviconInputRef = ref<HTMLInputElement>()
const uploadingLogo = ref(false)
const uploadingFavicon = ref(false)

const siteForm = reactive({
  siteLogo: '',
  siteFavicon: '',
  siteName: DEFAULT_SITE.siteName,
  siteShortName: DEFAULT_SITE.siteShortName,
  companyName: DEFAULT_SITE.companyName,
  contactEmail: DEFAULT_SITE.contactEmail,
  siteDescription: DEFAULT_SITE.siteDescription,
  loginTitle: DEFAULT_SITE.loginTitle,
  loginFeatureTagsText: DEFAULT_SITE.loginFeatureTags.join(', '),
  loginDescription: DEFAULT_SITE.loginDescription,
  copyright: DEFAULT_SITE.copyright
})

const siteRules: FormRules = {
  siteName: [
    { required: true, message: '请输入站点名称', trigger: 'blur' },
    { max: 80, message: '站点名称不能超过 80 个字符', trigger: 'blur' }
  ],
  siteShortName: [
    { required: true, message: '请输入站点短名称', trigger: 'blur' },
    { max: 50, message: '站点短名称不能超过 50 个字符', trigger: 'blur' }
  ],
  siteDescription: [{ max: 255, message: '站点描述不能超过 255 个字符', trigger: 'blur' }],
  loginTitle: [{ max: 120, message: '登录页主标题不能超过 120 个字符', trigger: 'blur' }],
  loginDescription: [{ max: 300, message: '登录页说明文案不能超过 300 个字符', trigger: 'blur' }]
}

const parsedFeatureTags = computed(() =>
  siteForm.loginFeatureTagsText
    .split(/[,，]/)
    .map((s) => s.trim())
    .filter(Boolean)
)

// --- Tab 2: AI Interface ---
const aiFormRef = ref<FormInstance>()
const aiSaving = ref(false)
const fetchingModels = ref(false)
const modelOptions = ref<string[]>([])

const aiStatus = reactive<{
  apiKeyMasked: string
  apiKeyConfigured: boolean
  apiKeySource: ApiKeySource
}>({
  apiKeyMasked: '',
  apiKeyConfigured: false,
  apiKeySource: 'none'
})

const aiForm = reactive<{
  aiEnabled: boolean
  aiProtocol: AiProtocol
  aiBaseUrl: string
  aiModel: string
  aiTimeoutMs: number
  apiKey: string
  clearApiKey: boolean
}>({
  aiEnabled: true,
  aiProtocol: 'chat_completions',
  aiBaseUrl: '',
  aiModel: '',
  aiTimeoutMs: 30000,
  apiKey: '',
  clearApiKey: false
})

const aiRules: FormRules = {
  aiBaseUrl: [{ required: true, message: '请输入 AI 接口 Base URL', trigger: 'blur' }],
  aiModel: [{ required: true, message: '请选择或输入模型名称', trigger: 'change' }]
}

const keySourceLabel = computed(() => {
  if (!aiStatus.apiKeyConfigured || aiStatus.apiKeySource === 'none') return '未配置 API Key'
  if (aiStatus.apiKeySource === 'database') return '已配置 · 数据库 AES-256-GCM 加密存储'
  return '已配置 · 环境变量 LLM_API_KEY'
})

// --- Tab 3: System Params ---
const paramsSaving = ref(false)
const paramsForm = reactive({
  inventoryWarningThreshold: 50
})

const bottomActions = computed<ActionItem[]>(() => {
  const saveAction: ActionItem =
    activeTab.value === 'site'
      ? {
          key: 'save-site',
          label: '保存站点信息',
          icon: Save,
          type: 'primary',
          loading: siteSaving.value,
          permission: PERMISSIONS.SYSTEM_SETTING_EDIT,
          onClick: submitSite
        }
      : activeTab.value === 'ai'
        ? {
            key: 'save-ai',
            label: '保存 AI 设置',
            icon: Save,
            type: 'primary',
            loading: aiSaving.value,
            permission: PERMISSIONS.SYSTEM_SETTING_EDIT,
            onClick: submitAi
          }
        : {
            key: 'save-params',
            label: '保存系统参数',
            icon: Save,
            type: 'primary',
            loading: paramsSaving.value,
            permission: PERMISSIONS.SYSTEM_SETTING_EDIT,
            onClick: submitParams
          }
  return [
    saveAction,
    {
      key: 'refresh',
      label: '刷新配置',
      icon: RefreshCw,
      loading: loading.value,
      onClick: load
    }
  ]
})

async function load() {
  loading.value = true
  try {
    const res = await getSystemSettings()
    const s = res.site ?? {}
    siteForm.siteLogo = s.siteLogo ?? ''
    siteForm.siteFavicon = s.siteFavicon ?? ''
    siteForm.siteName = s.siteName || DEFAULT_SITE.siteName
    siteForm.siteShortName = s.siteShortName || DEFAULT_SITE.siteShortName
    siteForm.companyName = s.companyName ?? ''
    siteForm.contactEmail = s.contactEmail ?? ''
    siteForm.siteDescription = s.siteDescription ?? ''
    siteForm.loginTitle = s.loginTitle ?? ''
    const rawTags = s.loginFeatureTags as string[] | string | undefined
    siteForm.loginFeatureTagsText = Array.isArray(rawTags)
      ? rawTags.join(', ')
      : typeof rawTags === 'string'
        ? rawTags
        : DEFAULT_SITE.loginFeatureTags.join(', ')
    siteForm.loginDescription = s.loginDescription ?? ''
    siteForm.copyright = s.copyright ?? ''

    const a = res.ai ?? {}
    aiForm.aiEnabled = a.aiEnabled ?? true
    aiForm.aiProtocol = a.aiProtocol === 'responses' ? 'responses' : 'chat_completions'
    aiForm.aiBaseUrl = a.aiBaseUrl ?? ''
    aiForm.aiModel = a.aiModel ?? ''
    aiForm.aiTimeoutMs = Number(a.aiTimeoutMs ?? 30000)
    aiForm.apiKey = ''
    aiForm.clearApiKey = false
    aiStatus.apiKeyMasked = a.apiKeyMasked ?? ''
    aiStatus.apiKeyConfigured = Boolean(a.apiKeyConfigured)
    aiStatus.apiKeySource = a.apiKeySource ?? (a.apiKeyConfigured ? 'database' : 'none')
    if (aiForm.aiModel && !modelOptions.value.includes(aiForm.aiModel)) {
      modelOptions.value = [aiForm.aiModel, ...modelOptions.value]
    }

    const p = res.params ?? {}
    paramsForm.inventoryWarningThreshold = Number(p.inventoryWarningThreshold ?? 50)
  } finally {
    loading.value = false
  }
}

async function handleBrandUpload(event: Event, kind: 'logo' | 'favicon') {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (file.type && !ALLOWED_SITE_IMAGES.includes(file.type)) {
    ElMessage.warning('仅支持 PNG / JPG / GIF / WEBP / ICO / SVG 格式')
    return
  }
  if (file.size > MAX_IMAGE_SIZE) {
    ElMessage.warning('图片大小不能超过 2MB')
    return
  }
  if (kind === 'logo') uploadingLogo.value = true
  else uploadingFavicon.value = true
  try {
    const res = await uploadSiteImage(file)
    if (kind === 'logo') siteForm.siteLogo = res.url
    else siteForm.siteFavicon = res.url
    ElMessage.success(kind === 'logo' ? '网站 Logo 上传成功' : '网站 Favicon 上传成功')
  } finally {
    uploadingLogo.value = false
    uploadingFavicon.value = false
  }
}

async function submitSite() {
  const valid = await siteFormRef.value?.validate().catch(() => false)
  if (!valid) return
  siteSaving.value = true
  try {
    const payload = {
      siteLogo: siteForm.siteLogo,
      siteFavicon: siteForm.siteFavicon,
      siteName: siteForm.siteName.trim(),
      siteShortName: siteForm.siteShortName.trim(),
      companyName: siteForm.companyName.trim(),
      contactEmail: siteForm.contactEmail.trim(),
      siteDescription: siteForm.siteDescription.trim(),
      loginTitle: siteForm.loginTitle.trim(),
      loginFeatureTags: parsedFeatureTags.value,
      loginDescription: siteForm.loginDescription.trim(),
      copyright: siteForm.copyright.trim()
    }
    const saved = await saveSiteSettings(payload)
    siteStore.update({ ...payload, ...(saved ?? {}) })
    ElMessage.success('站点信息已保存并实时生效')
  } finally {
    siteSaving.value = false
  }
}

async function handleFetchModels() {
  if (!aiForm.aiBaseUrl.trim()) {
    ElMessage.warning('请先填写 Base URL')
    return
  }
  fetchingModels.value = true
  try {
    const models = await fetchAiModels({
      aiBaseUrl: aiForm.aiBaseUrl.trim(),
      ...(aiForm.apiKey.trim() ? { apiKey: aiForm.apiKey.trim() } : {})
    })
    modelOptions.value = models
    if (models.length) {
      if (!aiForm.aiModel) aiForm.aiModel = models[0]
      ElMessage.success(`成功获取 ${models.length} 个可用模型`)
    } else {
      ElMessage.warning('上游未返回模型列表，可手动输入模型名称')
    }
  } finally {
    fetchingModels.value = false
  }
}

async function submitAi() {
  const valid = await aiFormRef.value?.validate().catch(() => false)
  if (!valid) return
  aiSaving.value = true
  try {
    const saved = await saveAiSettings({
      aiEnabled: aiForm.aiEnabled,
      aiProtocol: aiForm.aiProtocol,
      aiBaseUrl: aiForm.aiBaseUrl.trim(),
      aiModel: aiForm.aiModel.trim(),
      aiTimeoutMs: Number(aiForm.aiTimeoutMs || 30000),
      ...(aiForm.clearApiKey ? { clearApiKey: true } : aiForm.apiKey.trim() ? { apiKey: aiForm.apiKey.trim() } : {})
    })
    siteStore.update({ aiEnabled: aiForm.aiEnabled })
    aiForm.apiKey = ''
    aiForm.clearApiKey = false
    if (saved) {
      aiStatus.apiKeyMasked = saved.apiKeyMasked ?? ''
      aiStatus.apiKeyConfigured = Boolean(saved.apiKeyConfigured)
      aiStatus.apiKeySource = saved.apiKeySource ?? 'none'
    } else {
      await load()
    }
    ElMessage.success('AI 接口设置已保存')
  } finally {
    aiSaving.value = false
  }
}

async function submitParams() {
  const threshold = Math.floor(Number(paramsForm.inventoryWarningThreshold))
  if (!Number.isFinite(threshold) || threshold < 1) {
    ElMessage.warning('库存预警阈值必须为正整数')
    return
  }
  paramsSaving.value = true
  try {
    await saveSystemParams({ inventoryWarningThreshold: threshold })
    paramsForm.inventoryWarningThreshold = threshold
    ElMessage.success('系统参数已保存，已同步至看板预警统计')
  } finally {
    paramsSaving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page-wrap">
    <header class="page-head">
      <div class="page-head-main">
        <span class="page-eyebrow">SYSTEM PREFERENCES</span>
        <h1 class="page-title">系统设置</h1>
        <p class="page-sub">维护站点品牌、登录页文案、AI 接口参数和库存预警阈值；AI Key 加密存储且永不回传完整值。</p>
      </div>
      <MobileBottomActionBar :actions="bottomActions" :primary-count="2" />
    </header>

    <section v-loading="loading" class="panel erp-card">
      <el-tabs v-model="activeTab" class="settings-tabs">
        <!-- Tab 1: 站点信息 -->
        <el-tab-pane name="site">
          <template #label>
            <span class="tab-label"><Globe :size="15" />站点信息</span>
          </template>

          <div class="site-layout">
            <el-form ref="siteFormRef" :model="siteForm" :rules="siteRules" label-position="top" class="site-form">
              <div class="brand-upload-grid">
                <div class="brand-upload-box">
                  <div class="brand-upload-title">网站 Logo</div>
                  <div class="brand-upload-row">
                    <div class="brand-thumb">
                      <img v-if="siteForm.siteLogo" :src="siteForm.siteLogo" alt="Logo" />
                      <Sparkles v-else :size="20" />
                    </div>
                    <div class="brand-upload-btns">
                      <button
                        v-permission="PERMISSIONS.SYSTEM_SETTING_EDIT"
                        type="button"
                        class="erp-btn"
                        :disabled="uploadingLogo"
                        @click="logoInputRef?.click()"
                      >
                        <Upload :size="14" />{{ uploadingLogo ? '上传中…' : '上传 Logo' }}
                      </button>
                      <button
                        v-permission="PERMISSIONS.SYSTEM_SETTING_EDIT"
                        type="button"
                        class="erp-btn"
                        :disabled="!siteForm.siteLogo"
                        @click="siteForm.siteLogo = ''"
                      >
                        <RotateCcw :size="14" />恢复默认
                      </button>
                    </div>
                    <input
                      ref="logoInputRef"
                      type="file"
                      accept="image/png,image/jpeg,image/gif,image/webp,image/svg+xml"
                      class="sr-only"
                      @change="handleBrandUpload($event, 'logo')"
                    />
                  </div>
                </div>

                <div class="brand-upload-box">
                  <div class="brand-upload-title">网站 Favicon</div>
                  <div class="brand-upload-row">
                    <div class="brand-thumb brand-thumb--sm">
                      <img v-if="siteForm.siteFavicon" :src="siteForm.siteFavicon" alt="Favicon" />
                      <Globe v-else :size="18" />
                    </div>
                    <div class="brand-upload-btns">
                      <button
                        v-permission="PERMISSIONS.SYSTEM_SETTING_EDIT"
                        type="button"
                        class="erp-btn"
                        :disabled="uploadingFavicon"
                        @click="faviconInputRef?.click()"
                      >
                        <Upload :size="14" />{{ uploadingFavicon ? '上传中…' : '上传图标' }}
                      </button>
                      <button
                        v-permission="PERMISSIONS.SYSTEM_SETTING_EDIT"
                        type="button"
                        class="erp-btn"
                        :disabled="!siteForm.siteFavicon"
                        @click="siteForm.siteFavicon = ''"
                      >
                        <RotateCcw :size="14" />恢复默认
                      </button>
                    </div>
                    <input
                      ref="faviconInputRef"
                      type="file"
                      accept="image/png,image/x-icon,image/vnd.microsoft.icon,image/svg+xml,image/webp"
                      class="sr-only"
                      @change="handleBrandUpload($event, 'favicon')"
                    />
                  </div>
                  <span class="field-hint">建议 32×32 或 64×64 PNG / ICO，≤ 2MB</span>
                </div>
              </div>

              <el-row :gutter="16">
                <el-col :xs="24" :md="12">
                  <el-form-item label="站点名称" prop="siteName">
                    <el-input v-model="siteForm.siteName" maxlength="80" placeholder="如 Smart ERP 智能仓储系统" />
                  </el-form-item>
                </el-col>
                <el-col :xs="24" :md="12">
                  <el-form-item label="站点短名称" prop="siteShortName">
                    <el-input v-model="siteForm.siteShortName" maxlength="50" placeholder="如 Smart ERP" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-row :gutter="16">
                <el-col :xs="24" :md="12">
                  <el-form-item label="公司名称" prop="companyName">
                    <el-input v-model="siteForm.companyName" maxlength="100" placeholder="公司或组织名称" />
                  </el-form-item>
                </el-col>
                <el-col :xs="24" :md="12">
                  <el-form-item label="联系邮箱" prop="contactEmail">
                    <el-input v-model="siteForm.contactEmail" maxlength="100" placeholder="ops@example.com" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-form-item label="站点描述" prop="siteDescription">
                <el-input v-model="siteForm.siteDescription" type="textarea" :rows="2" maxlength="255" show-word-limit />
              </el-form-item>

              <el-form-item label="登录页主标题（支持换行）" prop="loginTitle">
                <el-input v-model="siteForm.loginTitle" type="textarea" :rows="2" maxlength="120" show-word-limit />
              </el-form-item>

              <el-form-item label="登录页特色标签（逗号分隔）">
                <el-input v-model="siteForm.loginFeatureTagsText" placeholder="多仓实时库存, BOM 原子组装, AI 确认卡片" />
              </el-form-item>

              <el-form-item label="登录页说明文案" prop="loginDescription">
                <el-input v-model="siteForm.loginDescription" type="textarea" :rows="3" maxlength="300" show-word-limit />
              </el-form-item>

              <el-form-item label="版权信息" prop="copyright">
                <el-input v-model="siteForm.copyright" maxlength="160" placeholder="© 2026 Smart ERP. All rights reserved." />
              </el-form-item>
            </el-form>

            <!-- Realtime Brand Preview -->
            <aside class="preview-panel">
              <div class="preview-eyebrow">实时品牌预览</div>
              <div class="preview-sidebar-bar">
                <div class="preview-logo">
                  <img v-if="siteForm.siteLogo" :src="siteForm.siteLogo" alt="Logo" />
                  <Sparkles v-else :size="16" />
                </div>
                <div class="preview-brand-text">
                  <strong>{{ siteForm.siteShortName || 'Smart ERP' }}</strong>
                  <span>{{ siteForm.companyName || siteForm.siteName }}</span>
                </div>
              </div>

              <div class="preview-login-card">
                <div class="preview-login-title">{{ siteForm.loginTitle || siteForm.siteName }}</div>
                <p class="preview-login-desc">{{ siteForm.loginDescription || siteForm.siteDescription }}</p>
                <div v-if="parsedFeatureTags.length" class="preview-tags">
                  <span v-for="t in parsedFeatureTags" :key="t" class="preview-tag">{{ t }}</span>
                </div>
                <div class="preview-footer">
                  <span>{{ siteForm.copyright || '© Smart ERP' }}</span>
                  <span v-if="siteForm.contactEmail">{{ siteForm.contactEmail }}</span>
                </div>
              </div>
            </aside>
          </div>
        </el-tab-pane>

        <!-- Tab 2: AI 接口 -->
        <el-tab-pane name="ai">
          <template #label>
            <span class="tab-label"><Bot :size="15" />AI 接口</span>
          </template>

          <el-form ref="aiFormRef" :model="aiForm" :rules="aiRules" label-position="top" class="narrow-form">
            <div class="switch-card">
              <div>
                <div class="switch-title">启用 AI 智能助手</div>
                <div class="switch-desc">关闭后全站右下角聊天浮窗自动隐藏，且后端 AI 对话接口拒绝请求。</div>
              </div>
              <el-switch v-model="aiForm.aiEnabled" size="large" />
            </div>

            <el-form-item label="接口协议">
              <el-select v-model="aiForm.aiProtocol" style="width: 100%">
                <el-option
                  label="OpenAI Chat Completions（通义 / DeepSeek / Ollama 兼容）"
                  value="chat_completions"
                />
                <el-option label="OpenAI Responses API" value="responses" />
              </el-select>
            </el-form-item>

            <el-form-item label="Base URL" prop="aiBaseUrl">
              <el-input
                v-model="aiForm.aiBaseUrl"
                placeholder="https://dashscope.aliyuncs.com/compatible-mode/v1"
              />
            </el-form-item>

            <el-form-item label="模型名称" prop="aiModel">
              <div class="model-row">
                <el-select
                  v-model="aiForm.aiModel"
                  filterable
                  allow-create
                  default-first-option
                  placeholder="请选择或输入模型 ID"
                  style="flex: 1"
                >
                  <el-option v-for="m in modelOptions" :key="m" :label="m" :value="m" />
                </el-select>
                <button
                  v-permission="PERMISSIONS.SYSTEM_SETTING_EDIT"
                  type="button"
                  class="erp-btn"
                  :disabled="fetchingModels"
                  @click="handleFetchModels"
                >
                  <RefreshCw :size="15" :class="{ spin: fetchingModels }" />
                  {{ fetchingModels ? '获取中…' : '获取模型' }}
                </button>
              </div>
            </el-form-item>

            <el-form-item label="请求超时（毫秒）">
              <el-input-number
                v-model="aiForm.aiTimeoutMs"
                :min="1000"
                :max="300000"
                :step="5000"
                controls-position="right"
                style="width: 220px"
              />
            </el-form-item>

            <div class="key-status-card">
              <div class="key-status-head">
                <ShieldCheck :size="18" :class="aiStatus.apiKeyConfigured ? 'text-ok' : 'text-muted'" />
                <strong>{{ keySourceLabel }}</strong>
              </div>
              <div v-if="aiStatus.apiKeyMasked" class="key-mask">
                <KeyRound :size="14" />
                <span>当前掩码：{{ aiStatus.apiKeyMasked }}</span>
              </div>
              <p class="key-note">
                数据库 Key 使用 AES-256-GCM 加密存储且永不回传明文；也支持环境变量 <code>LLM_API_KEY</code>，数据库 Key 优先级更高。
              </p>
            </div>

            <el-form-item label="更新 API Key（选填）">
              <el-input
                v-model="aiForm.apiKey"
                type="password"
                show-password
                :disabled="aiForm.clearApiKey"
                placeholder="留空保持现有 Key 不变，输入新值将覆盖并加密存储"
              />
              <el-checkbox v-model="aiForm.clearApiKey" class="clear-key-check" @change="aiForm.clearApiKey && (aiForm.apiKey = '')">
                清除已保存的数据库 Key（保存后将自动回退环境变量 LLM_API_KEY）
              </el-checkbox>
            </el-form-item>
          </el-form>
        </el-tab-pane>

        <!-- Tab 3: 系统参数 -->
        <el-tab-pane name="params">
          <template #label>
            <span class="tab-label"><Sliders :size="15" />系统参数</span>
          </template>

          <el-form label-position="top" class="narrow-form">
            <div class="param-card">
              <el-form-item label="库存预警阈值（可用库存 ≤ 该值时触发预警）">
                <el-input-number
                  v-model="paramsForm.inventoryWarningThreshold"
                  :min="1"
                  :max="999999"
                  :step="5"
                  :precision="0"
                  controls-position="right"
                  style="width: 220px"
                />
                <span class="field-hint">
                  保存后立即同步到数据看板的「库存预警商品」统计与库存看板的低库存高亮提醒。
                </span>
              </el-form-item>
            </div>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </section>
  </div>
</template>

<style scoped>
.page-wrap { display: flex; flex-direction: column; gap: 18px; }
.page-head { display: flex; flex-wrap: wrap; align-items: flex-end; justify-content: space-between; gap: 14px; }
.page-head-main { display: flex; flex-direction: column; gap: 4px; }
.page-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.page-title { margin: 0; font-size: 22px; font-weight: 700; color: var(--erp-text); }
.page-sub { margin: 0; font-size: 13px; color: var(--erp-text-2); }

.panel { padding: 18px; }
.tab-label { display: inline-flex; align-items: center; gap: 6px; font-weight: 500; }

.site-layout { display: grid; grid-template-columns: minmax(0, 1.35fr) minmax(280px, 0.9fr); gap: 24px; align-items: start; margin-top: 8px; }
.brand-upload-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; margin-bottom: 18px; }
.brand-upload-box {
  padding: 14px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface-2);
}
.brand-upload-title { font-size: 13px; font-weight: 600; color: var(--erp-text); margin-bottom: 10px; }
.brand-upload-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.brand-thumb {
  width: 56px; height: 56px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface);
  color: var(--erp-primary); display: flex; align-items: center; justify-content: center; overflow: hidden; flex-shrink: 0;
}
.brand-thumb--sm { width: 44px; height: 44px; border-radius: 10px; }
.brand-thumb img { width: 100%; height: 100%; object-fit: contain; }
.brand-upload-btns { display: flex; flex-wrap: wrap; gap: 8px; }

.preview-panel {
  padding: 16px; border-radius: 14px; border: 1px solid var(--erp-border); background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 14px; position: sticky; top: 16px;
}
.preview-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .1em; color: var(--erp-text-3); }
.preview-sidebar-bar {
  display: flex; align-items: center; gap: 10px; padding: 12px; border-radius: 12px;
  background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.preview-logo {
  width: 36px; height: 36px; border-radius: 10px; display: flex; align-items: center; justify-content: center;
  background: linear-gradient(135deg, #6366f1, #7c3aed); color: #fff; overflow: hidden; flex-shrink: 0;
}
.preview-logo img { width: 100%; height: 100%; object-fit: contain; background: #fff; }
.preview-brand-text { display: flex; flex-direction: column; min-width: 0; }
.preview-brand-text strong { font-size: 14px; color: var(--erp-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.preview-brand-text span { font-size: 11px; color: var(--erp-text-3); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.preview-login-card {
  padding: 18px; border-radius: 14px; color: #fff;
  background: linear-gradient(135deg, #312e81 0%, #4f46e5 55%, #7c3aed 100%);
  display: flex; flex-direction: column; gap: 10px;
}
.preview-login-title { font-size: 17px; font-weight: 700; line-height: 1.35; white-space: pre-line; }
.preview-login-desc { margin: 0; font-size: 12px; line-height: 1.55; opacity: .88; }
.preview-tags { display: flex; flex-wrap: wrap; gap: 6px; }
.preview-tag {
  font-size: 11px; padding: 3px 9px; border-radius: 999px; background: rgba(255, 255, 255, .16);
}
.preview-footer {
  margin-top: 6px; padding-top: 10px; border-top: 1px solid rgba(255, 255, 255, .18);
  display: flex; flex-direction: column; gap: 2px; font-size: 11px; opacity: .8;
}

.narrow-form { max-width: 720px; margin-top: 8px; }
.switch-card {
  display: flex; align-items: center; justify-content: space-between; gap: 14px;
  padding: 14px 16px; border-radius: 12px; border: 1px solid var(--erp-border);
  background: var(--erp-surface-2); margin-bottom: 18px;
}
.switch-title { font-weight: 600; color: var(--erp-text); }
.switch-desc { font-size: 12px; color: var(--erp-text-2); margin-top: 2px; }

.model-row { display: flex; gap: 10px; width: 100%; flex-wrap: wrap; }
.key-status-card {
  padding: 14px 16px; border-radius: 12px; border: 1px solid var(--erp-border);
  background: var(--erp-surface-2); margin-bottom: 16px; display: flex; flex-direction: column; gap: 6px;
}
.key-status-head { display: flex; align-items: center; gap: 8px; font-size: 13px; color: var(--erp-text); }
.text-ok { color: #10b981; }
.text-muted { color: var(--erp-text-3); }
.key-mask {
  display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: var(--erp-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}
.key-note { margin: 0; font-size: 12px; color: var(--erp-text-2); line-height: 1.5; }
.clear-key-check { margin-top: 8px; }

.param-card {
  padding: 18px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface-2);
}
.field-hint { display: block; margin-top: 6px; font-size: 12px; color: var(--erp-text-3); line-height: 1.5; }
.spin { animation: spin 1s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

@media (max-width: 960px) {
  .site-layout { grid-template-columns: 1fr; }
  .preview-panel { position: static; }
}
@media (max-width: 767px) {
  .panel { padding: 14px; }
  .brand-upload-grid { grid-template-columns: 1fr; }
  .model-row { flex-direction: column; }
}
</style>
