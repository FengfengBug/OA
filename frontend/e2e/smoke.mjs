#!/usr/bin/env node
/**
 * Task9.2 前端 E2E smoke（真实 Chromium/Edge + CDP，零第三方依赖）。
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
    pass('未登录守卫重定向并保留 redirect 参数')

    // 2. 空表单本地校验
    await click('[data-testid="login-submit"]', '登录按钮')
    await expectVisible('[data-testid="login-error"]', '空表单错误提示')
    assert(
      (await evaluate(textExpr('[data-testid="login-error"]'))) === '请输入账号和密码',
      '空表单提示文案不符合预期',
    )
    pass('空账号密码本地校验提示正确')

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
    pass('错误密码返回统一错误提示并清空密码')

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
    pass('登录成功进入看板并渲染动态菜单、空数据态')

    // 5. Ctrl+K 命令面板 → 搜索并回车跳转设计系统
    await evaluate(`document.activeElement?.blur?.()`)
    await pressKey('k', 'KeyK', 75, 2)
    await expectVisible('.command-panel__input', '命令面板打开')
    await waitFor(
      `document.activeElement?.classList.contains('command-panel__input') === true`,
      '命令面板输入框自动聚焦',
    )
    await cdp.send('Input.insertText', { text: '设计系统' })
    await waitFor(
      `Array.from(document.querySelectorAll('.command-item')).some((el) => el.textContent?.includes('设计系统'))`,
      '命令面板筛选出设计系统',
    )
    await pressKey('Enter', 'Enter', 13)
    await expectPath('/design-system', '命令面板跳转设计系统')
    await expectVisible('[data-testid="design-system-page"]', '设计系统页面')
    pass('Ctrl+K 命令面板可搜索并跳转动态页面')

    // 6. 基础交互：toast 与主题切换
    await click('[data-testid="hero-toast-info"]', '触发信息 toast')
    await expectVisible('[data-testid="toast-island"]', 'Toast Island')
    assert(
      (await evaluate(textExpr('[data-testid="toast-island"]'))).includes('流程提醒'),
      'Toast 内容不符合预期',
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
    pass('Toast Island 展示/关闭正常，主题切换并持久化')

    // 7. 刷新页面 → 会话与主题恢复、动态路由重新解析
    await cdp.send('Page.reload', { ignoreCache: true })
    await expectPath('/design-system', '刷新后保持当前路由')
    await expectVisible('[data-testid="design-system-page"]', '刷新后设计系统页面恢复')
    assert(
      (await evaluate(`document.documentElement.dataset.theme`)) === nextTheme,
      '刷新后主题未恢复',
    )
    assert(
      (await evaluate(`localStorage.getItem('oa-theme')`)) === nextTheme,
      '刷新后主题偏好丢失',
    )
    pass('刷新后恢复登录会话、动态路由与主题偏好')

    // 8. 通过侧栏返回看板，再退出登录
    await click('#app-sidebar a.nav-item[href="/dashboard"]', '侧栏数据看板')
    await expectPath('/dashboard', '侧栏返回 /dashboard')
    await expectVisible('[data-testid="dashboard-page"]', '返回后的数据看板页面')
    await click('[data-testid="logout-btn"]', '退出登录按钮')
    await expectPath('/login', '退出登录后返回 /login')
    await expectVisible('[data-testid="login-username"]', '退出后的登录表单')
    assert(
      (await evaluate(`localStorage.getItem('oa.auth.session')`)) === null,
      '退出登录后本地会话未清理',
    )
    assert(
      (await evaluate(`localStorage.getItem('oa-theme')`)) === nextTheme,
      '退出登录不应清除非敏感主题偏好',
    )
    pass('退出登录清理会话并保留主题偏好')

    // 9. 退出后整页访问受保护页 → 再次被守卫拦截
    await cdp.send('Page.navigate', { url: toUrl('/dashboard') })
    await expectPath('/login', '退出后访问 /dashboard 再次重定向登录')
    await waitFor(
      `new URLSearchParams(window.location.search).get('redirect') === '/dashboard'`,
      '退出后重定向保留 redirect',
    )
    pass('退出后受保护路由守卫仍生效')

    // 10. 运行期诊断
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