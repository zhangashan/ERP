<script setup lang="ts">
import { computed } from 'vue'
import { useBreakpoint } from '@/composables/useBreakpoint'

const props = withDefaults(
  defineProps<{
    modelValue: boolean
    title?: string
    width?: string | number
    confirmText?: string
    cancelText?: string
    loading?: boolean
    confirmDisabled?: boolean
    showFooter?: boolean
    closeOnClickModal?: boolean
    destroyOnClose?: boolean
  }>(),
  { title: '', width: '560px', confirmText: '保存', cancelText: '取消', loading: false, confirmDisabled: false, showFooter: true, closeOnClickModal: false, destroyOnClose: true }
)
const emit = defineEmits<{ 'update:modelValue': [value: boolean]; confirm: []; cancel: []; closed: [] }>()

const { isMobile } = useBreakpoint()
const visible = computed({ get: () => props.modelValue, set: (v: boolean) => emit('update:modelValue', v) })

function cancel() {
  emit('cancel')
  visible.value = false
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="title"
    :width="width"
    :fullscreen="isMobile"
    :close-on-click-modal="closeOnClickModal"
    :destroy-on-close="destroyOnClose"
    append-to-body
    align-center
    class="erp-responsive-dialog"
    :class="{ 'is-mobile-dialog': isMobile }"
    @closed="emit('closed')"
  >
    <template v-if="$slots.header" #header><slot name="header" /></template>
    <div class="erp-dialog-body"><slot :mobile="isMobile" /></div>
    <template v-if="showFooter" #footer>
      <div class="erp-dialog-footer">
        <slot name="footer" :close="cancel">
          <button type="button" class="erp-btn" @click="cancel">{{ cancelText }}</button>
          <button type="button" class="erp-btn erp-btn--primary" :disabled="loading || confirmDisabled" @click="emit('confirm')">
            {{ loading ? '提交中…' : confirmText }}
          </button>
        </slot>
      </div>
    </template>
  </el-dialog>
</template>

<style>
.erp-responsive-dialog.el-dialog { border-radius: 16px; max-width: calc(100vw - 32px); background: var(--erp-surface); }
.erp-responsive-dialog .el-dialog__title { font-weight: 600; color: var(--erp-text); }
.erp-dialog-footer { display: flex; justify-content: flex-end; gap: 10px; }
.erp-responsive-dialog.is-mobile-dialog.el-dialog {
  width: 100vw !important; max-width: 100vw; height: 100dvh; margin: 0 !important; border-radius: 0;
  display: flex; flex-direction: column; padding: 0; overflow: hidden;
}
.is-mobile-dialog .el-dialog__header { flex-shrink: 0; padding: 14px 56px 14px 16px; margin: 0; border-bottom: 1px solid var(--erp-border); padding-top: calc(14px + env(safe-area-inset-top)); }
.is-mobile-dialog .el-dialog__headerbtn { top: calc(4px + env(safe-area-inset-top)); right: 6px; }
.is-mobile-dialog .el-dialog__body { flex: 1; min-height: 0; overflow-y: auto; overflow-x: hidden; padding: 16px; }
.is-mobile-dialog .el-dialog__footer { flex-shrink: 0; padding: 10px 16px calc(10px + env(safe-area-inset-bottom)); border-top: 1px solid var(--erp-border); background: var(--erp-surface); }
.is-mobile-dialog .erp-dialog-footer > * { flex: 1; margin-left: 0 !important; }
.is-mobile-dialog .el-form-item { display: block; }
.is-mobile-dialog .el-form-item__label { width: auto !important; display: block; text-align: left; height: auto; line-height: 1.5; margin-bottom: 6px; }
.is-mobile-dialog .el-form-item__content { margin-left: 0 !important; }
.is-mobile-dialog .el-row { flex-direction: column; margin-left: 0 !important; margin-right: 0 !important; }
.is-mobile-dialog .el-col { max-width: 100%; flex: 0 0 100%; padding-left: 0 !important; padding-right: 0 !important; }
.is-mobile-dialog .grid { grid-template-columns: minmax(0, 1fr) !important; }
.is-mobile-dialog .el-select, .is-mobile-dialog .el-date-editor, .is-mobile-dialog .el-input-number { width: 100% !important; }
</style>
