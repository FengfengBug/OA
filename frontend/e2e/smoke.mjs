#!/usr/bin/env node
/**
 * Task9.2 前端 E2E smoke（真实 Chromium/Edge + CDP，零第三方依赖）。
 * Task9.4 起扩展可访问性、键盘操作与 prefers-reduced-motion 真实浏览器检查。
 *
 * 运行前置：
 *   - 后端已启动并加载 frontend/e2e/smoke-seed.sql 提供的临时账号；
 *   - 前端 Vite 开发服务器已启动（默认 http://127.0.0.1:5173）。
 * 推荐直接使用 scripts/e2e-smoke.ps1 一键启动/清理整套环境。
 *
 * 环境变量：
 *   OA_E2E_BASE_URL       默认 http://127.0.0.1:5173
 *   OA_E2E_USERNAME       默认 e2e_smoke_admin
 *   OA_E2E_PASSWORD       默认 DashE2e#2026
 *   OA_E2E_EDGE_PATH      默认 Windows Edge 路径，可按本机安装位置覆盖
 *   OA_E2E_CDP_PORT       默认 9333
 *   OA_E2E_HEADLESS       false 时打开可见浏览器便于排查，默认 true
 */

import { spawn, spawnSync } from 'node:child_process'
import { existsSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

const BASE_URL = (process.env.OA_E2E_BASE_URL ?? 'http://127.0.0.1:5173').replace(/\/+$/, '')
const USERNAME = process.env.OA_E2E_USERNAME ?? 'e2e_smoke_admin'
const PASSWORD = process.env.OA_E2E_PASSWORD ?? 'DashE2e#2026'
const CDP_PORT = Number(process.env.OA_E2E_CDP_PORT ?? 9333)
const EDGE_PATH =
  process.env.OA_E2E_EDGE_PATH ??
  'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'
const HEADLESS = process.env.OA_E2E_HEADLESS !== 'false'
const TIMEOUT = 30_000

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

function log(message) {
  console.log(`[e2e-smoke] ${message}`)
}

function assert(condition, message) {
  if (!condition) throw new Error(message)
}

function toUrl(pathname) {
  return `${BASE_URL}${pathname.startsWith('/') ? pathname : `/${pathname}`}`
}

function visibleExpr(selector) {
  return `(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!el) return false;
    const style = getComputedStyle(el);
    return style.display !== 'none' && style.visibility !== 'hidden' && el.getClientRects().length > 0;
  })()`
}

function pathIsExpr(pathname) {
  return `window.location.pathname === ${JSON.stringify(pathname)}`
}

function textExpr(selector) {
  return `(document.querySelector(${JSON.stringify(selector)})?.textContent?.trim() ?? '')`
}

function unlabeledInteractiveExpr(scopeSelector = 'body') {
  return `(() => {
    const root = document.querySelector(${JSON.stringify(scopeSelector)}) ?? document;
    const visible = (el) => {
      if (el.getClientRects().length === 0) return false;
      if (getComputedStyle(el).visibility === 'hidden') return false;
      if (el.closest('[inert], [aria-hidden="true"]')) return false;
      return true;
    };
    const nameOf = (el) => {
      const aria = el.getAttribute('aria-label');
      if (aria && aria.trim()) return aria.trim();
      const labelledby = el.getAttribute('aria-labelledby');
      if (labelledby) {
        const t = labelledby
          .split(/\\s+/)
          .map((id) => document.getElementById(id)?.textContent?.trim() ?? '')
          .join(' ')
          .trim();
        if (t) return t;
      }
      if (el.labels) {
        const t = Array.from(el.labels)
          .map((label) => label.textContent?.trim() ?? '')
          .join(' ')
          .trim();
        if (t) return t;
      }
      const text = (el.innerText ?? el.textContent ?? '').trim();
      if (text) return text;
      const title = el.getAttribute('title');
      if (title && title.trim()) return title.trim();
      return '';
    };
    return Array.from(
      root.querySelectorAll('button, a[href], input:not([type="hidden"]), select, textarea, [role="button"]'),
    )
      .filter(visible)
      .map((el) => ({
        tag: el.tagName.toLowerCase(),
        name: nameOf(el),
        testid: el.getAttribute('data-testid') ?? '',
        text: (el.textContent ?? '').trim().slice(0, 40),
      }))
      .filter((item) => !item.name);
  })()`
}

function setInputExpr(selector, value) {
  return `(() => {
    const el = document.querySelector(${JSON.stringify(selector)});
    if (!(el instanceof HTMLInputElement)) return false;
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')?.set;
    setter?.call(el, ${JSON.stringify(value)});
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    return true;
  })()`
}

async function waitForHttp(url, timeout = 15_000) {
  const start = Date.now()
  let lastError = null
  while (Date.now() - start < timeout) {
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(2000) })
      if (response.ok) return
      lastError = new Error(`HTTP ${response.status}`)
    } catch (error) {
      lastError = error
    }
    await sleep(150)
  }
  throw new Error(`无法连接 ${url}：${lastError?.message ?? '超时'}`)
}

class CdpClient {
  constructor(webSocketUrl) {
    this.webSocketUrl = webSocketUrl
    this.nextId = 1
    this.pending = new Map()
    this.handlers = new Map()
    this.ws = null
  }

  async open() {
    await new Promise((resolve, reject) => {
      const ws = new WebSocket(this.webSocketUrl)
      this.ws = ws
      ws.addEventListener('open', () => resolve())
      ws.addEventListener('error', () => reject(new Error('CDP WebSocket 连接失败')))
      ws.addEventListener('message', (event) => this.handleMessage(event.data))
    })
  }

  handleMessage(raw) {
    let message
    try {
      message = JSON.parse(String(raw))
    } catch {
      return
    }
    if (message.id) {
      const pending = this.pending.get(message.id)
      if (!pending) return
      this.pending.delete(message.id)
      if (message.error) {
        pending.reject(new Error(`${pending.method}: ${message.error.message ?? JSON.stringify(message.error)}`))
      } else {
        pending.resolve(message.result ?? {})
      }
      return
    }
    if (message.method) {
      const listeners = this.handlers.get(message.method) ?? []
      for (const listener of listeners) {
        try {
          listener(message.params ?? {})
        } catch {
          // 诊断收集回调不阻断主流程
        }
      }
    }
  }

  send(method, params = {}) {
    const id = this.nextId++
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject, method })
      try {
        this.ws.send(JSON.stringify({ id, method, params }))
      } catch (error) {
        this.pending.delete(id)
        reject(error)
      }
    })
  }

  on(method, listener) {
    const list = this.handlers.get(method) ?? []
    list.push(listener)
    this.handlers.set(method, list)
  }

  close() {
    try {
      this.ws?.close()
    } catch {
      // 忽略关闭异常
    }
  }
}

function startBrowser(profileDir) {
  const args = [
    ...(HEADLESS ? ['--headless=new'] : []),
    '--disable-gpu',
    '--disable-extensions',
    '--disable-background-networking',
    '--disable-component-update',
    '--disable-sync',
    '--no-first-run',
    '--no-default-browser-check',
    '--disable-features=Translate,msEdgeSidebar',
    `--remote-debugging-port=${CDP_PORT}`,
    '--remote-debugging-address=127.0.0.1',
    `--user-data-dir=${profileDir}`,
    '--window-size=1440,1000',
    'about:blank',
  ]
  const child = spawn(EDGE_PATH, args, { stdio: 'ignore', windowsHide: true })
  child.on('error', (error) => {
    log(`浏览器启动失败：${error.message}`)
  })
  return child
}

async function waitForPageTarget(timeout = TIMEOUT) {
  const start = Date.now()
  while (Date.now() - start < timeout) {
    try {
      const response = await fetch(`http://127.0.0.1:${CDP_PORT}/json/list`, {
        signal: AbortSignal.timeout(2000),
      })
      if (response.ok) {
        const targets = await response.json()
        const page = targets.find(
          (target) => target.type === 'page' && typeof target.webSocketDebuggerUrl === 'string',
        )
        if (page) return page.webSocketDebuggerUrl
      }
    } catch {
      // 浏览器尚未就绪
    }
    await sleep(200)
  }
  throw new Error(`等待 CDP 页面目标超时（端口 ${CDP_PORT}）`)
}

async function main() {
  const startedAt = Date.now()
  const steps = []
  const diagnostics = {
    exceptions: [],
    consoleErrors: [],
    logErrors: [],
    badResponses: [],
  }

  assert(existsSync(EDGE_PATH), `未找到 Edge 可执行文件：${EDGE_PATH}（可通过 OA_E2E_EDGE_PATH 指定）`)
  await waitForHttp(toUrl('/login'))

  const profileDir = mkdtempSync(join(tmpdir(), 'oa-e2e-edge-'))
  let browser = null
  let cdp = null
  let failed = false

  try {
    browser = startBrowser(profileDir)
    const wsUrl = await waitForPageTarget()
    cdp = new CdpClient(wsUrl)
    await cdp.open()

    cdp.on('Runtime.exceptionThrown', ({ exceptionDetails }) => {
      diagnostics.exceptions.push(
        exceptionDetails?.exception?.description ?? exceptionDetails?.text ?? 'unknown exception',
      )
    })
    cdp.on('Runtime.consoleAPICalled', ({ type, args }) => {
      if (type !== 'error') return
      diagnostics.consoleErrors.push(
        (args ?? [])
          .map((arg) => arg.value ?? arg.description ?? arg.preview?.description ?? '')
          .join(' '),
      )
    })
    cdp.on('Log.entryAdded', ({ entry }) => {
      if (entry?.level !== 'error') return
      diagnostics.logErrors.push({ text: entry.text ?? '', url: entry.url ?? '' })
    })
    cdp.on('Network.responseReceived', ({ response }) => {
      if ((response?.status ?? 0) >= 400) {
        diagnostics.badResponses.push({ status: response.status, url: response.url ?? '' })
      }
    })

    await Promise.all([
      cdp.send('Page.enable'),
      cdp.send('Runtime.enable'),
      cdp.send('Log.enable'),
      cdp.send('Network.enable'),
    ])
    await cdp.send('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1000,
      deviceScaleFactor: 1,
      mobile: false,
    })

    async function evaluate(expression) {
      const result = await cdp.send('Runtime.evaluate', {
        expression,
        awaitPromise: true,
        returnByValue: true,
      })
      if (result.exceptionDetails) {
        throw new Error(
          result.exceptionDetails.exception?.description ??
            result.exceptionDetails.text ??
            '页面脚本执行异常',
        )
      }
      return result.result?.value
    }

    async function waitFor(expression, label, timeout = TIMEOUT) {
      const start = Date.now()
      let lastError = null
      while (Date.now() - start < timeout) {
        try {
          if (await evaluate(expression)) return
        } catch (error) {
          lastError = error
        }
        await sleep(120)
      }
      const reason = lastError ? `；最后错误：${lastError.message}` : ''
      throw new Error(`等待超时：${label}${reason}`)
    }

    async function expectVisible(selector, label, timeout = TIMEOUT) {
      await waitFor(visibleExpr(selector), label, timeout)
    }

    async function expectPath(pathname, label = `路由 ${pathname}`, timeout = TIMEOUT) {
      await waitFor(pathIsExpr(pathname), label, timeout)
    }

    async function click(selector, label = selector) {
      await expectVisible(selector, `元素可见：${label}`)
      const clicked = await evaluate(`(() => {
        const el = document.querySelector(${JSON.stringify(selector)});
        if (!el) return false;
        el.click();
        return true;
      })()`)
      assert(clicked, `点击失败：${label}`)
      await sleep(100)
    }

    async function fillInput(selector, value, label = selector) {
      await expectVisible(selector, `输入框可见：${label}`)
      const filled = await evaluate(setInputExpr(selector, value))
      assert(filled, `填写输入框失败：${label}`)
      await sleep(60)
    }

    async function pressKey(key, code, virtualKeyCode, modifiers = 0) {
      await cdp.send('Input.dispatchKeyEvent', {
        type: 'rawKeyDown',
        key,
        code,
        windowsVirtualKeyCode: virtualKeyCode,
        nativeVirtualKeyCode: virtualKeyCode,
        modifiers,
      })
      await cdp.send('Input.dispatchKeyEvent', {
        type: 'keyUp',
        key,
        code,
        windowsVirtualKeyCode: virtualKeyCode,
        nativeVirtualKeyCode: virtualKeyCode,
        modifiers,
      })
    }

    async function pressNativeKey(key, code, virtualKeyCode, modifiers = 0) {
      const text = key === 'Enter' ? '\r' : undefined
      await cdp.send('Input.dispatchKeyEvent', {
        type: 'keyDown',
        key,
        code,
        text,
        unmodifiedText: text,
        windowsVirtualKeyCode: virtualKeyCode,
        nativeVirtualKeyCode: virtualKeyCode,
        modifiers,
      })
      await cdp.send('Input.dispatchKeyEvent', {
        type: 'keyUp',
        key,
        code,
        windowsVirtualKeyCode: virtualKeyCode,
        nativeVirtualKeyCode: virtualKeyCode,
        modifiers,
      })
    }

    async function focus(selector, label = selector) {
      await expectVisible(selector, `可聚焦元素：${label}`)
      const focused = await evaluate(`(() => {
        const el = document.querySelector(${JSON.stringify(selector)});
        if (!(el instanceof HTMLElement)) return false;
        el.focus({ preventScroll: true });
        return true;
      })()`)
      assert(focused, `聚焦失败：${label}`)
      await sleep(60)
    }

    async function assertAccessibleNames(scopeSelector, label) {
      const missing = await evaluate(unlabeledInteractiveExpr(scopeSelector))
      assert(
        Array.isArray(missing) && missing.length === 0,
        `${label} 存在缺少可访问名称的可见交互元素：${JSON.stringify(missing)}`,
      )
    }

    function pass(step) {
      steps.push(step)
      log(`✔ ${step}`)
    }

    // 1. 未登录访问受保护页面 → 登录页带上 redirect
    await cdp.send('Page.navigate', { url: toUrl('/dashboard') })
    await waitFor(pathIsExpr('/login'), '未登录访问 /dashboard 重定向到 /login')
    await waitFor(
      `new URLSearchParams(window.location.search).get('redirect') === '/dashboard'`,
      '登录页保留 redirect=/dashboard',
    )
    await expectVisible('[data-testid="login-username"]', '登录表单渲染')
    assert(
      (await evaluate(`document.documentElement.lang`)) === 'zh-CN',
      '页面缺少 zh-CN 语言声明',
    )
    assert(
      (await evaluate(`document.title`)) === '登录 · OA 协同办公',
      `登录页标题不符合预期：${await evaluate(`document.title`)}`,
    )
    assert(
      await evaluate(`document.querySelector('main.login-main') !== null`),
      '登录页缺少 main 主内容地标',
    )
    assert(
      await evaluate(`(() => {
        const username = document.querySelector('[data-testid="login-username"]');
        const password = document.querySelector('[data-testid="login-password"]');
        return Boolean(username?.labels?.[0]?.textContent?.includes('账号')) &&
          Boolean(password?.labels?.[0]?.textContent?.includes('密码'));
      })()`),
      '登录输入框缺少程序关联的可见标签',
    )
    await assertAccessibleNames('.login-page', '登录页')
    pass('未登录守卫重定向并保留 redirect 参数，登录页标题/地标/标签完整')

    // 2. 空表单本地校验
    await click('[data-testid="login-submit"]', '登录按钮')
    await expectVisible('[data-testid="login-error"]', '空表单错误提示')
    assert(
      (await evaluate(textExpr('[data-testid="login-error"]'))) === '请输入账号和密码',
      '空表单提示文案不符合预期',
    )
    assert(
      (await evaluate(`(() => {
        const username = document.querySelector('[data-testid="login-username"]');
        const password = document.querySelector('[data-testid="login-password"]');
        const error = document.querySelector('[data-testid="login-error"]');
        return error?.getAttribute('role') === 'alert' &&
          error?.id === 'login-error' &&
          username?.getAttribute('aria-invalid') === 'true' &&
          password?.getAttribute('aria-invalid') === 'true' &&
          username?.getAttribute('aria-describedby') === 'login-error' &&
          password?.getAttribute('aria-describedby') === 'login-error';
      })()`)),
      '空表单错误未通过 role=alert 与 aria-describedby 关联输入框',
    )
    await waitFor(
      `document.activeElement === document.querySelector('[data-testid="login-username"]')`,
      '空表单校验后聚焦首个缺失输入框',
    )
    await pressNativeKey('Tab', 'Tab', 9)
    await waitFor(
      `document.activeElement === document.querySelector('[data-testid="login-password"]')`,
      '键盘 Tab 从账号移动到密码输入框',
    )
    const loginFocusStyle = await evaluate(`(() => {
      const el = document.activeElement;
      if (!(el instanceof HTMLElement)) return null;
      const style = getComputedStyle(el);
      return {
        focusVisible: el.matches(':focus-visible'),
        borderColor: style.borderColor,
        boxShadow: style.boxShadow,
      };
    })()`)
    assert(
      loginFocusStyle?.focusVisible === true &&
        (loginFocusStyle.boxShadow !== 'none' || loginFocusStyle.borderColor !== 'rgb(0, 0, 0)'),
      `密码输入框缺少可见键盘焦点指示：${JSON.stringify(loginFocusStyle)}`,
    )
    pass('空账号密码本地校验正确，错误以 role=alert/aria-describedby 关联并聚焦首个缺失项，Tab 可见焦点正常')

    // 3. 错误密码 → 后端 401 统一提示且清空密码
    await fillInput('[data-testid="login-username"]', USERNAME, '账号')
    await fillInput('[data-testid="login-password"]', 'WrongSmoke#1', '密码')
    await click('[data-testid="login-submit"]', '登录按钮')
    await waitFor(
      `document.querySelector('[data-testid="login-error"]')?.textContent?.trim() === '用户名或密码错误'`,
      '错误密码提示',
    )
    assert(
      (await evaluate(`document.querySelector('[data-testid="login-password"]')?.value ?? ''`)) === '',
      '登录失败后密码未清空',
    )
    await waitFor(
      `document.activeElement === document.querySelector('[data-testid="login-password"]')`,
      '登录失败后焦点回到密码输入框',
    )
    assert(
      (await evaluate(`document.querySelector('[data-testid="login-username"]')?.getAttribute('aria-describedby') === 'login-error'`)),
      '登录失败后输入框未关联错误提示',
    )
    pass('错误密码返回统一错误提示、清空密码、关联错误并聚焦密码输入框')

    // 4. 正确账号登录 → 动态路由与看板页
    await fillInput('[data-testid="login-password"]', PASSWORD, '密码')
    await click('[data-testid="login-submit"]', '登录按钮')
    await expectPath('/dashboard', '登录后跳转 /dashboard')
    await expectVisible('[data-testid="dashboard-page"]', '数据看板页面')
    await waitFor(
      `(() => {
        const page = document.querySelector('[data-testid="dashboard-page"]');
        if (!page) return false;
        if (document.querySelector('[data-testid="dashboard-forbidden"]')) return false;
        if (document.querySelectorAll('[data-testid$="-loading"]').length > 0) return false;
        if (document.querySelector('[data-testid="approval-error"], [data-testid="trend-error"]')) return false;
        return Boolean(document.querySelector('[data-testid="approval-empty"]')) &&
          Boolean(document.querySelector('[data-testid="trend-empty"]'));
      })()`,
      '看板空数据态加载完成',
    )
    const userChip = await evaluate(textExpr('[data-testid="current-user-chip"]'))
    assert(userChip === 'E2E 冒烟管理员', `顶栏用户名称不符合预期：${userChip}`)
    const navHrefs = await evaluate(
      `Array.from(document.querySelectorAll('#app-sidebar a.nav-item')).map((a) => a.getAttribute('href'))`,
    )
    assert(
      Array.isArray(navHrefs) && navHrefs.includes('/dashboard') && navHrefs.includes('/design-system'),
      `侧栏动态菜单未按预期渲染：${JSON.stringify(navHrefs)}`,
    )
    assert(
      (await evaluate(`document.title`)) === '数据看板 · OA 协同办公',
      `看板页标题未更新：${await evaluate(`document.title`)}`,
    )
    const shellLandmarks = await evaluate(`(() => {
      const skip = document.querySelector('.skip-link');
      const main = document.querySelector('main#main-content');
      const announcer = document.querySelector('[data-testid="route-announcer"]');
      const sidebar = document.querySelector('aside#app-sidebar');
      return {
        skipHref: skip?.getAttribute('href') ?? '',
        skipText: skip?.textContent?.trim() ?? '',
        mainTabindex: main?.getAttribute('tabindex') ?? '',
        announcerRole: announcer?.getAttribute('role') ?? '',
        announcerLive: announcer?.getAttribute('aria-live') ?? '',
        sidebarLabel: sidebar?.getAttribute('aria-label') ?? '',
      };
    })()`)
    assert(
      shellLandmarks.skipHref === '#main-content' &&
        shellLandmarks.skipText === '跳到主要内容' &&
        shellLandmarks.mainTabindex === '-1' &&
        shellLandmarks.announcerRole === 'status' &&
        shellLandmarks.announcerLive === 'polite' &&
        shellLandmarks.sidebarLabel === '主导航',
      `应用壳层地标/跳转链接/路由播报不完整：${JSON.stringify(shellLandmarks)}`,
    )
    await assertAccessibleNames('.app-shell', '数据看板页')
    pass('登录成功进入看板，动态菜单、页面标题、地标、跳转链接与路由播报区完整，交互元素均有可访问名称')

    // 5. 跳过导航链接与通知弹层键盘操作
    await focus('.skip-link', '跳到主要内容链接')
    await pressNativeKey('Enter', 'Enter', 13)
    await waitFor(
      `document.activeElement?.id === 'main-content'`,
      '激活跳转链接后焦点进入主内容区',
    )

    await focus('[data-testid="notification-btn"]', '实时通知按钮')
    await pressNativeKey('Enter', 'Enter', 13)
    await expectVisible('[data-testid="notification-panel"]', '实时通知弹层')
    await waitFor(
      `document.activeElement?.id === 'notification-panel'`,
      '通知弹层打开后焦点进入弹层',
    )
    const notificationDialog = await evaluate(`(() => {
      const panel = document.querySelector('[data-testid="notification-panel"]');
      return {
        role: panel?.getAttribute('role') ?? '',
        label: panel?.getAttribute('aria-label') ?? '',
        tabindex: panel?.getAttribute('tabindex') ?? '',
      };
    })()`)
    assert(
      notificationDialog.role === 'dialog' &&
        notificationDialog.label === '实时通知' &&
        notificationDialog.tabindex === '-1',
      `通知弹层语义不完整：${JSON.stringify(notificationDialog)}`,
    )
    await pressNativeKey('Escape', 'Escape', 27)
    await waitFor(
      `document.querySelector('[data-testid="notification-panel"]') === null`,
      'Escape 关闭通知弹层',
    )
    await waitFor(
      `document.activeElement === document.querySelector('[data-testid="notification-btn"]')`,
      '通知弹层关闭后焦点返回触发按钮',
    )
    pass('跳转链接可键盘聚焦主内容，通知弹层支持 Enter 打开、焦点进入、Esc 关闭并归还焦点')

    // 6. Ctrl+K 命令面板 → 语义、空态、返回焦点、搜索并回车跳转设计系统
    await evaluate(`document.activeElement?.blur?.()`)
    await pressKey('k', 'KeyK', 75, 2)
    await expectVisible('.command-panel__input', '命令面板打开')
    await waitFor(
      `document.activeElement?.classList.contains('command-panel__input') === true`,
      '命令面板输入框自动聚焦',
    )
    const commandA11y = await evaluate(`(() => {
      const input = document.querySelector('.command-panel__input');
      const listbox = document.getElementById('command-listbox');
      const activeId = input?.getAttribute('aria-activedescendant') ?? '';
      const activeOption = activeId ? document.getElementById(activeId) : null;
      const search = document.querySelector('.command-panel__search');
      const options = Array.from(document.querySelectorAll('.command-item'));
      return {
        role: input?.getAttribute('role') ?? '',
        expanded: input?.getAttribute('aria-expanded') ?? '',
        controls: input?.getAttribute('aria-controls') ?? '',
        autocomplete: input?.getAttribute('aria-autocomplete') ?? '',
        hasListbox: Boolean(listbox),
        activeSelected: activeOption?.getAttribute('aria-selected') ?? '',
        optionsTabindex: options.map((el) => el.getAttribute('tabindex')),
        searchShadow: search ? getComputedStyle(search).boxShadow : '',
      };
    })()`)
    assert(
      commandA11y.role === 'combobox' &&
        commandA11y.expanded === 'true' &&
        commandA11y.controls === 'command-listbox' &&
        commandA11y.autocomplete === 'list' &&
        commandA11y.hasListbox &&
        commandA11y.activeSelected === 'true' &&
        Array.isArray(commandA11y.optionsTabindex) &&
        commandA11y.optionsTabindex.length > 0 &&
        commandA11y.optionsTabindex.every((value) => value === '-1') &&
        commandA11y.searchShadow !== 'none',
      `命令面板 combobox/listbox 语义或可见焦点不符合预期：${JSON.stringify(commandA11y)}`,
    )
    await cdp.send('Input.insertText', { text: 'zzzz-不存在的命令' })
    await expectVisible('.command-empty', '命令空态')
    await waitFor(
      `(() => {
        const input = document.querySelector('.command-panel__input');
        return input?.getAttribute('aria-expanded') === 'false' && input?.getAttribute('aria-controls') === null;
      })()`,
      '空结果时 combobox 收起且不指向不存在的列表',
    )
    assert(
      (await evaluate(`document.querySelector('.command-empty')?.getAttribute('role') === 'status'`)),
      '命令空态缺少 role=status',
    )
    await pressNativeKey('Escape', 'Escape', 27)
    await waitFor(
      `document.querySelector('.command-panel__input') === null`,
      'Escape 关闭命令面板',
    )
    await waitFor(
      `document.activeElement === document.querySelector('.command-trigger')`,
      '关闭命令面板后焦点回到触发按钮（Ctrl+K 兜底）',
    )

    await pressKey('k', 'KeyK', 75, 2)
    await expectVisible('.command-panel__input', '命令面板再次打开')
    await waitFor(
      `document.activeElement?.classList.contains('command-panel__input') === true`,
      '命令面板输入框再次自动聚焦',
    )
    await cdp.send('Input.insertText', { text: '设计系统' })
    await waitFor(
      `Array.from(document.querySelectorAll('.command-item')).some((el) => el.textContent?.includes('设计系统'))`,
      '命令面板筛选出设计系统',
    )
    const activeCommand = await evaluate(`(() => {
      const input = document.querySelector('.command-panel__input');
      const activeId = input?.getAttribute('aria-activedescendant') ?? '';
      const option = activeId ? document.getElementById(activeId) : null;
      return {
        activeId,
        selected: option?.getAttribute('aria-selected') ?? '',
        text: option?.textContent?.trim() ?? '',
      };
    })()`)
    assert(
      activeCommand.activeId.startsWith('command-option-') &&
        activeCommand.selected === 'true' &&
        activeCommand.text.includes('设计系统'),
      `命令面板当前活动项未被 aria-activedescendant 正确指向：${JSON.stringify(activeCommand)}`,
    )
    await pressKey('Enter', 'Enter', 13)
    await expectPath('/design-system', '命令面板跳转设计系统')
    await expectVisible('[data-testid="design-system-page"]', '设计系统页面')
    await waitFor(
      `document.title === '设计系统 · OA 协同办公'`,
      '动态路由页标题更新为设计系统',
    )
    await waitFor(
      `document.querySelector('[data-testid="route-announcer"]')?.textContent?.trim() === '已进入设计系统页面'`,
      '路由切换通过 aria-live 播报',
    )
    await assertAccessibleNames('[data-testid="design-system-page"]', '设计系统页')
    pass('Ctrl+K 命令面板具备 combobox/listbox 语义与可见焦点，空态播报且 Esc 归还焦点，回车跳转后标题与路由播报同步')

    // 7. 基础交互：toast 与主题切换
    await click('[data-testid="hero-toast-info"]', '触发信息 toast')
    await expectVisible('[data-testid="toast-island"]', 'Toast Island')
    assert(
      (await evaluate(textExpr('[data-testid="toast-island"]'))).includes('流程提醒'),
      'Toast 内容不符合预期',
    )
    const toastA11y = await evaluate(`(() => {
      const root = document.querySelector('[data-testid="toast-island"]');
      const live = root?.querySelector('[role="status"], [role="alert"]');
      const toggle = root?.querySelector('.toast-island__toggle');
      const details = root?.querySelector('.toast-island__details');
      return {
        live: live?.getAttribute('aria-live') ?? '',
        atomic: live?.getAttribute('aria-atomic') ?? '',
        expanded: toggle?.getAttribute('aria-expanded') ?? '',
        controls: toggle?.getAttribute('aria-controls') ?? '',
        detailsId: details?.id ?? '',
      };
    })()`)
    assert(
      toastA11y.live === 'polite' &&
        toastA11y.atomic === 'true' &&
        toastA11y.expanded === 'true' &&
        toastA11y.controls.length > 0 &&
        toastA11y.detailsId === toastA11y.controls,
      `Toast 实时区域/详情展开语义不完整：${JSON.stringify(toastA11y)}`,
    )
    await click('.toast-island__toggle', '折叠 Toast 详情')
    await waitFor(
      `document.querySelector('.toast-island__toggle')?.getAttribute('aria-expanded') === 'false' &&
       document.querySelector('.toast-island__details') === null`,
      'Toast 详情折叠且 aria-expanded=false',
    )
    await click('.toast-island__toggle', '展开 Toast 详情')
    await waitFor(
      `(() => {
        const toggle = document.querySelector('.toast-island__toggle');
        const details = document.querySelector('.toast-island__details');
        return toggle?.getAttribute('aria-expanded') === 'true' &&
          Boolean(details?.id) && details?.id === toggle?.getAttribute('aria-controls');
      })()`,
      'Toast 详情重新展开且 aria-controls 指向详情区域',
    )
    await click('[data-testid="toast-island"] button[aria-label="关闭通知"]', '关闭 Toast')
    await waitFor(
      `document.querySelector('[data-testid="toast-island"]') === null`,
      'Toast 关闭',
    )

    const initialTheme = await evaluate(`document.documentElement.dataset.theme`)
    assert(initialTheme === 'dark' || initialTheme === 'light', `未知主题：${initialTheme}`)
    const nextTheme = initialTheme === 'dark' ? 'light' : 'dark'
    const themeButtonLabel = initialTheme === 'dark' ? '切换为浅色主题' : '切换为深色主题'
    await click(`.shell-topbar button[aria-label="${themeButtonLabel}"]`, '主题切换按钮')
    await waitFor(
      `document.documentElement.dataset.theme === ${JSON.stringify(nextTheme)} &&
       localStorage.getItem('oa-theme') === ${JSON.stringify(nextTheme)}`,
      '主题切换并持久化',
    )
    pass('Toast Island 实时区域/详情 aria 关联与折叠正常，主题切换并持久化')

    // 8. 刷新页面 → 会话与主题恢复、动态路由重新解析
    await cdp.send('Page.reload', { ignoreCache: true })
    await expectPath('/design-system', '刷新后保持当前路由')
    await expectVisible('[data-testid="design-system-page"]', '刷新后设计系统页面恢复')
    await waitFor(
      `document.title === '设计系统 · OA 协同办公'`,
      '刷新后页面标题恢复为设计系统',
    )
    assert(
      (await evaluate(`document.documentElement.dataset.theme`)) === nextTheme,
      '刷新后主题未恢复',
    )
    assert(
      (await evaluate(`localStorage.getItem('oa-theme')`)) === nextTheme,
      '刷新后主题偏好丢失',
    )
    pass('刷新后恢复登录会话、动态路由、页面标题与主题偏好')

    // 9. FluidTabs 键盘方向键切换
    await focus('.fluid-tabs__trigger[data-state="active"]', '当前激活的标签页')
    await pressNativeKey('ArrowRight', 'ArrowRight', 39)
    await waitFor(
      `(() => {
        const active = document.querySelector('.fluid-tabs__trigger[data-state="active"]');
        return Boolean(active?.textContent?.includes('已处理')) && document.activeElement === active;
      })()`,
      '方向键切换标签并同步移动焦点',
    )
    await expectVisible('[data-testid="tab-panel-processed"]', '切换后的标签面板')
    await assertAccessibleNames('.fluid-tabs', '设计系统 FluidTabs')
    pass('FluidTabs 支持方向键切换且 roving focus/焦点与激活标签一致，标签面板可访问')

    // 10. SpringModal 键盘焦点陷阱、语义与 Esc 归还焦点
    await focus('[data-testid="open-modal-btn"]', '打开弹窗按钮')
    await pressNativeKey('Enter', 'Enter', 13)
    await expectVisible('.spring-modal__panel', 'SpringModal 打开')
    await waitFor(
      `document.querySelector('.spring-modal__panel')?.contains(document.activeElement) === true`,
      '弹窗打开后焦点进入弹窗内部',
    )
    const modalA11y = await evaluate(`(() => {
      const panel = document.querySelector('.spring-modal__panel');
      const dialog = panel?.closest('[role="dialog"]');
      const labelledby = dialog?.getAttribute('aria-labelledby') ?? '';
      const describedby = dialog?.getAttribute('aria-describedby') ?? '';
      return {
        role: dialog?.getAttribute('role') ?? '',
        modal: dialog?.getAttribute('aria-modal') ?? '',
        label: labelledby ? document.getElementById(labelledby)?.textContent?.trim() ?? '' : '',
        description: describedby ? document.getElementById(describedby)?.textContent?.trim() ?? '' : '',
      };
    })()`)
    assert(
      modalA11y.role === 'dialog' &&
        modalA11y.modal === 'true' &&
        modalA11y.label === '审批意见' &&
        modalA11y.description.includes('焦点管理'),
      `SpringModal 对话框语义/标题/描述关联不完整：${JSON.stringify(modalA11y)}`,
    )
    for (let index = 0; index < 8; index += 1) {
      await pressNativeKey('Tab', 'Tab', 9)
      const stillInside = await evaluate(
        `document.querySelector('.spring-modal__panel')?.contains(document.activeElement) === true`,
      )
      assert(stillInside, `第 ${index + 1} 次 Tab 后焦点逃逸出 SpringModal`)
    }
    await pressNativeKey('Escape', 'Escape', 27)
    await waitFor(
      `document.querySelector('.spring-modal__panel')?.hasAttribute('inert') === true`,
      'Escape 关闭 SpringModal',
    )
    await waitFor(
      `document.activeElement === document.querySelector('[data-testid="open-modal-btn"]')`,
      '关闭 SpringModal 后焦点归还触发按钮',
    )
    await waitFor(
      `(() => {
        const panel = document.querySelector('.spring-modal__panel');
        if (!panel) return true;
        return panel
          .getAnimations({ subtree: true })
          .filter((animation) => animation.playState === 'running')
          .every((animation) => Number(animation.effect?.getComputedTiming?.().duration ?? 0) <= 1);
      })()`,
      '关闭 SpringModal 后的退出过渡结束',
    )
    pass('SpringModal 具备 dialog/aria-modal/标题与描述关联，Tab 焦点陷阱有效，Esc 关闭后焦点归还触发按钮')

    // 11. prefers-reduced-motion：禁用 Lenis/环境动画与长动画，并验证恢复
    await cdp.send('Emulation.setEmulatedMedia', {
      media: 'screen',
      features: [{ name: 'prefers-reduced-motion', value: 'reduce' }],
    })
    await waitFor(
      `window.matchMedia('(prefers-reduced-motion: reduce)').matches &&
       document.documentElement.dataset.smoothScroll === 'native'`,
      'reduced motion 生效并切换为原生滚动',
    )
    const reducedMotion = await evaluate(`(() => {
      const html = document.documentElement;
      const ambient = document.querySelector('.app-shell__ambient');
      const activePanels = Array.from(document.querySelectorAll('.fluid-tabs__panel[data-state="active"]'));
      const longRunning = document.getAnimations()
        .filter((animation) => animation.playState === 'running')
        .map((animation) => ({
          name: animation.animationName ?? animation.transitionProperty ?? 'unknown',
          duration: Number(animation.effect?.getComputedTiming?.().duration ?? 0),
          target: String(animation.effect?.target?.className ?? '').slice(0, 80),
        }))
        .filter((item) => item.duration > 1);
      return {
        smooth: html.dataset.smoothScroll ?? '',
        lenisClass: html.classList.contains('lenis'),
        ambientAnimation: ambient ? getComputedStyle(ambient).animationName : '',
        activePanelAnimations: activePanels.map((el) => getComputedStyle(el).animationName),
        longRunning,
        scrollBehavior: getComputedStyle(html).scrollBehavior,
        durationFast: getComputedStyle(html).getPropertyValue('--duration-fast').trim(),
      };
    })()`)
    assert(
      reducedMotion.smooth === 'native' &&
        reducedMotion.lenisClass === false &&
        reducedMotion.ambientAnimation === 'none' &&
        Array.isArray(reducedMotion.activePanelAnimations) &&
        reducedMotion.activePanelAnimations.every((name) => name === 'none') &&
        reducedMotion.longRunning.length === 0 &&
        reducedMotion.scrollBehavior === 'auto' &&
        reducedMotion.durationFast === '0.01ms',
      `reduced motion 下仍存在动态效果：${JSON.stringify(reducedMotion)}`,
    )
    await cdp.send('Emulation.setEmulatedMedia', { media: '', features: [] })
    await waitFor(
      `!window.matchMedia('(prefers-reduced-motion: reduce)').matches &&
       document.documentElement.dataset.smoothScroll === 'lenis'`,
      '恢复动态效果偏好后重新启用 Lenis',
    )
    pass('prefers-reduced-motion 下禁用 Lenis、环境/标签动画与长动画，恢复偏好后 Lenis 重新启用')

    // 12. 通过侧栏返回看板，再退出登录
    await click('#app-sidebar a.nav-item[href="/dashboard"]', '侧栏数据看板')
    await expectPath('/dashboard', '侧栏返回 /dashboard')
    await expectVisible('[data-testid="dashboard-page"]', '返回后的数据看板页面')
    await waitFor(
      `document.title === '数据看板 · OA 协同办公'`,
      '返回看板后页面标题更新',
    )
    await waitFor(
      `document.querySelector('[data-testid="route-announcer"]')?.textContent?.trim() === '已进入数据看板页面'`,
      '返回看板后路由播报更新',
    )
    await click('[data-testid="logout-btn"]', '退出登录按钮')
    await expectPath('/login', '退出登录后返回 /login')
    await expectVisible('[data-testid="login-username"]', '退出后的登录表单')
    await waitFor(
      `document.title === '登录 · OA 协同办公'`,
      '退出登录后页面标题恢复为登录',
    )
    assert(
      (await evaluate(`localStorage.getItem('oa.auth.session')`)) === null,
      '退出登录后本地会话未清理',
    )
    assert(
      (await evaluate(`localStorage.getItem('oa-theme')`)) === nextTheme,
      '退出登录不应清除非敏感主题偏好',
    )
    pass('侧栏返回看板标题与路由播报同步，退出登录清理会话、保留主题并恢复登录页标题')

    // 13. 退出后整页访问受保护页 → 再次被守卫拦截
    await cdp.send('Page.navigate', { url: toUrl('/dashboard') })
    await expectPath('/login', '退出后访问 /dashboard 再次重定向登录')
    await waitFor(
      `new URLSearchParams(window.location.search).get('redirect') === '/dashboard'`,
      '退出后重定向保留 redirect',
    )
    pass('退出后受保护路由守卫仍生效')

    // 14. 运行期诊断
    const unexpectedResponses = diagnostics.badResponses.filter(
      (entry) => !(entry.status === 401 && entry.url.includes('/api/v1/auth/login')),
    )
    const unexpectedLogs = diagnostics.logErrors.filter(
      (entry) =>
        !(
          entry.url.includes('/api/v1/auth/login') &&
          /401|Unauthorized/i.test(entry.text)
        ),
    )
    assert(diagnostics.exceptions.length === 0, `页面运行期异常：${JSON.stringify(diagnostics.exceptions)}`)
    assert(diagnostics.consoleErrors.length === 0, `控制台错误：${JSON.stringify(diagnostics.consoleErrors)}`)
    assert(unexpectedLogs.length === 0, `浏览器日志错误：${JSON.stringify(unexpectedLogs)}`)
    assert(
      unexpectedResponses.length === 0,
      `非预期失败请求：${JSON.stringify(unexpectedResponses)}`,
    )
    pass('无未捕获异常、控制台错误或非预期失败请求')

    log(`SMOKE_OK steps=${steps.length} durationMs=${Date.now() - startedAt}`)
  } catch (error) {
    failed = true
    console.error(`[e2e-smoke] SMOKE_FAIL ${error instanceof Error ? error.message : String(error)}`)
    console.error(`[e2e-smoke] diagnostics=${JSON.stringify(diagnostics)}`)
    if (cdp) {
      try {
        const shot = await cdp.send('Page.captureScreenshot', { format: 'png' })
        const shotPath = join(tmpdir(), `oa-e2e-smoke-failure-${Date.now()}.png`)
        writeFileSync(shotPath, Buffer.from(shot.data, 'base64'))
        console.error(`[e2e-smoke] screenshot=${shotPath}`)
      } catch {
        // 截图失败不影响退出码
      }
    }
  } finally {
    cdp?.close()
    if (browser) {
      if (process.platform === 'win32') {
        spawnSync('taskkill', ['/PID', String(browser.pid), '/T', '/F'], { stdio: 'ignore' })
      } else {
        browser.kill('SIGKILL')
      }
      await sleep(300)
    }
    try {
      rmSync(profileDir, { recursive: true, force: true, maxRetries: 3, retryDelay: 150 })
    } catch {
      // Edge 进程尚未完全释放临时 profile 时忽略清理失败
    }
  }

  process.exit(failed ? 1 : 0)
}

main().catch((error) => {
  console.error(`[e2e-smoke] SMOKE_FAIL ${error instanceof Error ? error.stack ?? error.message : String(error)}`)
  process.exit(1)
})