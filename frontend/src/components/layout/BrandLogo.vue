<script setup lang="ts">
import { computed } from 'vue'
import { useSiteStore } from '@/stores/site'

withDefaults(defineProps<{ size?: number }>(), { size: 32 })
const site = useSiteStore()
const initial = computed(() => (site.settings.siteShortName || site.settings.siteName || 'E').slice(0, 1).toUpperCase())
</script>

<template>
  <img v-if="site.settings.siteLogo" :src="site.settings.siteLogo" :alt="site.settings.siteShortName" class="brand-logo" :style="{ width: size + 'px', height: size + 'px' }" />
  <span v-else class="brand-logo brand-logo--fallback" :style="{ width: size + 'px', height: size + 'px', fontSize: size * 0.46 + 'px' }" aria-hidden="true">{{ initial }}</span>
</template>

<style scoped>
.brand-logo { flex-shrink: 0; border-radius: 9px; object-fit: cover; }
.brand-logo--fallback { display: inline-flex; align-items: center; justify-content: center; color: #fff; font-weight: 700; background: linear-gradient(135deg, #6366f1, #7c3aed); box-shadow: 0 4px 14px rgba(99, 102, 241, .4); }
</style>
