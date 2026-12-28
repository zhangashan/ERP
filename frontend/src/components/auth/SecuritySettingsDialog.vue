<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import QRCode from 'qrcode'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Copy, KeyRound, ShieldCheck, ShieldOff } from 'lucide-vue-next'
import ResponsiveDialog from '@/components/mobile/ResponsiveDialog.vue'
import OtpInput from './OtpInput.vue'
import { changePasswordApi, disable2fa, enable2fa, fetch2faStatus, setup2fa } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'
import { STRONG_PASSWORD_HINT, strongPasswordValidator } from '@/utils/passwordPolicy'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()
const auth = useAuthStore()

const activeTab = ref<'password' | '2fa'>('password')

/* ---------- Tab 1: 修改密码 ---------- */
const pwdFormRef = ref<FormInstance>()
const pwdSubmitting = ref(false)
const pwdForm = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

const pwdRules: FormRules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { validator: strongPasswordValidator, trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== pwdForm.newPassword) callback(new Error('两次输入的新密码不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

function resetPwdForm() {
  pwdForm.oldPassword = ''
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  pwdFormRef.value?.clearValidate()
}

async function submitPassword() {
  if (!pwdFormRef.value || pwdSubmitting.value) return
  const valid = await pwdFormRef.value.validate().catch(() => false)
  if (!valid) return
  pwdSubmitting.value = true
  try {
    await changePasswordApi(pwdForm.oldPassword, pwdForm.newPassword)
    ElMessage.success('密码修改成功')
    resetPwdForm()
  } catch {
    /* 全局拦截器已提示 */
  } finally {
    pwdSubmitting.value = false
  }
}

/* ---------- Tab 2: 两步验证 (2FA) ---------- */
const loading = ref(false)
const submitting = ref(false)
const enabled = ref(false)
const step = ref<'status' | 'setup' | 'disable'>('status')
const secret = ref('')
const qr = ref('')
const code = ref('')
const disablePassword = ref('')
const otp = ref<InstanceType<typeof OtpInput>>()

async function loadStatus() {
  loading.value = true
  step.value = 'status'
  code.value = ''
  try {
    const res = await fetch2faStatus()
    enabled.value = !!res.totpEnabled
    auth.setTotpEnabled(enabled.value)
  } catch {
    enabled.value = !!auth.user?.totpEnabled
  } finally {
    loading.value = false
  }
}

watch(() => props.modelValue, (v) => {
  if (v) {
    activeTab.value = 'password'
    resetPwdForm()
    loadStatus()
  } else {
    clearDisablePassword()
    code.value = ''
  }
}, { immediate: true })

async function startSetup() {
  submitting.value = true
  try {
    const res = await setup2fa()
    secret.value = res.secret
    qr.value = res.otpauthUrl
      ? await QRCode.toDataURL(res.otpauthUrl, { width: 200, margin: 1, errorCorrectionLevel: 'M' })
      : (res.qrCodeDataUrl ?? '')
    code.value = ''
    step.value = 'setup'
  } catch { /* 已提示 */ } finally { submitting.value = false }
}

function clearDisablePassword() {
  disablePassword.value = ''
}

function startDisable() {
  code.value = ''
  clearDisablePassword()
  step.value = 'disable'
}

function backTo2faStatus() {
  step.value = 'status'
  code.value = ''
  clearDisablePassword()
}

async function submit2fa() {
  if (code.value.length !== 6 || submitting.value) return
  if (step.value === 'disable' && !disablePassword.value) {
    ElMessage.warning('请输入当前登录密码')
    return
  }
  submitting.value = true
  try {
    if (step.value === 'setup') {
      await enable2fa(code.value)
      enabled.value = true
      ElMessage.success('两步验证已开启')
    } else if (step.value === 'disable') {
      await disable2fa(code.value, disablePassword.value)
      enabled.value = false
      ElMessage.success('两步验证已关闭')
      clearDisablePassword()
    }
    auth.setTotpEnabled(enabled.value)
    step.value = 'status'
    secret.value = ''
    qr.value = ''
    code.value = ''
  } catch {
    code.value = ''
    if (step.value === 'disable') clearDisablePassword()
    otp.value?.focus()
  } finally { submitting.value = false }
}

async function copySecret() {
  try { await navigator.clipboard.writeText(secret.value); ElMessage.success('密钥已复制') } catch { ElMessage.warning('复制失败，请手动复制') }
}
</script>

<template>
  <ResponsiveDialog :model-value="modelValue" title="安全设置" width="480px" @update:model-value="emit('update:modelValue', $event)">
    <div class="sec-tabs" role="tablist">
      <button type="button" role="tab" :aria-selected="activeTab === 'password'" class="sec-tab" :class="{ active: activeTab === 'password' }" @click="activeTab = 'password'">
        <KeyRound :size="15" />修改密码
      </button>
      <button type="button" role="tab" :aria-selected="activeTab === '2fa'" class="sec-tab" :class="{ active: activeTab === '2fa' }" @click="activeTab = '2fa'">
        <ShieldCheck :size="15" />两步验证（2FA）
      </button>
    </div>

    <div v-if="activeTab === 'password'" class="sec">
      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-position="top" @submit.prevent="submitPassword">
        <el-form-item label="当前密码" prop="oldPassword">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password placeholder="请输入当前登录密码" autocomplete="current-password" />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password :placeholder="STRONG_PASSWORD_HINT" autocomplete="new-password" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" autocomplete="new-password" />
        </el-form-item>
      </el-form>
    </div>

    <div v-else v-loading="loading" class="sec">
      <div class="sec-status" :class="{ on: enabled }">
        <ShieldCheck v-if="enabled" :size="28" />
        <ShieldOff v-else :size="28" />
        <div>
          <div class="sec-title">两步验证（2FA）{{ enabled ? '已开启' : '未开启' }}</div>
          <div class="sec-desc">{{ enabled ? '登录时需要输入身份验证器中的 6 位动态码。' : '开启后，登录时除密码外还需输入 6 位 TOTP 动态码。' }}</div>
        </div>
      </div>

      <template v-if="step === 'setup'">
        <p class="sec-step">1. 使用身份验证器 App（如 Google Authenticator）扫描二维码</p>
        <div class="sec-qr"><img v-if="qr" :src="qr" alt="TOTP 绑定二维码" width="180" height="180" /></div>
        <div class="sec-secret">
          <code>{{ secret }}</code>
          <button type="button" class="erp-icon-btn" aria-label="复制密钥" @click="copySecret"><Copy :size="15" /></button>
        </div>
        <p class="sec-step">2. 输入 App 中显示的 6 位动态码</p>
        <OtpInput ref="otp" v-model="code" @complete="submit2fa" />
      </template>

      <template v-else-if="step === 'disable'">
        <p class="sec-step">关闭两步验证需要同时验证当前登录密码与 6 位动态码</p>
        <label class="sec-label" for="disable-2fa-password">当前登录密码</label>
        <el-input
          id="disable-2fa-password"
          v-model="disablePassword"
          class="sec-password"
          type="password"
          show-password
          placeholder="请输入当前登录密码"
          autocomplete="current-password"
        />
        <p class="sec-step">请输入当前 6 位动态码</p>
        <OtpInput ref="otp" v-model="code" @complete="submit2fa" />
      </template>
    </div>

    <template #footer="{ close }">
      <template v-if="activeTab === 'password'">
        <button type="button" class="erp-btn" @click="close">取消</button>
        <button type="button" class="erp-btn erp-btn--primary" :disabled="pwdSubmitting" @click="submitPassword">
          {{ pwdSubmitting ? '保存中…' : '保存新密码' }}
        </button>
      </template>
      <template v-else-if="step === 'status'">
        <button type="button" class="erp-btn" @click="close">关闭</button>
        <button v-if="enabled" type="button" class="erp-btn erp-btn--danger" :disabled="loading" @click="startDisable">关闭两步验证</button>
        <button v-else type="button" class="erp-btn erp-btn--primary" :disabled="loading || submitting" @click="startSetup">{{ submitting ? '生成中…' : '开启两步验证' }}</button>
      </template>
      <template v-else>
        <button type="button" class="erp-btn" @click="backTo2faStatus">返回</button>
        <button type="button" class="erp-btn erp-btn--primary" :disabled="code.length !== 6 || submitting || (step === 'disable' && !disablePassword)" @click="submit2fa">
          {{ submitting ? '验证中…' : step === 'setup' ? '验证并开启' : '验证并关闭' }}
        </button>
      </template>
    </template>
  </ResponsiveDialog>
</template>

<style scoped>
.sec-tabs {
  display: grid; grid-template-columns: repeat(2, 1fr); gap: 6px; padding: 4px;
  border-radius: 10px; background: var(--erp-surface-2); margin-bottom: 16px;
}
.sec-tab {
  display: inline-flex; align-items: center; justify-content: center; gap: 6px;
  border: 0; background: transparent; color: var(--erp-text-2); font-size: 13px; font-weight: 600;
  height: 36px; border-radius: 8px; cursor: pointer; transition: all .15s ease;
}
.sec-tab.active { background: var(--erp-surface); color: var(--erp-primary); box-shadow: 0 1px 3px rgba(0, 0, 0, .08); }
.sec { display: flex; flex-direction: column; gap: 14px; min-height: 90px; }
.sec-status { display: flex; gap: 12px; align-items: center; padding: 14px; border-radius: 12px; background: var(--erp-surface-2); color: var(--erp-text-2); }
.sec-status.on { background: rgba(16, 185, 129, .1); color: #10b981; }
.sec-title { font-weight: 600; color: var(--erp-text); }
.sec-desc { font-size: 13px; color: var(--erp-text-2); margin-top: 2px; }
.sec-step { margin: 0; font-size: 13px; color: var(--erp-text-2); }
.sec-qr { align-self: center; padding: 10px; background: #fff; border-radius: 12px; border: 1px solid var(--erp-border); }
.sec-qr img { display: block; }
.sec-secret { display: flex; align-items: center; gap: 8px; padding: 4px 6px 4px 12px; border-radius: 10px; background: var(--erp-surface-2); }
.sec-secret code { flex: 1; font-size: 13px; letter-spacing: .06em; word-break: break-all; color: var(--erp-text); }
.sec-label { font-size: 13px; font-weight: 600; color: var(--erp-text); }
.sec-password :deep(.el-input__inner) { font-size: 16px; }
</style>
