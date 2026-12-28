import { watchEffect, type Directive, type WatchStopHandle } from 'vue'
import { useAuthStore, type PermissionInput } from '@/stores/auth'

type El = HTMLElement & { __permStop?: WatchStopHandle; __permDisplay?: string }

function bind(el: El, value: PermissionInput, mode: 'any' | 'all') {
  el.__permStop?.()
  if (el.__permDisplay === undefined) el.__permDisplay = el.style.display
  const auth = useAuthStore()
  el.__permStop = watchEffect(() => {
    const allowed = auth.hasPermission(value, mode)
    el.style.display = allowed ? (el.__permDisplay ?? '') : 'none'
    if (allowed) el.removeAttribute('data-permission-denied')
    else el.setAttribute('data-permission-denied', 'true')
  })
}

/**
 * v-permission="'purchase:create'"
 * v-permission="['sales:pay', 'sales:ship']"  任一命中
 * v-permission.all="[...]"                    全部命中
 */
export const vPermission: Directive<El, PermissionInput> = {
  mounted(el, binding) {
    bind(el, binding.value, binding.modifiers.all ? 'all' : 'any')
  },
  updated(el, binding) {
    if (binding.value !== binding.oldValue) bind(el, binding.value, binding.modifiers.all ? 'all' : 'any')
  },
  unmounted(el) {
    el.__permStop?.()
  }
}
