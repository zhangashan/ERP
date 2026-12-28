import type { AiActionCard, AiActionType, AiInputType, AiMissingField, AiPayload } from '@/types/ai'

export function clonePayload(p: AiPayload | null | undefined): AiPayload {
  return JSON.parse(JSON.stringify(p ?? {}))
}

function segments(path: string): string[] {
  return path.replace(/\[(\d+)\]/g, '.$1').split('.').filter(Boolean)
}

export function getPath(obj: unknown, path: string): unknown {
  return segments(path).reduce<unknown>((acc, k) => (acc && typeof acc === 'object' ? (acc as Record<string, unknown>)[k] : undefined), obj)
}

export function setPath(obj: AiPayload, path: string, value: unknown) {
  const segs = segments(path)
  let cur = obj as Record<string, unknown>
  segs.forEach((k, i) => {
    if (i === segs.length - 1) { cur[k] = value; return }
    if (!cur[k] || typeof cur[k] !== 'object') cur[k] = /^\d+$/.test(segs[i + 1]) ? [] : {}
    cur = cur[k] as Record<string, unknown>
  })
}

export function isEmpty(v: unknown) {
  return v === undefined || v === null || v === '' || (typeof v === 'number' && Number.isNaN(v)) || (Array.isArray(v) && v.length === 0)
}

export const ACTION_LABELS: Record<AiActionType, string> = {
  CREATE_PURCHASE: '创建采购单',
  EXECUTE_ASSEMBLY: '执行组装',
  CREATE_PRODUCT: '新增商品',
  CREATE_SALES: '创建销售单',
  CREATE_RETURN: '创建退货单',
  CREATE_PMP_TASK: '创建项目任务'
}

export const FIELD_LABELS: Record<string, string> = {
  warehouseId: '仓库', warehouseName: '仓库', supplier: '供应商', remark: '备注',
  finishedProductId: '成品', finishedName: '成品', finishedSku: '成品 SKU', quantity: '数量',
  sku: 'SKU', name: '商品名称', type: '商品类型', unit: '计量单位', defaultSupplier: '常用供应商', defaultPurchasePrice: '默认采购单价',
  customerName: '客户', salesOrderId: '原销售单', salesOrderNo: '原销售单号',
  productId: '商品', productName: '商品', unitPrice: '单价', partProductId: 'BOM 零件', salesOrderItemId: '退货明细',
  items: '明细', bomItems: 'BOM 零件',
  projectId: '所属项目', parentId: '父级任务', wbsCode: 'WBS 编码', title: '任务名称',
  taskType: '任务类型', priority: '优先级', assigneeId: '负责人',
  plannedStart: '计划开始', plannedEnd: '计划结束', plannedHours: '预计工时', plannedValuePv: '计划价值 (PV)'
}

const f = (field: string, inputType: AiInputType, label = FIELD_LABELS[field] ?? field): AiMissingField => ({ field, label, inputType, required: true })

/** 依据契约 payload 结构推导缺失的必填项，作为后端 missingFields 的补充 */
export function deriveMissing(type: AiActionType, p: AiPayload): AiMissingField[] {
  const out: AiMissingField[] = []
  const need = (field: string, t: AiInputType, label?: string) => { if (isEmpty(getPath(p, field))) out.push(f(field, t, label)) }
  const items = (key: string) => (Array.isArray(p[key]) && (p[key] as unknown[]).length ? (p[key] as unknown[]) : [null])
  switch (type) {
    case 'CREATE_PURCHASE':
    case 'CREATE_SALES':
      need('warehouseId', 'warehouse_select', '选择仓库')
      need(type === 'CREATE_PURCHASE' ? 'supplier' : 'customerName', 'text')
      items('items').forEach((_, i) => {
        need(`items[${i}].productId`, 'product_select', `商品 ${i + 1}`)
        need(`items[${i}].quantity`, 'number', `数量 ${i + 1}`)
        need(`items[${i}].unitPrice`, 'number', `单价 ${i + 1}`)
      })
      break
    case 'EXECUTE_ASSEMBLY':
      need('warehouseId', 'warehouse_select', '选择仓库')
      need('finishedProductId', 'product_select', '选择成品')
      need('quantity', 'number', '组装数量')
      break
    case 'CREATE_PRODUCT':
      need('sku', 'text'); need('name', 'text'); need('type', 'text'); need('unit', 'text')
      if (Array.isArray(p.bomItems)) {
        (p.bomItems as unknown[]).forEach((_, i) => {
          need(`bomItems[${i}].partProductId`, 'part_select', `BOM 零件 ${i + 1}`)
          need(`bomItems[${i}].quantity`, 'number', `零件用量 ${i + 1}`)
        })
      }
      break
    case 'CREATE_RETURN':
      need('salesOrderId', 'number', '原销售单')
      items('items').forEach((_, i) => {
        need(`items[${i}].salesOrderItemId`, 'number', `退货明细 ${i + 1}`)
        need(`items[${i}].quantity`, 'number', `退货数量 ${i + 1}`)
      })
      break
    case 'CREATE_PMP_TASK':
      need('projectId', 'pmp_project_select', '所属项目')
      need('title', 'text', '任务名称')
      need('plannedStart', 'date', '计划开始')
      need('plannedEnd', 'date', '计划结束')
      break
  }
  return out
}

/** 规范化后端 missingFields：整组数组字段展开为具体子字段 */
export function collectFields(card: AiActionCard, payload: AiPayload): AiMissingField[] {
  const map = new Map<string, AiMissingField>()
  const add = (m: AiMissingField) => {
    const key = segments(m.field).join('.')
    if (!map.has(key)) map.set(key, m)
  }
  for (const m of card.missingFields ?? []) {
    if (m.field === 'items' || m.field === 'bomItems') {
      const arr = Array.isArray(payload[m.field]) && (payload[m.field] as unknown[]).length ? (payload[m.field] as unknown[]) : [null]
      arr.forEach((_, i) => {
        if (m.field === 'bomItems') {
          add(f(`bomItems[${i}].partProductId`, 'part_select', `BOM 零件 ${i + 1}`))
          add(f(`bomItems[${i}].quantity`, 'number', `零件用量 ${i + 1}`))
        } else if (card.actionType === 'CREATE_RETURN') {
          add(f(`items[${i}].salesOrderItemId`, 'number', `退货明细 ${i + 1}`))
          add(f(`items[${i}].quantity`, 'number', `退货数量 ${i + 1}`))
        } else {
          add(f(`items[${i}].productId`, 'product_select', `商品 ${i + 1}`))
          add(f(`items[${i}].quantity`, 'number', `数量 ${i + 1}`))
          add(f(`items[${i}].unitPrice`, 'number', `单价 ${i + 1}`))
        }
      })
    } else if (m.field === 'partProductId') {
      add({ ...m, field: 'bomItems[0].partProductId', inputType: 'part_select' })
    } else add(m)
  }
  deriveMissing(card.actionType, payload).forEach(add)
  return [...map.values()]
}

export function leafOf(path: string) {
  const s = segments(path)
  return s[s.length - 1]
}
