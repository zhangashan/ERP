<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type ElTree, type FormInstance, type FormRules } from 'element-plus'
import {
  CheckSquare,
  ChevronDown,
  ChevronRight,
  Lock,
  Pencil,
  Plus,
  RefreshCw,
  Shield,
  Square,
  Trash2,
  Users
} from 'lucide-vue-next'
import {
  createRole,
  deleteRole,
  getRoleMenus,
  listMenus,
  listRoles,
  saveRoleMenus,
  updateRole,
  type SystemRole
} from '@/api/system'
import MenuIcon from '@/components/layout/MenuIcon.vue'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS, SUPER_ADMIN_ROLE } from '@/constants/permissions'
import type { MenuNode } from '@/types/api'
import { ApiError } from '@/utils/request'

const loading = ref(false)
const list = ref<SystemRole[]>([])
const total = ref(0)

const query = reactive({
  name: '',
  code: '',
  page: 1,
  pageSize: 10
})

const chips = computed<FilterChip[]>(() => {
  const out: FilterChip[] = []
  if (query.code.trim()) out.push({ key: 'code', label: `编码：${query.code.trim()}` })
  return out
})

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增角色',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.SYSTEM_ROLE_ADD,
    onClick: openCreate
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    loading: loading.value,
    onClick: load
  }
])

function isBuiltinAdmin(row: SystemRole) {
  return Boolean(row.isBuiltin) || row.code === SUPER_ADMIN_ROLE
}

async function load() {
  loading.value = true
  try {
    const res = await listRoles({
      name: query.name,
      code: query.code,
      page: query.page,
      pageSize: query.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

function reload() {
  query.page = 1
  load()
}

function reset() {
  query.name = ''
  query.code = ''
  query.page = 1
  load()
}

function removeChip(key: string) {
  if (key === 'code') query.code = ''
  reload()
}

// --- Add / Edit Role Dialog ---
const editOpen = ref(false)
const editMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const editingBuiltin = ref(false)
const saving = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  code: '',
  description: ''
})

const rules: FormRules = {
  name: [
    { required: true, message: '请输入角色名称', trigger: 'blur' },
    { max: 50, message: '角色名称不能超过 50 个字符', trigger: 'blur' }
  ],
  code: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { max: 50, message: '角色编码不能超过 50 个字符', trigger: 'blur' }
  ],
  description: [{ max: 255, message: '描述不能超过 255 个字符', trigger: 'blur' }]
}

function openCreate() {
  editMode.value = 'create'
  editingId.value = null
  editingBuiltin.value = false
  form.name = ''
  form.code = ''
  form.description = ''
  editOpen.value = true
}

function openEdit(row: SystemRole) {
  editMode.value = 'edit'
  editingId.value = row.id
  editingBuiltin.value = isBuiltinAdmin(row)
  form.name = row.name
  form.code = row.code
  form.description = row.description ?? ''
  editOpen.value = true
}

async function submitRole() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      code: form.code.trim(),
      description: form.description.trim() || null
    }
    if (editMode.value === 'create') {
      await createRole(payload)
      ElMessage.success('角色创建成功')
    } else if (editingId.value !== null) {
      await updateRole(editingId.value, payload)
      ElMessage.success('角色修改成功')
    }
    editOpen.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function handleDelete(row: SystemRole) {
  if (isBuiltinAdmin(row)) {
    ElMessage.warning('内置超级管理员角色受保护，不可删除')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定要删除角色「${row.name}（${row.code}）」吗？已关联用户的角色无法删除。`,
      '删除角色',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteRole(row.id)
    ElMessage.success('角色已删除')
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    load()
  } catch (err) {
    if (err instanceof ApiError && err.code === 40903) {
      await ElMessageBox.alert(err.message || '该角色已关联用户或为内置角色，无法删除。', '删除受限', {
        type: 'warning',
        confirmButtonText: '知道了'
      })
    }
  }
}

// --- Assign Menu Permissions Dialog ---
const permOpen = ref(false)
const permLoading = ref(false)
const permSaving = ref(false)
const permRole = ref<SystemRole | null>(null)
const menuTree = ref<MenuNode[]>([])
const treeRef = ref<InstanceType<typeof ElTree>>()
const checkedCount = ref(0)

function collectAllIds(nodes: MenuNode[]): number[] {
  const ids: number[] = []
  const walk = (arr: MenuNode[]) => {
    for (const n of arr) {
      ids.push(n.id)
      if (n.children?.length) walk(n.children)
    }
  }
  walk(nodes)
  return ids
}

function collectLeafIds(nodes: MenuNode[], selectedSet: Set<number>): number[] {
  const leaves: number[] = []
  const walk = (arr: MenuNode[]) => {
    for (const n of arr) {
      if (n.children?.length) {
        walk(n.children)
      } else if (selectedSet.has(n.id)) {
        leaves.push(n.id)
      }
    }
  }
  walk(nodes)
  return leaves
}

function syncCheckedCount() {
  if (!treeRef.value) {
    checkedCount.value = 0
    return
  }
  const checked = treeRef.value.getCheckedKeys(false)
  const half = treeRef.value.getHalfCheckedKeys()
  checkedCount.value = checked.length + half.length
}

async function openPerm(row: SystemRole) {
  if (isBuiltinAdmin(row)) {
    ElMessage.info('内置超级管理员默认拥有全部菜单与按钮权限，无需单独分配')
    return
  }
  permRole.value = row
  permOpen.value = true
  permLoading.value = true
  try {
    const [menus, assignedIds] = await Promise.all([listMenus(), getRoleMenus(row.id)])
    menuTree.value = menus
    await nextTick()
    const leafIds = collectLeafIds(menus, new Set(assignedIds))
    treeRef.value?.setCheckedKeys(leafIds, false)
    syncCheckedCount()
  } finally {
    permLoading.value = false
  }
}

function checkAll() {
  treeRef.value?.setCheckedKeys(collectAllIds(menuTree.value), false)
  syncCheckedCount()
}

function clearAll() {
  treeRef.value?.setCheckedKeys([], false)
  syncCheckedCount()
}

function setAllExpanded(expanded: boolean) {
  const store = treeRef.value?.store
  if (!store) return
  const nodesMap = store.nodesMap as Record<string, { expanded: boolean }>
  Object.values(nodesMap).forEach((node) => {
    node.expanded = expanded
  })
}

async function submitPerm() {
  if (!permRole.value || !treeRef.value) return
  const checked = treeRef.value.getCheckedKeys(false).map(Number)
  const half = treeRef.value.getHalfCheckedKeys().map(Number)
  const menuIds = Array.from(new Set([...checked, ...half]))

  permSaving.value = true
  try {
    await saveRoleMenus(permRole.value.id, menuIds)
    ElMessage.success(`已保存「${permRole.value.name}」的菜单权限`)
    permOpen.value = false
  } finally {
    permSaving.value = false
  }
}

function menuTypeLabel(type: 1 | 2 | 3) {
  if (type === 1) return '目录'
  if (type === 2) return '菜单'
  return '按钮'
}

onMounted(load)
</script>

<template>
  <div class="page-wrap">
    <header class="page-head">
      <div class="page-head-main">
        <span class="page-eyebrow">RBAC · ROLES</span>
        <h1 class="page-title">角色管理</h1>
        <p class="page-sub">角色决定菜单、按钮权限和业务访问范围；内置超级管理员角色受保护。</p>
      </div>
      <MobileBottomActionBar :actions="bottomActions" :primary-count="2" />
    </header>

    <section class="panel erp-card">
      <MobileFilterBar
        v-model="query.name"
        placeholder="搜索角色名称"
        :chips="chips"
        @search="reload"
        @confirm="reload"
        @reset="reset"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-field">
            <label v-if="mobile" class="filter-label">角色编码</label>
            <el-input
              v-model="query.code"
              placeholder="admin / warehouse"
              clearable
              :style="mobile ? 'width: 100%' : 'width: 180px'"
              @keyup.enter="!mobile && reload()"
            />
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        :data="list"
        :loading="loading"
        :total="total"
        empty-text="暂无角色记录"
        @change="load"
      >
        <template #table="{ data }">
          <el-table :data="data" style="width: 100%" row-key="id">
            <el-table-column label="角色" min-width="200">
              <template #default="{ row }">
                <div class="role-cell">
                  <div class="role-name">
                    {{ row.name }}
                    <el-tag v-if="isBuiltinAdmin(row)" size="small" type="warning" effect="light">
                      <Lock :size="11" style="margin-right: 3px; vertical-align: -1px" />内置保护
                    </el-tag>
                  </div>
                  <div class="role-code">{{ row.code }}</div>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="描述" min-width="240">
              <template #default="{ row }">
                <span :class="{ 'text-muted': !row.description }">{{ row.description || '—' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="用户数" width="110" align="center">
              <template #default="{ row }">
                <el-tag type="info" effect="plain" round>{{ row.userCount ?? 0 }} 用户</el-tag>
              </template>
            </el-table-column>

            <el-table-column label="创建时间" width="166">
              <template #default="{ row }">
                <span class="text-muted">{{ row.createdAt || '—' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="操作" width="220" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button v-permission="PERMISSIONS.SYSTEM_ROLE_EDIT" link type="primary" @click="openEdit(row)">
                    编辑
                  </el-button>
                  <template v-if="!isBuiltinAdmin(row)">
                    <el-button v-permission="PERMISSIONS.SYSTEM_ROLE_ASSIGN" link type="primary" @click="openPerm(row)">
                      分配权限
                    </el-button>
                    <el-button v-permission="PERMISSIONS.SYSTEM_ROLE_REMOVE" link type="danger" @click="handleDelete(row)">
                      删除
                    </el-button>
                  </template>
                  <span v-else class="builtin-note">全权限受保护</span>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div class="role-cell">
              <div class="role-name">
                {{ row.name }}
                <el-tag v-if="isBuiltinAdmin(row)" size="small" type="warning" effect="light">内置保护</el-tag>
              </div>
              <div class="role-code">{{ row.code }}</div>
            </div>
            <el-tag type="info" effect="plain" round>
              <Users :size="12" style="margin-right: 3px; vertical-align: -1px" />{{ row.userCount ?? 0 }}
            </el-tag>
          </div>

          <p class="m-desc">{{ row.description || '暂无角色描述' }}</p>
          <div class="m-time">创建于 {{ row.createdAt || '—' }}</div>

          <div class="m-card-actions">
            <button v-permission="PERMISSIONS.SYSTEM_ROLE_EDIT" type="button" class="erp-btn" @click="openEdit(row)">
              <Pencil :size="15" />编辑
            </button>
            <button
              v-if="!isBuiltinAdmin(row)"
              v-permission="PERMISSIONS.SYSTEM_ROLE_ASSIGN"
              type="button"
              class="erp-btn"
              @click="openPerm(row)"
            >
              <Shield :size="15" />分配权限
            </button>
            <button
              v-if="!isBuiltinAdmin(row)"
              v-permission="PERMISSIONS.SYSTEM_ROLE_REMOVE"
              type="button"
              class="erp-btn erp-btn--danger"
              @click="handleDelete(row)"
            >
              <Trash2 :size="15" />删除
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- Add / Edit Role Dialog -->
    <ResponsiveDialog
      v-model="editOpen"
      :title="editMode === 'create' ? '新增角色' : '编辑角色'"
      width="500px"
      confirm-text="保存"
      :loading="saving"
      @confirm="submitRole"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="form.name" maxlength="50" placeholder="如 仓库管理员" />
        </el-form-item>
        <el-form-item label="角色编码" prop="code">
          <el-input
            v-model="form.code"
            maxlength="50"
            placeholder="如 warehouse / sales"
            :disabled="editingBuiltin"
          />
          <span v-if="editingBuiltin" class="field-hint">内置超级管理员（admin）编码受保护，不可修改。</span>
        </el-form-item>
        <el-form-item label="描述" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="3" maxlength="255" show-word-limit placeholder="说明该角色的业务职责与权限范围" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- Assign Menu Permissions Dialog -->
    <ResponsiveDialog
      v-model="permOpen"
      :title="`分配菜单权限 · ${permRole?.name ?? ''}`"
      width="620px"
      confirm-text="保存权限"
      :loading="permSaving"
      @confirm="submitPerm"
    >
      <p class="dialog-sub">勾选菜单与按钮；父级目录随子权限自动联动半选 / 全选。</p>

      <div class="tree-toolbar">
        <button type="button" class="erp-btn tree-tool-btn" @click="checkAll">
          <CheckSquare :size="15" />全选
        </button>
        <button type="button" class="erp-btn tree-tool-btn" @click="clearAll">
          <Square :size="15" />清空
        </button>
        <button type="button" class="erp-btn tree-tool-btn" @click="setAllExpanded(true)">
          <ChevronDown :size="15" />展开全部
        </button>
        <button type="button" class="erp-btn tree-tool-btn" @click="setAllExpanded(false)">
          <ChevronRight :size="15" />折叠全部
        </button>
        <span class="tree-count">已含 {{ checkedCount }} 个节点</span>
      </div>

      <div v-loading="permLoading" class="tree-box erp-scroll">
        <el-tree
          ref="treeRef"
          :data="menuTree"
          show-checkbox
          node-key="id"
          default-expand-all
          :check-strictly="false"
          :props="{ label: 'name', children: 'children' }"
          @check="syncCheckedCount"
        >
          <template #default="{ data }">
            <div class="tree-node">
              <MenuIcon v-if="data.type !== 3" :name="data.icon" :size="15" class="tree-node-icon" />
              <span class="tree-node-name">{{ data.name }}</span>
              <el-tag
                size="small"
                :type="data.type === 1 ? 'info' : data.type === 2 ? 'primary' : 'warning'"
                effect="plain"
              >
                {{ menuTypeLabel(data.type) }}
              </el-tag>
              <span v-if="data.permission" class="tree-node-perm">{{ data.permission }}</span>
            </div>
          </template>
        </el-tree>
      </div>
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
.filter-field { display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.role-cell { display: flex; flex-direction: column; gap: 2px; }
.role-name { font-weight: 600; color: var(--erp-text); display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.role-code { font-size: 12px; color: var(--erp-text-3); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.text-muted { color: var(--erp-text-3); }
.row-actions { display: flex; align-items: center; gap: 6px; }
.builtin-note { font-size: 12px; color: var(--erp-text-3); }

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; }
.m-desc { margin: 10px 0 0; font-size: 13px; color: var(--erp-text-2); line-height: 1.5; }
.m-time { margin-top: 6px; font-size: 12px; color: var(--erp-text-3); }
.m-card-actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--erp-border); }
.m-card-actions .erp-btn { flex: 1; min-width: 96px; }

.dialog-sub { margin: 0 0 12px; font-size: 13px; color: var(--erp-text-2); }
.field-hint { display: block; margin-top: 4px; font-size: 12px; color: #d97706; }

.tree-toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 12px; }
.tree-tool-btn { height: 34px; padding: 0 10px; font-size: 13px; }
.tree-count { margin-left: auto; font-size: 12px; color: var(--erp-text-3); }
.tree-box {
  max-height: 440px; overflow-y: auto; padding: 10px; border-radius: 12px;
  border: 1px solid var(--erp-border); background: var(--erp-surface-2);
}
.tree-node { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 3px 0; }
.tree-node-icon { color: var(--erp-primary); flex-shrink: 0; }
.tree-node-name { font-size: 13px; font-weight: 500; color: var(--erp-text); }
.tree-node-perm {
  font-size: 11px; color: var(--erp-text-3); font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

@media (max-width: 767px) {
  .panel { padding: 14px; }
  .tree-count { width: 100%; margin-left: 0; }
  .tree-box { max-height: none; }
}
</style>
