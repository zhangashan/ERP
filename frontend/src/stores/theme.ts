import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { readStorage, STORAGE_KEYS, writeStorage } from '@/utils/storage'

export type ThemeMode = 'light' | 'dark'

export const useThemeStore = defineStore('theme', () => {
  const mode = ref<ThemeMode>(readStorage<ThemeMode>(STORAGE_KEYS.theme, 'light') === 'dark' ? 'dark' : 'light')
  const isDark = computed(() => mode.value === 'dark')

  function apply() {
    const root = document.documentElement
    root.classList.toggle('dark', isDark.value)
    root.style.colorScheme = mode.value
  }

  function setTheme(next: ThemeMode) {
    mode.value = next
    writeStorage(STORAGE_KEYS.theme, next)
    apply()
  }

  const toggle = () => setTheme(isDark.value ? 'light' : 'dark')

  return { mode, isDark, apply, setTheme, toggle }
})
