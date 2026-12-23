import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { resizeSmoothScroll, scrollTo, scrollToTop } from '@/design-system/scroll'
import AppShell from '@/layouts/AppShell.vue'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    component: AppShell,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '工作台' },
      },
      {
        path: 'approvals',
        name: 'approvals',
        component: () => import('@/views/PlaceholderView.vue'),
        props: {
          stage: 'Task6 · 审批中心前端',
          title: '审批中心',
          description: '待办卡片流、审批抽屉与流程时间线将在 Task6 中实现。',
        },
        meta: { title: '审批中心' },
      },
      {
        path: 'applications',
        name: 'applications',
        component: () => import('@/views/PlaceholderView.vue'),
        props: {
          stage: 'Task5 · 动态表单与业务单据',
          title: '业务单据',
          description: '请假、报销、采购/用印与动态表单将在 Task5 中实现。',
        },
        meta: { title: '业务单据' },
      },
      {
        path: 'collaboration',
        name: 'collaboration',
        component: () => import('@/views/PlaceholderView.vue'),
        props: {
          stage: 'Task7 · 协同办公模块',
          title: '协同办公',
          description: '公告通知、会议室预约、考勤与文件中心将在 Task7 中实现。',
        },
        meta: { title: '协同办公' },
      },
      {
        path: 'design-system',
        name: 'design-system',
        component: () => import('@/views/DesignSystemView.vue'),
        meta: { title: '设计系统' },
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

export default router