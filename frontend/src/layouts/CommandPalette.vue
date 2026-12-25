<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import type { Component } from 'vue'
import { useRouter } from 'vue-router'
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
  ArrowDown,
  ArrowUp,
  Bell,
  CornerDownLeft,
  LogOut,
  Moon,
  Search,
  SearchX,
  Sun,
} from '@lucide/vue'
import { GlassSurface, lockScroll, springPresets, unlockScroll } from '@/design-system'
import type { ThemeMode } from '@/design-system/theme'
import { useAuthStore } from '@/stores/auth'

type CommandGroup = '页面' | '快捷操作'

interface PaletteCommand {
  id: string
  group: CommandGroup
  label: string
  description: string
  keywords: string[]
  icon: Component
  run: () => void
}

const props = defineProps<{
  open: boolean
  theme: ThemeMode
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  'toggle-theme': []
  'open-notifications': []
  logout: []
}>()

const router = useRouter()
const authStore = useAuthStore()
const reducedMotion = useReducedMotion()

const query = ref('')
const activeIndex = ref(0)
const inputRef = ref<HTMLInputElement | null>(null)

let scrollLocked = false
let returnFocusTo: HTMLElement | null = null

const commands = computed<PaletteCommand[]>(() => {
  const navigationCommands: PaletteCommand[] = authStore.navItems.map((item) => ({
    id: `nav-${item.to}`,
    group: '页面',
    label: item.label,
    description: `跳转到${item.label} · ${item.hint}`,
    keywords: [...item.keywords, item.label, item.hint],
    icon: item.icon,
    run: () => {
      emit('update:open', false)
      void router.push(item.to)
    },
  }))

  const themeLabel = props.theme === 'dark' ? '切换为浅色主题' : '切换为深色主题'

  return [
    ...navigationCommands,
    {
      id: 'theme-toggle',
      group: '快捷操作',
      label: themeLabel,
      description: `当前为${props.theme === 'dark' ? '暗色' : '亮色'}主题，切换后自动保存`,
      keywords: ['主题', '深浅色', '外观', 'theme', 'dark', 'light', 'toggle'],
      icon: props.theme === 'dark' ? Sun : Moon,
      run: () => {
        emit('toggle-theme')
        emit('update:open', false)
      },
    },
    {
      id: 'open-notifications',
      group: '快捷操作',
      label: '打开实时通知',
      description: '查看 SSE 实时连接状态与最近收到的审批提醒',
      keywords: ['通知', '消息', '实时', '胶囊', 'dynamic island', 'toast', 'notification'],
      icon: Bell,
      run: () => {
        emit('update:open', false)
        emit('open-notifications')
      },
    },
    {
      id: 'logout',
      group: '快捷操作',
      label: '退出登录',
      description: '撤销刷新令牌、清理本地会话与动态路由，返回登录页',
      keywords: ['退出', '登出', '注销', '切换账号', 'logout', 'sign out'],
      icon: LogOut,
      run: () => {
        emit('update:open', false)
        emit('logout')
      },
    },
  ]
})

const filteredCommands = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  if (!keyword) return commands.value
  return commands.value.filter((command) =>
    [command.label, command.description, ...command.keywords].some((text) =>
      text.toLowerCase().includes(keyword),
    ),
  )
})

const overlayInitial = computed(() => (reducedMotion.value ? false : { opacity: 0 }))
const overlayAnimate = { opacity: 1 }
const overlayTransition = computed(() =>
  reducedMotion.value
    ? { duration: 0 }
    : { duration: 0.2, ease: [0.2, 0, 0, 1] as const },
)

const panelInitial = computed(() =>
  reducedMotion.value ? false : { opacity: 0, scale: 0.96, y: -12 },
)
const panelAnimate = { opacity: 1, scale: 1, y: 0 }
const panelTransition = computed(() =>
  reducedMotion.value ? { duration: 0 } : springPresets.modal,
)

function syncScrollLock(open: boolean) {
  if (open && !scrollLocked) {
    lockScroll()
    scrollLocked = true
  } else if (!open && scrollLocked) {
    unlockScroll()
    scrollLocked = false
  }
}

function moveActive(step: number) {
  const total = filteredCommands.value.length
  if (total === 0) return
  activeIndex.value = (activeIndex.value + step + total) % total
  void nextTick(() => {
    document.getElementById(`command-option-${activeIndex.value}`)?.scrollIntoView({
      block: 'nearest',
    })
  })
}

function execute(command?: PaletteCommand) {
  const target = command ?? filteredCommands.value[activeIndex.value]
  if (!target) return
  target.run()
}

function handleInputKeydown(event: KeyboardEvent) {
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    moveActive(1)
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    moveActive(-1)
  } else if (event.key === 'Home' && filteredCommands.value.length > 0) {
    event.preventDefault()
    activeIndex.value = 0
  } else if (event.key === 'End' && filteredCommands.value.length > 0) {
    event.preventDefault()
    activeIndex.value = filteredCommands.value.length - 1
  } else if (event.key === 'Enter') {
    event.preventDefault()
    execute()
  }
}

watch(query, () => {
  activeIndex.value = 0
})

watch(filteredCommands, (list) => {
  if (activeIndex.value >= list.length) {
    activeIndex.value = Math.max(0, list.length - 1)
  }
})

watch(
  () => props.open,
  async (open) => {
    syncScrollLock(open)
    if (open) {
      const active = document.activeElement
      returnFocusTo =
        active instanceof HTMLElement && active !== document.body
          ? active
          : document.querySelector<HTMLElement>('.command-trigger')
      query.value = ''
      activeIndex.value = 0
      await nextTick()
      inputRef.value?.focus({ preventScroll: true })
    } else if (returnFocusTo && returnFocusTo.isConnected) {
      const target = returnFocusTo
      returnFocusTo = null
      await nextTick()
      target.focus({ preventScroll: true })
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  if (scrollLocked) {
    unlockScroll()
    scrollLocked = false
  }
})
</script>

<template>
  <DialogRoot :open="open" @update:open="emit('update:open', $event)">
    <DialogPortal>
      <DialogOverlay as-child>
        <motion.div
          class="command-overlay"
          :initial="overlayInitial"
          :animate="overlayAnimate"
          :transition="overlayTransition"
          aria-hidden="true"
        />
      </DialogOverlay>

      <DialogContent as-child aria-modal="true">
        <motion.div
          class="command-panel"
          :initial="panelInitial"
          :animate="panelAnimate"
          :transition="panelTransition"
        >
          <GlassSurface class="command-panel__surface" variant="strong" radius="card">
            <DialogTitle class="sr-only">命令面板</DialogTitle>
            <DialogDescription class="sr-only">
              搜索并跳转到已授权页面，或执行主题切换、打开实时通知与退出登录等快捷操作。
            </DialogDescription>

            <div class="command-panel__search">
              <Search
                class="command-panel__search-icon"
                :size="19"
                :stroke-width="1.75"
                aria-hidden="true"
              />
              <input
                ref="inputRef"
                v-model="query"
                class="command-panel__input"
                type="text"
                role="combobox"
                aria-label="搜索命令"
                :aria-expanded="filteredCommands.length > 0"
                :aria-controls="filteredCommands.length > 0 ? 'command-listbox' : undefined"
                aria-autocomplete="list"
                :aria-activedescendant="
                  filteredCommands.length > 0 ? `command-option-${activeIndex}` : undefined
                "
                placeholder="搜索页面、操作或关键词…"
                autocomplete="off"
                spellcheck="false"
                @keydown="handleInputKeydown"
              />
              <kbd class="command-panel__esc">Esc</kbd>
            </div>

            <div
              v-if="filteredCommands.length > 0"
              id="command-listbox"
              class="command-panel__list"
              role="listbox"
              aria-label="可用命令"
              data-lenis-prevent
            >
              <template v-for="(command, index) in filteredCommands" :key="command.id">
                <p
                  v-if="index === 0 || filteredCommands[index - 1]?.group !== command.group"
                  class="command-group-label"
                  role="presentation"
                >
                  {{ command.group }}
                </p>
                <button
                  :id="`command-option-${index}`"
                  type="button"
                  tabindex="-1"
                  class="command-item"
                  :class="{ 'is-active': index === activeIndex }"
                  role="option"
                  :aria-selected="index === activeIndex"
                  @pointermove="activeIndex = index"
                  @click="execute(command)"
                >
                  <span class="command-item__icon" aria-hidden="true">
                    <component :is="command.icon" :size="17" :stroke-width="1.75" />
                  </span>
                  <span class="command-item__copy">
                    <strong>{{ command.label }}</strong>
                    <small>{{ command.description }}</small>
                  </span>
                  <CornerDownLeft
                    v-if="index === activeIndex"
                    class="command-item__enter"
                    :size="15"
                    :stroke-width="1.75"
                    aria-hidden="true"
                  />
                </button>
              </template>
            </div>

            <div v-else class="command-empty" role="status">
              <SearchX :size="22" :stroke-width="1.5" aria-hidden="true" />
              <strong>没有找到匹配的命令</strong>
              <span>换个关键词试试，或按 Esc 关闭命令面板</span>
            </div>

            <footer class="command-panel__footer">
              <span class="command-hint">
                <kbd><ArrowUp :size="12" :stroke-width="1.75" aria-hidden="true" /></kbd>
                <kbd><ArrowDown :size="12" :stroke-width="1.75" aria-hidden="true" /></kbd>
                选择
              </span>
              <span class="command-hint">
                <kbd><CornerDownLeft :size="12" :stroke-width="1.75" aria-hidden="true" /></kbd>
                执行
              </span>
              <span class="command-hint command-hint--right">OA Command · ⌘K</span>
            </footer>
          </GlassSurface>
        </motion.div>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>

<style scoped>
.command-overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-command);
  background: var(--overlay-scrim);
  backdrop-filter: blur(var(--blur-sm));
  -webkit-backdrop-filter: blur(var(--blur-sm));
}

.command-panel {
  position: fixed;
  top: min(15vh, 132px);
  left: 0;
  right: 0;
  margin: 0 auto;
  z-index: calc(var(--z-command) + 1);
  width: min(620px, calc(100vw - 2 * var(--space-4)));
  height: fit-content;
  outline: none;
}

.command-panel__surface {
  width: 100%;
  overflow: hidden;
  box-shadow: var(--glass-inner-highlight), var(--glass-shadow-float);
}

.command-panel__search {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-height: 58px;
  padding: 0 var(--space-4) 0 var(--space-5);
  border-bottom: 1px solid var(--border-subtle);
  transition: background-color var(--duration-fast) var(--ease-standard);
}

.command-panel__search:focus-within {
  background: var(--surface-hover);
  box-shadow: inset 0 -2px 0 var(--focus-ring);
}

.command-panel__search-icon {
  flex: none;
  color: var(--accent-blue-ink);
}

.command-panel__input {
  flex: 1;
  min-width: 0;
  height: 56px;
  padding: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-medium);
  letter-spacing: var(--letter-spacing-tight);
}

.command-panel__input::placeholder {
  color: var(--text-tertiary);
  font-weight: var(--font-weight-regular);
}

.command-panel__esc,
.command-panel__footer kbd {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 22px;
  padding: 0 6px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  font-size: 10px;
  font-weight: var(--font-weight-medium);
  line-height: 1;
}

.command-panel__list {
  max-height: min(480px, 62vh);
  padding: var(--space-2);
  overflow-y: auto;
  overscroll-behavior: contain;
}

.command-group-label {
  margin: 10px 10px 4px;
  font-size: 10px;
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--text-tertiary);
}

.command-group-label:first-child {
  margin-top: 4px;
}

.command-item {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  width: 100%;
  padding: 9px 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--text-primary);
  text-align: left;
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.command-item.is-active {
  background: var(--accent-blue-soft);
  border-color: var(--border-accent);
}

.command-item__icon {
  width: 34px;
  height: 34px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-secondary);
}

.command-item.is-active .command-item__icon {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft-hover);
  color: var(--accent-blue-ink);
}

.command-item__copy {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.command-item__copy strong {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.command-item__copy small {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
}

.command-item__enter {
  flex: none;
  color: var(--accent-blue-ink);
}

.command-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: var(--space-10) var(--space-5);
  color: var(--text-tertiary);
  text-align: center;
}

.command-empty strong {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
}

.command-empty span {
  font-size: var(--font-size-sm);
}

.command-panel__footer {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  padding: 10px 16px;
  border-top: 1px solid var(--border-subtle);
  background: var(--surface-content);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.command-hint {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.command-hint--right {
  margin-left: auto;
  letter-spacing: var(--letter-spacing-wide);
  text-transform: uppercase;
}

@media (max-width: 560px) {
  .command-panel {
    top: 10px;
    width: calc(100vw - 2 * var(--space-3));
  }

  .command-panel__footer {
    gap: var(--space-3);
    padding: 9px 12px;
  }

  .command-hint--right {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .command-item {
    transition: none;
  }
}
</style>