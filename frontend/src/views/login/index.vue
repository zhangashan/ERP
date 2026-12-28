<script setup lang="ts">
import { nextTick, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Eye, EyeOff, Lock, Moon, ShieldCheck, Sun, User } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { useThemeStore } from '@/stores/theme'
import { homePath, setupDynamicRoutes } from '@/router'
import BrandLogo from '@/components/layout/BrandLogo.vue'
import OtpInput from '@/components/auth/OtpInput.vue'

const auth = useAuthStore()
const site = useSiteStore()
const theme = useThemeStore()
const route = useRoute()
const router = useRouter()

const username = ref('')
const password = ref('')
const showPwd = ref(false)
const loading = ref(false)
const error = ref('')
const step = ref<'password' | '2fa'>('password')
const code = ref('')
const otp = ref<InstanceType<typeof OtpInput>>()
const userInput = ref<HTMLInputElement>()

async function enter() {
  setupDynamicRoutes()
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
  const safe = redirect.startsWith('/') && !redirect.startsWith('//') && !redirect.startsWith('/login') ? redirect : homePath()
  await router.replace(safe)
}

async function submitPassword() {
  error.value = ''
  if (!username.value.trim() || !password.value) { error.value = '请输入用户名和密码'; return }
  loading.value = true
  try {
    const need2fa = await auth.login(username.value.trim(), password.value)
    if (need2fa) { step.value = '2fa'; code.value = ''; password.value = '' }
    else await enter()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '登录失败'
  } finally { loading.value = false }
}

async function submit2fa() {
  if (loading.value) return
  error.value = ''
  if (code.value.length !== 6) { error.value = '请输入 6 位动态码'; return }
  loading.value = true
  try {
    await auth.verify2fa(code.value)
    await enter()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '验证失败'
    code.value = ''
    if (!auth.tempToken) step.value = 'password'
    else nextTick(() => otp.value?.focus())
  } finally { loading.value = false }
}

function back() {
  auth.cancel2fa()
  step.value = 'password'
  code.value = ''
  error.value = ''
  nextTick(() => userInput.value?.focus())
}
</script>

<template>
  <div class="login">
    <section class="login-hero">
      <div class="login-glow" aria-hidden="true" />
      <div class="login-brand">
        <BrandLogo :size="40" />
        <span>{{ site.settings.siteShortName || site.settings.siteName }}</span>
      </div>
      <div class="login-hero-body">
        <h1>{{ site.settings.loginTitle }}</h1>
        <p>{{ site.settings.loginDescription }}</p>
        <ul class="login-tags">
          <li v-for="tag in site.settings.loginFeatureTags" :key="tag">{{ tag }}</li>
        </ul>
      </div>
      <footer class="login-copy">{{ site.settings.copyright }}</footer>
    </section>

    <main class="login-panel">
      <button type="button" class="erp-icon-btn login-theme" :aria-label="theme.isDark ? '切换浅色模式' : '切换深色模式'" @click="theme.toggle()">
        <Sun v-if="theme.isDark" :size="18" /><Moon v-else :size="18" />
      </button>

      <div class="login-card">
        <div class="login-mobile-brand">
          <BrandLogo :size="36" />
          <div>
            <div class="login-mobile-title">{{ site.settings.loginTitle }}</div>
            <div class="login-mobile-desc">{{ site.settings.loginDescription }}</div>
          </div>
        </div>
        <ul class="login-tags login-tags--mobile">
          <li v-for="tag in site.settings.loginFeatureTags" :key="tag">{{ tag }}</li>
        </ul>

        <Transition name="step" mode="out-in">
          <form v-if="step === 'password'" key="pwd" class="login-form" novalidate @submit.prevent="submitPassword">
            <h2>欢迎回来</h2>
            <p class="login-sub">登录 {{ site.settings.siteName }}</p>
            <label class="field">
              <span>用户名</span>
              <div class="field-box">
                <User :size="16" class="field-icon" />
                <input ref="userInput" v-model="username" class="erp-input" name="username" autocomplete="username" placeholder="请输入用户名" autofocus />
              </div>
            </label>
            <label class="field">
              <span>密码</span>
              <div class="field-box">
                <Lock :size="16" class="field-icon" />
                <input v-model="password" class="erp-input has-suffix" :type="showPwd ? 'text' : 'password'" name="password" autocomplete="current-password" placeholder="请输入密码" />
                <button type="button" class="field-suffix" :aria-label="showPwd ? '隐藏密码' : '显示密码'" @click="showPwd = !showPwd">
                  <EyeOff v-if="showPwd" :size="16" /><Eye v-else :size="16" />
                </button>
              </div>
            </label>
            <p v-if="error" class="login-error" role="alert">{{ error }}</p>
            <button type="submit" class="erp-btn erp-btn--primary login-submit" :disabled="loading">{{ loading ? '登录中…' : '登录' }}</button>
          </form>

          <form v-else key="2fa" class="login-form" novalidate @submit.prevent="submit2fa">
            <div class="login-shield"><ShieldCheck :size="24" /></div>
            <h2>两步验证</h2>
            <p class="login-sub">账号 <b>{{ username }}</b> 已开启两步验证，请输入身份验证器中的 6 位动态码。</p>
            <OtpInput ref="otp" v-model="code" @complete="submit2fa" />
            <p v-if="error" class="login-error" role="alert">{{ error }}</p>
            <button type="submit" class="erp-btn erp-btn--primary login-submit" :disabled="loading || code.length !== 6">{{ loading ? '验证中…' : '验证并登录' }}</button>
            <button type="button" class="login-back" @click="back"><ArrowLeft :size="14" />返回账号登录</button>
          </form>
        </Transition>
      </div>
      <footer class="login-copy login-copy--mobile">{{ site.settings.copyright }}</footer>
    </main>
  </div>
</template>

<style scoped>
.login { min-height: 100dvh; display: grid; grid-template-columns: minmax(0, 1.1fr) minmax(420px, .9fr); background: var(--erp-bg); }
.login-hero { position: relative; overflow: hidden; display: flex; flex-direction: column; justify-content: space-between; padding: 40px 56px; color: #e2e8f0; background: linear-gradient(160deg, #0f172a, #111827 60%, #1e1b4b); }
.login-glow { position: absolute; inset: auto -20% -30% auto; width: 640px; height: 640px; border-radius: 50%; background: radial-gradient(circle, rgba(124, 58, 237, .45), transparent 65%); pointer-events: none; }
.login-hero::before { content: ''; position: absolute; inset: 0; background-image: linear-gradient(rgba(148,163,184,.06) 1px, transparent 1px), linear-gradient(90deg, rgba(148,163,184,.06) 1px, transparent 1px); background-size: 44px 44px; mask-image: linear-gradient(180deg, #000, transparent 80%); pointer-events: none; }
.login-brand { position: relative; display: flex; align-items: center; gap: 12px; font-size: 18px; font-weight: 700; color: #fff; }
.login-hero-body { position: relative; max-width: 560px; }
.login-hero h1 { margin: 0 0 16px; font-size: 40px; line-height: 1.2; font-weight: 750; color: #fff; letter-spacing: -.01em; }
.login-hero p { margin: 0 0 28px; font-size: 16px; line-height: 1.7; color: #94a3b8; }
.login-tags { display: flex; flex-wrap: wrap; gap: 10px; list-style: none; margin: 0; padding: 0; }
.login-tags li { padding: 6px 14px; border-radius: 999px; font-size: 13px; color: #c7d2fe; background: rgba(99, 102, 241, .16); border: 1px solid rgba(129, 140, 248, .3); }
.login-copy { position: relative; font-size: 12px; color: #64748b; }
.login-panel { position: relative; display: flex; flex-direction: column; align-items: center; justify-content: center; padding: 32px; }
.login-theme { position: absolute; top: 16px; right: 16px; }
.login-card { width: 100%; max-width: 400px; }
.login-form { display: flex; flex-direction: column; gap: 18px; }
.login-form h2 { margin: 0; font-size: 26px; font-weight: 700; color: var(--erp-text); }
.login-sub { margin: -10px 0 6px; font-size: 14px; color: var(--erp-text-2); line-height: 1.6; }
.field { display: flex; flex-direction: column; gap: 8px; font-size: 13px; font-weight: 500; color: var(--erp-text-2); }
.field-box { position: relative; }
.field-box .erp-input { height: 44px; padding-left: 40px; }
.field-box .erp-input.has-suffix { padding-right: 48px; }
.field-icon { position: absolute; left: 14px; top: 50%; transform: translateY(-50%); color: var(--erp-text-3); pointer-events: none; }
.field-suffix { position: absolute; right: 0; top: 0; height: 44px; width: 44px; display: flex; align-items: center; justify-content: center; border: 0; background: transparent; color: var(--erp-text-3); cursor: pointer; }
.login-error { margin: -4px 0 0; font-size: 13px; color: #ef4444; }
.login-submit { height: 46px; font-size: 15px; }
.login-shield { width: 48px; height: 48px; border-radius: 14px; display: flex; align-items: center; justify-content: center; color: var(--erp-primary); background: var(--erp-primary-soft); }
.login-back { align-self: center; display: inline-flex; align-items: center; justify-content: center; gap: 6px; border: 0; background: transparent; color: var(--erp-text-2); font-size: 13px; cursor: pointer; }
.login-mobile-brand, .login-tags--mobile, .login-copy--mobile { display: none; }
.step-enter-active, .step-leave-active { transition: opacity .2s, transform .2s var(--erp-ease); }
.step-enter-from { opacity: 0; transform: translateX(12px); }
.step-leave-to { opacity: 0; transform: translateX(-12px); }
@media (max-width: 900px) {
  .login { grid-template-columns: 1fr; }
  .login-hero { display: none; }
  .login-panel { padding: 64px 20px 24px; justify-content: flex-start; }
  .login-mobile-brand { display: flex; gap: 12px; align-items: flex-start; margin-bottom: 12px; }
  .login-mobile-title { font-size: 18px; font-weight: 700; color: var(--erp-text); }
  .login-mobile-desc { font-size: 13px; color: var(--erp-text-2); margin-top: 4px; line-height: 1.5; }
  .login-tags--mobile { display: flex; margin-bottom: 28px; gap: 6px; }
  .login-tags--mobile li { font-size: 12px; padding: 3px 10px; color: var(--erp-primary); background: var(--erp-primary-soft); border-color: transparent; }
  .login-copy--mobile { display: block; margin-top: auto; padding-top: 32px; color: var(--erp-text-3); }
}
</style>
