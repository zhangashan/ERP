<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'

const props = withDefaults(defineProps<{ modelValue: string; length?: number; autofocus?: boolean; disabled?: boolean }>(), {
  length: 6, autofocus: true, disabled: false
})
const emit = defineEmits<{ 'update:modelValue': [value: string]; complete: [value: string] }>()

const digits = ref<string[]>(Array(props.length).fill(''))
const inputs = ref<HTMLInputElement[]>([])

watch(() => props.modelValue, (v) => {
  if (v === digits.value.join('')) return
  digits.value = Array.from({ length: props.length }, (_, i) => v[i] ?? '')
}, { immediate: true })

function commit() {
  const value = digits.value.join('')
  emit('update:modelValue', value)
  if (digits.value.every(Boolean)) emit('complete', value)
}
function focusAt(i: number) {
  const el = inputs.value[Math.max(0, Math.min(props.length - 1, i))]
  el?.focus()
  el?.select()
}
function fill(from: number, text: string) {
  const clean = text.replace(/\D/g, '')
  if (!clean) return
  const start = clean.length >= props.length ? 0 : from
  for (let k = 0; k < clean.length && start + k < props.length; k++) digits.value[start + k] = clean[k]
  commit()
  focusAt(start + clean.length)
}
function onInput(i: number, e: Event) {
  const el = e.target as HTMLInputElement
  const raw = el.value.replace(/\D/g, '')
  if (raw.length > 1) { el.value = digits.value[i]; fill(i, raw); return }
  digits.value[i] = raw
  el.value = raw
  commit()
  if (raw && i < props.length - 1) focusAt(i + 1)
}
function onKey(i: number, e: KeyboardEvent) {
  if (e.key === 'Backspace' && !digits.value[i] && i > 0) {
    e.preventDefault()
    digits.value[i - 1] = ''
    commit()
    focusAt(i - 1)
  } else if (e.key === 'ArrowLeft') { e.preventDefault(); focusAt(i - 1) }
  else if (e.key === 'ArrowRight') { e.preventDefault(); focusAt(i + 1) }
}
function onPaste(i: number, e: ClipboardEvent) {
  e.preventDefault()
  fill(i, e.clipboardData?.getData('text') ?? '')
}
function focus() { nextTick(() => focusAt(Math.max(0, digits.value.findIndex((d) => !d)))) }
onMounted(() => { if (props.autofocus) focus() })
defineExpose({ focus })
</script>

<template>
  <div class="otp" role="group" aria-label="6 位动态验证码">
    <input
      v-for="(_, i) in digits"
      :key="i"
      :ref="(el) => { if (el) inputs[i] = el as HTMLInputElement }"
      class="otp-cell"
      :value="digits[i]"
      inputmode="numeric"
      pattern="[0-9]*"
      :autocomplete="i === 0 ? 'one-time-code' : 'off'"
      :aria-label="`第 ${i + 1} 位`"
      :disabled="disabled"
      @input="onInput(i, $event)"
      @keydown="onKey(i, $event)"
      @paste="onPaste(i, $event)"
      @focus="($event.target as HTMLInputElement).select()"
    />
  </div>
</template>

<style scoped>
.otp { display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 8px; }
.otp-cell { width: 100%; height: 50px; text-align: center; font-size: 22px !important; font-weight: 600; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface); color: var(--erp-text); outline: none; transition: border-color .15s, box-shadow .15s; font-variant-numeric: tabular-nums; }
.otp-cell:focus { border-color: var(--erp-primary); box-shadow: 0 0 0 3px var(--erp-primary-soft); }
</style>
