import { defineComponent, h } from 'vue'
import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { resizeSmoothScroll, scrollTo, scrollToTop } from '@/design-system/scroll'
import AppShell from '@/layouts/AppShell.vue'
import { useAuthStore } from '@/stores/auth'
import { syncDynamicRoutes } from './dynamicRoutes'

const HomeRoute = defineComponent({
  name: 'HomeRoute',
  setup() {
    return () => h('span')
  },
})

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { title: '登录', public: true },
  },
  {
    path: '/',
    name: 'shell',
    component: AppShell,
    children: [
      {
        path: '',
        name: 'home',
        component: HomeRoute,
        meta: { title: '工作台' },
      },
      {
        path: 'forbidden',
        name: 'forbidden',
        component: () => import('@/views/ForbiddenView.vue'),
        meta: { title: '无访问权限' },
      },
      {
        path: ':pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/views/NotFoundView.vue'),
        meta: { title: '页面未找到' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
  scrollBehavior(_to, _from, savedPosition) {
    // 浏览器前进/后退恢复位置；Top 由 Lenis（或原生降级）即时定位，避免旧页面惯性拖入新页面
    if (savedPosition && typeof savedPosition.top === 'number') {
      // 新页面渲染后 ResizeObserver 尚未触发，先同步重算 Lenis 高度上限再定位
      resizeSmoothScroll()
      scrollTo(savedPosition.top, { immediate: true, force: true })
      return false
    }
    if (savedPosition) return savedPosition
    scrollToTop(true)
    return false
  },
})

export function formatDocumentTitle(metaTitle: unknown): string {
  const title = typeof metaTitle === 'string' ? metaTitle.trim() : ''
  return title ? `${title} · OA 协同办公` : 'OA 协同办公'
}

router.afterEach((to) => {
  if (typeof document !== 'undefined') {
    document.title = formatDocumentTitle(to.meta.title)
  }
})

function loginRedirectQuery(fullPath: string): Record<string, string> {
  return fullPath && fullPath !== '/' ? { redirect: fullPath } : {}
}

function resolvePostLoginTarget(
  rawRedirect: string,
  fallback: string,
): string {
  if (!rawRedirect || !rawRedirect.startsWith('/') || rawRedirect.startsWith('//')) {
    return fallback
  }
  if (rawRedirect === '/login' || rawRedirect.startsWith('/login?') || rawRedirect.startsWith('/login/')) {
    return fallback
  }
  const resolved = router.resolve(rawRedirect)
  if (resolved.name === 'not-found' || resolved.name === 'forbidden' || resolved.name === 'home') {
    return fallback
  }
  return rawRedirect
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (to.meta.public) {
    if (to.name === 'login' && auth.isAuthenticated) {
      const ok = auth.loaded ? true : await auth.ensureContext()
      if (ok) {
        syncDynamicRoutes(router, auth.menus)
        const redirect = typeof to.query.redirect === 'string' ? to.query.redirect : ''
        return resolvePostLoginTarget(redirect, auth.firstAccessiblePath)
      }
    }
    return true
  }

  if (!auth.isAuthenticated) {
    return { name: 'login', query: loginRedirectQuery(to.fullPath) }
  }

  const ok = await auth.ensureContext()
  if (!ok) {
    return { name: 'login', query: loginRedirectQuery(to.fullPath) }
  }

  const routesChanged = syncDynamicRoutes(router, auth.menus)

  if (to.name === 'home') {
    return auth.firstAccessiblePath
  }
  if (routesChanged) {
    // 当前地址可能刚被注册为动态路由（此前匹配到 404 兜底），重新解析一次并保留 query/hash
    return { path: to.path, query: to.query, hash: to.hash, replace: true }
  }
  return true
})

export default router