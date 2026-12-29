<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChevronRight, GripVertical, PanelLeftClose, PanelLeftOpen, RotateCcw } from 'lucide-vue-next'
import { SIDEBAR_DEFAULT, SIDEBAR_MAX, SIDEBAR_MIN, useSidebarStore } from '@/stores/sidebar'
import { useSiteStore } from '@/stores/site'
import { useBreakpoint } from '@/composables/useBreakpoint'
import { containsPath, type NavItem } from '@/router/menu'
import MenuIcon from './MenuIcon.vue'
import BrandLogo from './BrandLogo.vue'
import UserMenu from './UserMenu.vue'

const sidebar = useSidebarStore()
const site = useSiteStore()
const route = useRoute()
const router = useRouter()
const { clickOnly } = useBreakpoint()

const aside = ref<HTMLElement>()
const scroller = ref<HTMLElement>()
const list = ref<HTMLElement>()
const expanded = ref<string | null>(null)
const expandedSub = ref<string | null>(null)
const announce = ref('')

/* ---------- 拖拽排序状态 ---------- */
const dragOrder = ref<NavItem[] | null>(null)
const items = computed(() => dragOrder.value ?? sidebar.items)

const isActive = (item: NavItem) => !!item.path && route.path === item.path
const hasActiveDescendant = (item: NavItem) => item.children.some((c) => containsPath(c, route.path))
const groupOf = (path: string) => sidebar.items.find((g) => containsPath(g, path))
const subGroupOf = (group: NavItem | undefined, path: string) =>
  group?.children.find((c) => c.children.length > 0 && containsPath(c, path))

function syncExpandedForPath(path: string) {
  if (sidebar.collapsed) return
  const g = groupOf(path)
  if (g) {
    expanded.value = g.key
    const sub = subGroupOf(g, path)
    expandedSub.value = sub ? sub.key : null
  } else if (!expanded.value && sidebar.items.length) {
    expanded.value = sidebar.items[0].key
  }
}

/* ---------- (1) 滑动式选中指示器 ---------- */
const indicator = ref({ top: 0, height: 0, visible: false, ready: false })
let trackUntil = 0
let rafId = 0

function offsetWithin(el: HTMLElement, root: HTMLElement) {
  let top = 0
  let node: HTMLElement | null = el
  while (node && node !== root) {
    top += node.offsetTop
    node = node.offsetParent as HTMLElement | null
  }
  return top
}

function measureIndicator() {
  const root = list.value
  if (!root) return
  const target = root.querySelector<HTMLElement>('[data-indicator-target="true"]')
  if (!target) {
    indicator.value.visible = false
    return
  }
  indicator.value.top = offsetWithin(target, root)
  indicator.value.height = target.offsetHeight
  indicator.value.visible = true
  if (!indicator.value.ready) requestAnimationFrame(() => (indicator.value.ready = true))
}

function trackIndicator(ms = 420) {
  trackUntil = Math.max(trackUntil, performance.now() + ms)
  if (rafId) return
  const step = () => {
    measureIndicator()
    if (performance.now() < trackUntil) rafId = requestAnimationFrame(step)
    else rafId = 0
  }
  rafId = requestAnimationFrame(step)
}

function isTopTarget(item: NavItem) {
  if (isActive(item)) return true
  return hasActiveDescendant(item) && (sidebar.collapsed || expanded.value !== item.key)
}

function isLevel2Target(group: NavItem, child: NavItem) {
  if (sidebar.collapsed || expanded.value !== group.key) return false
  if (isActive(child)) return true
  return child.children.length > 0 && hasActiveDescendant(child) && expandedSub.value !== child.key
}

function isLevel3Target(group: NavItem, sub: NavItem, leaf: NavItem) {
  return !sidebar.collapsed && expanded.value === group.key && expandedSub.value === sub.key && isActive(leaf)
}

/* ---------- (3) 手风琴 ---------- */
function toggleGroup(item: NavItem) {
  const opening = expanded.value !== item.key
  expanded.value = opening ? item.key : null
  if (opening) {
    const activeSub = subGroupOf(item, route.path)
    expandedSub.value = activeSub ? activeSub.key : null
  }
}

function toggleSubGroup(sub: NavItem) {
  expandedSub.value = expandedSub.value === sub.key ? null : sub.key
}

function navigate(item: NavItem) {
  closeFlyout()
  if (item.path && item.path !== route.path) router.push(item.path)
}

function onTopClick(item: NavItem, e: MouseEvent) {
  if (suppressClick) {
    suppressClick = false
    return
  }
  if (item.children.length) {
    if (sidebar.collapsed) openFlyout(item, e.currentTarget as HTMLElement, true)
    else toggleGroup(item)
  } else navigate(item)
}

function onLevel2Click(child: NavItem) {
  if (child.children.length) toggleSubGroup(child)
  else navigate(child)
}

/* ---------- (4) Flyout（支持二级页面 + 三级子分组浮层） ---------- */
const flyout = ref<{ item: NavItem; top: number; left: number } | null>(null)
const flyoutEl = ref<HTMLElement>()
let flyoutAnchor: HTMLElement | null = null
let flyoutTimer: ReturnType<typeof setTimeout> | undefined

function clearFlyoutTimer() {
  if (flyoutTimer) clearTimeout(flyoutTimer)
  flyoutTimer = undefined
}

function countFlyoutRows(item: NavItem): number {
  return item.children.reduce((acc, c) => acc + (c.children.length ? c.children.length + 1 : 1), 0)
}

async function openFlyout(item: NavItem, anchor: HTMLElement, focusFirst = false) {
  clearFlyoutTimer()
  flyoutAnchor = anchor
  const r = anchor.getBoundingClientRect()
  const asideRight = aside.value?.getBoundingClientRect().right ?? r.right
  const estimated = Math.min(window.innerHeight - 24, 48 + Math.max(1, countFlyoutRows(item)) * 36)
  const top = Math.max(8, Math.min(r.top - 4, window.innerHeight - estimated - 8))
  flyout.value = { item, top, left: asideRight + 8 }
  await nextTick()
  const h = flyoutEl.value?.offsetHeight ?? estimated
  if (flyout.value) flyout.value.top = Math.max(8, Math.min(r.top - 4, window.innerHeight - h - 8))
  if (focusFirst) flyoutEl.value?.querySelector<HTMLElement>('[role="menuitem"]')?.focus()
}

function closeFlyout(restoreFocus = false) {
  clearFlyoutTimer()
  if (!flyout.value) return
  flyout.value = null
  if (restoreFocus) flyoutAnchor?.focus()
  flyoutAnchor = null
}

function scheduleCloseFlyout() {
  clearFlyoutTimer()
  flyoutTimer = setTimeout(() => closeFlyout(), 180)
}

function onTopEnter(item: NavItem, e: PointerEvent) {
  if (!sidebar.collapsed || clickOnly.value || e.pointerType === 'touch' || drag.value) return
  openFlyout(item, e.currentTarget as HTMLElement)
}
function onTopLeave() {
  if (flyout.value) scheduleCloseFlyout()
}

function onFlyoutKey(e: KeyboardEvent) {
  const els = Array.from(flyoutEl.value?.querySelectorAll<HTMLElement>('[role="menuitem"]') ?? [])
  const i = els.indexOf(document.activeElement as HTMLElement)
  if (e.key === 'Escape' || e.key === 'ArrowLeft') { e.preventDefault(); e.stopPropagation(); closeFlyout(true) }
  else if (e.key === 'ArrowDown') { e.preventDefault(); els[(i + 1) % els.length]?.focus() }
  else if (e.key === 'ArrowUp') { e.preventDefault(); els[(i - 1 + els.length) % els.length]?.focus() }
  else if (e.key === 'Tab') closeFlyout()
}

function onDocPointer(e: PointerEvent) {
  if (!flyout.value) return
  const t = e.target as Node
  if (!flyoutEl.value?.contains(t) && !flyoutAnchor?.contains(t)) closeFlyout()
}
function onDocKey(e: KeyboardEvent) {
  if (e.key === 'Escape' && flyout.value) closeFlyout(true)
}

/* ---------- (5) 拖拽调宽 ---------- */
function startResize(e: PointerEvent) {
  if (sidebar.collapsed || e.button !== 0) return
  e.preventDefault()
  const handle = e.currentTarget as HTMLElement
  handle.setPointerCapture(e.pointerId)
  const startX = e.clientX
  const startW = sidebar.width
  sidebar.resizing = true
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  const move = (ev: PointerEvent) => sidebar.setWidth(startW + ev.clientX - startX)
  const up = () => {
    handle.removeEventListener('pointermove', move)
    handle.removeEventListener('pointerup', up)
    handle.removeEventListener('pointercancel', up)
    sidebar.resizing = false
    document.body.style.cursor = ''
    document.body.style.userSelect = ''
    sidebar.setWidth(sidebar.width, true)
    trackIndicator(100)
  }
  handle.addEventListener('pointermove', move)
  handle.addEventListener('pointerup', up)
  handle.addEventListener('pointercancel', up)
}
function onResizeKey(e: KeyboardEvent) {
  const step = e.shiftKey ? 40 : 10
  if (e.key === 'ArrowLeft') { e.preventDefault(); sidebar.setWidth(sidebar.width - step, true) }
  else if (e.key === 'ArrowRight') { e.preventDefault(); sidebar.setWidth(sidebar.width + step, true) }
  else if (e.key === 'Home') { e.preventDefault(); sidebar.setWidth(SIDEBAR_DEFAULT, true) }
}

/* ---------- (6) 拖拽排序（顶层三大类） ---------- */
const drag = ref<{ key: string; offset: number } | null>(null)
let suppressClick = false
const DRAG_THRESHOLD = 6

function nodeOf(key: string) {
  return list.value?.querySelector<HTMLElement>(`[data-top-key="${CSS.escape(key)}"]`) ?? null
}

function startDrag(item: NavItem, e: PointerEvent) {
  if (e.button !== 0 || e.pointerType === 'touch') return
  const startY = e.clientY
  const node = nodeOf(item.key)
  if (!node || !list.value) return
  const startTop = node.offsetTop
  let active = false

  const move = (ev: PointerEvent) => {
    const dy = ev.clientY - startY
    if (!active) {
      if (Math.abs(dy) < DRAG_THRESHOLD) return
      active = true
      closeFlyout()
      dragOrder.value = [...sidebar.items]
      document.body.style.userSelect = 'none'
      document.body.style.cursor = 'grabbing'
    }
    const order = dragOrder.value!
    const desiredTop = startTop + dy
    const height = node.offsetHeight
    const center = desiredTop + height / 2
    const from = order.findIndex((i) => i.key === item.key)
    let to = from
    for (let i = 0; i < order.length; i++) {
      if (i === from) continue
      const other = nodeOf(order[i].key)
      if (!other) continue
      const mid = other.offsetTop + other.offsetHeight / 2
      if (i < from && center < mid && to === from) to = i
      if (i > from && center > mid) to = i
    }
    if (to !== from) {
      const next = [...order]
      const [moved] = next.splice(from, 1)
      next.splice(to, 0, moved)
      dragOrder.value = next
      drag.value = { key: item.key, offset: desiredTop - node.offsetTop }
      nextTick(() => {
        if (drag.value) drag.value.offset = desiredTop - node.offsetTop
      })
    } else {
      drag.value = { key: item.key, offset: desiredTop - node.offsetTop }
    }
    trackIndicator(300)
  }

  const end = () => {
    window.removeEventListener('pointermove', move)
    window.removeEventListener('pointerup', end)
    window.removeEventListener('pointercancel', end)
    if (!active) return
    suppressClick = true
    setTimeout(() => (suppressClick = false), 0)
    const keys = dragOrder.value!.map((i) => i.key)
    drag.value = null
    sidebar.setOrder(keys)
    dragOrder.value = null
    document.body.style.userSelect = ''
    document.body.style.cursor = ''
    announce.value = `已调整「${item.title}」的位置`
    trackIndicator(350)
  }
  window.addEventListener('pointermove', move)
  window.addEventListener('pointerup', end)
  window.addEventListener('pointercancel', end)
}

function moveByKeyboard(item: NavItem, delta: number) {
  const keys = sidebar.items.map((i) => i.key)
  const from = keys.indexOf(item.key)
  const to = from + delta
  if (to < 0 || to >= keys.length) return
  keys.splice(to, 0, keys.splice(from, 1)[0])
  sidebar.setOrder(keys)
  announce.value = `「${item.title}」已移至第 ${to + 1} 位`
  nextTick(() => nodeOf(item.key)?.querySelector<HTMLElement>('[data-nav-item]')?.focus())
  trackIndicator(350)
}

/* ---------- 键盘导航 ---------- */
function visibleNavEls() {
  return Array.from(list.value?.querySelectorAll<HTMLElement>('[data-nav-item]') ?? []).filter((el) => el.tabIndex >= 0)
}

function onNavKey(item: NavItem, e: KeyboardEvent, isTop: boolean) {
  const els = visibleNavEls()
  const i = els.indexOf(e.currentTarget as HTMLElement)
  if (isTop && e.altKey && (e.key === 'ArrowUp' || e.key === 'ArrowDown')) {
    e.preventDefault()
    moveByKeyboard(item, e.key === 'ArrowUp' ? -1 : 1)
    return
  }
  switch (e.key) {
    case 'ArrowDown': e.preventDefault(); els[(i + 1) % els.length]?.focus(); break
    case 'ArrowUp': e.preventDefault(); els[(i - 1 + els.length) % els.length]?.focus(); break
    case 'Home': e.preventDefault(); els[0]?.focus(); break
    case 'End': e.preventDefault(); els[els.length - 1]?.focus(); break
    case 'ArrowRight':
      if (item.children.length) {
        e.preventDefault()
        if (isTop && sidebar.collapsed) openFlyout(item, e.currentTarget as HTMLElement, true)
        else if (isTop) {
          expanded.value = item.key
          nextTick(() => nodeOf(item.key)?.querySelector<HTMLElement>('.sb-child, .sb-sub-item')?.focus())
        } else {
          expandedSub.value = item.key
        }
      }
      break
    case 'ArrowLeft':
      e.preventDefault()
      if (!isTop) {
        if (expandedSub.value === item.key) expandedSub.value = null
        else {
          const parent = groupOf(item.path ?? '')
          if (parent) { expanded.value = null; nodeOf(parent.key)?.querySelector<HTMLElement>('[data-nav-item]')?.focus() }
        }
      } else if (expanded.value === item.key) expanded.value = null
      break
    case 'Escape':
      if (flyout.value) closeFlyout(true)
      else if (expandedSub.value) expandedSub.value = null
      else if (expanded.value) expanded.value = null
      break
  }
}

/* ---------- 生命周期与联动 ---------- */
watch(
  () => route.path,
  (path) => {
    syncExpandedForPath(path)
    nextTick(() => trackIndicator(360))
  },
  { immediate: true }
)
watch(
  () => sidebar.items,
  () => {
    syncExpandedForPath(route.path)
    nextTick(() => trackIndicator(320))
  }
)
watch([expanded, expandedSub, () => sidebar.collapsed], () => {
  closeFlyout()
  nextTick(() => trackIndicator(380))
})

let ro: ResizeObserver | undefined
onMounted(() => {
  document.addEventListener('pointerdown', onDocPointer)
  document.addEventListener('keydown', onDocKey)
  if (list.value) {
    ro = new ResizeObserver(() => measureIndicator())
    ro.observe(list.value)
  }
  nextTick(() => measureIndicator())
})
onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', onDocPointer)
  document.removeEventListener('keydown', onDocKey)
  clearFlyoutTimer()
  ro?.disconnect()
  if (rafId) cancelAnimationFrame(rafId)
})
</script>

<template>
  <aside
    ref="aside"
    class="sb"
    :class="{ 'is-collapsed': sidebar.collapsed, 'is-resizing': sidebar.resizing }"
    :style="{ width: sidebar.currentWidth + 'px' }"
    aria-label="主侧边栏"
  >
    <div class="sb-head">
      <BrandLogo :size="34" />
      <div class="sb-brand sb-fade">
        <div class="sb-name">{{ site.settings.siteShortName || site.settings.siteName }}</div>
        <div class="sb-sub">Smart ERP</div>
      </div>
    </div>

    <nav ref="scroller" class="sb-nav" role="navigation" aria-label="主导航">
      <div ref="list" class="sb-list">
        <div
          class="sb-indicator"
          :class="{ 'is-ready': indicator.ready, 'is-hidden': !indicator.visible }"
          :style="{ transform: `translateY(${indicator.top}px)`, height: indicator.height + 'px' }"
          aria-hidden="true"
        />
        <TransitionGroup tag="ul" name="sb-sort" class="sb-ul">
          <li
            v-for="item in items"
            :key="item.key"
            :data-top-key="item.key"
            class="sb-li"
            :class="{ 'is-dragged': drag?.key === item.key }"
            :style="drag?.key === item.key ? { transform: `translateY(${drag.offset}px)` } : undefined"
          >
            <button
              type="button"
              data-nav-item
              class="sb-item"
              :class="{ 'is-active': isTopTarget(item), 'is-parent-active': hasActiveDescendant(item) }"
              :data-indicator-target="isTopTarget(item) ? 'true' : undefined"
              :aria-current="isActive(item) ? 'page' : undefined"
              :aria-expanded="item.children.length ? (sidebar.collapsed ? flyout?.item.key === item.key : expanded === item.key) : undefined"
              :aria-haspopup="sidebar.collapsed && item.children.length ? 'menu' : undefined"
              :aria-controls="item.children.length && !sidebar.collapsed ? `sb-sub-${item.key}` : undefined"
              :aria-label="sidebar.collapsed ? item.title : undefined"
              aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown"
              @click="onTopClick(item, $event)"
              @pointerdown="startDrag(item, $event)"
              @pointerenter="onTopEnter(item, $event)"
              @pointerleave="onTopLeave"
              @keydown="onNavKey(item, $event, true)"
            >
              <span class="sb-icon"><MenuIcon :name="item.icon" /></span>
              <span class="sb-label sb-fade">{{ item.title }}</span>
              <GripVertical :size="14" class="sb-grip" aria-hidden="true" />
              <ChevronRight
                v-if="item.children.length"
                :size="15"
                class="sb-arrow sb-fade"
                :class="{ 'is-open': expanded === item.key }"
              />
            </button>

            <!-- 二级列表（直接页面 或 ERP 子分组） -->
            <div
              v-if="item.children.length"
              :id="`sb-sub-${item.key}`"
              class="sb-sub-wrap"
              :class="{ 'is-open': !sidebar.collapsed && expanded === item.key }"
            >
              <ul class="sb-sub-ul">
                <li v-for="child in item.children" :key="child.key">
                  <button
                    type="button"
                    data-nav-item
                    :class="[
                      'sb-item',
                      child.children.length ? 'sb-sub-item' : 'sb-child',
                      { 'is-active': isLevel2Target(item, child), 'is-parent-active': hasActiveDescendant(child) }
                    ]"
                    :data-indicator-target="isLevel2Target(item, child) ? 'true' : undefined"
                    :tabindex="!sidebar.collapsed && expanded === item.key ? 0 : -1"
                    :aria-current="isActive(child) ? 'page' : undefined"
                    :aria-expanded="child.children.length ? expandedSub === child.key : undefined"
                    @click="onLevel2Click(child)"
                    @keydown="onNavKey(child, $event, false)"
                  >
                    <span class="sb-icon"><MenuIcon :name="child.icon" :size="16" /></span>
                    <span
                      class="sb-label"
                      :style="isLevel2Target(item, child) ? { color: '#fff', fontWeight: '500' } : undefined"
                    >{{ child.title }}</span>
                    <ChevronRight
                      v-if="child.children.length"
                      :size="14"
                      class="sb-arrow"
                      :class="{ 'is-open': expandedSub === child.key }"
                    />
                  </button>

                  <!-- 三级列表（ERP 子分组下的业务页面） -->
                  <div
                    v-if="child.children.length"
                    class="sb-sub-wrap"
                    :class="{ 'is-open': !sidebar.collapsed && expanded === item.key && expandedSub === child.key }"
                  >
                    <ul class="sb-sub-ul">
                      <li v-for="leaf in child.children" :key="leaf.key">
                        <button
                          type="button"
                          data-nav-item
                          class="sb-item sb-leaf"
                          :class="{ 'is-active': isActive(leaf) }"
                          :data-indicator-target="isLevel3Target(item, child, leaf) ? 'true' : undefined"
                          :tabindex="!sidebar.collapsed && expanded === item.key && expandedSub === child.key ? 0 : -1"
                          :aria-current="isActive(leaf) ? 'page' : undefined"
                          @click="navigate(leaf)"
                          @keydown="onNavKey(leaf, $event, false)"
                        >
                          <span class="sb-icon"><MenuIcon :name="leaf.icon" :size="15" /></span>
                          <span class="sb-label">{{ leaf.title }}</span>
                        </button>
                      </li>
                    </ul>
                  </div>
                </li>
              </ul>
            </div>
          </li>
        </TransitionGroup>
      </div>
    </nav>

    <div class="sb-foot">
      <button
        v-if="sidebar.hasCustomOrder && !sidebar.collapsed"
        type="button"
        class="sb-reset"
        @click="sidebar.resetOrder()"
      >
        <RotateCcw :size="14" />
        <span>恢复默认排序</span>
      </button>
      <UserMenu :collapsed="sidebar.collapsed" />
      <button type="button" class="sb-collapse" :aria-expanded="!sidebar.collapsed" :aria-label="sidebar.collapsed ? '展开侧边栏' : '收起侧边栏'" @click="sidebar.toggleCollapsed()">
        <PanelLeftOpen v-if="sidebar.collapsed" :size="18" />
        <PanelLeftClose v-else :size="18" />
        <span class="sb-label sb-fade">收起侧边栏</span>
      </button>
    </div>

    <div
      v-if="!sidebar.collapsed"
      class="sb-resizer"
      role="separator"
      aria-orientation="vertical"
      aria-label="调整侧边栏宽度"
      :aria-valuemin="SIDEBAR_MIN"
      :aria-valuemax="SIDEBAR_MAX"
      :aria-valuenow="sidebar.width"
      tabindex="0"
      @pointerdown="startResize"
      @dblclick="sidebar.setWidth(SIDEBAR_DEFAULT, true)"
      @keydown="onResizeKey"
    />

    <span class="sr-only" aria-live="polite">{{ announce }}</span>

    <Teleport to="body">
      <Transition name="sb-fly">
        <div
          v-if="flyout"
          ref="flyoutEl"
          class="sb-flyout"
          :role="flyout.item.children.length ? 'menu' : 'tooltip'"
          :aria-label="flyout.item.title"
          :style="{ top: flyout.top + 'px', left: flyout.left + 'px' }"
          @pointerenter="clearFlyoutTimer"
          @pointerleave="scheduleCloseFlyout"
          @keydown="onFlyoutKey"
        >
          <div class="sb-flyout-title">{{ flyout.item.title }}</div>
          <template v-for="child in flyout.item.children" :key="child.key">
            <div v-if="child.children.length" class="sb-flyout-section">
              <div class="sb-flyout-sub">{{ child.title }}</div>
              <button
                v-for="leaf in child.children"
                :key="leaf.key"
                type="button"
                role="menuitem"
                class="sb-flyout-item"
                :class="{ 'is-active': isActive(leaf) }"
                :aria-current="isActive(leaf) ? 'page' : undefined"
                @click="navigate(leaf)"
              >
                <MenuIcon :name="leaf.icon" :size="15" />
                <span>{{ leaf.title }}</span>
              </button>
            </div>
            <button
              v-else
              type="button"
              role="menuitem"
              class="sb-flyout-item"
              :class="{ 'is-active': isActive(child) }"
              :aria-current="isActive(child) ? 'page' : undefined"
              @click="navigate(child)"
            >
              <MenuIcon :name="child.icon" :size="16" />
              <span>{{ child.title }}</span>
            </button>
          </template>
        </div>
      </Transition>
    </Teleport>
  </aside>
</template>

<style scoped>
.sb {
  position: relative; flex-shrink: 0; height: 100%; display: flex; flex-direction: column;
  background: linear-gradient(180deg, #0f172a 0%, #111827 100%);
  border-right: 1px solid rgba(148, 163, 184, .12);
  color: #cbd5e1; z-index: 50;
  transition: width .32s var(--erp-ease);
}
.sb.is-resizing { transition: none; }
.sb.is-dragging { cursor: grabbing; }

.sb-brand { display: flex; align-items: center; gap: 12px; height: 64px; padding: 0 18px; flex-shrink: 0; overflow: hidden; }
.sb-brand-text { display: flex; flex-direction: column; min-width: 0; }
.sb-brand-name { font-size: 15px; font-weight: 700; color: #f8fafc; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; letter-spacing: .01em; }
.sb-brand-sub { font-size: 11px; color: #64748b; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

.sb-fade { opacity: 1; transform: translateX(0); transition: opacity .22s ease .06s, transform .28s var(--erp-ease) .04s; }
.is-collapsed .sb-fade { opacity: 0; transform: translateX(-6px); transition-delay: 0s; pointer-events: none; }

.sb-section { display: flex; align-items: center; justify-content: space-between; height: 28px; padding: 0 20px; font-size: 11px; font-weight: 600; letter-spacing: .08em; color: #64748b; white-space: nowrap; overflow: hidden; flex-shrink: 0; }
.sb-reset { display: inline-flex; align-items: center; gap: 4px; border: 0; background: transparent; color: #a5b4fc; font-size: 11px; cursor: pointer; letter-spacing: 0; padding: 2px 4px; border-radius: 6px; }
.sb-reset:hover { background: rgba(99, 102, 241, .15); }

.sb-nav { flex: 1; min-height: 0; overflow-y: auto; overflow-x: hidden; padding: 4px 10px 12px; }
.sb-list { position: relative; }
.sb-ul, .sb-sub-inner { list-style: none; margin: 0; padding: 0; }
.sb-li { position: relative; margin-bottom: 2px; }
.sb-li.is-dragged { z-index: 3; transition: none !important; border-radius: 10px; background: #1e293b; box-shadow: 0 10px 28px rgba(0, 0, 0, .45), 0 0 0 1px rgba(129, 140, 248, .5); }
.sb-sort-move { transition: transform .28s var(--erp-ease); }

.sb-indicator {
  position: absolute; left: 0; right: 0; top: 0; z-index: 0; border-radius: 10px; pointer-events: none;
  background: linear-gradient(90deg, rgba(99, 102, 241, .32), rgba(124, 58, 237, .16));
  box-shadow: inset 0 0 0 1px rgba(129, 140, 248, .22);
  will-change: transform;
}
.sb-indicator::before {
  content: ''; position: absolute; left: 0; top: 9px; bottom: 9px; width: 3px; border-radius: 0 3px 3px 0;
  background: linear-gradient(180deg, #818cf8, #a78bfa); box-shadow: 0 0 10px 1px rgba(129, 140, 248, .85);
}
.sb-indicator.is-ready { transition: transform .38s cubic-bezier(.22, 1, .36, 1), height .3s var(--erp-ease), opacity .2s; }
.sb-indicator.is-hidden { opacity: 0; }
.is-dragging .sb-indicator { transition: none; opacity: .35; }

.sb-item {
  position: relative; z-index: 1; width: 100%; height: 40px; display: flex; align-items: center; gap: 12px;
  padding: 0 12px 0 15px; border: 0; border-radius: 10px; background: transparent; color: #a3b1c6;
  font-size: 14px; font-weight: 500; cursor: pointer; text-align: left; white-space: nowrap; overflow: hidden;
  transition: color .18s, background-color .18s;
}
.sb-item:hover { color: #f1f5f9; background: rgba(148, 163, 184, .08); }
.sb-item.is-active { color: #fff; background: transparent; }
.sb-item.is-active .sb-icon { color: #a5b4fc; }
.sb-item.is-parent-active { color: #e0e7ff; }
.sb-item:focus-visible { outline: 2px solid #818cf8; outline-offset: -2px; }
.sb-icon { flex: 0 0 18px; display: inline-flex; align-items: center; justify-content: center; transition: color .18s; }
.sb-label { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; }
.sb-grip { flex-shrink: 0; color: #64748b; opacity: 0; transition: opacity .15s; }
.sb-item:hover .sb-grip { opacity: .8; }
.sb-arrow { flex-shrink: 0; color: #64748b; transition: transform .3s var(--erp-ease), opacity .2s; }
.sb-arrow.is-open { transform: rotate(90deg); color: #a5b4fc; }
.is-collapsed .sb-grip, .is-collapsed .sb-arrow { opacity: 0; }

.sb-sub { display: grid; grid-template-rows: 0fr; transition: grid-template-rows .34s var(--erp-ease); }
.sb-sub.is-open { grid-template-rows: 1fr; }
.sb-sub-inner { min-height: 0; overflow: hidden; }
.sb-sub-li { opacity: 0; transform: translateY(-6px); transition: opacity .2s ease, transform .28s var(--erp-ease); }
.sb-sub-li:first-child { padding-top: 2px; }
.sb-sub.is-open .sb-sub-li { opacity: 1; transform: none; transition-delay: calc(var(--i) * 35ms + 40ms); }
.sb-child { height: 36px; padding-left: 21px; gap: 18px; font-size: 13.5px; font-weight: 400; }
.sb-child-dot { flex: 0 0 6px; height: 6px; border-radius: 50%; background: #475569; transition: background-color .2s, box-shadow .2s; }
.sb-child.is-active .sb-child-dot { background: #a5b4fc; box-shadow: 0 0 8px rgba(165, 180, 252, .9); }

.sb-footer { flex-shrink: 0; padding: 8px 10px 12px; border-top: 1px solid rgba(148, 163, 184, .1); display: flex; flex-direction: column; gap: 4px; overflow: hidden; }
.sb-collapse { display: flex; align-items: center; gap: 12px; height: 38px; padding: 0 15px; border: 0; border-radius: 10px; background: transparent; color: #94a3b8; font-size: 13px; cursor: pointer; white-space: nowrap; overflow: hidden; text-align: left; }
.sb-collapse svg { flex-shrink: 0; }
.sb-collapse:hover { background: rgba(148, 163, 184, .08); color: #f1f5f9; }

.sb-resizer { position: absolute; top: 0; right: -4px; width: 8px; height: 100%; cursor: col-resize; z-index: 5; touch-action: none; }
.sb-resizer::after { content: ''; position: absolute; top: 0; bottom: 0; left: 3px; width: 2px; background: linear-gradient(180deg, #6366f1, #7c3aed); opacity: 0; transition: opacity .15s; box-shadow: 0 0 10px rgba(99, 102, 241, .8); }
.sb-resizer:hover::after, .sb-resizer:focus-visible::after, .is-resizing .sb-resizer::after { opacity: 1; }
.sb-resizer:focus-visible { outline: none; }

.sb-flyout {
  position: fixed; z-index: 1400; min-width: 180px; max-width: 260px; max-height: calc(100vh - 16px); overflow-y: auto;
  padding: 6px; border-radius: 12px; background: #111827; border: 1px solid rgba(148, 163, 184, .16);
  box-shadow: 0 18px 44px rgba(2, 6, 23, .45); color: #cbd5e1;
}
.sb-flyout-title { padding: 6px 10px; font-size: 12px; font-weight: 600; color: #94a3b8; white-space: nowrap; }
.sb-flyout[role='tooltip'] { min-width: 0; padding: 2px 4px; pointer-events: none; }
.sb-flyout[role='tooltip'] .sb-flyout-title { color: #f1f5f9; }
.sb-flyout-item { width: 100%; display: flex; align-items: center; gap: 10px; height: 36px; padding: 0 10px; border: 0; border-radius: 8px; background: transparent; color: #cbd5e1; font-size: 13.5px; cursor: pointer; text-align: left; }
.sb-flyout-item:hover, .sb-flyout-item:focus-visible { background: rgba(148, 163, 184, .1); color: #fff; outline: none; }
.sb-flyout-item.is-active { background: linear-gradient(90deg, rgba(99, 102, 241, .35), rgba(124, 58, 237, .18)); color: #fff; }
.sb-fly-enter-active, .sb-fly-leave-active { transition: opacity .16s ease, transform .2s var(--erp-ease); }
.sb-fly-leave-active { pointer-events: none; }
.sb-fly-enter-from, .sb-fly-leave-to { opacity: 0; transform: translateX(-6px); }

.sb-sub-item { padding-left: 24px; font-size: 13.5px; height: 38px; color: #cbd5e1; }
.sb-sub-item .sb-icon { width: 20px; }
.sb-leaf { padding-left: 42px; height: 35px; font-size: 13px; color: #94a3b8; }
.sb-leaf:hover { color: #f1f5f9; }
.sb-leaf.is-active { color: #fff; font-weight: 500; }
.sb-flyout-section { margin-top: 6px; padding-top: 6px; border-top: 1px solid rgba(148, 163, 184, .12); }
.sb-flyout-section:first-of-type { margin-top: 2px; padding-top: 2px; border-top: 0; }
.sb-flyout-sub { padding: 4px 10px 2px; font-size: 11px; font-weight: 600; color: #64748b; letter-spacing: .04em; text-transform: uppercase; white-space: nowrap; }
</style>


