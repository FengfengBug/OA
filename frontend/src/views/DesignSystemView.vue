<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import type { Component } from 'vue'
import {
  Archive,
  ArrowUpRight,
  BellRing,
  CircleAlert,
  CircleCheck,
  CircleDot,
  ClipboardList,
  Command,
  Info,
  Layers3,
  MousePointer2,
  Palette,
  RotateCcw,
  Send,
  ShieldCheck,
  Sparkles,
  TriangleAlert,
  Zap,
} from '@lucide/vue'
import {
  ApprovalCard,
  FluidTabs,
  GlassSurface,
  MagneticButton,
  SpringModal,
  getPointerOrigin,
  useToast,
} from '@/design-system'
import type {
  ApprovalCardProps,
  ApprovalStatus,
  FluidTabItem,
  ModalOrigin,
  ToastTone,
} from '@/design-system'

type GlassVariant = 'regular' | 'strong' | 'subtle'
type ApprovalKey = 'travel' | 'leave'

interface ToastShortcut {
  key: string
  label: string
  tone: ToastTone
  title: string
  description: string
  actionLabel?: string
  icon: Component
}

interface TabPanelItem {
  title: string
  meta: string
  badge: string
  tone: 'info' | 'success' | 'warning'
}

const glassVariant = ref<GlassVariant>('regular')
const glassVariants: { value: GlassVariant; label: string; description: string }[] = [
  {
    value: 'regular',
    label: 'Regular',
    description: '标准玻璃层：用于侧边栏、顶栏与信息卡片，透出环境光但保持文字清晰。',
  },
  {
    value: 'strong',
    label: 'Strong',
    description: '强化玻璃层：用于弹窗、动态岛与加急审批卡，内高光与边框更明确。',
  },
  {
    value: 'subtle',
    label: 'Subtle',
    description: '轻玻璃层：用于次级浮层与密集信息区域的背景分层。',
  },
]
const currentGlass = computed(
  () => glassVariants.find((item) => item.value === glassVariant.value) ?? glassVariants[0],
)

const primaryClicks = ref(0)
const loadingDemo = ref(false)
let loadingTimer: ReturnType<typeof setTimeout> | null = null

function handlePrimaryClick() {
  primaryClicks.value += 1
}

function handleLoadingDemo() {
  if (loadingDemo.value) return
  loadingDemo.value = true
  if (loadingTimer) clearTimeout(loadingTimer)
  loadingTimer = setTimeout(() => {
    loadingDemo.value = false
    loadingTimer = null
  }, 900)
}

onBeforeUnmount(() => {
  if (loadingTimer) clearTimeout(loadingTimer)
})

const tabItems: FluidTabItem[] = [
  { value: 'pending', label: '待我审批', icon: ClipboardList, badge: 3 },
  { value: 'processed', label: '已处理', icon: CircleCheck, badge: 12 },
  { value: 'sent', label: '我发起的', icon: Send },
  { value: 'archived', label: '归档', icon: Archive, disabled: true },
]
const activeTab = ref('pending')
const tabPanels: Record<string, TabPanelItem[]> = {
  pending: [
    { title: '差旅报销 · 张伟', meta: '¥6,800 · 部门主管审批', badge: '待处理', tone: 'warning' },
    { title: '采购申请 · 李娜', meta: '¥12,400 · 需财务会签', badge: '待处理', tone: 'warning' },
    { title: '用印申请 · 王强', meta: '合同专用章 · 今日 16:00 前', badge: '新到达', tone: 'info' },
  ],
  processed: [
    { title: '年假申请 · 陈晨', meta: '1 天 · 已通过', badge: '已通过', tone: 'success' },
    { title: '名片印制 · 赵敏', meta: '200 份 · 已归档', badge: '已归档', tone: 'success' },
  ],
  sent: [
    { title: '设备采购 · 研发部', meta: '进行中 · 财务复核', badge: '进行中', tone: 'info' },
    { title: '会议室借用 · 产品周会', meta: '已通过 · 3F 澄明会议室', badge: '已通过', tone: 'success' },
  ],
}

const { push: pushToast, clear: clearToasts } = useToast()
let toastSequence = 0
const lastToast = ref('尚未推送通知')

const toastShortcuts: ToastShortcut[] = [
  {
    key: 'info',
    label: '信息通知',
    tone: 'info',
    title: '流程提醒',
    description: '张伟的差旅报销已进入部门主管审批节点，等待你的处理。',
    actionLabel: '知道了',
    icon: Info,
  },
  {
    key: 'success',
    label: '成功通知',
    tone: 'success',
    title: '审批已通过',
    description: 'OA-2026-0148 已进入财务复核节点，预计 1 个工作日内完成。',
    icon: CircleCheck,
  },
  {
    key: 'warning',
    label: '警告通知',
    tone: 'warning',
    title: '待补充材料',
    description: '采购申请缺少比价单，请在 24 小时内补充后重新提交。',
    icon: TriangleAlert,
  },
  {
    key: 'danger',
    label: '危险通知',
    tone: 'danger',
    title: '提交失败',
    description: '网络波动，审批意见未保存，请稍后重试。',
    icon: CircleAlert,
  },
]

function fireToast(shortcut: ToastShortcut) {
  pushToast({
    id: `ds-toast-${shortcut.key}-${++toastSequence}`,
    title: shortcut.title,
    description: shortcut.description,
    tone: shortcut.tone,
    duration: 5200,
    actionLabel: shortcut.actionLabel,
  })
  lastToast.value = shortcut.label
}

function fireToastQueue() {
  pushToast({
    id: `ds-toast-queue-${++toastSequence}`,
    title: '新待办 · 用印申请',
    description: '市场部提交的用印申请已到达，等待你的审批。',
    tone: 'info',
    duration: 6000,
    actionLabel: '前往审批',
  })
  pushToast({
    id: `ds-toast-queue-${++toastSequence}`,
    title: '会议预约成功',
    description: '「产品周会」已预约 3F 澄明会议室，时间 14:00–15:00。',
    tone: 'success',
    duration: 5000,
  })
  lastToast.value = '队列 +2'
}

function clearToastNotifications() {
  clearToasts()
  lastToast.value = '已清空通知'
}

const modalOpen = ref(false)
const modalOrigin = ref<ModalOrigin | null>(null)
const modalComment = ref('同意。费用明细与发票一致，建议按标准报销。')
const lastModalAction = ref('尚未提交弹窗操作')

function openModal(event: MouseEvent) {
  modalOrigin.value = getPointerOrigin(event)
  modalOpen.value = true
}

function submitModal() {
  modalOpen.value = false
  lastModalAction.value = '已提交通过意见'
  pushToast({
    id: `ds-modal-submit-${++toastSequence}`,
    title: '审批已提交',
    description: 'OA-2026-0148 已进入财务复核节点。',
    tone: 'success',
    duration: 4800,
  })
  lastToast.value = '弹窗提交成功'
}

const travelCard: ApprovalCardProps = {
  id: 'OA-2026-0148',
  title: '差旅报销 · 上海客户拜访',
  applicant: '张伟',
  department: '销售部',
  type: '费用报销',
  amount: 6800,
  summary: '高铁往返与两晚住宿费用，已附电子发票 3 张。',
  submittedAt: '今天 09:42',
  status: 'pending',
  priority: 'urgent',
  tags: ['差旅', '已验票'],
}

const leaveCard: ApprovalCardProps = {
  id: 'OA-2026-0142',
  title: '年假申请 · 12 月 29 日',
  applicant: '李娜',
  department: '产品部',
  type: '请假',
  summary: '申请年假 1 天，工作已交接至王强。',
  submittedAt: '昨天 16:20',
  status: 'approved',
  tags: ['年假'],
}

function cloneCard(card: ApprovalCardProps): ApprovalCardProps {
  return { ...card, tags: card.tags ? [...card.tags] : undefined }
}

const approvalCards = reactive<Record<ApprovalKey, ApprovalCardProps>>({
  travel: cloneCard(travelCard),
  leave: cloneCard(leaveCard),
})
const selectedApproval = ref('')
const lastApprovalAction = ref('尚未操作')

function setApprovalStatus(key: ApprovalKey, status: ApprovalStatus) {
  approvalCards[key].status = status
}

function handleApprovalAction(
  action: 'approve' | 'reject' | 'withdraw',
  card: ApprovalCardProps,
) {
  const actionLabel =
    action === 'approve' ? '已批准' : action === 'reject' ? '已驳回' : '已撤回'
  lastApprovalAction.value = `${card.title} · ${actionLabel}`
  pushToast({
    id: `ds-approval-${action}-${++toastSequence}`,
    title: `审批卡片${actionLabel}`,
    description: `${card.applicant} · ${card.title}`,
    tone: action === 'approve' ? 'success' : action === 'reject' ? 'danger' : 'info',
    duration: 4200,
  })
  lastToast.value = `卡片${actionLabel}`
}

function handleApprovalSelect(card: ApprovalCardProps) {
  selectedApproval.value = card.title
}

function resetApprovals() {
  Object.assign(approvalCards.travel, cloneCard(travelCard))
  Object.assign(approvalCards.leave, cloneCard(leaveCard))
  selectedApproval.value = ''
  lastApprovalAction.value = '尚未操作'
}

const tokenGroups = [
  {
    label: '品牌色',
    items: [
      { label: 'Blue', token: '--accent-blue' },
      { label: 'Green', token: '--accent-green' },
      { label: 'Amber', token: '--accent-amber' },
      { label: 'Red', token: '--accent-red' },
      { label: 'Purple', token: '--accent-purple' },
      { label: 'Teal', token: '--accent-teal' },
    ],
  },
  {
    label: '背景与表面',
    items: [
      { label: 'BG Base', token: '--bg-base' },
      { label: 'BG Elevated', token: '--bg-elevated' },
      { label: 'Surface Card', token: '--surface-card' },
      { label: 'Surface Control', token: '--surface-control' },
    ],
  },
] as const

const tokenHighlights = [
  { label: '卡片圆角', token: '--radius-card' },
  { label: '玻璃模糊', token: '--glass-blur' },
  { label: '按压比例', token: '--press-scale' },
  { label: '标准时长', token: '--duration-base' },
  { label: '弹簧刚度', token: '--spring-stiffness' },
  { label: '弹簧阻尼', token: '--spring-damping' },
] as const

const tokenValues = ref<Record<string, string>>({})

onMounted(() => {
  const styles = window.getComputedStyle(document.documentElement)
  tokenValues.value = Object.fromEntries(
    tokenHighlights.map(({ token }) => [token, styles.getPropertyValue(token).trim()]),
  )
})
</script>

<template>
  <div class="design-system-page" data-testid="design-system-page">
    <section class="hero">
      <div class="hero__copy">
        <p class="eyebrow">TASK 2.5 · DESIGN SYSTEM</p>
        <h2>Liquid Glass 设计系统</h2>
        <p class="lead">
          外围流动玻璃，核心内容克制清晰。这里集中展示设计令牌与六大基础组件：
          GlassSurface、MagneticButton、FluidTabs、SpringModal、ToastIsland 与 ApprovalCard，
          所有业务页面均复用同一套材质、动效与反馈语义。
        </p>
        <div class="hero__actions">
          <MagneticButton variant="primary" size="md" data-testid="hero-open-modal" @click="openModal">
            <Sparkles :size="16" :stroke-width="1.75" aria-hidden="true" />
            体验弹簧弹窗
          </MagneticButton>
          <MagneticButton
            variant="secondary"
            size="md"
            data-testid="hero-toast-info"
            @click="fireToast(toastShortcuts[0])"
          >
            <BellRing :size="16" :stroke-width="1.75" aria-hidden="true" />
            推送 Island 通知
          </MagneticButton>
        </div>
      </div>

      <dl class="hero__stats" aria-label="设计系统概览">
        <div>
          <dt>基础组件</dt>
          <dd>6</dd>
          <span>Material · Motion · Feedback</span>
        </div>
        <div>
          <dt>主题模式</dt>
          <dd>2</dd>
          <span>Dark / Light · 令牌切换</span>
        </div>
        <div>
          <dt>玻璃预算</dt>
          <dd>≤ 8</dd>
          <span>局部浮层 · 实色正文</span>
        </div>
      </dl>
    </section>

    <section class="panel tokens-section" aria-labelledby="tokens-title">
      <header class="section-head">
        <div>
          <p class="eyebrow">01 · TOKENS</p>
          <h3 id="tokens-title">设计令牌</h3>
          <p class="section-desc">
            颜色、圆角、字体、阴影与弹簧参数统一收口在 tokens.css，页面不私写玻璃或颜色字面量。
          </p>
        </div>
        <span class="section-tag">
          <Palette :size="14" :stroke-width="1.75" aria-hidden="true" />
          tokens.css
        </span>
      </header>

      <div class="token-layout">
        <div class="swatch-groups">
          <div v-for="group in tokenGroups" :key="group.label" class="swatch-group">
            <h4>{{ group.label }}</h4>
            <div class="swatch-grid">
              <div v-for="item in group.items" :key="item.token" class="swatch">
                <span
                  class="swatch__chip"
                  :style="{ background: `var(${item.token})` }"
                  aria-hidden="true"
                ></span>
                <span class="swatch__meta">
                  <strong>{{ item.label }}</strong>
                  <code>{{ item.token }}</code>
                </span>
              </div>
            </div>
          </div>
        </div>

        <div class="type-sample">
          <span class="type-kicker">Typography · Tabular Nums</span>
          <p class="type-display">协同办公，从容有序。</p>
          <p class="type-body">
            正文保持高对比实色，表格与表单不叠加毛玻璃；数字统一使用等宽数字，
            确保审批金额与流程耗时清晰可读。
          </p>
          <div class="metric-row" aria-label="数字排版示例">
            <div>
              <span>待办审批</span>
              <strong>12</strong>
            </div>
            <div>
              <span>平均耗时</span>
              <strong>2.4 <small>天</small></strong>
            </div>
            <div>
              <span>通过率</span>
              <strong>94<small>%</small></strong>
            </div>
          </div>
        </div>
      </div>

      <dl class="token-highlights" aria-label="关键令牌实时值">
        <div v-for="item in tokenHighlights" :key="item.token">
          <dt>{{ item.label }}</dt>
          <dd>{{ tokenValues[item.token] || '—' }}</dd>
          <code>{{ item.token }}</code>
        </div>
      </dl>
    </section>

    <div class="component-grid">
      <section class="panel" aria-labelledby="material-title">
        <header class="section-head section-head--compact">
          <div>
            <p class="eyebrow">02 · MATERIAL</p>
            <h3 id="material-title">GlassSurface</h3>
            <p class="section-desc">
              局部悬浮玻璃：1px 内高光、24px 模糊、鼠标追踪柔光；非浮层正文保持实色。
            </p>
          </div>
        </header>

        <div class="material-stage">
          <GlassSurface
            class="material-demo"
            :variant="glassVariant"
            radius="card"
            padding="lg"
            interactive
            glow
            data-testid="material-surface"
          >
            <div class="material-demo__body">
              <span class="material-badge">variant · {{ glassVariant }}</span>
              <h4>{{ currentGlass.label }}</h4>
              <p>{{ currentGlass.description }}</p>
              <span class="material-pointer">
                <MousePointer2 :size="14" :stroke-width="1.75" aria-hidden="true" />
                移动鼠标查看柔光追踪
              </span>
            </div>
          </GlassSurface>
        </div>

        <div class="variant-switcher" role="group" aria-label="切换 GlassSurface 材质">
          <button
            v-for="variant in glassVariants"
            :key="variant.value"
            type="button"
            class="variant-btn"
            :class="{ 'is-active': glassVariant === variant.value }"
            :aria-pressed="glassVariant === variant.value"
            :data-testid="`glass-variant-${variant.value}`"
            @click="glassVariant = variant.value"
          >
            {{ variant.label }}
          </button>
        </div>
        <p class="hint">
          当前展示页仅 1 个材质舞台与 2 张审批卡使用 GlassSurface，叠加上层外壳后仍低于 8 个预算。
        </p>
      </section>

      <section class="panel" aria-labelledby="button-title">
        <header class="section-head section-head--compact">
          <div>
            <p class="eyebrow">03 · ACTION</p>
            <h3 id="button-title">MagneticButton</h3>
            <p class="section-desc">
              鼠标靠近时磁吸偏移，按压回弹 scale 0.97；支持五种语义、三种尺寸与 loading 状态。
            </p>
          </div>
        </header>

        <div class="button-row">
          <MagneticButton variant="primary" data-testid="btn-primary" @click="handlePrimaryClick">
            <Sparkles :size="15" :stroke-width="1.75" aria-hidden="true" />
            主操作
          </MagneticButton>
          <MagneticButton variant="secondary">
            <Command :size="15" :stroke-width="1.75" aria-hidden="true" />
            次操作
          </MagneticButton>
          <MagneticButton variant="ghost">幽灵按钮</MagneticButton>
          <MagneticButton variant="danger">
            <CircleAlert :size="15" :stroke-width="1.75" aria-hidden="true" />
            危险操作
          </MagneticButton>
          <MagneticButton variant="danger-ghost" disabled>禁用状态</MagneticButton>
        </div>

        <div class="button-row button-row--sizes">
          <MagneticButton size="sm" variant="secondary" :magnetic="false">Small</MagneticButton>
          <MagneticButton size="md" variant="secondary" :magnetic="false">Medium</MagneticButton>
          <MagneticButton size="lg" variant="secondary" :magnetic="false">Large</MagneticButton>
          <MagneticButton
            variant="primary"
            size="md"
            :loading="loadingDemo"
            data-testid="btn-loading"
            @click="handleLoadingDemo"
          >
            {{ loadingDemo ? '处理中…' : 'Loading 演示' }}
          </MagneticButton>
          <MagneticButton
            variant="secondary"
            size="md"
            icon-only
            :magnetic="false"
            aria-label="命令图标按钮示例"
          >
            <Command :size="17" :stroke-width="1.75" aria-hidden="true" />
          </MagneticButton>
        </div>

        <p class="hint" data-testid="button-status">
          主操作已触发 {{ primaryClicks }} 次 · Loading 演示持续 900ms · 所有按钮保留清晰焦点环
        </p>
      </section>
    </div>

    <div class="component-grid">
      <section class="panel" aria-labelledby="tabs-title" data-testid="tabs-demo">
        <header class="section-head section-head--compact">
          <div>
            <p class="eyebrow">04 · FLUID TABS</p>
            <h3 id="tabs-title">FluidTabs</h3>
            <p class="section-desc">
              胶囊指示器随激活项弹性滑动，支持图标、计数徽标、禁用项与方向键切换。
            </p>
          </div>
        </header>

        <FluidTabs v-model="activeTab" :items="tabItems" aria-label="审批列表示例">
          <template #panel-pending>
            <ul class="tab-list" data-testid="tab-panel-pending">
              <li v-for="item in tabPanels.pending" :key="item.title">
                <span class="tab-list__copy">
                  <strong>{{ item.title }}</strong>
                  <small>{{ item.meta }}</small>
                </span>
                <span class="tab-badge" :class="`tab-badge--${item.tone}`">{{ item.badge }}</span>
              </li>
            </ul>
          </template>
          <template #panel-processed>
            <ul class="tab-list" data-testid="tab-panel-processed">
              <li v-for="item in tabPanels.processed" :key="item.title">
                <span class="tab-list__copy">
                  <strong>{{ item.title }}</strong>
                  <small>{{ item.meta }}</small>
                </span>
                <span class="tab-badge" :class="`tab-badge--${item.tone}`">{{ item.badge }}</span>
              </li>
            </ul>
          </template>
          <template #panel-sent>
            <ul class="tab-list" data-testid="tab-panel-sent">
              <li v-for="item in tabPanels.sent" :key="item.title">
                <span class="tab-list__copy">
                  <strong>{{ item.title }}</strong>
                  <small>{{ item.meta }}</small>
                </span>
                <span class="tab-badge" :class="`tab-badge--${item.tone}`">{{ item.badge }}</span>
              </li>
            </ul>
          </template>
          <template #panel-archived>
            <p class="empty-panel">归档标签当前为禁用态，用于演示不可用样式。</p>
          </template>
        </FluidTabs>
      </section>

      <section class="panel" aria-labelledby="feedback-title">
        <header class="section-head section-head--compact">
          <div>
            <p class="eyebrow">05 · FEEDBACK</p>
            <h3 id="feedback-title">SpringModal + Dynamic Island</h3>
            <p class="section-desc">
              弹窗从触发点弹簧展开并锁背景；通知胶囊由 App Shell 全局挂载的 ToastIsland 渲染。
            </p>
          </div>
        </header>

        <div class="launcher">
          <MagneticButton
            variant="primary"
            size="md"
            data-testid="open-modal-btn"
            @click="openModal"
          >
            <Sparkles :size="16" :stroke-width="1.75" aria-hidden="true" />
            打开 SpringModal
          </MagneticButton>
          <MagneticButton
            variant="ghost"
            size="md"
            data-testid="clear-toast-btn"
            @click="clearToastNotifications"
          >
            <RotateCcw :size="15" :stroke-width="1.75" aria-hidden="true" />
            清空通知
          </MagneticButton>
        </div>

        <div class="toast-grid" aria-label="通知语气示例">
          <button
            v-for="item in toastShortcuts"
            :key="item.key"
            type="button"
            class="tone-btn"
            :class="`tone-btn--${item.tone}`"
            :data-testid="`toast-${item.key}`"
            @click="fireToast(item)"
          >
            <span class="tone-btn__icon" aria-hidden="true">
              <component :is="item.icon" :size="15" :stroke-width="1.75" />
            </span>
            <span>{{ item.label }}</span>
          </button>
        </div>

        <div class="launcher launcher--secondary">
          <MagneticButton
            variant="secondary"
            size="sm"
            :magnetic="false"
            data-testid="toast-queue-btn"
            @click="fireToastQueue"
          >
            <Layers3 :size="14" :stroke-width="1.75" aria-hidden="true" />
            队列演示（+2）
          </MagneticButton>
          <span class="hint" data-testid="toast-status">最近通知：{{ lastToast }}</span>
        </div>
      </section>
    </div>

    <section class="approval-band" aria-labelledby="approval-title">
      <header class="section-head">
        <div>
          <p class="eyebrow">06 · APPROVAL</p>
          <h3 id="approval-title">ApprovalCard</h3>
          <p class="section-desc">
            审批卡片直接复用 GlassSurface：加急强化边框、金额等宽排版、支持批准 / 驳回 / 撤回与键盘选中。
          </p>
        </div>
        <MagneticButton
          variant="ghost"
          size="sm"
          :magnetic="false"
          data-testid="approval-reset"
          @click="resetApprovals"
        >
          <RotateCcw :size="14" :stroke-width="1.75" aria-hidden="true" />
          重置卡片
        </MagneticButton>
      </header>

      <div class="approval-grid">
        <ApprovalCard
          v-bind="approvalCards.travel"
          clickable
          data-testid="approval-travel"
          @update:status="setApprovalStatus('travel', $event)"
          @action="handleApprovalAction"
          @select="handleApprovalSelect"
        />
        <ApprovalCard
          v-bind="approvalCards.leave"
          data-testid="approval-leave"
          @update:status="setApprovalStatus('leave', $event)"
          @action="handleApprovalAction"
        />
      </div>
      <p class="hint" data-testid="approval-status">
        最近操作：{{ lastApprovalAction }} · 点击第一张卡片可选中（{{ selectedApproval || '未选中' }}）
      </p>
    </section>

    <section class="principles" aria-label="设计系统约束">
      <article class="principle-card">
        <span class="principle-icon principle-icon--blue" aria-hidden="true">
          <Zap :size="18" :stroke-width="1.75" />
        </span>
        <div>
          <h4>Motion</h4>
          <p>弹簧 400 / 28 驱动按压与弹窗，环境光 24s 呼吸；prefers-reduced-motion 下令牌级即时降级。</p>
        </div>
      </article>
      <article class="principle-card">
        <span class="principle-icon principle-icon--green" aria-hidden="true">
          <ShieldCheck :size="18" :stroke-width="1.75" />
        </span>
        <div>
          <h4>Accessibility</h4>
          <p>保留清晰焦点环、aria 语义与 inert 隔离；键盘可完成导航、切换标签与关闭弹层。</p>
        </div>
      </article>
      <article class="principle-card">
        <span class="principle-icon principle-icon--amber" aria-hidden="true">
          <CircleDot :size="18" :stroke-width="1.75" />
        </span>
        <div>
          <h4>Performance</h4>
          <p>局部玻璃、实色正文，同视口 backdrop-filter 峰值不超过 8；页面与重组件按路由懒加载。</p>
        </div>
      </article>
    </section>

    <SpringModal
      v-model:open="modalOpen"
      title="审批意见"
      description="SpringModal 从触发点展开，保留焦点管理、背景滚动锁与 Esc 关闭。"
      size="md"
      :origin="modalOrigin"
    >
      <div class="modal-summary">
        <div>
          <span>申请人</span>
          <strong>张伟 · 销售部</strong>
        </div>
        <div>
          <span>审批事项</span>
          <strong>差旅报销 · ¥6,800</strong>
        </div>
        <div>
          <span>当前节点</span>
          <strong>部门主管审批</strong>
        </div>
      </div>
      <label class="field-label" for="modal-comment">审批意见</label>
      <textarea
        id="modal-comment"
        v-model="modalComment"
        class="modal-textarea"
        rows="4"
        data-lenis-prevent
      ></textarea>
      <p class="hint modal-hint">最近一次弹窗操作：{{ lastModalAction }}</p>

      <template #footer>
        <MagneticButton
          variant="ghost"
          size="sm"
          :magnetic="false"
          data-testid="modal-cancel"
          @click="modalOpen = false"
        >
          取消
        </MagneticButton>
        <MagneticButton
          variant="primary"
          size="sm"
          :magnetic="false"
          data-testid="modal-submit"
          @click="submitModal"
        >
          <ArrowUpRight :size="14" :stroke-width="1.75" aria-hidden="true" />
          提交通过
        </MagneticButton>
      </template>
    </SpringModal>
  </div>
</template>

<style scoped>
.design-system-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.eyebrow {
  margin: 0 0 8px;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
  color: var(--accent-blue-ink);
}

.panel {
  min-width: 0;
  padding: var(--space-6);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard);
}

.hero {
  display: flex;
  justify-content: space-between;
  align-items: stretch;
  gap: var(--space-6);
  flex-wrap: wrap;
  padding: var(--space-7);
  border-radius: var(--radius-card);
  background:
    radial-gradient(60% 110% at 0% 0%, var(--accent-blue-soft), transparent 62%),
    var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.hero__copy {
  flex: 1 1 440px;
  min-width: 0;
}

.hero h2 {
  margin: 0 0 10px;
  font-family: var(--font-display);
  font-size: clamp(28px, 4vw, var(--font-size-4xl));
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.lead {
  margin: 0;
  max-width: 680px;
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-3);
  margin-top: var(--space-5);
}

.hero__stats {
  flex: 0 1 290px;
  min-width: 240px;
  margin: 0;
  display: grid;
  gap: var(--space-2);
}

.hero__stats div {
  display: grid;
  grid-template-columns: 1fr auto;
  align-items: baseline;
  gap: 2px var(--space-3);
  padding: 12px 14px;
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
}

.hero__stats dt {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-tertiary);
}

.hero__stats dd {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tight);
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
}

.hero__stats span {
  grid-column: 1 / -1;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.section-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: var(--space-4);
  flex-wrap: wrap;
  margin-bottom: var(--space-5);
}

.section-head--compact {
  margin-bottom: var(--space-4);
}

.section-head h3 {
  margin: 0 0 6px;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.section-desc {
  margin: 0;
  max-width: 660px;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
  color: var(--text-tertiary);
}

.section-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 10px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  white-space: nowrap;
}

.token-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) minmax(0, 0.75fr);
  gap: var(--space-5);
}

.swatch-groups {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.swatch-group h4 {
  margin: 0 0 10px;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.swatch-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: var(--space-2);
}

.swatch {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  padding: 8px 10px;
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
}

.swatch__chip {
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  box-shadow: var(--glass-inner-highlight);
}

.swatch__meta {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.swatch__meta strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.swatch__meta code {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 10px;
  color: var(--text-tertiary);
}

.type-sample {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
  padding: var(--space-5);
  border-radius: var(--radius-lg);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
}

.type-kicker {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--text-tertiary);
}

.type-display {
  margin: 0;
  font-family: var(--font-display);
  font-size: clamp(24px, 2.8vw, var(--font-size-3xl));
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.type-body {
  margin: 0;
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
  color: var(--text-secondary);
}

.metric-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-2);
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-subtle);
}

.metric-row div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.metric-row span {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.metric-row strong {
  font-family: var(--font-mono);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tighter);
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
}

.metric-row small {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  color: var(--text-tertiary);
}

.token-highlights {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: var(--space-2);
  margin: var(--space-5) 0 0;
  padding-top: var(--space-4);
  border-top: 1px solid var(--border-subtle);
}

.token-highlights div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
}

.token-highlights dt {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.token-highlights dd {
  margin: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: var(--font-mono);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.token-highlights code {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 10px;
  color: var(--text-quaternary);
}

.component-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-5);
  align-items: start;
}

.material-stage {
  display: grid;
  place-items: center;
  min-height: 240px;
  padding: var(--space-8) var(--space-5);
  overflow: hidden;
  border-radius: var(--radius-lg);
  border: 1px solid var(--border-subtle);
  background:
    radial-gradient(60% 80% at 15% 20%, var(--env-aurora-1), transparent 70%),
    radial-gradient(50% 70% at 85% 30%, var(--env-aurora-3), transparent 70%),
    radial-gradient(60% 70% at 50% 100%, var(--env-aurora-2), transparent 70%),
    var(--bg-inset);
}

.material-demo {
  width: min(100%, 420px);
}

.material-demo__body {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.material-badge {
  align-self: flex-start;
  padding: 4px 9px;
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  letter-spacing: var(--letter-spacing-wide);
}

.material-demo h4 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.material-demo p {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
  color: var(--text-secondary);
}

.material-pointer {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: var(--space-2);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  color: var(--accent-blue-ink);
}

.variant-switcher {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-top: var(--space-4);
}

.variant-btn {
  height: 32px;
  padding: 0 14px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-default);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.variant-btn:hover {
  background: var(--surface-control-hover);
  color: var(--text-primary);
}

.variant-btn.is-active {
  background: var(--accent-blue-soft);
  border-color: var(--border-accent);
  color: var(--accent-blue-ink);
}

.button-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.button-row--sizes {
  margin-top: var(--space-4);
  padding-top: var(--space-4);
  border-top: 1px dashed var(--border-subtle);
}

.hint {
  margin: var(--space-3) 0 0;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  color: var(--text-tertiary);
}

.tab-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.tab-list li {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--space-3);
  padding: 11px 13px;
  border-radius: var(--radius-md);
  background: var(--surface-control);
  border: 1px solid var(--border-subtle);
}

.tab-list__copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.tab-list__copy strong {
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.tab-list__copy small {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.tab-badge {
  flex: none;
  padding: 4px 9px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.tab-badge--info {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.tab-badge--success {
  background: var(--success-soft);
  color: var(--success-ink);
}

.tab-badge--warning {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.empty-panel {
  margin: 0;
  padding: var(--space-5);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}

.launcher {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.launcher--secondary {
  margin-top: var(--space-4);
  padding-top: var(--space-4);
  border-top: 1px dashed var(--border-subtle);
}

.launcher--secondary .hint {
  margin: 0;
}

.toast-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-2);
  margin-top: var(--space-4);
}

.tone-btn {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 11px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  text-align: left;
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.tone-btn:hover {
  background: var(--surface-control-hover);
  border-color: var(--border-default);
  color: var(--text-primary);
}

.tone-btn__icon {
  width: 28px;
  height: 28px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.tone-btn--success .tone-btn__icon {
  background: var(--success-soft);
  color: var(--success-ink);
}

.tone-btn--warning .tone-btn__icon {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.tone-btn--danger .tone-btn__icon {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.approval-band {
  display: flex;
  flex-direction: column;
  gap: 0;
  min-width: 0;
  padding-top: var(--space-1);
}

.approval-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
  align-items: start;
}

.principles {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-4);
}

.principle-card {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  padding: var(--space-5);
  border-radius: var(--radius-lg);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.principle-icon {
  width: 36px;
  height: 36px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-sm);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.principle-icon--green {
  background: var(--success-soft);
  color: var(--success-ink);
}

.principle-icon--amber {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.principle-card h4 {
  margin: 0 0 5px;
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.principle-card p {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
  color: var(--text-tertiary);
}

.modal-summary {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-2);
  margin-bottom: var(--space-4);
}

.modal-summary div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  border: 1px solid var(--border-subtle);
}

.modal-summary span {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.modal-summary strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.field-label {
  display: block;
  margin-bottom: 6px;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
}

.modal-textarea {
  display: block;
  width: 100%;
  resize: vertical;
  min-height: 96px;
  padding: 11px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-default);
  background: var(--surface-control);
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.modal-textarea:focus {
  outline: none;
  border-color: var(--border-accent);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.modal-hint {
  margin-top: var(--space-3);
}

@media (max-width: 1080px) {
  .component-grid,
  .approval-grid,
  .token-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .token-highlights {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .principles {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .panel,
  .hero {
    padding: var(--space-5);
  }

  .hero__stats {
    flex: 1 1 100%;
    min-width: 0;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .hero__stats div {
    grid-template-columns: 1fr;
  }

  .token-highlights {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .toast-grid,
  .metric-row,
  .modal-summary {
    grid-template-columns: minmax(0, 1fr);
  }

  .hero__stats {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (prefers-reduced-motion: reduce) {
  .panel,
  .variant-btn,
  .tone-btn {
    transition: none;
  }
}
</style>