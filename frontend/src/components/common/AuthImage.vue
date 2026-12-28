<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useAttrs, watch } from 'vue'
import { ImageOff } from 'lucide-vue-next'
import { readStorage, STORAGE_KEYS } from '@/utils/storage'
import { useAuthStore } from '@/stores/auth'

defineOptions({ inheritAttrs: false })

const props = withDefaults(defineProps<{
  src?: string | null
  alt?: string
  imgClass?: string
  imgStyle?: string | Record<string, string>
}>(), {
  src: '',
  alt: '',
  imgClass: '',
  imgStyle: undefined
})

const attrs = useAttrs()
const auth = useAuthStore()

const objectUrl = ref('')
const failed = ref(false)
const loading = ref(false)
let controller: AbortController | null = null
let requestSeq = 0

const rawSrc = computed(() => (props.src ?? '').trim())

function normalizePath(value: string): string {
  if (value.startsWith('uploads/')) return '/' + value
  return value
}

function isPrivateUpload(value: string): boolean {
  const path = normalizePath(value)
  if (path.startsWith('/uploads/') && !path.startsWith('/uploads/site/')) return true
  if (/^https?:\/\//i.test(path)) {
    try {
      const url = new URL(path, window.location.origin)
      return url.origin === window.location.origin
        && url.pathname.startsWith('/uploads/')
        && !url.pathname.startsWith('/uploads/site/')
    } catch {
      return false
    }
  }
  return false
}

const directSrc = computed(() => {
  const value = rawSrc.value
  if (!value || isPrivateUpload(value)) return ''
  return normalizePath(value)
})

const displaySrc = computed(() => objectUrl.value || directSrc.value)
const showImage = computed(() => !!rawSrc.value && !failed.value && !!displaySrc.value)
const showPlaceholder = computed(() => !rawSrc.value)
const showError = computed(() => !!rawSrc.value && (failed.value || (!loading.value && !displaySrc.value)))

function revokeObjectUrl() {
  if (objectUrl.value) {
    URL.revokeObjectURL(objectUrl.value)
    objectUrl.value = ''
  }
}

function abortPending() {
  if (controller) {
    controller.abort()
    controller = null
  }
}

function currentToken(): string {
  return auth.token || readStorage<string>(STORAGE_KEYS.token, '')
}

async function loadPrivate(url: string) {
  const seq = ++requestSeq
  abortPending()
  revokeObjectUrl()
  failed.value = false
  loading.value = true
  const next = new AbortController()
  controller = next
  try {
    const token = currentToken()
    const res = await fetch(url, {
      headers: token ? { Authorization: 'Bearer ' + token } : {},
      signal: next.signal
    })
    if (seq !== requestSeq) return
    if (!res.ok) {
      failed.value = true
      return
    }
    const blob = await res.blob()
    if (seq !== requestSeq) return
    if (!blob.type.startsWith('image/') && blob.type !== 'application/octet-stream' && blob.type !== '') {
      failed.value = true
      return
    }
    objectUrl.value = URL.createObjectURL(blob)
  } catch (err) {
    if (seq !== requestSeq) return
    if (err instanceof DOMException && err.name === 'AbortError') return
    failed.value = true
  } finally {
    if (seq === requestSeq) {
      loading.value = false
      if (controller === next) controller = null
    }
  }
}

watch(
  () => [rawSrc.value, auth.token] as const,
  ([value]) => {
    requestSeq += 1
    abortPending()
    revokeObjectUrl()
    failed.value = false
    loading.value = false
    if (!value) return
    if (!isPrivateUpload(value)) return
    void loadPrivate(normalizePath(value))
  },
  { immediate: true }
)

function onImgError() {
  failed.value = true
}

onBeforeUnmount(() => {
  requestSeq += 1
  abortPending()
  revokeObjectUrl()
})

const imgClassList = computed(() => [props.imgClass, attrs.class])
const imgStyleValue = computed(() => props.imgStyle ?? (attrs.style as string | Record<string, string> | undefined))
</script>

<template>
  <img
    v-if="showImage"
    v-bind="attrs"
    :src="displaySrc"
    :alt="alt"
    :class="imgClassList"
    :style="imgStyleValue"
    @error="onImgError"
  />
  <span
    v-else-if="showPlaceholder || loading"
    v-bind="attrs"
    class="auth-image-fallback"
    :class="imgClass"
    role="img"
    :aria-label="alt || '暂无图片'"
  >
    <slot name="placeholder">
      <ImageOff :size="18" aria-hidden="true" />
    </slot>
  </span>
  <span
    v-else
    v-bind="attrs"
    class="auth-image-fallback auth-image-fallback--error"
    :class="imgClass"
    role="img"
    :aria-label="alt || '图片加载失败'"
  >
    <slot name="error">
      <slot name="placeholder">
        <ImageOff :size="18" aria-hidden="true" />
      </slot>
    </slot>
  </span>
</template>

<style scoped>
.auth-image-fallback {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  min-width: 24px;
  min-height: 24px;
  color: var(--erp-text-3, #94a3b8);
  background: var(--erp-surface-2, #f1f5f9);
}
.auth-image-fallback--error {
  color: #94a3b8;
}
</style>
