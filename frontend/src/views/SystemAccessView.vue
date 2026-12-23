<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  CheckCircle2,
  CircleAlert,
  FolderTree,
  KeyRound,
  Layers3,
  RefreshCw,
  ShieldCheck,
  UserMinus,
  UserPlus,
} from '@lucide/vue'
import { ApiError, getSystemMenusApi } from '@/api'
import type { MenuNode } from '@/api/types'
import { MagneticButton, useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'

interface FlatMenuRow {
  id: number
  name: string
  type: string
  path: string
  permission: string
  depth: number
}

const auth = useAuthStore()
const { push: pushToast } = useToast()

const loadingMenus = ref(false)
const menuResult = ref<MenuNode[] | null>(null)
const menuError = ref('')
const apiStatus = ref<string>('')

const flatVisibleMenus = computed<FlatMenuRow[]>(() => {
  const rows: FlatMenuRow[] = []
  const walk = (nodes: MenuNode[], depth: number) => {
    for (const node of nodes) {
      rows.push({
        id: node.id,
        name: node.name,
        type: node.type,
        path: node.path ?? '—',
        permission: node.permission ?? '—',
        depth,
      })
      if (node.children.length > 0) walk(node.children, depth + 1)
    }
  }
  walk(auth.menus, 0)
  return rows
})

const visibleRouteCount = computed(() => auth.navItems.length)

function countMenuNodes(nodes: MenuNode[]): number {
  return nodes.reduce((total, node) => total + 1 + countMenuNodes(node.children), 0)
}

const menuResultSummary = computed(() => {
  if (!menuResult.value) return ''
  return `根节点 ${menuResult.value.length} 个 · 共 ${countMenuNodes(menuResult.value)} 个节点（含目录、菜单、按钮与隐藏节点）`
})

const permissionDemos = [
  {
    permission: 'system:menu:list',
    title: '读取系统菜单',
    description: '调用真实接口 GET /api/v1/system/menus，后端 @PreAuthorize 校验同一权限标识。',
  },
  {
    permission: 'system:user:create',
    title: '新增用户（演示）',
    description: '仅演示前端 v-permission 按钮显隐；后续用户管理接口将复用同一权限标识。',
  },
  {
    permission: 'system:user:delete',
    title: '删除用户（演示）',
    description: '仅演示前端 v-permission 按钮显隐；真实删除接口必须由后端独立鉴权。',
  },
]

async function loadSystemMenus() {
  if (loadingMenus.value) return
  loadingMenus.value = true
  menuError.value = ''
  apiStatus.value = ''
  try {
    const tree = await getSystemMenusApi()
    menuResult.value = tree
    apiStatus.value = '200'
    pushToast({
      id: 'task33-menu-loaded',
      title: '系统菜单读取成功',
      description: `HTTP 200 · ${menuResultSummary.value}`,
      tone: 'success',
      duration: 4200,
    })
  } catch (error) {
    menuResult.value = null
    if (error instanceof ApiError) {
      apiStatus.value = error.status > 0 ? String(error.status) : 'NETWORK'
      menuError.value = error.message
    } else {
      apiStatus.value = 'ERROR'
      menuError.value = '读取系统菜单失败，请稍后重试'
    }
  } finally {
    loadingMenus.value = false
  }
}

function runDemoAction(label: string) {
  pushToast({
    id: `task33-demo-${label}`,
    title: '按钮权限校验通过',
    description: `已触发「${label}」演示操作：当前账号拥有对应权限标识，按钮可见并可点击。`,
    tone: 'success',
    duration: 4200,
  })
}
</script>

<template>
  <div class="access-page">
    <section class="access-hero">
      <div class="access-hero__copy">
        <span class="eyebrow">
          <ShieldCheck :size="15" :stroke-width="1.9" aria-hidden="true" />
          Task3.3 · 动态菜单 / 路由与按钮权限
        </span>
        <h2>权限由后端实时下发，页面与按钮按权限呈现</h2>
        <p>
          登录后前端调用 <code>/api/v1/auth/me</code> 与 <code>/api/v1/auth/menus</code>
          获取权限集合和动态菜单树，仅注册已授权的路由；按钮通过 <code>v-permission</code>
          指令显隐，后端使用 <code>@PreAuthorize("hasAuthority('...')")</code> 独立鉴权。
        </p>
      </div>
      <div class="access-hero__stats" aria-label="当前权限概览">
        <div class="stat">
          <span>可导航菜单</span>
          <strong data-testid="visible-route-count">{{ visibleRouteCount }}</strong>
        </div>
        <div class="stat">
          <span>权限标识</span>
          <strong data-testid="permission-count">{{ auth.permissions.length }}</strong>
        </div>
        <div class="stat">
          <span>启用角色</span>
          <strong>{{ auth.user?.roles.length ?? 0 }}</strong>
        </div>
      </div>
    </section>

    <div class="access-grid">
      <section class="panel">
        <header class="panel__head">
          <span class="panel__icon" aria-hidden="true">
            <KeyRound :size="18" :stroke-width="1.8" />
          </span>
          <div>
            <h3>当前身份与权限标识</h3>
            <p>数据来自 /api/v1/auth/me，角色或按钮权限收回后立即生效。</p>
          </div>
        </header>

        <dl class="identity-list">
          <div>
            <dt>姓名</dt>
            <dd data-testid="current-user-name">{{ auth.user?.realName || '—' }}</dd>
          </div>
          <div>
            <dt>账号</dt>
            <dd>{{ auth.user?.username || '—' }}</dd>
          </div>
          <div>
            <dt>部门</dt>
            <dd>{{ auth.user?.deptName || '未分配部门' }}</dd>
          </div>
          <div>
            <dt>角色</dt>
            <dd class="chip-row">
              <span
                v-for="role in auth.user?.roles ?? []"
                :key="role"
                class="chip chip--accent"
              >
                {{ role }}
              </span>
              <span v-if="!auth.user?.roles.length" class="muted">无启用角色</span>
            </dd>
          </div>
        </dl>

        <div class="permission-block">
          <span class="block-label">权限标识（角色菜单与按钮权限并集）</span>
          <div class="chip-row" data-testid="permission-chips">
            <span
              v-for="permission in auth.permissions"
              :key="permission"
              class="chip chip--mono"
            >
              {{ permission }}
            </span>
            <span v-if="auth.permissions.length === 0" class="muted">
              当前角色尚未分配任何权限标识
            </span>
          </div>
        </div>
      </section>

      <section class="panel">
        <header class="panel__head">
          <span class="panel__icon" aria-hidden="true">
            <FolderTree :size="18" :stroke-width="1.8" />
          </span>
          <div>
            <h3>动态菜单与路由</h3>
            <p>仅可见目录（M）与菜单（C）进入路由树；按钮（F）仅进入权限集合。</p>
          </div>
        </header>

        <div v-if="flatVisibleMenus.length > 0" class="menu-tree" data-testid="menu-tree">
          <div
            v-for="row in flatVisibleMenus"
            :key="row.id"
            class="menu-row"
            :style="{ paddingLeft: `${row.depth * 18 + 10}px` }"
          >
            <span class="menu-row__type" :class="`is-${row.type.toLowerCase()}`">
              {{ row.type === 'M' ? '目录' : '菜单' }}
            </span>
            <div class="menu-row__copy">
              <strong>{{ row.name }}</strong>
              <small>{{ row.path }}</small>
            </div>
            <code class="menu-row__permission">{{ row.permission }}</code>
          </div>
        </div>
        <p v-else class="empty-line">当前账号没有可用菜单，动态路由为空。</p>
      </section>

      <section class="panel panel--wide">
        <header class="panel__head">
          <span class="panel__icon" aria-hidden="true">
            <Layers3 :size="18" :stroke-width="1.8" />
          </span>
          <div>
            <h3>按钮权限演示</h3>
            <p>
              无权限的按钮会被 <code>v-permission</code> 隐藏（hidden + aria-hidden），
              但真正的安全边界是后端接口鉴权。
            </p>
          </div>
        </header>

        <div class="demo-actions" aria-label="按钮权限演示操作">
          <MagneticButton
            v-permission="'system:menu:list'"
            data-testid="btn-load-system-menus"
            :loading="loadingMenus"
            :disabled="loadingMenus"
            @click="loadSystemMenus"
          >
            <RefreshCw :size="16" :stroke-width="1.8" aria-hidden="true" />
            读取系统菜单
          </MagneticButton>
          <MagneticButton
            v-permission="'system:user:create'"
            variant="secondary"
            data-testid="btn-demo-create"
            @click="runDemoAction('新增用户')"
          >
            <UserPlus :size="16" :stroke-width="1.8" aria-hidden="true" />
            新增用户（演示）
          </MagneticButton>
          <MagneticButton
            v-permission="'system:user:delete'"
            variant="danger-ghost"
            data-testid="btn-demo-delete"
            @click="runDemoAction('删除用户')"
          >
            <UserMinus :size="16" :stroke-width="1.8" aria-hidden="true" />
            删除用户（演示）
          </MagneticButton>
        </div>

        <div class="probe-result" data-testid="menu-query-result" aria-live="polite">
          <div v-if="loadingMenus" class="probe-state">
            <span class="result-badge">请求中</span>
            <p>正在调用 GET /api/v1/system/menus …</p>
          </div>
          <div v-else-if="menuError" class="probe-state">
            <span class="result-badge is-error">
              <CircleAlert :size="14" :stroke-width="1.9" aria-hidden="true" />
              HTTP {{ apiStatus || 'ERROR' }}
            </span>
            <p data-testid="menu-query-error">
              {{ menuError }}
            </p>
          </div>
          <div v-else-if="menuResult" class="probe-state">
            <span class="result-badge is-success">
              <CheckCircle2 :size="14" :stroke-width="1.9" aria-hidden="true" />
              HTTP {{ apiStatus }}
            </span>
            <p data-testid="menu-query-success">{{ menuResultSummary }}</p>
            <div class="probe-roots">
              <span
                v-for="rootNode in menuResult"
                :key="rootNode.id"
                class="chip"
              >
                {{ rootNode.name }} · {{ rootNode.children.length }} 子节点
              </span>
            </div>
          </div>
          <div v-else class="probe-state is-idle">
            <p>
              当前账号的按钮显隐已按 <code>v-permission</code> 应用。若拥有
              <code>system:menu:list</code>，可点击「读取系统菜单」验证真实接口与 200 响应；
              无权限账号直接调用该接口将得到统一 403 JSON。
            </p>
          </div>
        </div>

        <ul class="demo-matrix">
          <li v-for="item in permissionDemos" :key="item.permission">
            <span class="demo-matrix__status" :class="{ 'is-granted': auth.hasPermission(item.permission) }">
              {{ auth.hasPermission(item.permission) ? '已授权' : '未授权' }}
            </span>
            <div>
              <strong>{{ item.title }}</strong>
              <p>{{ item.description }}</p>
            </div>
            <code>{{ item.permission }}</code>
          </li>
        </ul>
      </section>
    </div>
  </div>
</template>

<style scoped>
.access-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
}

.access-hero {
  display: flex;
  justify-content: space-between;
  gap: var(--space-6);
  padding: var(--space-7) var(--space-8);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  box-shadow: var(--shadow-xs);
}

.access-hero__copy {
  min-width: 0;
  max-width: 720px;
}

.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border: 1px solid var(--border-accent);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
}

.access-hero h2 {
  margin: var(--space-4) 0 var(--space-3);
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.access-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.access-hero code,
.panel code {
  padding: 1px 6px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
}

.access-hero__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(88px, 1fr));
  gap: var(--space-3);
  flex: none;
  align-self: center;
}

.stat {
  min-width: 96px;
  padding: var(--space-4) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  text-align: center;
}

.stat span {
  display: block;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  letter-spacing: var(--letter-spacing-wide);
}

.stat strong {
  display: block;
  margin-top: 6px;
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.access-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-5);
}

.panel {
  padding: var(--space-6);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  box-shadow: var(--shadow-xs);
  min-width: 0;
}

.panel--wide {
  grid-column: 1 / -1;
}

.panel__head {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  margin-bottom: var(--space-5);
}

.panel__icon {
  width: 38px;
  height: 38px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--accent-blue-ink);
}

.panel__head h3 {
  margin: 0 0 4px;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.panel__head p {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.identity-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
  margin: 0 0 var(--space-5);
}

.identity-list > div {
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
}

.identity-list dt {
  margin-bottom: 6px;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  letter-spacing: var(--letter-spacing-wide);
}

.identity-list dd {
  margin: 0;
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-medium);
  color: var(--text-primary);
  word-break: break-word;
}

.permission-block {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.block-label {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  text-transform: uppercase;
  color: var(--text-tertiary);
}

.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.chip {
  display: inline-flex;
  align-items: center;
  max-width: 100%;
  padding: 4px 9px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  line-height: 1.45;
  word-break: break-word;
}

.chip--accent {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-weight: var(--font-weight-semibold);
}

.chip--mono {
  font-family: var(--font-mono);
  border-radius: var(--radius-xs);
}

.muted {
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.menu-tree {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 320px;
  overflow-y: auto;
  padding-right: 4px;
}

.menu-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 10px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
}

.menu-row__type {
  flex: none;
  padding: 2px 7px;
  border-radius: var(--radius-xs);
  font-size: 10px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
}

.menu-row__type.is-m {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.menu-row__type.is-c {
  background: var(--success-soft);
  color: var(--success-ink);
}

.menu-row__type.is-f {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.menu-row__copy {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.menu-row__copy strong {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.menu-row__copy small {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.menu-row__permission {
  flex: none;
  max-width: 42%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--text-tertiary);
}

.empty-line {
  margin: 0;
  padding: var(--space-5);
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-sm);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}

.demo-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.probe-result {
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  margin-bottom: var(--space-5);
}

.probe-state {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  align-items: flex-start;
}

.probe-state p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.probe-state.is-idle p {
  color: var(--text-tertiary);
}

.result-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.result-badge.is-success {
  background: var(--success-soft);
  color: var(--success-ink);
}

.result-badge.is-error {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.probe-roots {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.demo-matrix {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.demo-matrix li {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: 10px 12px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-content);
}

.demo-matrix__status {
  flex: none;
  min-width: 54px;
  padding: 3px 8px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  text-align: center;
}

.demo-matrix__status.is-granted {
  background: var(--success-soft);
  color: var(--success-ink);
}

.demo-matrix li > div {
  flex: 1;
  min-width: 0;
}

.demo-matrix strong {
  display: block;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.demo-matrix p {
  margin: 2px 0 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: 1.55;
}

.demo-matrix code {
  flex: none;
  font-family: var(--font-mono);
  font-size: 11px;
  color: var(--text-secondary);
}

@media (max-width: 1024px) {
  .access-hero {
    flex-direction: column;
  }

  .access-hero__stats {
    align-self: stretch;
  }

  .access-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .access-hero {
    padding: var(--space-5);
  }

  .panel {
    padding: var(--space-5);
  }

  .identity-list {
    grid-template-columns: minmax(0, 1fr);
  }

  .demo-matrix li {
    flex-wrap: wrap;
  }

  .demo-matrix code {
    width: 100%;
  }

  .menu-row__permission {
    display: none;
  }
}
</style>