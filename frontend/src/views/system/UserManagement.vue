<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { KeyRound, Pencil, Plus, RefreshCw, ShieldCheck, ShieldOff, Trash2, UserCog } from 'lucide-vue-next'
import {
  assignUser,
  createUser,
  deleteUser,
  disableUser2fa,
  listRoles,
  listUsers,
  resetUserPassword,
  updateUser,
  type SystemRole,
  type SystemUser,
  type UserStatus
} from '@/api/system'
import { listWarehouseOptions } from '@/api/warehouse'
import { STRONG_PASSWORD_HINT, strongPasswordValidator } from '@/utils/passwordPolicy'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS, SUPER_ADMIN_ROLE } from '@/constants/permissions'
import { useAuthStore } from '@/stores/auth'
import type { WarehouseOption } from '@/types/api'

const auth = useAuthStore()

const loading = ref(false)
const list = ref<SystemUser[]>([])
const total = ref(0)
const roleOptions = ref<SystemRole[]>([])
const warehouseOptions = ref<WarehouseOption[]>([])

const query = reactive<{
  username: string
  displayName: string
  roleId: number | ''
  status: UserStatus | ''
  page: number
  pageSize: number
}>({
  username: '',
  displayName: '',
  roleId: '',
  status: '',
  page: 1,
  pageSize: 10
})

const chips = computed<FilterChip[]>(() => {
  const out: FilterChip[] = []
  if (query.displayName.trim()) out.push({ key: 'displayName', label: `姓名：${query.displayName.trim()}` })
  if (query.roleId !== '') {
    const r = roleOptions.value.find((i) => i.id === query.roleId)
    out.push({ key: 'roleId', label: `角色：${r?.name ?? query.roleId}` })
  }
  if (query.status) {
    out.push({ key: 'status', label: `状态：${query.status === 'ACTIVE' ? '启用' : '禁用'}` })
  }
  return out
})

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增用户',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.SYSTEM_USER_ADD,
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

function isProtectedUser(row: SystemUser) {
  return Boolean(row.isBuiltin) || row.username === SUPER_ADMIN_ROLE || auth.user?.id === row.id
}

function userWarehouseNames(row: SystemUser): string[] {
  if (row.warehouses?.length) return row.warehouses.map((w) => w.name)
  if (row.warehouseIds?.length) {
    return row.warehouseIds.map((id) => warehouseOptions.value.find((w) => w.id === id)?.name ?? `#${id}`)
  }
  return []
}

function userWarehouseIds(row: SystemUser): number[] {
  if (row.warehouseIds?.length) return [...row.warehouseIds]
  if (row.warehouses?.length) return row.warehouses.map((w) => w.id)
  return []
}

async function loadOptions() {
  const [rolesRes, whRes] = await Promise.all([
    listRoles({ page: 1, pageSize: 200 }).catch(() => ({ list: [] as SystemRole[] })),
    listWarehouseOptions().catch(() => [] as WarehouseOption[])
  ])
  roleOptions.value = rolesRes.list ?? []
  warehouseOptions.value = whRes ?? []
}

async function load() {
  loading.value = true
  try {
    const res = await listUsers({
      username: query.username,
      displayName: query.displayName,
      roleId: query.roleId,
      status: query.status,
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
  query.username = ''
  query.displayName = ''
  query.roleId = ''
  query.status = ''
  query.page = 1
  load()
}

function removeChip(key: string) {
  if (key === 'displayName') query.displayName = ''
  if (key === 'roleId') query.roleId = ''
  if (key === 'status') query.status = ''
  reload()
}

// --- Create User ---
const createOpen = ref(false)
const createSaving = ref(false)
const createFormRef = ref<FormInstance>()
const createForm = reactive<{
  username: string
  password: string
  displayName: string
  status: UserStatus
  roleId: number | undefined
  warehouseIds: number[]
}>({
  username: '',
  password: '',
  displayName: '',
  status: 'ACTIVE',
  roleId: undefined,
  warehouseIds: []
})

const createRules: FormRules = {
  username: [
    { required: true, message: '请输入登录用户名', trigger: 'blur' },
    { min: 2, max: 50, message: '用户名长度需为 2~50 个字符', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    { validator: strongPasswordValidator, trigger: 'blur' }
  ],
  displayName: [
    { required: true, message: '请输入姓名', trigger: 'blur' },
    { max: 50, message: '姓名不能超过 50 个字符', trigger: 'blur' }
  ],
  roleId: [{ required: true, message: '请选择角色', trigger: 'change' }]
}

function openCreate() {
  createForm.username = ''
  createForm.password = ''
  createForm.displayName = ''
  createForm.status = 'ACTIVE'
  createForm.roleId = roleOptions.value[0]?.id
  createForm.warehouseIds = []
  createOpen.value = true
}

async function submitCreate() {
  const valid = await createFormRef.value?.validate().catch(() => false)
  if (!valid || !createForm.roleId) return
  createSaving.value = true
  try {
    await createUser({
      username: createForm.username.trim(),
      password: createForm.password,
      displayName: createForm.displayName.trim(),
      status: createForm.status,
      roleId: createForm.roleId,
      warehouseIds: createForm.warehouseIds
    })
    ElMessage.success('用户创建成功')
    createOpen.value = false
    load()
  } finally {
    createSaving.value = false
  }
}

// --- Edit User ---
const editOpen = ref(false)
const editSaving = ref(false)
const editFormRef = ref<FormInstance>()
const editUserId = ref<number | null>(null)
const editForm = reactive<{ username: string; displayName: string; status: UserStatus }>({
  username: '',
  displayName: '',
  status: 'ACTIVE'
})

const editRules: FormRules = {
  displayName: [
    { required: true, message: '请输入姓名', trigger: 'blur' },
    { max: 50, message: '姓名不能超过 50 个字符', trigger: 'blur' }
  ]
}

function openEdit(row: SystemUser) {
  editUserId.value = row.id
  editForm.username = row.username
  editForm.displayName = row.displayName
  editForm.status = row.status
  editOpen.value = true
}

async function submitEdit() {
  const valid = await editFormRef.value?.validate().catch(() => false)
  if (!valid || editUserId.value === null) return
  editSaving.value = true
  try {
    await updateUser(editUserId.value, {
      displayName: editForm.displayName.trim(),
      status: editForm.status
    })
    ElMessage.success('用户信息已更新')
    editOpen.value = false
    load()
  } finally {
    editSaving.value = false
  }
}

// --- Assign Role & Warehouses ---
const assignOpen = ref(false)
const assignSaving = ref(false)
const assignFormRef = ref<FormInstance>()
const assignTarget = ref<SystemUser | null>(null)
const assignForm = reactive<{ roleId: number | undefined; warehouseIds: number[] }>({
  roleId: undefined,
  warehouseIds: []
})

const assignRules: FormRules = {
  roleId: [{ required: true, message: '请选择角色', trigger: 'change' }]
}

const assignSelectedRoleIsAdmin = computed(() => {
  const r = roleOptions.value.find((i) => i.id === assignForm.roleId)
  return r?.code === SUPER_ADMIN_ROLE
})

function openAssign(row: SystemUser) {
  assignTarget.value = row
  assignForm.roleId = row.roleId ?? roleOptions.value.find((r) => r.code === row.roleCode)?.id
  assignForm.warehouseIds = userWarehouseIds(row)
  assignOpen.value = true
}

async function submitAssign() {
  const valid = await assignFormRef.value?.validate().catch(() => false)
  if (!valid || !assignTarget.value || !assignForm.roleId) return
  assignSaving.value = true
  try {
    await assignUser(assignTarget.value.id, {
      roleId: assignForm.roleId,
      warehouseIds: assignForm.warehouseIds
    })
    ElMessage.success('角色与仓库分配已保存')
    assignOpen.value = false
    load()
  } finally {
    assignSaving.value = false
  }
}

// --- Reset Password ---
const pwdOpen = ref(false)
const pwdSaving = ref(false)
const pwdFormRef = ref<FormInstance>()
const pwdTarget = ref<SystemUser | null>(null)
const pwdForm = reactive({ newPassword: '', confirmPassword: '' })

const pwdRules: FormRules = {
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { validator: strongPasswordValidator, trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再次输入新密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, callback) => {
        if (value !== pwdForm.newPassword) callback(new Error('两次输入的密码不一致'))
        else callback()
      },
      trigger: 'blur'
    }
  ]
}

function openResetPwd(row: SystemUser) {
  pwdTarget.value = row
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  pwdOpen.value = true
}

async function submitResetPwd() {
  const valid = await pwdFormRef.value?.validate().catch(() => false)
  if (!valid || !pwdTarget.value) return
  pwdSaving.value = true
  try {
    await resetUserPassword(pwdTarget.value.id, pwdForm.newPassword)
    ElMessage.success(`已重置用户「${pwdTarget.value.displayName}」的登录密码`)
    pwdOpen.value = false
  } finally {
    pwdSaving.value = false
  }
}

// --- Disable 2FA ---
async function handleDisable2fa(row: SystemUser) {
  try {
    await ElMessageBox.confirm(
      `确定要强制取消用户「${row.displayName}（${row.username}）」的两步验证（2FA）吗？取消后该用户仅凭密码即可登录。`,
      '取消两步验证',
      { type: 'warning', confirmButtonText: '确认取消 2FA', cancelButtonText: '返回' }
    )
  } catch {
    return
  }
  await disableUser2fa(row.id)
  ElMessage.success('已取消该用户的两步验证')
  load()
}

// --- Delete User ---
async function handleDelete(row: SystemUser) {
  if (isProtectedUser(row)) {
    ElMessage.warning('内置超级管理员账号及当前登录账号不可删除')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定要删除用户「${row.displayName}（${row.username}）」吗？删除后不可恢复。`,
      '删除用户',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteUser(row.id)
    ElMessage.success('用户已删除')
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    load()
  } catch {
    // request.ts notifies server error
  }
}

onMounted(async () => {
  await loadOptions()
  await load()
})
</script>

<template>
  <div class="page-wrap">
    <header class="page-head">
      <div class="page-head-main">
        <span class="page-eyebrow">RBAC · USERS</span>
        <h1 class="page-title">用户管理</h1>
        <p class="page-sub">管理登录账号、角色与可访问仓库；非超级管理员只能看到被分配仓库的数据。</p>
      </div>
      <MobileBottomActionBar :actions="bottomActions" :primary-count="2" />
    </header>

    <section class="panel erp-card">
      <MobileFilterBar
        v-model="query.username"
        placeholder="搜索登录用户名"
        :chips="chips"
        @search="reload"
        @confirm="reload"
        @reset="reset"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-field">
            <label v-if="mobile" class="filter-label">姓名</label>
            <el-input
              v-model="query.displayName"
              placeholder="姓名"
              clearable
              :style="mobile ? 'width: 100%' : 'width: 150px'"
              @keyup.enter="!mobile && reload()"
            />
          </div>
          <div class="filter-field">
            <label v-if="mobile" class="filter-label">角色</label>
            <el-select
              v-model="query.roleId"
              placeholder="全部角色"
              clearable
              :style="mobile ? 'width: 100%' : 'width: 160px'"
              @change="!mobile && reload()"
            >
              <el-option v-for="r in roleOptions" :key="r.id" :label="`${r.name} (${r.code})`" :value="r.id" />
            </el-select>
          </div>
          <div class="filter-field">
            <label v-if="mobile" class="filter-label">状态</label>
            <el-select
              v-model="query.status"
              placeholder="全部状态"
              clearable
              :style="mobile ? 'width: 100%' : 'width: 130px'"
              @change="!mobile && reload()"
            >
              <el-option label="启用" value="ACTIVE" />
              <el-option label="禁用" value="DISABLED" />
            </el-select>
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        :data="list"
        :loading="loading"
        :total="total"
        empty-text="暂无用户记录"
        @change="load"
      >
        <template #table="{ data }">
          <el-table :data="data" style="width: 100%" row-key="id">
            <el-table-column label="用户" min-width="170">
              <template #default="{ row }">
                <div class="user-cell">
                  <div class="user-name">
                    {{ row.displayName }}
                    <el-tag v-if="auth.user?.id === row.id" size="small" type="primary" effect="plain">当前</el-tag>
                  </div>
                  <div class="user-code">{{ row.username }}</div>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="角色" min-width="150">
              <template #default="{ row }">
                <div class="user-cell">
                  <div class="user-name">{{ row.roleName || '未分配' }}</div>
                  <div class="user-code">{{ row.roleCode || '—' }}</div>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="可访问仓库" min-width="180">
              <template #default="{ row }">
                <div v-if="row.roleCode === SUPER_ADMIN_ROLE" class="wh-tags">
                  <el-tag size="small" type="primary" effect="light">全部仓库（超管）</el-tag>
                </div>
                <div v-else-if="userWarehouseNames(row).length" class="wh-tags">
                  <el-tag v-for="w in userWarehouseNames(row)" :key="w" size="small" effect="plain">{{ w }}</el-tag>
                </div>
                <span v-else class="text-muted">未分配</span>
              </template>
            </el-table-column>

            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'danger'" effect="light" round>
                  {{ row.status === 'ACTIVE' ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column label="两步验证" width="106">
              <template #default="{ row }">
                <el-tag :type="row.twoFactorEnabled ? 'success' : 'info'" effect="plain" round>
                  {{ row.twoFactorEnabled ? '已开启' : '未开启' }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column label="创建时间" width="166">
              <template #default="{ row }">
                <span class="text-muted">{{ row.createdAt || '—' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="操作" width="280" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button v-permission="PERMISSIONS.SYSTEM_USER_EDIT" link type="primary" @click="openEdit(row)">
                    编辑
                  </el-button>
                  <el-button v-permission="PERMISSIONS.SYSTEM_USER_ASSIGN" link type="primary" @click="openAssign(row)">
                    分配
                  </el-button>
                  <el-button
                    v-permission="PERMISSIONS.SYSTEM_USER_RESET_PASSWORD"
                    link
                    type="warning"
                    @click="openResetPwd(row)"
                  >
                    重置密码
                  </el-button>
                  <el-button
                    v-if="row.twoFactorEnabled"
                    v-permission="PERMISSIONS.SYSTEM_USER_2FA"
                    link
                    type="warning"
                    @click="handleDisable2fa(row)"
                  >
                    取消 2FA
                  </el-button>
                  <el-button
                    v-permission="PERMISSIONS.SYSTEM_USER_REMOVE"
                    link
                    type="danger"
                    :disabled="isProtectedUser(row)"
                    @click="handleDelete(row)"
                  >
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div class="user-cell">
              <div class="user-name">
                {{ row.displayName }}
                <el-tag v-if="auth.user?.id === row.id" size="small" type="primary" effect="plain">当前</el-tag>
              </div>
              <div class="user-code">{{ row.username }}</div>
            </div>
            <div class="m-badges">
              <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'danger'" effect="light" round>
                {{ row.status === 'ACTIVE' ? '启用' : '禁用' }}
              </el-tag>
              <el-tag :type="row.twoFactorEnabled ? 'success' : 'info'" effect="plain" round>
                <ShieldCheck v-if="row.twoFactorEnabled" :size="12" style="margin-right: 2px; vertical-align: -1px" />
                {{ row.twoFactorEnabled ? '2FA 已开' : '2FA 未开' }}
              </el-tag>
            </div>
          </div>

          <div class="m-card-grid">
            <div class="m-kv">
              <span>角色</span>
              <strong>{{ row.roleName || '未分配' }} ({{ row.roleCode || '—' }})</strong>
            </div>
            <div class="m-kv">
              <span>创建时间</span>
              <strong>{{ row.createdAt || '—' }}</strong>
            </div>
            <div class="m-kv m-kv--full">
              <span>可访问仓库</span>
              <div v-if="row.roleCode === SUPER_ADMIN_ROLE" class="wh-tags">
                <el-tag size="small" type="primary" effect="light">全部仓库（超管）</el-tag>
              </div>
              <div v-else-if="userWarehouseNames(row).length" class="wh-tags">
                <el-tag v-for="w in userWarehouseNames(row)" :key="w" size="small" effect="plain">{{ w }}</el-tag>
              </div>
              <strong v-else class="text-muted">未分配</strong>
            </div>
          </div>

          <div class="m-card-actions">
            <button v-permission="PERMISSIONS.SYSTEM_USER_EDIT" type="button" class="erp-btn" @click="openEdit(row)">
              <Pencil :size="15" />编辑
            </button>
            <button v-permission="PERMISSIONS.SYSTEM_USER_ASSIGN" type="button" class="erp-btn" @click="openAssign(row)">
              <UserCog :size="15" />分配
            </button>
            <button
              v-permission="PERMISSIONS.SYSTEM_USER_RESET_PASSWORD"
              type="button"
              class="erp-btn"
              @click="openResetPwd(row)"
            >
              <KeyRound :size="15" />重置密码
            </button>
            <button
              v-if="row.twoFactorEnabled"
              v-permission="PERMISSIONS.SYSTEM_USER_2FA"
              type="button"
              class="erp-btn"
              @click="handleDisable2fa(row)"
            >
              <ShieldOff :size="15" />取消 2FA
            </button>
            <button
              v-permission="PERMISSIONS.SYSTEM_USER_REMOVE"
              type="button"
              class="erp-btn erp-btn--danger"
              :disabled="isProtectedUser(row)"
              @click="handleDelete(row)"
            >
              <Trash2 :size="15" />删除
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- Create User Dialog -->
    <ResponsiveDialog
      v-model="createOpen"
      title="新增用户"
      width="560px"
      confirm-text="保存"
      :loading="createSaving"
      @confirm="submitCreate"
    >
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-position="top">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="用户名" prop="username">
              <el-input v-model="createForm.username" maxlength="50" placeholder="登录用户名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="初始密码" prop="password">
              <el-input v-model="createForm.password" type="password" show-password :placeholder="STRONG_PASSWORD_HINT" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="姓名" prop="displayName">
              <el-input v-model="createForm.displayName" maxlength="50" placeholder="用户姓名" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="状态" prop="status">
              <el-radio-group v-model="createForm.status">
                <el-radio-button value="ACTIVE">启用</el-radio-button>
                <el-radio-button value="DISABLED">禁用</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="角色" prop="roleId">
          <el-select v-model="createForm.roleId" placeholder="请选择角色" style="width: 100%">
            <el-option v-for="r in roleOptions" :key="r.id" :label="`${r.name}（${r.code}）`" :value="r.id" />
          </el-select>
        </el-form-item>

        <el-form-item label="可访问仓库（多选）">
          <el-select
            v-model="createForm.warehouseIds"
            multiple
            collapse-tags
            collapse-tags-tooltip
            placeholder="请选择可访问仓库（超级管理员不受限）"
            style="width: 100%"
          >
            <el-option v-for="w in warehouseOptions" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- Edit User Dialog -->
    <ResponsiveDialog
      v-model="editOpen"
      title="编辑用户"
      width="480px"
      confirm-text="保存"
      :loading="editSaving"
      @confirm="submitEdit"
    >
      <el-form ref="editFormRef" :model="editForm" :rules="editRules" label-position="top">
        <el-form-item label="用户名">
          <el-input v-model="editForm.username" disabled />
        </el-form-item>
        <el-form-item label="姓名" prop="displayName">
          <el-input v-model="editForm.displayName" maxlength="50" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="editForm.status">
            <el-radio-button value="ACTIVE">启用</el-radio-button>
            <el-radio-button value="DISABLED">禁用</el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <div class="info-banner">角色与仓库权限请使用列表中的「分配」操作单独调整。</div>
    </ResponsiveDialog>

    <!-- Assign Role & Warehouses Dialog -->
    <ResponsiveDialog
      v-model="assignOpen"
      title="分配角色与仓库"
      width="500px"
      confirm-text="保存分配"
      :loading="assignSaving"
      @confirm="submitAssign"
    >
      <div v-if="assignTarget" class="target-card">
        <div class="target-name">{{ assignTarget.displayName }}</div>
        <div class="target-sub">用户名：{{ assignTarget.username }}</div>
      </div>

      <el-form ref="assignFormRef" :model="assignForm" :rules="assignRules" label-position="top">
        <el-form-item label="角色" prop="roleId">
          <el-select v-model="assignForm.roleId" placeholder="请选择角色" style="width: 100%">
            <el-option v-for="r in roleOptions" :key="r.id" :label="`${r.name}（${r.code}）`" :value="r.id" />
          </el-select>
        </el-form-item>

        <el-form-item label="可访问仓库">
          <el-select
            v-model="assignForm.warehouseIds"
            multiple
            placeholder="请选择可访问仓库"
            style="width: 100%"
          >
            <el-option v-for="w in warehouseOptions" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
          <span v-if="assignSelectedRoleIsAdmin" class="field-hint">
            超级管理员（admin）默认拥有全部仓库数据访问范围，不受仓库分配限制。
          </span>
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- Reset Password Dialog -->
    <ResponsiveDialog
      v-model="pwdOpen"
      title="重置登录密码"
      width="460px"
      confirm-text="确认重置"
      :loading="pwdSaving"
      @confirm="submitResetPwd"
    >
      <div v-if="pwdTarget" class="target-card">
        <div class="target-name">{{ pwdTarget.displayName }}</div>
        <div class="target-sub">用户名：{{ pwdTarget.username }}</div>
      </div>

      <el-form ref="pwdFormRef" :model="pwdForm" :rules="pwdRules" label-position="top">
        <el-form-item label="新密码" prop="newPassword">
          <el-input v-model="pwdForm.newPassword" type="password" show-password :placeholder="STRONG_PASSWORD_HINT" />
        </el-form-item>
        <el-form-item label="确认新密码" prop="confirmPassword">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password placeholder="请再次输入新密码" />
        </el-form-item>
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
.filter-field { display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.user-cell { display: flex; flex-direction: column; gap: 2px; }
.user-name { font-weight: 600; color: var(--erp-text); display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.user-code { font-size: 12px; color: var(--erp-text-3); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.wh-tags { display: flex; flex-wrap: wrap; gap: 4px; }
.text-muted { color: var(--erp-text-3); font-weight: 400; }
.row-actions { display: flex; align-items: center; flex-wrap: wrap; gap: 4px; }

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; }
.m-badges { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; }
.m-card-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--erp-border); }
.m-kv { display: flex; flex-direction: column; gap: 3px; font-size: 12px; color: var(--erp-text-3); }
.m-kv--full { grid-column: 1 / -1; }
.m-kv strong { font-size: 13px; font-weight: 600; color: var(--erp-text); }
.m-card-actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--erp-border); }
.m-card-actions .erp-btn { flex: 1; min-width: 96px; }

.target-card {
  padding: 12px 14px; border-radius: 10px; background: var(--erp-surface-2); margin-bottom: 16px;
}
.target-name { font-weight: 600; color: var(--erp-text); }
.target-sub { font-size: 12px; color: var(--erp-text-3); margin-top: 2px; }
.info-banner {
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2);
  color: var(--erp-text-2); font-size: 12px;
}
.field-hint { display: block; margin-top: 6px; font-size: 12px; color: var(--erp-text-3); line-height: 1.4; }

@media (max-width: 767px) {
  .panel { padding: 14px; }
}
</style>
