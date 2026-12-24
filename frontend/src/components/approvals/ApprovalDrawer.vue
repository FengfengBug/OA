<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import type { Component } from 'vue'
import { motion, useReducedMotion } from 'motion-v'
import {
  DialogContent,
  DialogDescription,
  DialogOverlay,
  DialogPortal,
  DialogRoot,
  DialogTitle,
} from 'reka-ui'
import {
  ArrowRightLeft,
  CheckCircle,
  Info,
  TriangleAlert,
  UserPlus,
  X,
  XCircle,
} from '@lucide/vue'
import MagneticButton from '@/design-system/MagneticButton.vue'
import { lockScroll, springPresets, unlockScroll } from '@/design-system'
import type { TodoTaskItem } from '@/api/workflow'
import ApprovalFlowPanel from './ApprovalFlowPanel.vue'
import {
  APPROVAL_ACTIONS,
  APPROVAL_ACTION_PHRASES,
  MAX_ADD_SIGN_USERS,
  MAX_COMMENT_LENGTH,
  MAX_TARGET_NODE_LENGTH,
  parsePositiveUserId,
  parseSignUserTokens,
} from './approval-actions'
import type {
  ApprovalAction,
  ApprovalActionMeta,
  ApprovalActionPayload,
  RejectTargetMode,
} from './approval-actions'
import {
  describeTodoFlags,
  formatDateTime,
  resolveInitiatorName,
  resolveProcessMeta,
} from './approval-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    task: TodoTaskItem | null
    canApprove?: boolean
    canReject?: boolean
    canTransfer?: boolean
    canAddSign?: boolean
    canViewFlow?: boolean
    submitting?: boolean
    error?: string
    currentUserId?: number | null
  }>(),
  {
    canApprove: false,
    canReject: false,
    canTransfer: false,
    canAddSign: false,
    canViewFlow: false,
    submitting: false,
    error: '',
    currentUserId: null,
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: ApprovalActionPayload]
  'clear-error': []
}>()

const reducedMotion = useReducedMotion()

const mode = ref<ApprovalAction>('approve')
const comment = ref('')
const rejectTargetMode = ref<RejectTargetMode>('terminate')
const targetNode = ref('')
const targetUserInput = ref('')
const signUsersInput = ref('')
const formError = ref('')

const targetNodeInput = ref<HTMLInputElement | null>(null)
const targetUserInputRef = ref<HTMLInputElement | null>(null)
const signUsersInputRef = ref<HTMLInputElement | null>(null)

const modeIcons: Record<ApprovalAction, Component> = {
  approve: CheckCircle,
  reject: XCircle,
  transfer: ArrowRightLeft,
  'add-sign': UserPlus,
}

let scrollLocked = false

function syncScrollLock(open: boolean) {
  if (open && !scrollLocked) {
    lockScroll()
    scrollLocked = true
  } else if (!open && scrollLocked) {
    unlockScroll()
    scrollLocked = false
  }
}

watch(() => props.open, syncScrollLock, { immediate: true })

onBeforeUnmount(() => {
  if (scrollLocked) {
    unlockScroll()
    scrollLocked = false
  }
})

const permissionByAction = computed<Record<ApprovalAction, boolean>>(() => ({
  approve: props.canApprove,
  reject: props.canReject,
  transfer: props.canTransfer,
  'add-sign': props.canAddSign,
}))

const permittedModes = computed<ApprovalActionMeta[]>(() =>
  APPROVAL_ACTIONS.filter((meta) => permissionByAction.value[meta.value]),
)

const blockedReasons = computed<Record<ApprovalAction, string>>(() => {
  const reasons: Record<ApprovalAction, string> = {
    approve: '',
    reject: '',
    transfer: '',
    'add-sign': '',
  }
  const task = props.task
  if (!task) return reasons
  if (task.suspended) {
    reasons.approve = '流程定义已挂起，暂不可办理。'
    reasons.reject = '流程定义已挂起，暂不可办理。'
    reasons.transfer = '流程定义已挂起，暂不可办理。'
    reasons['add-sign'] = '流程定义已挂起，暂不可办理。'
    return reasons
  }
  if (task.delegationState === 'PENDING') {
    reasons.transfer = '委派任务处理中，被委派人完成前不可转办。'
    reasons['add-sign'] = '委派任务处理中，被委派人完成前不可加签。'
  }
  if (task.addSignTask && !reasons.transfer) {
    reasons.transfer = '当前任务存在加签参与人，待全部同意前不可转办。'
  }
  return reasons
})

const executableModes = computed(() =>
  permittedModes.value.filter((meta) => !blockedReasons.value[meta.value]),
)

const hasExecutableMode = computed(() => executableModes.value.length > 0)
const activeMeta = computed(() => permittedModes.value.find((meta) => meta.value === mode.value))
const isModeAllowed = computed(() => !blockedReasons.value[mode.value])
const activeBlockedReason = computed(
  () => blockedReasons.value[mode.value] || '当前账号没有可用的审批办理权限，仅可查看任务信息。',
)
const displayError = computed(() => formError.value || props.error)

const parsedSignUsers = computed(() => parseSignUserTokens(signUsersInput.value))

const currentPhrases = computed(() => APPROVAL_ACTION_PHRASES[mode.value])
const commentLabel = computed(() => {
  switch (mode.value) {
    case 'reject':
      return '驳回意见（可选）'
    case 'transfer':
      return '转办说明（可选）'
    case 'add-sign':
      return '加签说明（可选）'
    default:
      return '审批意见（可选）'
  }
})
const commentPlaceholder = computed(() => {
  switch (mode.value) {
    case 'reject':
      return '说明驳回原因或补充整改要求…'
    case 'transfer':
      return '说明转办原因，便于对方快速接手…'
    case 'add-sign':
      return '说明需要协助复核的内容…'
    default:
      return '填写审批意见，或点击上方常用语快速填入…'
  }
})
const submitLabel = computed(() => {
  switch (mode.value) {
    case 'reject':
      return rejectTargetMode.value === 'return' ? '确认退回节点' : '确认驳回'
    case 'transfer':
      return '确认转办'
    case 'add-sign':
      return '确认加签'
    default:
      return '确认同意'
  }
})
const submitVariant = computed(() => (mode.value === 'reject' ? 'danger' : 'primary'))

const processMeta = computed(() =>
  props.task ? resolveProcessMeta(props.task) : { label: '审批流程', shortLabel: '审批' },
)
const initiator = computed(() => (props.task ? resolveInitiatorName(props.task) : '未知发起人'))
const taskFlags = computed(() => (props.task ? describeTodoFlags(props.task) : []))

const overlayAnimate = computed(() => ({ opacity: props.open ? 1 : 0 }))
const panelAnimate = computed(() => ({
  opacity: props.open ? 1 : 0,
  x: props.open ? 0 : reducedMotion.value ? 0 : 48,
}))
const overlayTransition = computed(() =>
  reducedMotion.value ? { duration: 0 } : { duration: 0.2, ease: [0.2, 0, 0, 1] },
)
const panelTransition = computed(() =>
  reducedMotion.value ? { duration: 0 } : springPresets.modal,
)

function clearForm() {
  formError.value = ''
  comment.value = ''
  rejectTargetMode.value = 'terminate'
  targetNode.value = ''
  targetUserInput.value = ''
  signUsersInput.value = ''
}

function resetState() {
  clearForm()
  const preferred =
    executableModes.value.find((meta) => meta.value === 'approve') ?? executableModes.value[0]
  mode.value = preferred?.value ?? permittedModes.value[0]?.value ?? 'approve'
}

watch(
  () => [props.open, props.task?.taskId],
  ([open]) => {
    if (open) resetState()
  },
  { immediate: true },
)

watch([mode, comment, rejectTargetMode, targetNode, targetUserInput, signUsersInput], () => {
  if (formError.value) formError.value = ''
  if (props.error) emit('clear-error')
})

function requestClose() {
  if (props.submitting) return
  emit('update:open', false)
}

function handleOpenChange(value: boolean) {
  if (!value) {
    requestClose()
    return
  }
  emit('update:open', true)
}

function handlePointerDownOutside(event: Event) {
  if (props.submitting) event.preventDefault()
}

function handleEscapeKeyDown(event: KeyboardEvent) {
  if (props.submitting) event.preventDefault()
}

function selectMode(next: ApprovalAction) {
  if (props.submitting || next === mode.value) return
  if (blockedReasons.value[next]) return
  mode.value = next
  clearForm()
}

function handleModeKeydown(event: KeyboardEvent) {
  if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return
  event.preventDefault()
  const allowed = executableModes.value
  if (allowed.length === 0) return
  const currentIndex = allowed.findIndex((meta) => meta.value === mode.value)
  const delta = event.key === 'ArrowRight' ? 1 : -1
  const next = allowed[(Math.max(currentIndex, 0) + delta + allowed.length) % allowed.length]
  if (next) {
    selectMode(next.value)
    const target = document.querySelector<HTMLButtonElement>(
      `[data-testid="drawer-mode-${next.value}"]`,
    )
    target?.focus()
  }
}

function togglePhrase(phrase: string) {
  if (props.submitting) return
  comment.value = comment.value.trim() === phrase ? '' : phrase
}

function fail(message: string, focusTarget?: 'targetNode' | 'targetUser' | 'signUsers') {
  formError.value = message
  void nextTick(() => {
    if (focusTarget === 'targetNode') targetNodeInput.value?.focus()
    else if (focusTarget === 'targetUser') targetUserInputRef.value?.focus()
    else if (focusTarget === 'signUsers') signUsersInputRef.value?.focus()
  })
}

function buildPayload(): ApprovalActionPayload | null {
  const task = props.task
  if (!task) return null
  if (!isModeAllowed.value) {
    fail(activeBlockedReason.value)
    return null
  }

  const trimmedComment = comment.value.trim()
  if (trimmedComment.length > MAX_COMMENT_LENGTH) {
    fail(`意见长度不能超过 ${MAX_COMMENT_LENGTH} 字。`)
    return null
  }

  const payload: ApprovalActionPayload = {
    action: mode.value,
    taskId: task.taskId,
  }
  if (trimmedComment) payload.comment = trimmedComment

  if (mode.value === 'reject' && rejectTargetMode.value === 'return') {
    const node = targetNode.value.trim()
    if (!node) {
      fail('请输入退回节点 ID。', 'targetNode')
      return null
    }
    if (node.length > MAX_TARGET_NODE_LENGTH) {
      fail(`退回节点 ID 长度不能超过 ${MAX_TARGET_NODE_LENGTH} 个字符。`, 'targetNode')
      return null
    }
    if (node === task.taskDefinitionKey) {
      fail('退回节点不能是当前节点，请填写前序用户任务节点 ID。', 'targetNode')
      return null
    }
    payload.targetNode = node
  }

  if (mode.value === 'transfer') {
    const target = parsePositiveUserId(targetUserInput.value)
    if (target === null) {
      fail('请输入有效的目标用户 ID（正整数）。', 'targetUser')
      return null
    }
    const assignee = parsePositiveUserId(task.assigneeId)
    if (assignee !== null && target === assignee) {
      fail('目标用户不能是当前办理人。', 'targetUser')
      return null
    }
    payload.targetUser = target
  }

  if (mode.value === 'add-sign') {
    const { ids, invalidTokens } = parsedSignUsers.value
    if (invalidTokens.length > 0) {
      fail(`加签用户 ID 格式有误：${invalidTokens.join('、')}，请输入正整数并用逗号或空格分隔。`, 'signUsers')
      return null
    }
    if (ids.length === 0) {
      fail('请输入至少一个加签用户 ID。', 'signUsers')
      return null
    }
    if (ids.length > MAX_ADD_SIGN_USERS) {
      fail(`一次最多加签 ${MAX_ADD_SIGN_USERS} 个用户。`, 'signUsers')
      return null
    }
    if (props.currentUserId !== null && ids.includes(props.currentUserId)) {
      fail('不能给自己加签。', 'signUsers')
      return null
    }
    const assignee = parsePositiveUserId(task.assigneeId)
    if (assignee !== null && ids.includes(assignee)) {
      fail('加签用户不能包含当前办理人。', 'signUsers')
      return null
    }
    payload.users = ids
  }

  return payload
}

function handleSubmit() {
  if (props.submitting) return
  formError.value = ''
  const payload = buildPayload()
  if (!payload) return
  emit('submit', payload)
}
</script>

<template>
  <DialogRoot :open="open" @update:open="handleOpenChange">
    <DialogPortal force-mount>
      <DialogOverlay as-child force-mount>
        <motion.div
          class="approval-drawer__overlay"
          :initial="false"
          :animate="overlayAnimate"
          :transition="overlayTransition"
          aria-hidden="true"
        />
      </DialogOverlay>

      <DialogContent
        as-child
        force-mount
        aria-modal="true"
        @pointer-down-outside="handlePointerDownOutside"
        @escape-key-down="handleEscapeKeyDown"
      >
        <motion.div
          class="approval-drawer__panel"
          :initial="false"
          :animate="panelAnimate"
          :transition="panelTransition"
          :aria-hidden="!open || undefined"
          :inert="!open || undefined"
          data-testid="approval-drawer"
        >
          <DialogTitle v-if="!task" class="sr-only">审批办理</DialogTitle>
          <DialogDescription v-if="!task" class="sr-only">审批办理抽屉</DialogDescription>
          <template v-if="task">
            <header class="approval-drawer__header">
              <div class="approval-drawer__heading">
                <span class="approval-drawer__eyebrow">
                  <span class="approval-drawer__eyebrow-dot" aria-hidden="true"></span>
                  审批办理 · {{ processMeta.shortLabel }}
                </span>
                <DialogTitle class="approval-drawer__title">{{ task.taskName }}</DialogTitle>
                <DialogDescription class="approval-drawer__description">
                  {{ processMeta.label }} · 业务标识
                  <span class="approval-drawer__mono">{{ task.businessKey }}</span>
                </DialogDescription>
              </div>
              <button
                type="button"
                class="approval-drawer__close"
                aria-label="关闭审批抽屉"
                :disabled="submitting"
                data-testid="drawer-close"
                @click="requestClose"
              >
                <X :size="18" :stroke-width="1.75" aria-hidden="true" />
              </button>
            </header>

            <div class="approval-drawer__summary" data-testid="drawer-summary">
              <div class="approval-drawer__person">
                <span class="approval-drawer__avatar" aria-hidden="true">
                  {{ initiator.slice(0, 1) }}
                </span>
                <div class="approval-drawer__person-text">
                  <strong>{{ initiator }}</strong>
                  <span>发起 · 到达 {{ formatDateTime(task.createdAt) }}</span>
                </div>
              </div>
              <div v-if="taskFlags.length" class="approval-drawer__flags">
                <span v-for="flag in taskFlags" :key="flag" class="approval-drawer__flag">
                  {{ flag }}
                </span>
              </div>
              <dl class="approval-drawer__meta">
                <div>
                  <dt>当前节点</dt>
                  <dd>{{ task.taskName }}</dd>
                </div>
                <div>
                  <dt>流程实例</dt>
                  <dd class="approval-drawer__mono">{{ task.processInstanceId }}</dd>
                </div>
              </dl>
            </div>

            <form
              v-if="hasExecutableMode"
              id="approval-drawer-form"
              class="approval-drawer__form"
              novalidate
              @submit.prevent="handleSubmit"
            >
              <div class="approval-drawer__body" data-lenis-prevent>
                <ApprovalFlowPanel
                  class="approval-drawer__flow"
                  :process-instance-id="task.processInstanceId"
                  :open="open"
                  :can-view="canViewFlow"
                />
                <div class="approval-drawer__modes" role="tablist" aria-label="办理方式">
                  <button
                    v-for="meta in permittedModes"
                    :key="meta.value"
                    type="button"
                    role="tab"
                    class="approval-drawer__mode"
                    :class="{
                      'is-active': mode === meta.value,
                      'is-danger': meta.value === 'reject' && mode === meta.value,
                    }"
                    :aria-selected="mode === meta.value"
                    :disabled="submitting || Boolean(blockedReasons[meta.value])"
                    :title="blockedReasons[meta.value] || meta.shortDescription"
                    :data-testid="`drawer-mode-${meta.value}`"
                    @click="selectMode(meta.value)"
                    @keydown="handleModeKeydown($event)"
                  >
                    <component :is="modeIcons[meta.value]" :size="15" :stroke-width="1.9" aria-hidden="true" />
                    {{ meta.label }}
                  </button>
                </div>

                <div v-if="activeMeta" class="approval-drawer__mode-hint">
                  <span>{{ activeMeta.shortDescription }}</span>
                </div>

                <div v-if="mode === 'approve'" class="approval-drawer__section" data-testid="drawer-approve-panel">
                  <div class="approval-drawer__notice approval-drawer__notice--info">
                    <Info :size="15" :stroke-width="1.8" aria-hidden="true" />
                    <span v-if="task.addSignTask">
                      当前为加签任务，全部参与人同意后流程才会推进；同意后将记录你的审批意见。
                    </span>
                    <span v-else-if="task.delegationState === 'PENDING'">
                      当前为委派任务，同意后任务将退回原办理人确认，再由原办理人决定是否推进流程。
                    </span>
                    <span v-else>同意后流程将推进至下一节点，审批意见会写入流程记录。</span>
                  </div>
                </div>

                <div v-else-if="mode === 'reject'" class="approval-drawer__section" data-testid="drawer-reject-panel">
                  <fieldset class="approval-drawer__fieldset">
                    <legend class="approval-drawer__label">驳回方式</legend>
                    <label class="approval-drawer__choice" :class="{ 'is-active': rejectTargetMode === 'terminate' }">
                      <input
                        v-model="rejectTargetMode"
                        type="radio"
                        name="reject-target-mode"
                        value="terminate"
                        :disabled="submitting"
                        data-testid="reject-mode-terminate"
                      />
                      <span>
                        <strong>终止流程</strong>
                        <small>不指定回退节点，流程实例立即终止且无法恢复</small>
                      </span>
                    </label>
                    <label class="approval-drawer__choice" :class="{ 'is-active': rejectTargetMode === 'return' }">
                      <input
                        v-model="rejectTargetMode"
                        type="radio"
                        name="reject-target-mode"
                        value="return"
                        :disabled="submitting"
                        data-testid="reject-mode-return"
                      />
                      <span>
                        <strong>退回节点</strong>
                        <small>流程退回指定用户任务节点重新办理</small>
                      </span>
                    </label>
                  </fieldset>

                  <div
                    v-if="rejectTargetMode === 'terminate'"
                    class="approval-drawer__notice approval-drawer__notice--danger"
                    data-testid="reject-terminate-warning"
                  >
                    <TriangleAlert :size="15" :stroke-width="1.8" aria-hidden="true" />
                    <span>驳回后流程实例将终止，且无法恢复；审批记录会保留本次驳回意见。</span>
                  </div>

                  <label v-else class="approval-drawer__field">
                    <span class="approval-drawer__label">退回节点 ID <em>必填</em></span>
                    <input
                      ref="targetNodeInput"
                      v-model="targetNode"
                      type="text"
                      class="approval-drawer__input"
                      :maxlength="MAX_TARGET_NODE_LENGTH"
                      placeholder="如 deptLeaderApprove"
                      autocomplete="off"
                      spellcheck="false"
                      :disabled="submitting"
                      data-testid="reject-target-node-input"
                    />
                    <span class="approval-drawer__hint">
                      填写当前流程定义中的用户任务节点 ID（BPMN userTask id），不能是当前节点
                      <code>{{ task.taskDefinitionKey }}</code>。
                    </span>
                  </label>
                </div>

                <div v-else-if="mode === 'transfer'" class="approval-drawer__section" data-testid="drawer-transfer-panel">
                  <label class="approval-drawer__field">
                    <span class="approval-drawer__label">目标办理人用户 ID <em>必填</em></span>
                    <input
                      ref="targetUserInputRef"
                      v-model="targetUserInput"
                      type="text"
                      inputmode="numeric"
                      class="approval-drawer__input"
                      placeholder="如 16003"
                      autocomplete="off"
                      :disabled="submitting"
                      data-testid="transfer-target-input"
                    />
                    <span class="approval-drawer__hint">
                      目标用户须为启用状态且不能是当前办理人；转办后任务办理人将永久变更。
                    </span>
                  </label>
                  <div class="approval-drawer__notice approval-drawer__notice--info">
                    <Info :size="15" :stroke-width="1.8" aria-hidden="true" />
                    <span>转办不会推进流程，仅将当前任务交给目标用户继续办理。</span>
                  </div>
                </div>

                <div v-else class="approval-drawer__section" data-testid="drawer-add-sign-panel">
                  <label class="approval-drawer__field">
                    <span class="approval-drawer__label">加签用户 ID <em>必填</em></span>
                    <input
                      ref="signUsersInputRef"
                      v-model="signUsersInput"
                      type="text"
                      class="approval-drawer__input"
                      placeholder="如 16003, 16004（逗号或空格分隔）"
                      autocomplete="off"
                      :disabled="submitting"
                      data-testid="add-sign-users-input"
                    />
                    <span class="approval-drawer__hint">
                      一次可加签 1~{{ MAX_ADD_SIGN_USERS }} 人，重复 ID 自动去重；不能包含自己、当前办理人或已在加签中的用户。
                    </span>
                  </label>

                  <div
                    v-if="parsedSignUsers.ids.length > 0 || parsedSignUsers.invalidTokens.length > 0"
                    class="approval-drawer__sign-preview"
                    data-testid="add-sign-preview"
                  >
                    <span class="approval-drawer__label">已识别 {{ parsedSignUsers.ids.length }} 人</span>
                    <div class="approval-drawer__sign-chips">
                      <span v-for="id in parsedSignUsers.ids" :key="id" class="approval-drawer__id-chip">
                        {{ id }}
                      </span>
                      <span v-if="parsedSignUsers.invalidTokens.length > 0" class="approval-drawer__invalid-chip">
                        无效：{{ parsedSignUsers.invalidTokens.join('、') }}
                      </span>
                    </div>
                  </div>

                  <div class="approval-drawer__notice approval-drawer__notice--info">
                    <Info :size="15" :stroke-width="1.8" aria-hidden="true" />
                    <span>加签后原办理人仍需同意；全部参与人同意后任务才会推进，任一参与人可驳回。</span>
                  </div>
                </div>

                <div class="approval-drawer__comment">
                  <div class="approval-drawer__comment-head">
                    <label class="approval-drawer__label" for="approval-drawer-comment">
                      {{ commentLabel }}
                    </label>
                    <span class="approval-drawer__counter" data-testid="drawer-comment-count">
                      {{ comment.length }} / {{ MAX_COMMENT_LENGTH }}
                    </span>
                  </div>
                  <div class="approval-drawer__phrases" role="group" aria-label="常用语">
                    <button
                      v-for="phrase in currentPhrases"
                      :key="phrase"
                      type="button"
                      class="approval-drawer__phrase"
                      :class="{ 'is-active': comment.trim() === phrase }"
                      :disabled="submitting"
                      data-testid="drawer-phrase-chip"
                      @click="togglePhrase(phrase)"
                    >
                      {{ phrase }}
                    </button>
                  </div>
                  <textarea
                    id="approval-drawer-comment"
                    v-model="comment"
                    class="approval-drawer__textarea"
                    rows="4"
                    :maxlength="MAX_COMMENT_LENGTH"
                    :placeholder="commentPlaceholder"
                    :disabled="submitting"
                    data-testid="drawer-comment-input"
                  ></textarea>
                  <span class="approval-drawer__hint">
                    点击常用语可快速填入并继续编辑；留空时按系统默认意见处理。
                  </span>
                </div>

                <div
                  v-if="displayError"
                  class="approval-drawer__notice approval-drawer__notice--danger"
                  role="alert"
                  data-testid="approval-drawer-error"
                >
                  <TriangleAlert :size="15" :stroke-width="1.8" aria-hidden="true" />
                  <span>{{ displayError }}</span>
                </div>
              </div>

              <footer class="approval-drawer__footer">
                <span class="approval-drawer__footer-hint">
                  {{ submitting ? '正在提交，请稍候…' : '提交后不可撤销，请确认内容。' }}
                </span>
                <div class="approval-drawer__footer-actions">
                  <MagneticButton
                    variant="ghost"
                    size="sm"
                    :magnetic="false"
                    :disabled="submitting"
                    data-testid="drawer-cancel"
                    @click="requestClose"
                  >
                    取消
                  </MagneticButton>
                  <MagneticButton
                    :variant="submitVariant"
                    size="sm"
                    type="submit"
                    :magnetic="false"
                    :loading="submitting"
                    data-testid="drawer-submit"
                  >
                    {{ submitLabel }}
                  </MagneticButton>
                </div>
              </footer>
            </form>

            <template v-else>
              <div class="approval-drawer__body" data-lenis-prevent>
                <ApprovalFlowPanel
                  class="approval-drawer__flow"
                  :process-instance-id="task.processInstanceId"
                  :open="open"
                  :can-view="canViewFlow"
                />
                <div class="approval-drawer__notice approval-drawer__notice--warning" data-testid="drawer-readonly">
                  <TriangleAlert :size="15" :stroke-width="1.8" aria-hidden="true" />
                  <span>{{ isModeAllowed ? activeBlockedReason : blockedReasons[mode] || activeBlockedReason }}</span>
                </div>
              </div>
              <footer class="approval-drawer__footer">
                <span class="approval-drawer__footer-hint">当前任务仅支持查看。</span>
                <div class="approval-drawer__footer-actions">
                  <MagneticButton
                    variant="secondary"
                    size="sm"
                    :magnetic="false"
                    data-testid="drawer-cancel"
                    @click="requestClose"
                  >
                    关闭
                  </MagneticButton>
                </div>
              </footer>
            </template>
          </template>
        </motion.div>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>

<style scoped>
.approval-drawer__overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-drawer);
  background: var(--overlay-scrim);
  backdrop-filter: blur(var(--blur-sm));
  -webkit-backdrop-filter: blur(var(--blur-sm));
}

.approval-drawer__overlay[data-state='closed'] {
  pointer-events: none !important;
}

.approval-drawer__panel {
  position: fixed;
  top: var(--space-3);
  right: var(--space-3);
  bottom: var(--space-3);
  z-index: calc(var(--z-drawer) + 1);
  width: min(560px, calc(100vw - var(--space-6)));
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: var(--radius-card);
  background-color: var(--glass-fallback-bg);
  background-image: var(--glass-bg-strong);
  border: 1px solid var(--glass-border-strong);
  box-shadow: var(--glass-inner-highlight), var(--glass-shadow-float);
  backdrop-filter: var(--glass-blur);
  -webkit-backdrop-filter: var(--glass-blur);
  color: var(--text-primary);
}

.approval-drawer__panel[data-state='closed'] {
  pointer-events: none;
}

.approval-drawer__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-5) var(--space-5) var(--space-3);
}

.approval-drawer__heading {
  min-width: 0;
}

.approval-drawer__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: var(--space-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
}

.approval-drawer__eyebrow-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.approval-drawer__title {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  line-height: var(--line-height-tight);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.approval-drawer__description {
  margin: var(--space-2) 0 0;
  font-size: 13px;
  line-height: var(--line-height-normal);
  color: var(--text-tertiary);
}

.approval-drawer__mono {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
  letter-spacing: var(--letter-spacing-normal);
  overflow-wrap: anywhere;
}

.approval-drawer__close {
  width: 32px;
  height: 32px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-circle);
  background: var(--surface-control);
  color: var(--text-secondary);
  transition: var(--transition-colors);
}

.approval-drawer__close:hover:not(:disabled) {
  color: var(--text-primary);
  background: var(--surface-control-hover);
  border-color: var(--border-default);
}

.approval-drawer__close:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.approval-drawer__summary {
  margin: 0 var(--space-5);
  padding: var(--space-4);
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  border-radius: var(--radius-md);
  background: var(--surface-content);
  border: 1px solid var(--border-subtle);
}

.approval-drawer__person {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-width: 0;
}

.approval-drawer__avatar {
  width: 34px;
  height: 34px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: linear-gradient(135deg, var(--accent-blue-deep), var(--accent-teal));
  border: 1px solid var(--glass-border);
  color: var(--text-on-accent);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
}

.approval-drawer__person-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.approval-drawer__person-text strong {
  color: var(--text-primary);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
}

.approval-drawer__person-text span {
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  font-variant-numeric: tabular-nums;
}

.approval-drawer__flags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.approval-drawer__flag {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: var(--radius-pill);
  background: var(--warning-soft);
  color: var(--warning-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.approval-drawer__meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
  margin: 0;
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-subtle);
}

.approval-drawer__meta div {
  min-width: 0;
}

.approval-drawer__meta dt {
  margin: 0 0 3px;
  color: var(--text-quaternary);
  font-size: var(--font-size-xs);
  letter-spacing: var(--letter-spacing-wide);
}

.approval-drawer__meta dd {
  margin: 0;
  color: var(--text-secondary);
  font-size: 13px;
  overflow-wrap: anywhere;
}

.approval-drawer__form {
  display: flex;
  flex-direction: column;
  min-height: 0;
  flex: 1;
}

.approval-drawer__body {
  flex: 1;
  min-height: 0;
  padding: var(--space-4) var(--space-5);
  overflow-y: auto;
  overscroll-behavior: contain;
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.approval-drawer__flow {
  flex: none;
}

.approval-drawer__modes {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
  padding: 4px;
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  border: 1px solid var(--border-subtle);
}

.approval-drawer__mode {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 34px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-tertiary);
  font-size: 13px;
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
  transition: var(--transition-colors), transform var(--duration-fast) var(--ease-spring);
}

.approval-drawer__mode:hover:not(:disabled):not(.is-active) {
  color: var(--text-primary);
  background: var(--surface-hover);
}

.approval-drawer__mode.is-active {
  background: var(--accent-blue);
  color: var(--text-on-accent);
  box-shadow: var(--shadow-accent);
}

.approval-drawer__mode.is-active.is-danger {
  background: var(--danger);
  box-shadow: 0 8px 22px color-mix(in srgb, var(--danger) 30%, transparent);
}

.approval-drawer__mode:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.approval-drawer__mode-hint {
  margin-top: calc(-1 * var(--space-2));
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.approval-drawer__section {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.approval-drawer__notice {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  font-size: 13px;
  line-height: var(--line-height-normal);
  overflow-wrap: anywhere;
}

.approval-drawer__notice svg {
  flex: none;
  margin-top: 2px;
}

.approval-drawer__notice--info {
  background: var(--accent-blue-soft);
  border-color: color-mix(in srgb, var(--accent-blue) 30%, transparent);
  color: var(--accent-blue-ink);
}

.approval-drawer__notice--danger {
  background: var(--danger-soft);
  border-color: color-mix(in srgb, var(--danger) 32%, transparent);
  color: var(--danger-ink);
}

.approval-drawer__notice--warning {
  background: var(--warning-soft);
  border-color: color-mix(in srgb, var(--warning) 32%, transparent);
  color: var(--warning-ink);
}

.approval-drawer__fieldset {
  margin: 0;
  padding: 0;
  border: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.approval-drawer__choice {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-control);
  cursor: pointer;
  transition: var(--transition-colors);
}

.approval-drawer__choice:hover {
  border-color: var(--border-default);
}

.approval-drawer__choice.is-active {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft);
}

.approval-drawer__choice input {
  margin-top: 3px;
  accent-color: var(--accent-blue);
}

.approval-drawer__choice span {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.approval-drawer__choice strong {
  color: var(--text-primary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
}

.approval-drawer__choice small {
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
}

.approval-drawer__field,
.approval-drawer__comment {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.approval-drawer__label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
}

.approval-drawer__label em {
  font-style: normal;
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.approval-drawer__input,
.approval-drawer__textarea {
  width: 100%;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  transition: var(--transition-colors);
}

.approval-drawer__input {
  height: 40px;
  padding: 0 var(--space-3);
}

.approval-drawer__textarea {
  padding: var(--space-3);
  resize: vertical;
  min-height: 104px;
}

.approval-drawer__input::placeholder,
.approval-drawer__textarea::placeholder {
  color: var(--text-quaternary);
}

.approval-drawer__input:focus-visible,
.approval-drawer__textarea:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 1px;
  border-color: var(--border-accent);
}

.approval-drawer__input:disabled,
.approval-drawer__textarea:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.approval-drawer__hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
}

.approval-drawer__hint code {
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
}

.approval-drawer__comment-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
}

.approval-drawer__counter {
  color: var(--text-quaternary);
  font-size: var(--font-size-sm);
  font-variant-numeric: tabular-nums;
}

.approval-drawer__phrases {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.approval-drawer__phrase {
  display: inline-flex;
  align-items: center;
  min-height: 28px;
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
  text-align: left;
  transition: var(--transition-colors);
}

.approval-drawer__phrase:hover:not(:disabled) {
  color: var(--text-primary);
  border-color: var(--border-default);
  background: var(--surface-control-hover);
}

.approval-drawer__phrase.is-active {
  color: var(--accent-blue-ink);
  background: var(--accent-blue-soft);
  border-color: var(--border-accent);
}

.approval-drawer__phrase:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.approval-drawer__sign-preview {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-content);
  border: 1px solid var(--border-subtle);
}

.approval-drawer__sign-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.approval-drawer__id-chip,
.approval-drawer__invalid-chip {
  display: inline-flex;
  align-items: center;
  min-height: 24px;
  padding: 2px 9px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.approval-drawer__id-chip {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-variant-numeric: tabular-nums;
}

.approval-drawer__invalid-chip {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.approval-drawer__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-5);
  border-top: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

.approval-drawer__footer-hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.approval-drawer__footer-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin-left: auto;
}

@media (max-width: 560px) {
  .approval-drawer__panel {
    top: 0;
    right: 0;
    bottom: 0;
    width: 100%;
    border-radius: 0;
    border-left: 0;
    border-right: 0;
  }

  .approval-drawer__header {
    padding: var(--space-4) var(--space-4) var(--space-3);
  }

  .approval-drawer__summary {
    margin: 0 var(--space-4);
  }

  .approval-drawer__body {
    padding: var(--space-3) var(--space-4);
  }

  .approval-drawer__footer {
    padding: var(--space-3) var(--space-4);
  }

  .approval-drawer__footer-hint {
    display: none;
  }

  .approval-drawer__footer-actions {
    width: 100%;
  }

  .approval-drawer__footer-actions > * {
    flex: 1;
  }

  .approval-drawer__meta {
    grid-template-columns: 1fr;
  }
}
</style>