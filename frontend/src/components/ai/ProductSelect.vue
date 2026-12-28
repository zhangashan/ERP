<script setup lang="ts">
import { computed, ref } from 'vue'
import type { Product, ProductType } from '@/types/api'
import { productCache, searchProducts } from './lookups'

const props = withDefaults(defineProps<{ modelValue?: number | null; type?: ProductType; placeholder?: string; fallbackLabel?: string; disabled?: boolean }>(), {
  modelValue: null, type: undefined, placeholder: '搜索商品名称或 SKU', fallbackLabel: '', disabled: false
})
const emit = defineEmits<{ 'update:modelValue': [value: number]; select: [product: Product] }>()

const options = ref<Product[]>([])
const loading = ref(false)
let seq = 0

async function search(q: string) {
  const my = ++seq
  loading.value = true
  try {
    const list = await searchProducts(q, props.type)
    if (my === seq) options.value = list
  } catch { /* 已提示 */ } finally { if (my === seq) loading.value = false }
}

const merged = computed(() => {
  const list = [...options.value]
  const id = props.modelValue
  if (id != null && !list.some((p) => p.id === id)) {
    const cached = productCache.get(id)
    list.unshift(cached ?? ({ id, name: props.fallbackLabel || `商品 #${id}`, sku: '' } as Product))
  }
  return list
})

function onChange(id: number) {
  emit('update:modelValue', id)
  const p = productCache.get(id)
  if (p) emit('select', p)
}
</script>

<template>
  <el-select
    :model-value="modelValue ?? undefined"
    filterable remote reserve-keyword
    :remote-method="search"
    :loading="loading"
    :placeholder="placeholder"
    :disabled="disabled"
    class="w-full"
    @visible-change="(v: boolean) => v && !options.length && search('')"
    @change="onChange"
  >
    <el-option v-for="p in merged" :key="p.id" :value="p.id" :label="p.sku ? `${p.name}（${p.sku}）` : p.name" />
  </el-select>
</template>
