<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  ChevronDown,
  ChevronRight,
  FolderTree,
  Pencil,
  Plus,
  RefreshCw,
  Trash2
} from 'lucide-vue-next'
import { createMenu, deleteMenu, listMenus, updateMenu, type MenuPayload } from '@/api/system'
import MenuIcon from '@/components/layout/MenuIcon.vue'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import type { MenuNode } from '@/types/api'
import { ApiError } from '@/utils/request'

const ICON_PRESETS = [
  'Odometer',
  'DataAnalysis',
  'Operation',
  'ShoppingCart',
  'Tools',
  'Box',
  'Document',
  'SetUp',
  'ShoppingBag',
  'Sell',
  'RefreshLeft',
  'User',
  'UserFilled',
  'Menu',
  'Setting',
  'Goods',
  'House',
  'LayoutGrid',
  'ShieldCheck',
  'Sparkles'
]

const loading = ref(false)
const tree = ref<MenuNode[]>([])
const keyword = ref('')
const expandAll = ref(true)
const tableRenderKey = ref(0)
const collapsedIds = ref<Set<number>>(new Set())

const chips = computed<FilterChip[]>(() => {
  const out: FilterChip[] = []
  if (keyword.value.trim()) out.push({ key: 'keyword', label: `名称：${keyword.value.trim()}` })
  return out
})

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增菜单',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.SYSTEM_MENU_ADD,
    onClick: () => openCreate(0)
  },
  {
    key: 'toggle',
    label: expandAll.value ? '折叠全部' : '展开全部',
    icon: expandAll.value ? ChevronRight : ChevronDown,
    onClick: toggleExpandAll
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    loading: loading.value,
    onClick: load
  }
])

interface FlatMenuRow {
  id: number
  node: MenuNode
  level: number
  hasChildren: boolean
  expanded: boolean
}

const flatMobileRows = computed<FlatMenuRow[]>(() => {
  const out: FlatMenuRow[] = []
  const walk = (nodes: MenuNode[], level: number) => {
    for (const n of nodes) {
      const hasChildren = Boolean(n.children && n.children.length > 0)
      const expanded = !collapsedIds.value.has(n.id)
      out.push({ id: n.id, node: n, level, hasChildren, expanded })
      if (hasChildren && expanded) {
        walk(n.children!, level + 1)
      }
    }
  }
  walk(tree.value, 0)
  return out
})

function collectParentIds(nodes: MenuNode[]): number[] {
  const ids: number[] = []
  const walk = (arr: MenuNode[]) => {
    for (const n of arr) {
      if (n.children?.length) {
        ids.push(n.id)
        walk(n.children)
      }
    }
  }
  walk(nodes)
  return ids
}

function toggleExpandAll() {
  expandAll.value = !expandAll.value
  tableRenderKey.value += 1
  if (expandAll.value) {
    collapsedIds.value = new Set()
  } else {
    collapsedIds.value = new Set(collectParentIds(tree.value))
  }
}

function toggleMobileNode(id: number) {
  const next = new Set(collapsedIds.value)
  if (next.has(id)) next.delete(id)
  else next.add(id)
  collapsedIds.value = next
}

async function load() {
  loading.value = true
  try {
    tree.value = await listMenus({ name: keyword.value })
    tableRenderKey.value += 1
    if (expandAll.value) collapsedIds.value = new Set()
  } finally {
    loading.value = false
  }
}

function reset() {
  keyword.value = ''
  load()
}

function removeChip(key: string) {
  if (key === 'keyword') keyword.value = ''
  load()
}

function typeLabel(type: 1 | 2 | 3) {
  if (type === 1) return '目录'
  if (type === 2) return '菜单'
  return '按钮'
}

function typeTag(type: 1 | 2 | 3): 'info' | 'primary' | 'warning' {
  if (type === 1) return 'info'
  if (type === 2) return 'primary'
  return 'warning'
}

// --- Add / Edit Menu Dialog ---
const editOpen = ref(false)
const editMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()

const form = reactive<{
  parentId: number | null
  type: 1 | 2 | 3
  name: string
  path: string
  component: string
  permission: string
  icon: string
  sort: number
}>({
  parentId: null,
  type: 2,
  name: '',
  path: '',
  component: '',
  permission: '',
  icon: '',
  sort: 0
})

const rules = computed<FormRules>(() => ({
  type: [{ required: true, message: '请选择菜单类型', trigger: 'change' }],
  name: [
    { required: true, message: '请输入菜单名称', trigger: 'blur' },
    { max: 60, message: '菜单名称不能超过 60 个字符', trigger: 'blur' }
  ],
  path:
    form.type === 2
      ? [{ required: true, message: '页面菜单必须填写路由地址（如 /products）', trigger: 'blur' }]
      : [],
  component:
    form.type === 2
      ? [{ required: true, message: '页面菜单必须填写组件路径（如 views/ProductManagement.vue）', trigger: 'blur' }]
      : [],
  permission:
    form.type === 3
      ? [{ required: true, message: '按钮类型必须填写权限标识（如 product:add）', trigger: 'blur' }]
      : []
}))

interface ParentSelectNode {
  id: number
  name: string
  disabled?: boolean
  children?: ParentSelectNode[]
}

const parentTreeOptions = computed<ParentSelectNode[]>(() => {
  const filterNodes = (nodes: MenuNode[]): ParentSelectNode[] => {
    const out: ParentSelectNode[] = []
    for (const n of nodes) {
      // Buttons (type=3) cannot be parents; also exclude self & descendants when editing
      if (n.type === 3) continue
      if (editMode.value === 'edit' && n.id === editingId.value) continue
      out.push({
        id: n.id,
        name: `${n.name}（${typeLabel(n.type)}）`,
        children: n.children?.length ? filterNodes(n.children) : undefined
      })
    }
    return out
  }
  return filterNodes(tree.value)
})

function openCreate(parentId = 0, parentType?: 1 | 2 | 3) {
  editMode.value = 'create'
  editingId.value = null
  form.parentId = parentId > 0 ? parentId : null
  form.type = parentType === 2 ? 3 : parentType === 1 ? 2 : 1
  form.name = ''
  form.path = ''
  form.component = ''
  form.permission = ''
  form.icon = ''
  form.sort = 0
  editOpen.value = true
}

function openEdit(row: MenuNode) {
  editMode.value = 'edit'
  editingId.value = row.id
  form.parentId = row.parentId && row.parentId > 0 ? row.parentId : null
  form.type = row.type
  form.name = row.name
  form.path = row.path ?? ''
  form.component = row.component ?? ''
  form.permission = row.permission ?? ''
  form.icon = row.icon ?? ''
  form.sort = Number(row.sort ?? 0)
  editOpen.value = true
}

async function submitMenu() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload: MenuPayload = {
      parentId: form.parentId ?? 0,
      type: form.type,
      name: form.name.trim(),
      path: form.type === 3 ? null : form.path.trim() || null,
      component: form.type === 2 ? form.component.trim() || null : null,
      permission: form.type === 1 ? null : form.permission.trim() || null,
      icon: form.type === 3 ? null : form.icon.trim() || null,
      sort: Number.isFinite(form.sort) ? form.sort : 0
    }
    if (editMode.value === 'create') {
      await createMenu(payload)
      ElMessage.success('菜单创建成功')
    } else if (editingId.value !== null) {
      await updateMenu(editingId.value, payload)
      ElMessage.success('菜单修改成功')
    }
    editOpen.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function handleDelete(row: MenuNode) {
  try {
    await ElMessageBox.confirm(
      `确定要删除「${row.name}」吗？若存在子菜单或按钮节点，需先删除子节点。`,
      '删除菜单',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMenu(row.id)
    ElMessage.success('菜单已删除')
    load()
  } catch (err) {
    if (err instanceof ApiError && err.code === 40903) {
      await ElMessageBox.alert(err.message || '该节点存在子节点，请先删除子菜单或按钮。', '无法删除', {
        type: 'warning',
        confirmButtonText: '知道了'
      })
    }
  }
}

onMounted(load)
</script>

<template>
  <div class="page-wrap">
    <header class="page-head">
      <div class="page-head-main">
        <span class="page-eyebrow">RBAC · MENUS</span>
        <h1 class="page-title">菜单管理</h1>
        <p class="page-sub">维护目录、页面和按钮权限；菜单树驱动动态路由、侧边栏与按钮级权限。</p>
      </div>
      <MobileBottomActionBar :actions="bottomActions" :primary-count="2" />
    </header>

    <section class="panel erp-card">
      <MobileFilterBar
        v-model="keyword"
        placeholder="搜索菜单名称"
        :chips="chips"
        @search="load"
        @confirm="load"
        @reset="reset"
        @remove-chip="removeChip"
      />

      <ResponsiveDataView :data="flatMobileRows" :loading="loading" :pagination="false" empty-text="暂无菜单节点">
        <template #table>
          <el-table
            :key="tableRenderKey"
            :data="tree"
            row-key="id"
            :default-expand-all="expandAll"
            :tree-props="{ children: 'children' }"
            style="width: 100%"
          >
            <el-table-column label="菜单名称" min-width="230">
              <template #default="{ row }">
                <span class="menu-name-cell">
                  <span class="menu-name">{{ row.name }}</span>
                  <el-tag size="small" :type="typeTag(row.type)" effect="light">{{ typeLabel(row.type) }}</el-tag>
                </span>
              </template>
            </el-table-column>

            <el-table-column label="路由地址" min-width="150">
              <template #default="{ row }">
                <span v-if="row.path" class="mono">{{ row.path }}</span>
                <span v-else class="text-muted">—</span>
              </template>
            </el-table-column>

            <el-table-column label="组件路径" min-width="210">
              <template #default="{ row }">
                <span v-if="row.component" class="mono">{{ row.component }}</span>
                <span v-else class="text-muted">—</span>
              </template>
            </el-table-column>

            <el-table-column label="权限标识" min-width="180">
              <template #default="{ row }">
                <span v-if="row.permission" class="perm-pill">{{ row.permission }}</span>
                <span v-else class="text-muted">—</span>
              </template>
            </el-table-column>

            <el-table-column label="图标" width="130">
              <template #default="{ row }">
                <div v-if="row.icon" class="icon-cell">
                  <MenuIcon :name="row.icon" :size="15" />
                  <span class="icon-name">{{ row.icon }}</span>
                </div>
                <span v-else class="text-muted">—</span>
              </template>
            </el-table-column>

            <el-table-column prop="sort" label="排序" width="76" align="center" />

            <el-table-column label="操作" width="210" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button
                    v-if="row.type !== 3"
                    v-permission="PERMISSIONS.SYSTEM_MENU_ADD"
                    link
                    type="primary"
                    @click="openCreate(row.id, row.type)"
                  >
                    新增子项
                  </el-button>
                  <el-button v-permission="PERMISSIONS.SYSTEM_MENU_EDIT" link type="primary" @click="openEdit(row)">
                    编辑
                  </el-button>
                  <el-button v-permission="PERMISSIONS.SYSTEM_MENU_REMOVE" link type="danger" @click="handleDelete(row)">
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-tree-card" :style="{ paddingLeft: `${Math.min(row.level, 3) * 12}px` }">
            <div class="m-tree-head">
              <div class="m-tree-title">
                <button
                  v-if="row.hasChildren"
                  type="button"
                  class="erp-icon-btn erp-tap m-expand-btn"
                  :aria-label="row.expanded ? '折叠子菜单' : '展开子菜单'"
                  @click="toggleMobileNode(row.node.id)"
                >
                  <ChevronDown v-if="row.expanded" :size="16" />
                  <ChevronRight v-else :size="16" />
                </button>
                <span v-else class="m-leaf-dot" />
                <MenuIcon v-if="row.node.icon" :name="row.node.icon" :size="16" class="m-node-icon" />
                <span class="menu-name">{{ row.node.name }}</span>
              </div>
              <el-tag size="small" :type="typeTag(row.node.type)" effect="light">{{ typeLabel(row.node.type) }}</el-tag>
            </div>

            <div class="m-tree-meta">
              <div v-if="row.node.path" class="m-kv">
                <span>路由</span>
                <strong class="mono">{{ row.node.path }}</strong>
              </div>
              <div v-if="row.node.component" class="m-kv">
                <span>组件</span>
                <strong class="mono">{{ row.node.component }}</strong>
              </div>
              <div v-if="row.node.permission" class="m-kv">
                <span>权限</span>
                <strong class="perm-pill">{{ row.node.permission }}</strong>
              </div>
              <div class="m-kv">
                <span>排序</span>
                <strong>{{ row.node.sort ?? 0 }}</strong>
              </div>
            </div>

            <div class="m-card-actions">
              <button
                v-if="row.node.type !== 3"
                v-permission="PERMISSIONS.SYSTEM_MENU_ADD"
                type="button"
                class="erp-btn"
                @click="openCreate(row.node.id, row.node.type)"
              >
                <Plus :size="15" />子项
              </button>
              <button
                v-permission="PERMISSIONS.SYSTEM_MENU_EDIT"
                type="button"
                class="erp-btn"
                @click="openEdit(row.node)"
              >
                <Pencil :size="15" />编辑
              </button>
              <button
                v-permission="PERMISSIONS.SYSTEM_MENU_REMOVE"
                type="button"
                class="erp-btn erp-btn--danger"
                @click="handleDelete(row.node)"
              >
                <Trash2 :size="15" />删除
              </button>
            </div>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <ResponsiveDialog
      v-model="editOpen"
      :title="editMode === 'create' ? '新增菜单' : '编辑菜单'"
      width="580px"
      confirm-text="保存"
      :loading="saving"
      @confirm="submitMenu"
    >
      <div class="rule-banner">
        <FolderTree :size="15" />
        <span>规则：目录（type=1）；菜单（type=2）必填路由地址与组件路径；按钮（type=3）必填权限标识。</span>
      </div>

      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="上级菜单（留空为顶级）">
          <el-tree-select
            v-model="form.parentId"
            :data="parentTreeOptions"
            node-key="id"
            :props="{ label: 'name', children: 'children' }"
            check-strictly
            clearable
            placeholder="不选则为顶级节点"
            style="width: 100%"
          />
        </el-form-item>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="菜单类型" prop="type">
              <el-radio-group v-model="form.type">
                <el-radio-button :value="1">目录</el-radio-button>
                <el-radio-button :value="2">菜单</el-radio-button>
                <el-radio-button :value="3">按钮</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="菜单名称" prop="name">
              <el-input v-model="form.name" maxlength="60" placeholder="如 商品管理 / 新增商品" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row v-if="form.type !== 3" :gutter="16">
          <el-col :span="form.type === 2 ? 12 : 24">
            <el-form-item :label="form.type === 2 ? '路由地址' : '路由地址（选填）'" prop="path">
              <el-input v-model="form.path" placeholder="如 /products" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.type === 2" :span="12">
            <el-form-item label="组件路径" prop="component">
              <el-input v-model="form.component" placeholder="如 views/ProductManagement.vue" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col v-if="form.type !== 1" :span="12">
            <el-form-item :label="form.type === 3 ? '权限标识' : '权限标识（选填）'" prop="permission">
              <el-input v-model="form.permission" placeholder="如 product:list / product:add" />
            </el-form-item>
          </el-col>
          <el-col v-if="form.type !== 3" :span="12">
            <el-form-item label="图标（Element / 预设名）" prop="icon">
              <el-select v-model="form.icon" filterable allow-create clearable placeholder="选择或输入图标名" style="width: 100%">
                <el-option v-for="ic in ICON_PRESETS" :key="ic" :label="ic" :value="ic">
                  <div class="icon-opt">
                    <MenuIcon :name="ic" :size="15" />
                    <span>{{ ic }}</span>
                  </div>
                </el-option>
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="form.type === 3 ? 12 : 12">
            <el-form-item label="排序" prop="sort">
              <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.page-wrap { display: flex; flex-direction: column; gap: 18px; }
.page-head { display: flex; flex-wrap: wrap; align-items: flex-end; justify-content: space-between; gap: 14px; }
.page-head-main { display: flex; flex-direction: column; gap: 4px; }
.page-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.page-title { margin: 0; font-size: 22px; font-weight: 700; color: var(--erp-text); }
.page-sub { margin: 0; font-size: 13px; color: var(--erp-text-2); }

.panel { padding: 18px; display: flex; flex-direction: column; gap: 16px; }
.menu-name-cell { display: inline-flex; align-items: center; gap: 8px; }
.menu-name { font-weight: 600; color: var(--erp-text); }
.mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; color: var(--erp-text-2); word-break: break-all; }
.perm-pill {
  display: inline-block; padding: 2px 8px; border-radius: 6px; font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  background: var(--erp-surface-2); color: var(--erp-primary);
}
.icon-cell { display: inline-flex; align-items: center; gap: 6px; color: var(--erp-text-2); }
.icon-name { font-size: 12px; }
.icon-opt { display: flex; align-items: center; gap: 8px; }
.text-muted { color: var(--erp-text-3); }
.row-actions { display: flex; align-items: center; gap: 6px; }

.m-tree-card { display: flex; flex-direction: column; gap: 10px; border-left: 3px solid var(--erp-primary-soft); }
.m-tree-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.m-tree-title { display: flex; align-items: center; gap: 6px; min-width: 0; }
.m-expand-btn { flex-shrink: 0; }
.m-leaf-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--erp-border); margin: 0 6px; flex-shrink: 0; }
.m-node-icon { color: var(--erp-primary); flex-shrink: 0; }
.m-tree-meta { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; font-size: 12px; color: var(--erp-text-3); }
.m-kv strong { font-size: 12px; color: var(--erp-text); }
.m-card-actions { display: flex; flex-wrap: wrap; gap: 8px; padding-top: 10px; border-top: 1px solid var(--erp-border); }
.m-card-actions .erp-btn { flex: 1; min-width: 84px; }

.rule-banner {
  display: flex; align-items: flex-start; gap: 8px; padding: 10px 12px; margin-bottom: 14px;
  border-radius: 10px; background: var(--erp-primary-soft); color: var(--erp-primary); font-size: 12px; line-height: 1.5;
}
.rule-banner svg { flex-shrink: 0; margin-top: 2px; }

@media (max-width: 767px) {
  .panel { padding: 14px; }
}
</style>
