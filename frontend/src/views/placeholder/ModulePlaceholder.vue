<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { LayoutTemplate as Construction } from 'lucide-vue-next'

const props = defineProps<{ title?: string; component?: string }>()
const route = useRoute()
const title = computed(() => props.title || route.meta.title || '业务模块')
const file = computed(() => props.component || route.meta.component || '')
</script>

<template>
  <div class="ph erp-card">
    <span class="ph-icon"><Construction :size="26" /></span>
    <h1>{{ title }}</h1>
    <p>该业务页面正在开发中，路由与权限已就绪。</p>
    <dl>
      <div><dt>路由</dt><dd><code>{{ route.path }}</code></dd></div>
      <div v-if="route.meta.permission"><dt>权限码</dt><dd><code>{{ route.meta.permission }}</code></dd></div>
      <div v-if="file"><dt>组件文件</dt><dd><code>src/{{ file }}</code></dd></div>
    </dl>
  </div>
</template>

<style scoped>
.ph { max-width: 640px; margin: 48px auto; padding: 40px 32px; text-align: center; }
.ph-icon { display: inline-flex; width: 56px; height: 56px; border-radius: 16px; align-items: center; justify-content: center; color: var(--erp-primary); background: var(--erp-primary-soft); }
h1 { margin: 16px 0 8px; font-size: 22px; font-weight: 700; color: var(--erp-text); }
p { margin: 0 0 20px; color: var(--erp-text-2); font-size: 14px; }
dl { display: inline-flex; flex-direction: column; gap: 8px; margin: 0; text-align: left; font-size: 13px; }
dl div { display: flex; gap: 12px; }
dt { width: 64px; color: var(--erp-text-3); }
dd { margin: 0; color: var(--erp-text); word-break: break-all; }
code { background: var(--erp-surface-2); padding: 2px 6px; border-radius: 6px; }
</style>
