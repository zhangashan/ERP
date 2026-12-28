<script setup lang="ts">
import { useBreakpoint } from '@/composables/useBreakpoint'

defineProps<{ content?: string; placement?: 'top' | 'bottom' | 'left' | 'right' }>()
const { hoverTrigger } = useBreakpoint()
</script>

<template>
  <el-tooltip :content="content" :placement="placement ?? 'top'" :trigger="hoverTrigger">
    <slot />
  </el-tooltip>
</template>
