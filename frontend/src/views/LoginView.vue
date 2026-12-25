<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowRight, Moon, ShieldCheck, Sun, Workflow } from '@lucide/vue'
import { ApiError } from '@/api'
import { GlassSurface, MagneticButton, applyTheme, resolveTheme } from '@/design-system'
import type { ThemeMode } from '@/design-system'
import { syncDynamicRoutes } from '@/router/dynamicRoutes'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const username = ref('')
const password = ref('')
const submitting = ref(false)
const errorMessage = ref('')
const theme = ref<ThemeMode>(resolveTheme())
const usernameInput = ref<HTMLInputElement | null>(null)
const passwordInput = ref<HTMLInputElement | null>(null)

const themeActionLabel = computed(() =>
  theme.value === 'dark' ? '切换为浅色主题' : '切换为深色主题',
)

function toggleTheme() {
  const next: ThemeMode = theme.value === 'dark' ? 'light' : 'dark'
  applyTheme(next, { persist: true })
  theme.value = next
}

function resolveRedirectTarget(): string {
  const raw = typeof route.query.redirect === 'string' ? route.query.redirect : ''
  if (!raw || !raw.startsWith('/') || raw.startsWith('//')) return auth.firstAccessiblePath
  if (raw === '/login' || raw.startsWith('/login?') || raw.startsWith('/login/')) {
    return auth.firstAccessiblePath
  }
  const resolved = router.resolve(raw)
  if (resolved.name === 'not-found' || resolved.name === 'forbidden' || resolved.name === 'home') {
    return auth.firstAccessiblePath
  }
  return raw
}

async function handleSubmit() {
  if (submitting.value) return
  errorMessage.value = ''
  const name = username.value.trim()
  if (!name || !password.value) {
    errorMessage.value = '请输入账号和密码'
    void nextTick(() => {
      if (!name) usernameInput.value?.focus()
      else passwordInput.value?.focus()
    })
    return
  }
  submitting.value = true
  try {
    await auth.login(name, password.value)
    syncDynamicRoutes(router, auth.menus)
    await router.replace(resolveRedirectTarget())
  } catch (error) {
    errorMessage.value =
      error instanceof ApiError ? error.message : '登录失败，请稍后重试'
    password.value = ''
    void nextTick(() => passwordInput.value?.focus())
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-page__ambient" aria-hidden="true"></div>

    <header class="login-top">
      <div class="login-brand">
        <span class="login-brand__mark" aria-hidden="true">
          <Workflow :size="20" :stroke-width="1.8" />
        </span>
        <div class="login-brand__copy">
          <strong>OA 协同办公</strong>
          <span>Workflow Workspace</span>
        </div>
      </div>
      <button
        type="button"
        class="login-theme-toggle"
        :aria-label="themeActionLabel"
        :title="themeActionLabel"
        @click="toggleTheme"
      >
        <Sun v-if="theme === 'dark'" :size="18" :stroke-width="1.75" aria-hidden="true" />
        <Moon v-else :size="18" :stroke-width="1.75" aria-hidden="true" />
      </button>
    </header>

    <main class="login-main">
      <GlassSurface class="login-card" variant="strong" radius="card" :glow="true">
        <div class="login-card__body">
          <span class="login-eyebrow">
            <ShieldCheck :size="15" :stroke-width="1.9" aria-hidden="true" />
            RBAC · JWT 安全登录
          </span>
          <h1>欢迎回来</h1>
          <p class="login-lead">
            登录后系统将根据你的角色实时下发动态菜单与按钮权限，无需重新登录即可生效。
          </p>

          <form class="login-form" novalidate :aria-busy="submitting || undefined" @submit.prevent="handleSubmit">
            <label class="field" for="login-username">
              <span class="field__label">账号</span>
              <input
                id="login-username"
                ref="usernameInput"
                v-model="username"
                class="field__input"
                name="username"
                type="text"
                autocomplete="username"
                autocapitalize="none"
                spellcheck="false"
                placeholder="请输入登录账号"
                data-testid="login-username"
                :disabled="submitting"
                :aria-invalid="errorMessage ? 'true' : undefined"
                :aria-describedby="errorMessage ? 'login-error' : undefined"
              />
            </label>

            <label class="field" for="login-password">
              <span class="field__label">密码</span>
              <input
                id="login-password"
                ref="passwordInput"
                v-model="password"
                class="field__input"
                name="password"
                type="password"
                autocomplete="current-password"
                placeholder="请输入密码"
                data-testid="login-password"
                :disabled="submitting"
                :aria-invalid="errorMessage ? 'true' : undefined"
                :aria-describedby="errorMessage ? 'login-error' : undefined"
              />
            </label>

            <p
              v-if="errorMessage"
              id="login-error"
              class="login-error"
              role="alert"
              data-testid="login-error"
            >
              {{ errorMessage }}
            </p>

            <MagneticButton
              type="submit"
              size="lg"
              block
              :loading="submitting"
              :disabled="submitting"
              data-testid="login-submit"
            >
              登录
              <ArrowRight :size="17" :stroke-width="1.9" aria-hidden="true" />
            </MagneticButton>
          </form>

          <p class="login-note">
            账号由管理员分配；连续登录失败、账号停用或角色变更都会由后端实时校验。
          </p>
        </div>
      </GlassSurface>

      <p class="login-foot">OA 工作流协同办公系统 · Task3.3 动态菜单与按钮权限</p>
    </main>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background-color: var(--bg-base);
  color: var(--text-primary);
}

.login-page__ambient {
  position: absolute;
  inset: 0;
  overflow: hidden;
  pointer-events: none;
  background:
    radial-gradient(58% 46% at 8% -4%, var(--env-aurora-1), transparent 72%),
    radial-gradient(48% 44% at 94% 8%, var(--env-aurora-3), transparent 70%),
    radial-gradient(54% 48% at 50% 110%, var(--env-aurora-2), transparent 72%);
  animation: login-aurora-drift var(--duration-ambient) var(--ease-standard) infinite alternate;
}

.login-page__ambient::before {
  content: '';
  position: absolute;
  inset: 0;
  background-image: var(--env-noise-texture);
  background-size: 180px 180px;
  opacity: var(--env-noise-opacity);
  mix-blend-mode: soft-light;
}

.login-page__ambient::after {
  content: '';
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(var(--env-grid-line) 1px, transparent 1px),
    linear-gradient(90deg, var(--env-grid-line) 1px, transparent 1px);
  background-size: 56px 56px;
  -webkit-mask-image: radial-gradient(ellipse 82% 68% at 50% 34%, var(--text-primary) 6%, transparent 76%);
  mask-image: radial-gradient(ellipse 82% 68% at 50% 34%, var(--text-primary) 6%, transparent 76%);
}

@keyframes login-aurora-drift {
  from {
    transform: scale(1) translate3d(0, 0, 0);
    opacity: 0.9;
  }

  to {
    transform: scale(1.04) translate3d(0, -1%, 0);
    opacity: 1;
  }
}

.login-top {
  position: relative;
  z-index: 1;
  width: min(1120px, 100%);
  margin: 0 auto;
  padding: var(--space-6) var(--space-5) 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
}

.login-brand {
  display: flex;
  align-items: center;
  gap: var(--space-3);
}

.login-brand__mark {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  background: linear-gradient(135deg, var(--accent-blue), var(--accent-blue-deep-2));
  color: var(--text-on-accent);
  box-shadow: var(--shadow-accent);
}

.login-brand__copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.25;
}

.login-brand__copy strong {
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
}

.login-brand__copy span {
  font-size: 10px;
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--text-tertiary);
}

.login-theme-toggle {
  width: 40px;
  height: 40px;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-circle);
  background: var(--surface-control);
  color: var(--text-secondary);
  box-shadow: var(--shadow-xs);
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-spring);
}

.login-theme-toggle:hover {
  color: var(--text-primary);
  background: var(--surface-control-hover);
  border-color: var(--border-strong);
}

.login-theme-toggle:active {
  transform: scale(var(--press-scale));
}

.login-main {
  position: relative;
  z-index: 1;
  flex: 1;
  width: min(480px, 100%);
  margin: 0 auto;
  padding: var(--space-8) var(--space-5) var(--space-10);
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: var(--space-5);
}

.login-card {
  width: 100%;
  box-shadow: var(--glass-inner-highlight), var(--glass-shadow-float);
}

.login-card__body {
  padding: var(--space-8);
}

.login-eyebrow {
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

.login-card h1 {
  margin: var(--space-4) 0 var(--space-2);
  font-family: var(--font-display);
  font-size: var(--font-size-3xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.login-lead {
  margin: 0 0 var(--space-6);
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.field {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.field__label {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
  letter-spacing: var(--letter-spacing-wide);
}

.field__input {
  width: 100%;
  height: 46px;
  padding: 0 var(--space-4);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-base);
  outline: none;
  transition:
    border-color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    box-shadow var(--duration-fast) var(--ease-standard);
}

.field__input::placeholder {
  color: var(--text-quaternary);
}

.field__input:hover {
  border-color: var(--border-strong);
  background: var(--surface-control-hover);
}

.field__input:focus-visible {
  border-color: var(--focus-ring);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.field__input:disabled {
  opacity: 0.6;
}

.login-error {
  margin: 0;
  padding: 10px 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
  line-height: 1.5;
}

.login-form :deep(.magnetic-button) {
  margin-top: var(--space-1);
}

.login-note {
  margin: var(--space-5) 0 0;
  padding-top: var(--space-4);
  border-top: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.login-foot {
  margin: 0;
  text-align: center;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  letter-spacing: var(--letter-spacing-wide);
}

@media (max-width: 560px) {
  .login-top {
    padding: var(--space-4) var(--space-4) 0;
  }

  .login-main {
    padding: var(--space-5) var(--space-4) var(--space-8);
  }

  .login-card__body {
    padding: var(--space-6) var(--space-5);
  }

  .login-card h1 {
    font-size: var(--font-size-2xl);
  }
}

@media (prefers-reduced-motion: reduce) {
  .login-page__ambient {
    animation: none;
  }

  .login-theme-toggle,
  .field__input {
    transition: none;
  }

  .login-theme-toggle:active {
    transform: none;
  }
}
</style>