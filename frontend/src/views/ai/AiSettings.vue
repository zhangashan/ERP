<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Activity, Bot, CheckCircle2, KeyRound, Pencil, Plus, RefreshCw, Sparkles, Trash2, Zap
} from 'lucide-vue-next'
import {
  activateAiProfile,
  createAiProfile,
  deleteAiProfile,
  fetchAiProfileModels,
  fetchAiProfiles,
  setAiAssistantEnabled,
  testAiProfileById,
  testAiProfileConnection,
  updateAiProfile
} from '@/api/ai'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { PERMISSIONS } from '@/constants/permissions'
import type { AiApiProfile, AiProfilePayload, AiProfileTestResult, AiProviderPreset } from '@/types/ai'

const router = useRouter()
const auth = useAuthStore()
const site = useSiteStore()

const canEdit = computed(() => auth.hasPermission([PERMISSIONS.AI_SETTING_EDIT, PERMISSIONS.SYSTEM_SETTING_EDIT]))
const canTest = computed(() => auth.hasPermission([PERMISSIONS.AI_SETTING_TEST, PERMISSIONS.AI_SETTING_EDIT, PERMISSIONS.SYSTEM_SETTING_EDIT]))

const loading = ref(false)
const togglingEnabled = ref(false)
const aiEnabled = ref(true)
const profiles = ref<AiApiProfile[]>([])
const presets = ref<AiProviderPreset[]>([])

const testingCardId = ref<number | null>(null)
const cardTestResults = reactive<Record<number, AiProfileTestResult>>({})
const activatingId = ref<number | null>(null)

const FALLBACK_PRESETS: AiProviderPreset[] = [
  { id: 'openai', label: 'OpenAI', protocol: 'chat_completions', baseUrl: 'https://api.openai.com/v1', defaultModel: 'gpt-4o-mini', models: ['gpt-4o', 'gpt-4o-mini', 'gpt-4.1', 'gpt-4.1-mini', 'o3-mini'], description: '官方 OpenAI 接口' },
  { id: 'deepseek', label: 'DeepSeek', protocol: 'chat_completions', baseUrl: 'https://api.deepseek.com/v1', defaultModel: 'deepseek-chat', models: ['deepseek-chat', 'deepseek-reasoner'], description: 'DeepSeek 官方接口' },
  { id: 'dashscope', label: '阿里云百炼', protocol: 'chat_completions', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', defaultModel: 'qwen-plus', models: ['qwen-plus', 'qwen-max', 'qwen-turbo', 'qwen-long', 'qwq-plus'], description: '通义千问 OpenAI 兼容模式' },
  { id: 'zhipu', label: '智谱 AI', protocol: 'chat_completions', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', defaultModel: 'glm-4-plus', models: ['glm-4-plus', 'glm-4-air', 'glm-4-flash', 'glm-4-long'], description: '智谱 GLM 开放平台' },
  { id: 'siliconflow', label: '硅基流动', protocol: 'chat_completions', baseUrl: 'https://api.siliconflow.cn/v1', defaultModel: 'deepseek-ai/DeepSeek-V3', models: ['deepseek-ai/DeepSeek-V3', 'deepseek-ai/DeepSeek-R1', 'Qwen/Qwen2.5-72B-Instruct'], description: 'SiliconFlow 聚合推理' },
  { id: 'moonshot', label: 'Moonshot (Kimi)', protocol: 'chat_completions', baseUrl: 'https://api.moonshot.cn/v1', defaultModel: 'moonshot-v1-32k', models: ['moonshot-v1-8k', 'moonshot-v1-32k', 'moonshot-v1-128k'], description: '月之暗面 Kimi 接口' },
  { id: 'openai_compatible', label: '自定义 OpenAI 兼容', protocol: 'chat_completions', baseUrl: '', defaultModel: '', models: [], description: '兼容 OpenAI 协议的任意第三方网关' }
]

const effectivePresets = computed(() => (presets.value.length ? presets.value : FALLBACK_PRESETS))
const activeProfile = computed(() => profiles.value.find((p) => p.isActive && p.isEnabled) ?? null)

function providerLabel(providerId: string): string {
  return effectivePresets.value.find((p) => p.id === providerId)?.label ?? providerId
}

/* ---------- 弹窗表单状态 ---------- */
const dialogOpen = ref(false)
const editingId = ref<number | null>(null)
const editingMaskedKey = ref('')
const editingHasKey = ref(false)
const saving = ref(false)
const loadingModels = ref(false)
const testingForm = ref(false)
const formTestResult = ref<AiProfileTestResult | null>(null)
const fetchedModels = ref<string[]>([])
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  provider: 'deepseek',
  protocol: 'chat_completions' as 'chat_completions' | 'responses',
  baseUrl: '',
  apiKey: '',
  clearApiKey: false,
  model: '',
  temperature: 0.7 as number | null,
  maxTokens: null as number | null,
  topP: null as number | null,
  timeoutMs: 30000,
  systemPrompt: '',
  isActive: true,
  isEnabled: true,
  remark: ''
})

const modelOptions = computed(() => {
  const presetModels = effectivePresets.value.find((p) => p.id === form.provider)?.models ?? []
  const set = new Set<string>([...fetchedModels.value, ...presetModels])
  if (form.model?.trim()) set.add(form.model.trim())
  return Array.from(set)
})

const rules: FormRules = {
  name: [{ required: true, message: '请填写配置方案名称', trigger: 'blur' }],
  baseUrl: [
    { required: true, message: '请填写 API Base URL', trigger: 'blur' },
    { pattern: /^https?:\/\/.+/i, message: '必须以 http:// 或 https:// 开头', trigger: 'blur' }
  ],
  model: [{ required: true, message: '请选择或输入模型名称', trigger: 'blur' }]
}

async function loadAll() {
  loading.value = true
  try {
    const bundle = await fetchAiProfiles()
    aiEnabled.value = Boolean(bundle.aiEnabled)
    auth.aiEnabled = aiEnabled.value
    site.settings.aiEnabled = aiEnabled.value
    profiles.value = bundle.profiles ?? []
    presets.value = bundle.presets ?? []
  } catch (e: unknown) {
    ElMessage.error((e as Error)?.message || '加载 AI API 配置失败')
  } finally {
    loading.value = false
  }
}

async function onToggleAiEnabled(val: boolean | string | number) {
  const next = Boolean(val)
  togglingEnabled.value = true
  try {
    const res = await setAiAssistantEnabled(next)
    aiEnabled.value = Boolean(res.aiEnabled)
    auth.aiEnabled = aiEnabled.value
    site.settings.aiEnabled = aiEnabled.value
    ElMessage.success(aiEnabled.value ? '已启用 AI 智能助手' : '已停用 AI 智能助手')
  } catch (e: unknown) {
    aiEnabled.value = !next
    ElMessage.error((e as Error)?.message || '切换 AI 状态失败')
  } finally {
    togglingEnabled.value = false
  }
}

function applyPreset(preset: AiProviderPreset) {
  form.provider = preset.id
  form.protocol = preset.protocol
  if (preset.baseUrl) form.baseUrl = preset.baseUrl
  if (preset.defaultModel) form.model = preset.defaultModel
  if (!editingId.value && (!form.name.trim() || effectivePresets.value.some((p) => form.name === p.label + ' 配置'))) {
    form.name = preset.label + ' 配置'
  }
  fetchedModels.value = []
  formTestResult.value = null
}

function openCreate(preset?: AiProviderPreset) {
  editingId.value = null
  editingMaskedKey.value = ''
  editingHasKey.value = false
  fetchedModels.value = []
  formTestResult.value = null
  const p = preset ?? effectivePresets.value[1] ?? effectivePresets.value[0]
  form.name = p ? p.label + ' 配置' : '新 AI 配置方案'
  form.provider = p?.id ?? 'openai_compatible'
  form.protocol = p?.protocol ?? 'chat_completions'
  form.baseUrl = p?.baseUrl ?? ''
  form.apiKey = ''
  form.clearApiKey = false
  form.model = p?.defaultModel ?? ''
  form.temperature = 0.7
  form.maxTokens = null
  form.topP = null
  form.timeoutMs = 30000
  form.systemPrompt = ''
  form.isActive = profiles.value.length === 0
  form.isEnabled = true
  form.remark = ''
  dialogOpen.value = true
}

function openEdit(item: AiApiProfile) {
  editingId.value = item.id
  editingMaskedKey.value = item.apiKeyMasked || ''
  editingHasKey.value = Boolean(item.apiKeyConfigured)
  fetchedModels.value = []
  formTestResult.value = null
  form.name = item.name
  form.provider = item.provider || 'openai_compatible'
  form.protocol = item.protocol || 'chat_completions'
  form.baseUrl = item.baseUrl
  form.apiKey = ''
  form.clearApiKey = false
  form.model = item.model
  form.temperature = item.temperature ?? 0.7
  form.maxTokens = item.maxTokens ?? null
  form.topP = item.topP ?? null
  form.timeoutMs = item.timeoutMs || 30000
  form.systemPrompt = item.systemPrompt || ''
  form.isActive = Boolean(item.isActive)
  form.isEnabled = Boolean(item.isEnabled)
  form.remark = item.remark || ''
  dialogOpen.value = true
}

async function onFetchModels() {
  if (!form.baseUrl.trim()) {
    ElMessage.warning('请先填写 API Base URL')
    return
  }
  loadingModels.value = true
  try {
    const list = await fetchAiProfileModels({
      profileId: editingId.value,
      baseUrl: form.baseUrl.trim(),
      apiKey: form.apiKey.trim() || undefined,
      timeoutMs: form.timeoutMs
    })
    fetchedModels.value = list
    if (list.length) {
      if (!form.model.trim()) form.model = list[0]
      ElMessage.success('已拉取 ' + list.length + ' 个可用模型')
    } else {
      ElMessage.info('上游未返回模型列表，可手动输入模型名称')
    }
  } catch (e: unknown) {
    ElMessage.error((e as Error)?.message || '拉取模型列表失败')
  } finally {
    loadingModels.value = false
  }
}

async function onTestForm() {
  if (!form.baseUrl.trim()) {
    ElMessage.warning('请先填写 API Base URL')
    return
  }
  testingForm.value = true
  formTestResult.value = null
  try {
    const res = await testAiProfileConnection({
      profileId: editingId.value,
      provider: form.provider,
      protocol: form.protocol,
      baseUrl: form.baseUrl.trim(),
      apiKey: form.apiKey.trim() || undefined,
      model: form.model.trim() || undefined,
      timeoutMs: form.timeoutMs
    })
    formTestResult.value = res
    if (res.ok) ElMessage.success('连接成功（' + res.latencyMs + ' ms）')
    else ElMessage.warning(res.message || '连接测试未通过')
  } catch (e: unknown) {
    const msg = (e as Error)?.message || '测试连接失败'
    formTestResult.value = { ok: false, latencyMs: 0, httpStatus: null, model: form.model, message: msg, replyPreview: '' }
    ElMessage.error(msg)
  } finally {
    testingForm.value = false
  }
}

async function onSave() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: AiProfilePayload = {
      name: form.name.trim(),
      provider: form.provider,
      protocol: form.protocol,
      baseUrl: form.baseUrl.trim(),
      apiKey: form.apiKey.trim() || undefined,
      clearApiKey: form.clearApiKey || undefined,
      model: form.model.trim(),
      temperature: form.temperature,
      maxTokens: form.maxTokens || null,
      topP: form.topP,
      timeoutMs: form.timeoutMs,
      systemPrompt: form.systemPrompt.trim(),
      isActive: form.isActive,
      isEnabled: form.isEnabled,
      remark: form.remark.trim()
    }
    if (editingId.value) {
      await updateAiProfile(editingId.value, payload)
      ElMessage.success('配置方案已更新')
    } else {
      await createAiProfile(payload)
      ElMessage.success('配置方案已保存')
    }
    dialogOpen.value = false
    await loadAll()
  } catch (e: unknown) {
    ElMessage.error((e as Error)?.message || '保存配置失败')
  } finally {
    saving.value = false
  }
}

async function onActivate(item: AiApiProfile) {
  if (item.isActive) return
  activatingId.value = item.id
  try {
    await activateAiProfile(item.id)
    ElMessage.success('已切换当前生效配置为「' + item.name + '」')
    await loadAll()
  } catch (e: unknown) {
    ElMessage.error((e as Error)?.message || '切换生效配置失败')
  } finally {
    activatingId.value = null
  }
}

async function onTestCard(item: AiApiProfile) {
  testingCardId.value = item.id
  try {
    const res = await testAiProfileById(item.id)
    cardTestResults[item.id] = res
    if (res.ok) ElMessage.success('「' + item.name + '」连接成功（' + res.latencyMs + ' ms）')
    else ElMessage.warning('「' + item.name + '」' + res.message)
  } catch (e: unknown) {
    const msg = (e as Error)?.message || '测试连接失败'
    cardTestResults[item.id] = { ok: false, latencyMs: 0, httpStatus: null, model: item.model, message: msg, replyPreview: '' }
    ElMessage.error(msg)
  } finally {
    testingCardId.value = null
  }
}

async function onDelete(item: AiApiProfile) {
  try {
    await ElMessageBox.confirm(
      item.isActive
        ? '「' + item.name + '」是当前生效配置，删除后系统将自动切换至其他已启用方案，确定删除吗？'
        : '确定删除 AI 配置方案「' + item.name + '」吗？',
      '删除确认',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteAiProfile(item.id)
    delete cardTestResults[item.id]
    ElMessage.success('已删除配置方案')
    await loadAll()
  } catch (e: unknown) {
    ElMessage.error((e as Error)?.message || '删除失败')
  }
}

onMounted(loadAll)
</script>

<template>
  <div class="ais-page">
    <div class="ais-header">
      <div class="ais-title-wrap">
        <div class="ais-badge"><Sparkles :size="18" /></div>
        <div>
          <h1 class="ais-title">AI API 配置</h1>
          <p class="ais-sub">
            管理多套大模型 API 服务商配置方案，支持 AES-256-GCM 密钥加密存储、一键切换当前生效方案与实时连通性测试。
          </p>
        </div>
      </div>

      <div class="ais-actions">
        <div class="ais-switch-box">
          <span class="ais-switch-label">AI 智能助手</span>
          <el-switch
            v-model="aiEnabled"
            :loading="togglingEnabled"
            :disabled="!canEdit"
            inline-prompt
            active-text="开"
            inactive-text="关"
            @change="onToggleAiEnabled"
          />
        </div>
        <el-button v-if="aiEnabled" @click="router.push('/ai')">
          <Bot :size="15" style="margin-right: 6px" />前往 AI 对话
        </el-button>
        <el-button v-if="canEdit" type="primary" @click="openCreate()">
          <Plus :size="15" style="margin-right: 4px" />新建配置方案
        </el-button>
      </div>
    </div>

    <div class="ais-status-bar" :class="{ 'is-ready': !!activeProfile && aiEnabled }">
      <div class="ais-status-left">
        <CheckCircle2 v-if="activeProfile && aiEnabled" :size="18" class="ais-ok-icon" />
        <Activity v-else :size="18" class="ais-warn-icon" />
        <template v-if="activeProfile">
          <span>
            当前生效方案：<strong>{{ activeProfile.name }}</strong>
            （{{ providerLabel(activeProfile.provider) }} · <code>{{ activeProfile.model }}</code>）
          </span>
        </template>
        <template v-else>
          <span>当前暂无已激活的 AI 配置方案，请新建方案或选择下方服务商预设快速开始。</span>
        </template>
      </div>
      <el-button size="small" text :loading="loading" @click="loadAll">
        <RefreshCw :size="14" style="margin-right: 4px" />刷新
      </el-button>
    </div>

    <section v-if="canEdit" class="ais-presets-panel">
      <div class="ais-section-head">
        <span>常用服务商一键预设</span>
        <small>点击任意服务商快速创建预填配置方案</small>
      </div>
      <div class="ais-preset-chips">
        <button
          v-for="preset in effectivePresets"
          :key="preset.id"
          type="button"
          class="ais-preset-chip"
          @click="openCreate(preset)"
        >
          <span class="ais-chip-name">{{ preset.label }}</span>
          <span class="ais-chip-model">{{ preset.defaultModel || '自定义地址与模型' }}</span>
        </button>
      </div>
    </section>

    <section v-loading="loading" class="ais-grid-wrap">
      <el-empty v-if="!loading && !profiles.length" description="尚未创建任何 AI API 配置方案">
        <el-button v-if="canEdit" type="primary" @click="openCreate()">立即创建第一套方案</el-button>
      </el-empty>

      <div v-else class="ais-grid">
        <article
          v-for="item in profiles"
          :key="item.id"
          class="ais-card"
          :class="{ 'is-active': item.isActive }"
        >
          <div class="ais-card-head">
            <div class="ais-card-title-row">
              <h3 class="ais-card-name">{{ item.name }}</h3>
              <el-tag v-if="item.isActive" type="success" effect="dark" size="small">当前生效</el-tag>
              <el-tag v-else-if="!item.isEnabled" type="info" size="small">已停用</el-tag>
            </div>
            <div class="ais-card-tags">
              <el-tag size="small" effect="plain">{{ providerLabel(item.provider) }}</el-tag>
              <el-tag size="small" type="info" effect="plain">
                {{ item.protocol === 'responses' ? 'Responses API' : 'Chat Completions' }}
              </el-tag>
            </div>
          </div>

          <dl class="ais-meta">
            <div>
              <dt>模型</dt>
              <dd><code>{{ item.model }}</code></dd>
            </div>
            <div>
              <dt>Base URL</dt>
              <dd class="ais-ellipsis" :title="item.baseUrl">{{ item.baseUrl }}</dd>
            </div>
            <div>
              <dt>API Key</dt>
              <dd>
                <span v-if="item.apiKeyConfigured" class="ais-key-ok">
                  <KeyRound :size="13" /> {{ item.apiKeyMasked }}
                </span>
                <span v-else class="ais-key-empty">未配置</span>
              </dd>
            </div>
            <div>
              <dt>模型参数</dt>
              <dd class="ais-params-line">
                <span>Temp: {{ item.temperature ?? '默认' }}</span>
                <span>MaxTokens: {{ item.maxTokens ?? '默认' }}</span>
                <span>TopP: {{ item.topP ?? '默认' }}</span>
                <span>超时: {{ Math.round((item.timeoutMs || 30000) / 1000) }}s</span>
              </dd>
            </div>
            <div v-if="item.systemPrompt">
              <dt>附加提示词</dt>
              <dd class="ais-ellipsis" :title="item.systemPrompt">{{ item.systemPrompt }}</dd>
            </div>
            <div v-if="item.remark">
              <dt>备注</dt>
              <dd class="ais-ellipsis" :title="item.remark">{{ item.remark }}</dd>
            </div>
          </dl>

          <div
            v-if="cardTestResults[item.id]"
            class="ais-test-banner"
            :class="cardTestResults[item.id].ok ? 'is-ok' : 'is-fail'"
          >
            <strong>{{ cardTestResults[item.id].ok ? '连接正常' : '连接失败' }}</strong>
            <span v-if="cardTestResults[item.id].latencyMs">· {{ cardTestResults[item.id].latencyMs }} ms</span>
            <span class="ais-test-msg">{{ cardTestResults[item.id].message }}</span>
          </div>

          <div class="ais-card-foot">
            <el-button
              v-if="canEdit && !item.isActive"
              size="small"
              type="primary"
              plain
              :loading="activatingId === item.id"
              @click="onActivate(item)"
            >
              设为默认生效
            </el-button>
            <el-button
              v-if="canTest"
              size="small"
              :loading="testingCardId === item.id"
              @click="onTestCard(item)"
            >
              <Zap :size="14" style="margin-right: 4px" />测试连接
            </el-button>
            <el-button v-if="canEdit" size="small" @click="openEdit(item)">
              <Pencil :size="14" style="margin-right: 4px" />编辑
            </el-button>
            <el-button v-if="canEdit" size="small" type="danger" plain @click="onDelete(item)">
              <Trash2 :size="14" />
            </el-button>
          </div>
        </article>
      </div>
    </section>

    <el-dialog
      v-model="dialogOpen"
      :title="editingId ? '编辑 AI API 配置方案' : '新建 AI API 配置方案'"
      width="680px"
      destroy-on-close
      :close-on-click-modal="false"
    >
      <div class="ais-dialog-presets">
        <span class="ais-dialog-presets-label">服务商预设：</span>
        <el-button
          v-for="p in effectivePresets"
          :key="p.id"
          size="small"
          :type="form.provider === p.id ? 'primary' : 'default'"
          plain
          @click="applyPreset(p)"
        >
          {{ p.label }}
        </el-button>
      </div>

      <el-form ref="formRef" :model="form" :rules="rules" label-width="112px" class="ais-form">
        <el-form-item label="配置名称" prop="name">
          <el-input v-model="form.name" maxlength="80" placeholder="例如：DeepSeek 生产环境" />
        </el-form-item>

        <el-form-item label="接口协议">
          <el-radio-group v-model="form.protocol">
            <el-radio value="chat_completions">Chat Completions（/chat/completions）</el-radio>
            <el-radio value="responses">Responses API（/responses）</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="API Base URL" prop="baseUrl">
          <el-input v-model="form.baseUrl" placeholder="https://api.deepseek.com/v1" />
        </el-form-item>

        <el-form-item label="API Key">
          <div class="ais-key-field">
            <el-input
              v-model="form.apiKey"
              type="password"
              show-password
              autocomplete="new-password"
              :disabled="form.clearApiKey"
              :placeholder="editingId && editingHasKey ? '已加密保存（' + editingMaskedKey + '），留空则保持不变' : '请输入 API Key（AES-256-GCM 加密存储）'"
            />
            <el-checkbox v-if="editingId && editingHasKey" v-model="form.clearApiKey" style="margin-top: 6px">
              清空当前已保存的 API Key
            </el-checkbox>
          </div>
        </el-form-item>

        <el-form-item label="模型名称" prop="model">
          <div class="ais-model-row">
            <el-select
              v-model="form.model"
              filterable
              allow-create
              default-first-option
              placeholder="选择推荐模型或直接输入自定义模型 ID"
              style="flex: 1"
            >
              <el-option v-for="m in modelOptions" :key="m" :label="m" :value="m" />
            </el-select>
            <el-button :loading="loadingModels" @click="onFetchModels">拉取模型列表</el-button>
          </div>
        </el-form-item>

        <el-divider content-position="left">模型参数与提示词</el-divider>

        <el-row :gutter="16">
          <el-col :xs="24" :sm="12">
            <el-form-item label="Temperature">
              <el-input-number v-model="form.temperature" :min="0" :max="2" :step="0.1" :precision="2" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="Max Tokens">
              <el-input-number v-model="form.maxTokens" :min="1" :max="1000000" :step="256" placeholder="留空使用默认" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="Top P">
              <el-input-number v-model="form.topP" :min="0" :max="1" :step="0.05" :precision="2" placeholder="留空使用默认" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :xs="24" :sm="12">
            <el-form-item label="超时时间(ms)">
              <el-input-number v-model="form.timeoutMs" :min="1000" :max="600000" :step="5000" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="附加系统提示词">
          <el-input
            v-model="form.systemPrompt"
            type="textarea"
            :rows="3"
            maxlength="4000"
            show-word-limit
            placeholder="可选：附加在内置 ERP 助手提示词之后（如回复风格、业务术语规范等）"
          />
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="255" placeholder="可选：记录费用限额、用途或切换说明" />
        </el-form-item>

        <el-form-item label="设为当前生效">
          <el-switch v-model="form.isActive" />
          <span class="ais-hint">开启后保存将立即切换 AI 对话页使用此方案</span>
        </el-form-item>
      </el-form>

      <div v-if="formTestResult" class="ais-test-banner" :class="formTestResult.ok ? 'is-ok' : 'is-fail'">
        <strong>{{ formTestResult.ok ? '连通性测试通过' : '连通性测试失败' }}</strong>
        <span v-if="formTestResult.latencyMs">· 延迟 {{ formTestResult.latencyMs }} ms</span>
        <span v-if="formTestResult.model">· 模型 {{ formTestResult.model }}</span>
        <div class="ais-test-msg">
          {{ formTestResult.message }}
          <template v-if="formTestResult.replyPreview">（返回：{{ formTestResult.replyPreview }}）</template>
        </div>
      </div>

      <template #footer>
        <div class="ais-dialog-footer">
          <el-button v-if="canTest" :loading="testingForm" @click="onTestForm">
            <Zap :size="15" style="margin-right: 4px" />一键测试连接
          </el-button>
          <div class="ais-dialog-footer-right">
            <el-button @click="dialogOpen = false">取消</el-button>
            <el-button type="primary" :loading="saving" @click="onSave">保存方案</el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.ais-page { display: flex; flex-direction: column; gap: 16px; padding: 20px; max-width: 1320px; margin: 0 auto; }
.ais-header { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 14px; }
.ais-title-wrap { display: flex; align-items: center; gap: 14px; }
.ais-badge { width: 42px; height: 42px; border-radius: 12px; display: flex; align-items: center; justify-content: center; color: #fff; background: linear-gradient(135deg, #6366f1, #7c3aed); box-shadow: 0 8px 20px rgba(99, 102, 241, .28); flex-shrink: 0; }
.ais-title { margin: 0; font-size: 20px; font-weight: 700; color: var(--erp-text); }
.ais-sub { margin: 4px 0 0; font-size: 13px; color: var(--erp-text-3); }
.ais-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.ais-switch-box { display: inline-flex; align-items: center; gap: 8px; padding: 4px 12px; border-radius: 10px; border: 1px solid var(--erp-border); background: var(--erp-surface); }
.ais-switch-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.ais-status-bar { display: flex; justify-content: space-between; align-items: center; gap: 12px; padding: 12px 16px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface); font-size: 13.5px; color: var(--erp-text-2); }
.ais-status-bar.is-ready { border-color: rgba(16, 185, 129, .35); background: rgba(16, 185, 129, .06); }
.ais-status-left { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.ais-ok-icon { color: #10b981; flex-shrink: 0; }
.ais-warn-icon { color: #f59e0b; flex-shrink: 0; }

.ais-presets-panel { padding: 14px 16px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface); }
.ais-section-head { display: flex; align-items: baseline; gap: 10px; margin-bottom: 10px; font-size: 13.5px; font-weight: 600; color: var(--erp-text); }
.ais-section-head small { font-weight: 400; color: var(--erp-text-3); }
.ais-preset-chips { display: flex; flex-wrap: wrap; gap: 8px; }
.ais-preset-chip { display: flex; flex-direction: column; align-items: flex-start; gap: 2px; padding: 8px 12px; border-radius: 10px; border: 1px solid var(--erp-border); background: var(--erp-bg); cursor: pointer; transition: border-color .15s, transform .15s, background .15s; text-align: left; }
.ais-preset-chip:hover { border-color: #6366f1; background: rgba(99, 102, 241, .06); transform: translateY(-1px); }
.ais-chip-name { font-size: 13px; font-weight: 600; color: var(--erp-text); }
.ais-chip-model { font-size: 11.5px; color: var(--erp-text-3); }

.ais-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(360px, 1fr)); gap: 16px; }
.ais-card { display: flex; flex-direction: column; gap: 12px; padding: 16px; border-radius: 14px; border: 1px solid var(--erp-border); background: var(--erp-surface); transition: border-color .2s, box-shadow .2s; }
.ais-card.is-active { border-color: #6366f1; box-shadow: 0 0 0 1px rgba(99, 102, 241, .28), 0 10px 26px rgba(99, 102, 241, .08); }
.ais-card-head { display: flex; flex-direction: column; gap: 8px; }
.ais-card-title-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.ais-card-name { margin: 0; font-size: 16px; font-weight: 650; color: var(--erp-text); }
.ais-card-tags { display: flex; flex-wrap: wrap; gap: 6px; }

.ais-meta { margin: 0; display: flex; flex-direction: column; gap: 7px; font-size: 13px; }
.ais-meta > div { display: flex; gap: 10px; align-items: baseline; }
.ais-meta dt { width: 72px; flex-shrink: 0; color: var(--erp-text-3); }
.ais-meta dd { margin: 0; flex: 1; min-width: 0; color: var(--erp-text-2); }
.ais-ellipsis { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ais-key-ok { display: inline-flex; align-items: center; gap: 4px; color: #10b981; font-family: ui-monospace, monospace; font-size: 12.5px; }
.ais-key-empty { color: #f59e0b; }
.ais-params-line { display: flex; flex-wrap: wrap; gap: 8px; font-size: 12px; color: var(--erp-text-3); }

.ais-test-banner { padding: 8px 12px; border-radius: 8px; font-size: 12.5px; line-height: 1.5; }
.ais-test-banner.is-ok { background: rgba(16, 185, 129, .1); color: #059669; border: 1px solid rgba(16, 185, 129, .28); }
.ais-test-banner.is-fail { background: rgba(239, 68, 68, .1); color: #dc2626; border: 1px solid rgba(239, 68, 68, .28); }
.ais-test-msg { margin-left: 6px; word-break: break-word; }

.ais-card-foot { margin-top: auto; padding-top: 10px; border-top: 1px solid var(--erp-border); display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }

.ais-dialog-presets { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-bottom: 16px; padding: 10px 12px; border-radius: 10px; background: var(--erp-bg); }
.ais-dialog-presets-label { font-size: 12.5px; font-weight: 600; color: var(--erp-text-2); margin-right: 4px; }
.ais-key-field { width: 100%; display: flex; flex-direction: column; }
.ais-model-row { width: 100%; display: flex; gap: 8px; }
.ais-hint { margin-left: 10px; font-size: 12px; color: var(--erp-text-3); }
.ais-dialog-footer { display: flex; justify-content: space-between; align-items: center; width: 100%; }
.ais-dialog-footer-right { display: flex; gap: 8px; }

@media (max-width: 767.98px) {
  .ais-page { padding: 12px; }
  .ais-grid { grid-template-columns: 1fr; }
}
</style>
