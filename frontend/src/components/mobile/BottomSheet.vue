<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'

const props = withDefaults(defineProps<{ modelValue: boolean; title?: string; maxHeight?: string }>(), {
  title: '',
  maxHeight: '80dvh'
})
const emit = defineEmits<{ 'update:modelValue': [value: boolean]; close: [] }>()
const panel = ref<HTMLElement>()
let lastFocus: HTMLElement | null = null

function close() {
  emit('update:modelValue', false)
  emit('close')
}
function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    e.stopPropagation()
    close()
  }
}
watch(
  () => props.modelValue,
  async (open) => {
    if (open) {
      lastFocus = document.activeElement as HTMLElement | null
      document.addEventListener('keydown', onKey)
      await nextTick()
      panel.value?.focus()
    } else {
      document.removeEventListener('keydown', onKey)
      lastFocus?.focus?.()
    }
  }
)
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <Teleport to="body">
    <Transition name="sheet">
      <div v-if="modelValue" class="sheet-mask" @click.self="close">
        <section ref="panel" class="sheet" role="dialog" aria-modal="true" :aria-label="title || '底部弹层'" tabindex="-1" :style="{ maxHeight }">
          <div class="sheet-grip" aria-hidden="true" />
          <header class="sheet-head">
            <h3>{{ title }}</h3>
            <button type="button" class="erp-icon-btn" aria-label="关闭" @click="close"><X :size="18" /></button>
          </header>
          <div class="sheet-body erp-scroll"><slot /></div>
          <footer v-if="$slots.footer" class="sheet-foot"><slot name="footer" /></footer>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.sheet-mask { position: fixed; inset: 0; z-index: 1900; background: rgba(15, 23, 42, .5); display: flex; align-items: flex-end; }
.sheet { width: 100%; display: flex; flex-direction: column; background: var(--erp-surface); color: var(--erp-text); border-radius: 18px 18px 0 0; padding-bottom: env(safe-area-inset-bottom); outline: none; }
.sheet-grip { width: 40px; height: 4px; border-radius: 4px; background: var(--erp-border); margin: 8px auto 0; }
.sheet-head { display: flex; align-items: center; justify-content: space-between; padding: 4px 8px 4px 16px; }
.sheet-head h3 { margin: 0; font-size: 16px; font-weight: 600; }
.sheet-body { flex: 1; overflow-y: auto; padding: 8px 16px 16px; }
.sheet-foot { display: flex; gap: 10px; padding: 10px 16px; border-top: 1px solid var(--erp-border); }
.sheet-foot > :deep(*) { flex: 1; }
.sheet-enter-active, .sheet-leave-active { transition: opacity .25s ease; }
.sheet-enter-active .sheet, .sheet-leave-active .sheet { transition: transform .3s var(--erp-ease); }
.sheet-enter-from, .sheet-leave-to { opacity: 0; }
.sheet-enter-from .sheet, .sheet-leave-to .sheet { transform: translateY(100%); }
</style>
