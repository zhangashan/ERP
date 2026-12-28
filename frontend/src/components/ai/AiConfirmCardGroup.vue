<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { CheckCheck, Loader2, Plus, Trash2 } from 'lucide-vue-next'
import { useAiStore } from '@/stores/ai'
import type { AiActionCard, AiCardStatus, AiMissingField, AiPayload, BomItemPayload } from '@/types/ai'
import type { Product } from '@/types/api'
import { formatMoney, formatQty, toNumber } from '@/utils/format'
import ProductSelect from './ProductSelect.vue'
import { ACTION_LABELS, clonePayload, collectFields, FIELD_LABELS, getPath, isEmpty, leafOf, setPath } from './payload'
import {
  eligibleSales,
  loadEligibleSales,
  loadPmpProjects,
  loadUserOptions,
  loadWarehouses,
  pmpProjectOptions,
  productCache,
  saleId,
  saleLabel,
  userOptions,
  warehouseOptions
} from './lookups'

const props = defineProps<{ messageId: number; cards: AiActionCard[] }>()
const ai = useAiStore()

const STATUS: Record<AiCardStatus, { label: string; cls: string }> = {
  PENDING: { label: '待确认', cls: 'pending' },
  EXECUTED: { label: '已执行', cls: 'executed' },
  NEEDS_REVIEW: { label: '待核实', cls: 'review' },
  CANCELLED: { label: '已取消', cls: 'cancelled' }
}

const PMP_PRIORITY_LABEL: Record<string, string> = { LOW: '低', MEDIUM: '中', HIGH: '高', CRITICAL: '紧急' }
const PMP_TYPE_LABEL: Record<string, string> = { PHASE: '阶段', TASK: '任务', MILESTONE: '里程碑' }

interface Draft { payload: AiPayload; fields: AiMissingField[]; saving: boolean; busy: boolean; saved: boolean }
const drafts = reactive<Record<number, Draft>>({})
const timers = new Map<number, ReturnType<typeof setTimeout>>()
const inflight = new Map<number, Promise<void>>()
const confirmingAll = ref(false)

function syncDrafts() {
  for (const c of props.cards) {
    const d = drafts[c.id]
    if (!d) {
      const payload = clonePayload(c.payload)
      drafts[c.id] = { payload, fields: c.status === 'PENDING' ? collectFields(c, payload) : [], saving: false, busy: false, saved: false }
    } else if (c.status === 'PENDING') {
      const known = new Set(d.fields.map((x) => x.field))
      for (const m of collectFields(c, d.payload)) if (!known.has(m.field)) d.fields.push(m)
    }
  }
}
watch(() => props.cards.map((c) => `${c.id}:${c.status}:${(c.missingFields ?? []).map((m) => m.field).join(',')}`).join('|'), syncDrafts, { immediate: true })

const pending = computed(() => props.cards.filter((c) => c.status === 'PENDING'))

function missingOf(card: AiActionCard) {
  const d = drafts[card.id]
  return d ? d.fields.filter((m) => m.required !== false && isEmpty(getPath(d.payload, m.field))) : []
}

function scheduleSave(card: AiActionCard) {
  const old = timers.get(card.id)
  if (old) clearTimeout(old)
  drafts[card.id].saved = false
  timers.set(card.id, setTimeout(() => flush(card.id), 600))
}

async function flush(cardId: number) {
  const t = timers.get(cardId)
  if (t) { clearTimeout(t); timers.delete(cardId) }
  await inflight.get(cardId)
  const d = drafts[cardId]
  if (!d) return
  d.saving = true
  const job = ai.saveCard(props.messageId, cardId, clonePayload(d.payload))
    .then(() => { d.saved = true })
    .catch(() => undefined)
    .finally(() => { d.saving = false; inflight.delete(cardId) })
  inflight.set(cardId, job)
  await job
}

async function settle(cardId: number) {
  if (timers.has(cardId)) await flush(cardId)
  else await inflight.get(cardId)
}

function update(card: AiActionCard, field: string, value: unknown) {
  setPath(drafts[card.id].payload, field, value)
  scheduleSave(card)
}

function onProduct(card: AiActionCard, field: string, p: Product) {
  const payload = drafts[card.id].payload
  if (card.actionType === 'CREATE_PURCHASE') {
    if (isEmpty(payload.supplier) && p.defaultSupplier) setPath(payload, 'supplier', p.defaultSupplier)
    const priceField = field.replace(/productId$/, 'unitPrice')
    if (priceField !== field && isEmpty(getPath(payload, priceField)) && !isEmpty(p.defaultPurchasePrice)) setPath(payload, priceField, toNumber(p.defaultPurchasePrice))
  }
}

function bomOf(card: AiActionCard): BomItemPayload[] {
  const b = drafts[card.id]?.payload.bomItems
  return Array.isArray(b) ? (b as BomItemPayload[]) : []
}
function addBom(card: AiActionCard) {
  const payload = drafts[card.id].payload
  const list = bomOf(card)
  payload.bomItems = [...list, { partProductId: null, quantity: 1 }]
  const i = list.length
  drafts[card.id].fields.push(
    { field: `bomItems[${i}].partProductId`, label: `BOM 零件 ${i + 1}`, inputType: 'part_select', required: true },
    { field: `bomItems[${i}].quantity`, label: `零件用量 ${i + 1}`, inputType: 'number', required: true }
  )
  scheduleSave(card)
}
function removeBom(card: AiActionCard, index: number) {
  const d = drafts[card.id]
  const list = bomOf(card).filter((_, i) => i !== index)
  d.payload.bomItems = list
  d.fields = d.fields.filter((m) => !m.field.startsWith('bomItems'))
  list.forEach((_, i) => d.fields.push(
    { field: `bomItems[${i}].partProductId`, label: `BOM 零件 ${i + 1}`, inputType: 'part_select', required: true },
    { field: `bomItems[${i}].quantity`, label: `零件用量 ${i + 1}`, inputType: 'number', required: true }
  ))
  scheduleSave(card)
}

async function confirm(card: AiActionCard) {
  const d = drafts[card.id]
  if (d.busy || missingOf(card).length) return
  d.busy = true
  try {
    await settle(card.id)
    await ai.confirmCard(props.messageId, card.id, clonePayload(d.payload))
  } catch { /* 已提示 */ } finally { d.busy = false }
}

async function cancel(card: AiActionCard) {
  const d = drafts[card.id]
  d.busy = true
  const t = timers.get(card.id)
  if (t) { clearTimeout(t); timers.delete(card.id) }
  try { await ai.cancelCard(props.messageId, card.id) } catch { /* 已提示 */ } finally { d.busy = false }
}

async function confirmAll() {
  if (confirmingAll.value || !pending.value.length) return
  confirmingAll.value = true
  try {
    const overrides: Record<string, AiPayload> = {}
    for (const c of pending.value) {
      await settle(c.id)
      overrides[String(c.id)] = clonePayload(drafts[c.id].payload)
    }
    const res = await ai.confirmAll(props.messageId, overrides)
    if (res) ElMessage.success(`已执行 ${res.executed ?? 0} 项，待核实 ${res.needsReview ?? 0} 项，跳过 ${res.skipped ?? 0} 项`)
  } catch { /* 已提示 */ } finally { confirmingAll.value = false }
}

/* ---------- 展示 ---------- */
function productText(id: unknown, fallback?: unknown) {
  const p = typeof id === 'number' ? productCache.get(id) : undefined
  if (p) return `${p.name}（${p.sku}）`
  if (fallback) return String(fallback)
  return isEmpty(id) ? '待选择' : `#${id}`
}
function warehouseText(p: AiPayload) {
  const w = warehouseOptions.value.find((x) => x.id === p.warehouseId)
  return w?.name ?? (p.warehouseName ? String(p.warehouseName) : isEmpty(p.warehouseId) ? '待选择' : `#${p.warehouseId}`)
}
function projectText(p: AiPayload) {
  const proj = pmpProjectOptions.value.find((x) => x.id === Number(p.projectId))
  return proj ? `${proj.code} · ${proj.name}` : (p.projectName ? String(p.projectName) : isEmpty(p.projectId) ? '待选择' : `#${p.projectId}`)
}
function userText(id: unknown, fallback?: unknown) {
  const u = userOptions.value.find((x) => x.id === Number(id))
  if (u) return u.displayName
  if (fallback) return String(fallback)
  return isEmpty(id) ? '未指派' : `#${id}`
}
const qty = (v: unknown) => (isEmpty(v) ? '待填写' : formatQty(v as number))
const money = (v: unknown) => (isEmpty(v) ? '待填写' : `¥${formatMoney(v as number)}`)
const text = (v: unknown) => (isEmpty(v) ? '待填写' : String(v))

function rows(card: AiActionCard): { label: string; value: string }[] {
  const p = drafts[card.id]?.payload ?? card.payload ?? {}
  const r: { label: string; value: string }[] = []
  const push = (label: string, value: string) => r.push({ label, value })
  const items = (Array.isArray(p.items) ? p.items : []) as AiPayload[]
  switch (card.actionType) {
    case 'EXECUTE_ASSEMBLY':
      push('仓库', warehouseText(p))
      push('成品', productText(p.finishedProductId, p.finishedName ? `${p.finishedName}${p.finishedSku ? `（${p.finishedSku}）` : ''}` : ''))
      push('数量', qty(p.quantity))
      break
    case 'CREATE_PURCHASE':
    case 'CREATE_SALES':
      push('仓库', warehouseText(p))
      if (card.actionType === 'CREATE_PURCHASE') push('供应商', text(p.supplier))
      else push('客户', text(p.customerName))
      items.forEach((it, i) => push(`明细 ${i + 1}`, `${productText(it.productId, it.productName)} × ${qty(it.quantity)} · 单价 ${money(it.unitPrice)}`))
      break
    case 'CREATE_PRODUCT':
      push('SKU', text(p.sku)); push('商品名称', text(p.name))
      push('商品类型', p.type === 'FINISHED' ? '成品' : p.type === 'PART' ? '零件' : text(p.type))
      push('计量单位', text(p.unit))
      if (!isEmpty(p.defaultSupplier)) push('常用供应商', String(p.defaultSupplier))
      if (!isEmpty(p.defaultPurchasePrice)) push('默认采购单价', money(p.defaultPurchasePrice))
      ;((Array.isArray(p.bomItems) ? p.bomItems : []) as AiPayload[]).forEach((b, i) => push(`BOM ${i + 1}`, `${productText(b.partProductId, b.name ?? b.partName)} × ${qty(b.quantity)}`))
      break
    case 'CREATE_RETURN': {
      const s = eligibleSales.value.find((x) => saleId(x) === p.salesOrderId)
      push('原销售单', s ? saleLabel(s) : text(p.salesOrderNo ?? p.salesOrderId))
      items.forEach((it, i) => {
        const si = s?.items?.find((x) => x.salesOrderItemId === it.salesOrderItemId)
        push(`退货 ${i + 1}`, `${si?.productName ?? it.productName ?? (isEmpty(it.salesOrderItemId) ? '待选择' : `#${it.salesOrderItemId}`)} × ${qty(it.quantity)}`)
      })
      break
    }
    case 'CREATE_PMP_TASK':
      push('所属项目', projectText(p))
      push('任务名称', text(p.title))
      if (!isEmpty(p.wbsCode)) push('WBS 编码', String(p.wbsCode))
      if (!isEmpty(p.parentId)) push('父级任务', `#${p.parentId}`)
      push('类型 / 优先级', `${PMP_TYPE_LABEL[String(p.taskType ?? 'TASK')] ?? String(p.taskType ?? '任务')} · ${PMP_PRIORITY_LABEL[String(p.priority ?? 'MEDIUM')] ?? String(p.priority ?? '中')}`)
      push('负责人', userText(p.assigneeId, p.assigneeName))
      push('计划周期', `${text(p.plannedStart)} ~ ${text(p.plannedEnd)}`)
      if (!isEmpty(p.plannedHours)) push('预计工时', `${toNumber(p.plannedHours as number)} h`)
      if (!isEmpty(p.plannedValuePv)) push('计划价值 PV', money(p.plannedValuePv))
      break
    default:
      Object.entries(p).forEach(([k, v]) => { if (typeof v !== 'object') push(FIELD_LABELS[k] ?? k, text(v)) })
  }
  if (!isEmpty(p.remark)) push('备注', String(p.remark))
  return r
}

function controlOf(card: AiActionCard, m: AiMissingField) {
  const leaf = leafOf(m.field)
  if (leaf === 'type' && card.actionType === 'CREATE_PRODUCT') return 'product_type'
  if (leaf === 'projectId' && card.actionType === 'CREATE_PMP_TASK') return 'pmp_project_select'
  if (leaf === 'assigneeId' && card.actionType === 'CREATE_PMP_TASK') return 'user_select'
  if (leaf === 'priority' && card.actionType === 'CREATE_PMP_TASK') return 'pmp_priority'
  if (leaf === 'taskType' && card.actionType === 'CREATE_PMP_TASK') return 'pmp_task_type'
  if ((leaf === 'plannedStart' || leaf === 'plannedEnd') && card.actionType === 'CREATE_PMP_TASK') return 'date'
  if (leaf === 'salesOrderId') return 'sale'
  if (leaf === 'salesOrderItemId') return 'sale_item'
  if (leaf === 'warehouseId') return 'warehouse_select'
  if (leaf === 'partProductId') return 'part_select'
  if (leaf === 'productId' || leaf === 'finishedProductId') return 'product_select'
  return m.inputType
}
function productTypeFor(card: AiActionCard, m: AiMissingField) {
  if (controlOf(card, m) === 'part_select') return 'PART' as const
  if (leafOf(m.field) === 'finishedProductId') return 'FINISHED' as const
  return undefined
}
const isPrice = (m: AiMissingField) => /price|pv|hours/i.test(leafOf(m.field))
const val = (card: AiActionCard, m: AiMissingField) => getPath(drafts[card.id].payload, m.field)
const numVal = (card: AiActionCard, m: AiMissingField) => (isEmpty(val(card, m)) ? undefined : toNumber(val(card, m) as number))
const idVal = (card: AiActionCard, m: AiMissingField) => (isEmpty(val(card, m)) ? null : Number(val(card, m)))
const strVal = (card: AiActionCard, m: AiMissingField) => (isEmpty(val(card, m)) ? '' : String(val(card, m)))

function saleItems(card: AiActionCard) {
  const id = drafts[card.id].payload.salesOrderId
  return eligibleSales.value.find((s) => saleId(s) === id)?.items ?? []
}
function fallbackProduct(card: AiActionCard, m: AiMissingField) {
  const p = drafts[card.id].payload
  if (m.field === 'finishedProductId' && p.finishedName) return String(p.finishedName)
  const parent = m.field.replace(/\.?[^.]+$/, '')
  const obj = parent ? (getPath(p, parent) as AiPayload | undefined) : undefined
  return String(obj?.productName ?? obj?.name ?? '')
}

onMounted(() => {
  if (props.cards.some((c) => c.actionType === 'CREATE_PURCHASE' || c.actionType === 'CREATE_SALES' || c.actionType === 'EXECUTE_ASSEMBLY')) loadWarehouses()
  if (props.cards.some((c) => c.actionType === 'CREATE_RETURN' && c.status === 'PENDING')) loadEligibleSales()
  if (props.cards.some((c) => c.actionType === 'CREATE_PMP_TASK')) {
    loadPmpProjects()
    loadUserOptions()
  }
})
onBeforeUnmount(() => {
  for (const id of [...timers.keys()]) flush(id)
})
</script>

<template>
  <section class="ccg" aria-label="写入确认卡片组">
    <header class="ccg-head">
      <span class="ccg-title">确认操作（{{ cards.length }}）</span>
      <button v-if="pending.length" type="button" class="erp-btn erp-btn--primary ccg-all" :disabled="confirmingAll" @click="confirmAll">
        <Loader2 v-if="confirmingAll" :size="15" class="spin" /><CheckCheck v-else :size="15" />一键确认全部
      </button>
    </header>

    <article v-for="card in cards" :key="card.id" class="cc" :class="`is-${STATUS[card.status]?.cls}`">
      <div class="cc-head">
        <div class="min-w-0">
          <div class="cc-title">{{ card.title || ACTION_LABELS[card.actionType] || card.actionType }}</div>
          <div v-if="card.summary" class="cc-summary">{{ card.summary }}</div>
        </div>
        <span class="cc-status" :class="STATUS[card.status]?.cls">{{ STATUS[card.status]?.label ?? card.status }}</span>
      </div>

      <dl class="cc-rows">
        <div v-for="(r, i) in rows(card)" :key="i" class="cc-row"><dt>{{ r.label }}</dt><dd>{{ r.value }}</dd></div>
      </dl>

      <template v-if="card.status === 'PENDING' && drafts[card.id]">
        <div v-if="drafts[card.id].fields.length" class="cc-fields">
          <div v-for="m in drafts[card.id].fields" :key="m.field" class="cc-field">
            <label class="cc-field-label">
              {{ m.label || FIELD_LABELS[leafOf(m.field)] || m.field }}
              <span v-if="m.required !== false" class="req">必填</span>
            </label>
            <div class="cc-control">
              <el-select v-if="controlOf(card, m) === 'warehouse_select'" :model-value="idVal(card, m) ?? undefined" placeholder="选择仓库" filterable class="w-full" :disabled="drafts[card.id].busy" @visible-change="(v: boolean) => v && loadWarehouses()" @change="(v: number) => update(card, m.field, v)">
                <el-option v-for="w in warehouseOptions" :key="w.id" :value="w.id" :label="w.name" />
              </el-select>
              <el-select v-else-if="controlOf(card, m) === 'pmp_project_select'" :model-value="idVal(card, m) ?? undefined" placeholder="选择 PMP 项目" filterable class="w-full" :disabled="drafts[card.id].busy" @visible-change="(v: boolean) => v && loadPmpProjects()" @change="(v: number) => update(card, m.field, v)">
                <el-option v-for="proj in pmpProjectOptions" :key="proj.id" :value="proj.id" :label="`${proj.code} · ${proj.name}`" />
              </el-select>
              <el-select v-else-if="controlOf(card, m) === 'user_select'" :model-value="idVal(card, m) ?? undefined" placeholder="选择负责人" filterable clearable class="w-full" :disabled="drafts[card.id].busy" @visible-change="(v: boolean) => v && loadUserOptions()" @change="(v: number) => update(card, m.field, v ?? null)">
                <el-option v-for="u in userOptions" :key="u.id" :value="u.id" :label="u.displayName" />
              </el-select>
              <el-select v-else-if="controlOf(card, m) === 'pmp_priority'" :model-value="strVal(card, m) || undefined" placeholder="选择优先级" class="w-full" :disabled="drafts[card.id].busy" @change="(v: string) => update(card, m.field, v)">
                <el-option value="LOW" label="低" /><el-option value="MEDIUM" label="中" /><el-option value="HIGH" label="高" /><el-option value="CRITICAL" label="紧急" />
              </el-select>
              <el-select v-else-if="controlOf(card, m) === 'pmp_task_type'" :model-value="strVal(card, m) || undefined" placeholder="选择任务类型" class="w-full" :disabled="drafts[card.id].busy" @change="(v: string) => update(card, m.field, v)">
                <el-option value="PHASE" label="阶段" /><el-option value="TASK" label="任务" /><el-option value="MILESTONE" label="里程碑" />
              </el-select>
              <el-date-picker v-else-if="controlOf(card, m) === 'date'" :model-value="strVal(card, m)" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" class="w-full" :disabled="drafts[card.id].busy" @update:model-value="(v: string | null) => update(card, m.field, v ?? '')" />
              <ProductSelect v-else-if="controlOf(card, m) === 'product_select' || controlOf(card, m) === 'part_select'" :model-value="idVal(card, m)" :type="productTypeFor(card, m)" :placeholder="controlOf(card, m) === 'part_select' ? '搜索 BOM 零件' : '搜索商品名称或 SKU'" :fallback-label="fallbackProduct(card, m)" :disabled="drafts[card.id].busy" @update:model-value="(v: number) => update(card, m.field, v)" @select="(p: Product) => onProduct(card, m.field, p)" />
              <el-select v-else-if="controlOf(card, m) === 'product_type'" :model-value="strVal(card, m) || undefined" placeholder="选择商品类型" class="w-full" :disabled="drafts[card.id].busy" @change="(v: string) => update(card, m.field, v)">
                <el-option value="PART" label="零件" /><el-option value="FINISHED" label="成品" />
              </el-select>
              <el-select v-else-if="controlOf(card, m) === 'sale'" :model-value="idVal(card, m) ?? undefined" placeholder="搜索已发货销售单" filterable remote :remote-method="loadEligibleSales" class="w-full" :disabled="drafts[card.id].busy" @change="(v: number) => update(card, m.field, v)">
                <el-option v-for="s in eligibleSales" :key="saleId(s)" :value="saleId(s)" :label="saleLabel(s)" />
              </el-select>
              <el-select v-else-if="controlOf(card, m) === 'sale_item'" :model-value="idVal(card, m) ?? undefined" placeholder="选择退货明细" class="w-full" :disabled="drafts[card.id].busy" @change="(v: number) => update(card, m.field, v)">
                <el-option v-for="it in saleItems(card)" :key="it.salesOrderItemId" :value="it.salesOrderItemId" :label="`${it.productName}（可退 ${formatQty(it.returnableQty)}）`" />
              </el-select>
              <el-input-number v-else-if="controlOf(card, m) === 'number'" :model-value="numVal(card, m)" :min="0" :precision="isPrice(m) ? 2 : 3" :step="1" controls-position="right" class="w-full" :disabled="drafts[card.id].busy" @update:model-value="(v: number | undefined | null) => update(card, m.field, v ?? null)" />
              <el-input v-else :model-value="strVal(card, m)" :placeholder="`请输入${m.label}`" :disabled="drafts[card.id].busy" @update:model-value="(v: string) => update(card, m.field, v)" />
              <p v-if="m.hint" class="cc-hint">{{ m.hint }}</p>
            </div>
          </div>
        </div>

        <div v-if="card.actionType === 'CREATE_PRODUCT' && drafts[card.id].payload.type === 'FINISHED'" class="cc-bom">
          <button type="button" class="cc-link" @click="addBom(card)"><Plus :size="14" />添加 BOM 零件</button>
          <button v-for="(_, i) in bomOf(card)" :key="i" type="button" class="cc-link is-danger" :aria-label="`移除 BOM 零件 ${i + 1}`" @click="removeBom(card, i)"><Trash2 :size="13" />移除零件 {{ i + 1 }}</button>
        </div>

        <footer class="cc-foot">
          <span class="cc-note">
            <template v-if="drafts[card.id].saving">正在保存…</template>
            <template v-else-if="missingOf(card).length">还有 {{ missingOf(card).length }} 项必填待补全</template>
            <template v-else-if="drafts[card.id].saved">已自动保存 · 确认后才会写入业务数据</template>
            <template v-else>确认后才会写入业务数据</template>
          </span>
          <div class="cc-actions">
            <button type="button" class="erp-btn" :disabled="drafts[card.id].busy || confirmingAll" @click="cancel(card)">取消</button>
            <button type="button" class="erp-btn erp-btn--primary" :disabled="drafts[card.id].busy || confirmingAll || missingOf(card).length > 0" @click="confirm(card)">
              <Loader2 v-if="drafts[card.id].busy" :size="14" class="spin" />确认执行
            </button>
          </div>
        </footer>
      </template>

      <div v-else-if="card.resultMessage || card.resultRefNo" class="cc-result" :class="STATUS[card.status]?.cls">
        {{ card.resultMessage }}<span v-if="card.resultRefNo && !card.resultMessage?.includes(card.resultRefNo)">（{{ card.resultRefNo }}）</span>
      </div>
    </article>
  </section>
</template>

<style scoped>
.ccg { display: flex; flex-direction: column; gap: 12px; margin-top: 12px; }
.ccg-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.ccg-title { font-size: 13px; font-weight: 700; color: var(--erp-primary); }
.ccg-all { height: 32px; font-size: 13px; }
.cc { border: 1px solid var(--erp-border); border-radius: 12px; background: var(--erp-surface); padding: 14px 16px; display: flex; flex-direction: column; gap: 12px; }
.cc.is-pending { border-color: color-mix(in srgb, var(--erp-primary) 35%, var(--erp-border)); }
.cc.is-cancelled { opacity: .65; }
.cc-head { display: flex; justify-content: space-between; gap: 12px; align-items: flex-start; }
.cc-title { font-weight: 650; font-size: 14px; color: var(--erp-text); }
.cc-summary { font-size: 13px; color: var(--erp-text-2); margin-top: 2px; }
.cc-status { flex-shrink: 0; font-size: 12px; font-weight: 600; padding: 2px 9px; border-radius: 999px; }
.cc-status.pending { color: var(--erp-primary); background: var(--erp-primary-soft); }
.cc-status.executed { color: #059669; background: rgba(16, 185, 129, .12); }
.cc-status.review { color: #d97706; background: rgba(245, 158, 11, .14); }
.cc-status.cancelled { color: var(--erp-text-3); background: var(--erp-surface-2); }
.cc-rows { margin: 0; display: flex; flex-direction: column; gap: 6px; font-size: 13px; }
.cc-row { display: grid; grid-template-columns: 96px minmax(0, 1fr); gap: 8px; }
.cc-row dt { color: var(--erp-text-3); }
.cc-row dd { margin: 0; color: var(--erp-text); overflow-wrap: anywhere; }
.cc-fields { display: flex; flex-direction: column; gap: 10px; padding-top: 12px; border-top: 1px dashed var(--erp-border); }
.cc-field { display: grid; grid-template-columns: 120px minmax(0, 1fr); gap: 10px; align-items: start; }
.cc-field-label { font-size: 13px; color: var(--erp-text-2); padding-top: 6px; display: flex; flex-wrap: wrap; gap: 4px; align-items: center; }
.req { font-size: 10px; color: #d97706; background: rgba(245, 158, 11, .14); padding: 0 5px; border-radius: 4px; }
.cc-control :deep(.el-input-number), .cc-control :deep(.el-date-editor) { width: 100%; }
.cc-hint { margin: 4px 0 0; font-size: 12px; color: var(--erp-text-3); }
.cc-bom { display: flex; flex-wrap: wrap; gap: 8px; }
.cc-link { display: inline-flex; align-items: center; justify-content: center; gap: 4px; border: 0; background: transparent; color: var(--erp-primary); font-size: 12px; cursor: pointer; padding: 2px 4px; }
.cc-link.is-danger { color: #ef4444; }
.cc-foot { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.cc-note { font-size: 12px; color: var(--erp-text-3); }
.cc-actions { display: flex; gap: 8px; margin-left: auto; }
.cc-actions .erp-btn { height: 32px; font-size: 13px; }
.cc-result { font-size: 13px; padding: 8px 10px; border-radius: 8px; background: var(--erp-surface-2); color: var(--erp-text-2); }
.cc-result.executed { background: rgba(16, 185, 129, .1); color: #059669; }
.cc-result.review { background: rgba(245, 158, 11, .12); color: #b45309; }
.spin { animation: spin .8s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
@media (max-width: 767.98px) {
  .cc-field { grid-template-columns: 1fr; gap: 4px; }
  .cc-field-label { padding-top: 0; }
  .cc-actions { width: 100%; }
  .cc-actions .erp-btn { flex: 1; }
}
</style>
