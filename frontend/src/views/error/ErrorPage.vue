<script setup lang="ts">
import { useRouter } from 'vue-router'
import { homePath } from '@/router'

defineProps<{ code: 403 | 404 }>()
const router = useRouter()
</script>

<template>
  <div class="err">
    <div class="err-code">{{ code }}</div>
    <p>{{ code === 403 ? '抱歉，你没有访问该页面的权限。' : '抱歉，你访问的页面不存在。' }}</p>
    <button v-if="homePath() !== '/403'" type="button" class="erp-btn erp-btn--primary" @click="router.replace(homePath())">返回首页</button>
  </div>
</template>

<style scoped>
.err { padding: 80px 16px; text-align: center; }
.err-code { font-size: 72px; font-weight: 800; background: linear-gradient(135deg, #6366f1, #7c3aed); -webkit-background-clip: text; background-clip: text; color: transparent; }
p { margin: 8px 0 24px; color: var(--erp-text-2); }
</style>
