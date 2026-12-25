// @vitest-environment happy-dom
import { nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api'
import type {
  AnnouncementDetail,
  AnnouncementManageSummary,
  AnnouncementOverview,
  AnnouncementRecipient,
  AnnouncementStats,
  AnnouncementSummary,
} from '@/api/announcements'
import { useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import AnnouncementCenterView from '@/views/AnnouncementCenterView.vue'

const mocks = vi.hoisted(() => ({
  listAnnouncementsApi: vi.fn(),
  getAnnouncementOverviewApi: vi.fn(),
  getAnnouncementDetailApi: vi.fn(),
  markAnnouncementReadApi: vi.fn(),
  markAllAnnouncementsReadApi: vi.fn(),
  createAnnouncementApi: vi.fn(),
  updateAnnouncementApi: vi.fn(),
  publishAnnouncementApi: vi.fn(),
  withdrawAnnouncementApi: vi.fn(),
  deleteAnnouncementApi: vi.fn(),
  listManageAnnouncementsApi: vi.fn(),
  getAnnouncementStatsApi: vi.fn(),
  listAnnouncementReadersApi: vi.fn(),
}))

vi.mock('@/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api')>()
  return {
    ...actual,
    listAnnouncementsApi: mocks.listAnnouncementsApi,
    getAnnouncementOverviewApi: mocks.getAnnouncementOverviewApi,
    getAnnouncementDetailApi: mocks.getAnnouncementDetailApi,
    markAnnouncementReadApi: mocks.markAnnouncementReadApi,
    markAllAnnouncementsReadApi: mocks.markAllAnnouncementsReadApi,
    createAnnouncementApi: mocks.createAnnouncementApi,
    updateAnnouncementApi: mocks.updateAnnouncementApi,
    publishAnnouncementApi: mocks.publishAnnouncementApi,
    withdrawAnnouncementApi: mocks.withdrawAnnouncementApi,
    deleteAnnouncementApi: mocks.deleteAnnouncementApi,
    listManageAnnouncementsApi: mocks.listManageAnnouncementsApi,
    getAnnouncementStatsApi: mocks.getAnnouncementStatsApi,
    listAnnouncementReadersApi: mocks.listAnnouncementReadersApi,
  }
})

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const { defineComponent, h } = await import('vue')

  const FluidTabs = defineComponent({
    name: 'FluidTabs',
    props: {
      items: {
        type: Array as () => Array<{ value: string; label: string; badge?: string | number }>,
        default: () => [],
      },
      modelValue: { type: String, default: '' },
      ariaLabel: { type: String, default: '' },
    },
    emits: ['update:modelValue'],
    setup(props, { emit, slots }) {
      return () => {
        const hasPanels = Boolean(slots['panel-feed'] || slots['panel-manage'])
        if (hasPanels) {
          return h('div', { class: 'fluid-tabs-stub__panel' }, [
            slots[`panel-${props.modelValue}`]?.(),
          ])
        }
        return h(
          'div',
          { class: 'fluid-tabs-stub__tabs', role: 'tablist', 'aria-label': props.ariaLabel },
          props.items.map((item) =>
            h(
              'button',
              {
                key: item.value,
                type: 'button',
                role: 'tab',
                'data-testid': `ann-tab-${item.value}`,
                'aria-selected': item.value === props.modelValue,
                onClick: () => emit('update:modelValue', item.value),
              },
              `${item.label}${item.badge !== undefined ? ` (${item.badge})` : ''}`,
            ),
          ),
        )
      }
    },
  })

  const SpringModal = defineComponent({
    name: 'SpringModal',
    props: {
      open: Boolean,
      title: { type: String, default: '' },
      description: { type: String, default: '' },
      size: { type: String, default: 'md' },
    },
    emits: ['update:open'],
    setup(props, { slots }) {
      return () => {
        if (!props.open) return null
        return h('div', { class: 'modal-stub', role: 'dialog', 'aria-label': props.title }, [
          h('h3', { 'data-testid': 'modal-title' }, props.title),
          props.description ? h('p', { 'data-testid': 'modal-description' }, props.description) : null,
          h('div', { class: 'modal-stub__body' }, slots.default?.()),
          h('div', { class: 'modal-stub__footer' }, slots.footer?.()),
        ])
      }
    },
  })

  const MagneticButton = defineComponent({
    name: 'MagneticButton',
    inheritAttrs: false,
    props: {
      disabled: Boolean,
      loading: Boolean,
      variant: { type: String, default: 'primary' },
      size: { type: String, default: 'md' },
      magnetic: { type: Boolean, default: true },
    },
    emits: ['click'],
    setup(props, { attrs, slots, emit }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: 'button',
            disabled: props.disabled || props.loading,
            onClick: (event: MouseEvent) => emit('click', event),
          },
          slots.default?.(),
        )
    },
  })

  return { ...actual, FluidTabs, SpringModal, MagneticButton }
})

const ALL_PERMISSIONS = [
  'collaboration:announcement:list',
  'collaboration:announcement:manage',
  'collaboration:announcement:create',
  'collaboration:announcement:update',
  'collaboration:announcement:publish',
  'collaboration:announcement:delete',
  'collaboration:announcement:stats',
]

const DEFAULT_OVERVIEW: AnnouncementOverview = {
  publishedCount: 3,
  readCount: 1,
  unreadCount: 2,
  urgentUnreadCount: 1,
}

function makeSummary(overrides: Partial<AnnouncementSummary> = {}): AnnouncementSummary {
  return {
    id: 101,
    noticeNo: 'AN-20261225-00000001',
    title: '关于元旦放假安排的通知',
    summary: '元旦放假时间为 1 月 1 日至 1 月 3 日，请提前安排值班。',
    category: 'NOTICE',
    priority: 'URGENT',
    pinned: true,
    status: 'PUBLISHED',
    publisherName: '谢雨峰',
    publishedAt: '2026-12-25T02:00:00Z',
    createdAt: '2026-12-25T01:50:00Z',
    read: false,
    readAt: null,
    ...overrides,
  }
}

function makeDetail(overrides: Partial<AnnouncementDetail> = {}): AnnouncementDetail {
  return {
    id: 101,
    noticeNo: 'AN-20261225-00000001',
    title: '关于元旦放假安排的通知',
    category: 'NOTICE',
    priority: 'URGENT',
    pinned: true,
    summary: '元旦放假时间为 1 月 1 日至 1 月 3 日，请提前安排值班。',
    content: '各部门：\n元旦放假时间为 1 月 1 日至 1 月 3 日，请提前安排值班。',
    status: 'PUBLISHED',
    publisherId: 100,
    publisherName: '谢雨峰',
    publishedAt: '2026-12-25T02:00:00Z',
    withdrawnAt: null,
    withdrawnBy: null,
    withdrawReason: null,
    createdAt: '2026-12-25T01:50:00Z',
    updatedAt: '2026-12-25T02:00:00Z',
    read: false,
    readAt: null,
    ...overrides,
  }
}

function makeManage(overrides: Partial<AnnouncementManageSummary> = {}): AnnouncementManageSummary {
  return {
    id: 201,
    noticeNo: 'AN-20261225-00000201',
    title: '草稿：春节值班安排',
    summary: '值班安排草稿',
    category: 'POLICY',
    priority: 'IMPORTANT',
    pinned: false,
    status: 'DRAFT',
    publisherId: 100,
    publisherName: '谢雨峰',
    publishedAt: null,
    withdrawnAt: null,
    createdAt: '2026-12-25T02:00:00Z',
    updatedAt: '2026-12-25T02:00:00Z',
    totalRecipients: 0,
    readCount: 0,
    unreadCount: 0,
    readRate: 0,
    ...overrides,
  }
}

const DRAFT_ITEM = makeManage()
const PUBLISHED_ITEM = makeManage({
  id: 202,
  noticeNo: 'AN-20261225-00000202',
  title: '已发布：元旦放假安排',
  category: 'NOTICE',
  priority: 'NORMAL',
  status: 'PUBLISHED',
  publishedAt: '2026-12-25T03:00:00Z',
  totalRecipients: 4,
  readCount: 3,
  unreadCount: 1,
  readRate: 75,
})
const WITHDRAWN_ITEM = makeManage({
  id: 203,
  noticeNo: 'AN-20261225-00000203',
  title: '已下架：活动通知',
  category: 'ACTIVITY',
  priority: 'URGENT',
  status: 'WITHDRAWN',
  publishedAt: '2026-12-24T03:00:00Z',
  withdrawnAt: '2026-12-25T04:00:00Z',
  totalRecipients: 4,
  readCount: 2,
  unreadCount: 2,
  readRate: 50,
})

const STATS: AnnouncementStats = {
  noticeId: 202,
  noticeNo: PUBLISHED_ITEM.noticeNo,
  title: PUBLISHED_ITEM.title,
  status: 'PUBLISHED',
  publisherName: '谢雨峰',
  publishedAt: '2026-12-25T03:00:00Z',
  withdrawnAt: null,
  totalRecipients: 4,
  readCount: 3,
  unreadCount: 1,
  readRate: 75,
}

const READERS: AnnouncementRecipient[] = [
  { userId: 1, username: 'xieyufeng', realName: '谢雨峰', deptName: '人工智能学院', read: true, readAt: '2026-12-25T04:00:00Z' },
  { userId: 2, username: 'zhou', realName: '周儒垚', deptName: '计算机学院', read: false, readAt: null },
]

const wrappers: VueWrapper[] = []
let pinia: ReturnType<typeof createPinia>

async function settle() {
  await flushPromises()
  await flushPromises()
  await nextTick()
}

async function mountView(permissions: string[] = ALL_PERMISSIONS) {
  const auth = useAuthStore()
  auth.permissions = permissions
  auth.user = {
    id: 100,
    username: 'xieyufeng',
    realName: '谢雨峰',
    nickname: null,
    avatarUrl: null,
    deptId: 10,
    deptName: '人工智能学院',
    roles: ['ADMIN'],
  }
  const wrapper = mount(AnnouncementCenterView, {
    attachTo: document.body,
    global: { plugins: [pinia] },
  })
  wrappers.push(wrapper)
  await settle()
  return wrapper
}

beforeEach(() => {
  vi.clearAllMocks()
  useToast().clear()
  pinia = createPinia()
  setActivePinia(pinia)

  mocks.getAnnouncementOverviewApi.mockResolvedValue({ ...DEFAULT_OVERVIEW })
  mocks.listAnnouncementsApi.mockResolvedValue({
    total: 2,
    page: 1,
    size: 8,
    records: [
      makeSummary(),
      makeSummary({
        id: 102,
        noticeNo: 'AN-20261225-00000102',
        title: '已读公告：办公用品领用制度',
        summary: '办公用品领用制度说明。',
        category: 'POLICY',
        priority: 'NORMAL',
        pinned: false,
        read: true,
        readAt: '2026-12-25T03:30:00Z',
      }),
    ],
  })
  mocks.getAnnouncementDetailApi.mockImplementation((id: number) =>
    Promise.resolve(
      id === 101
        ? makeDetail()
        : makeDetail({
            id: 102,
            noticeNo: 'AN-20261225-00000102',
            title: '已读公告：办公用品领用制度',
            category: 'POLICY',
            priority: 'NORMAL',
            pinned: false,
            content: '办公用品按需领用。',
            read: true,
            readAt: '2026-12-25T03:30:00Z',
          }),
    ),
  )
  mocks.markAnnouncementReadApi.mockResolvedValue({
    noticeId: 101,
    readAt: '2026-12-25T04:05:00Z',
    alreadyRead: false,
  })
  mocks.markAllAnnouncementsReadApi.mockResolvedValue({ markedCount: 2, unreadCount: 0 })
  mocks.createAnnouncementApi.mockImplementation((payload) =>
    Promise.resolve(
      makeDetail({
        id: 301,
        noticeNo: 'AN-20261225-00000301',
        title: payload.title,
        category: payload.category,
        priority: payload.priority,
        pinned: payload.pinned,
        summary: payload.summary ?? null,
        content: payload.content,
        status: 'DRAFT',
        publishedAt: null,
        read: false,
        readAt: null,
      }),
    ),
  )
  mocks.updateAnnouncementApi.mockImplementation((id: number, payload) =>
    Promise.resolve(
      makeDetail({
        id,
        title: payload.title,
        category: payload.category,
        priority: payload.priority,
        pinned: payload.pinned,
        summary: payload.summary ?? null,
        content: payload.content,
      }),
    ),
  )
  mocks.publishAnnouncementApi.mockResolvedValue(
    makeDetail({ id: 201, status: 'PUBLISHED', publishedAt: '2026-12-25T05:00:00Z' }),
  )
  mocks.withdrawAnnouncementApi.mockResolvedValue(
    makeDetail({ id: 202, status: 'WITHDRAWN', withdrawnAt: '2026-12-25T05:10:00Z' }),
  )
  mocks.deleteAnnouncementApi.mockResolvedValue(undefined)
  mocks.listManageAnnouncementsApi.mockResolvedValue({
    total: 3,
    page: 1,
    size: 8,
    records: [DRAFT_ITEM, PUBLISHED_ITEM, WITHDRAWN_ITEM],
  })
  mocks.getAnnouncementStatsApi.mockResolvedValue({ ...STATS })
  mocks.listAnnouncementReadersApi.mockResolvedValue({
    total: 2,
    page: 1,
    size: 10,
    records: READERS,
  })
})

afterEach(() => {
  while (wrappers.length > 0) wrappers.pop()!.unmount()
  document.body.innerHTML = ''
  useToast().clear()
})

describe('AnnouncementCenterView 阅读端', () => {
  it('读者默认进入全部公告，展示概览、未读与置顶优先级标识并隐藏管理入口', async () => {
    const wrapper = await mountView(['collaboration:announcement:list'])

    expect(mocks.getAnnouncementOverviewApi).toHaveBeenCalledTimes(1)
    expect(mocks.listAnnouncementsApi).toHaveBeenCalledWith(
      {
        page: 1,
        size: 8,
        readStatus: 'ALL',
        category: undefined,
        priority: undefined,
        keyword: undefined,
      },
      expect.any(AbortSignal),
    )
    expect(wrapper.find('[data-testid="overview-published"]').text()).toBe('3')
    expect(wrapper.find('[data-testid="overview-read"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="overview-unread"]').text()).toBe('2')
    expect(wrapper.find('[data-testid="overview-urgent"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="ann-tab-feed"]').text()).toContain('2')
    expect(wrapper.find('[data-testid="ann-tab-manage"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="create-announcement"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="mark-all-read"]').exists()).toBe(true)

    const card101 = wrapper.find('[data-testid="feed-card-101"]')
    expect(card101.exists()).toBe(true)
    expect(card101.text()).toContain('关于元旦放假安排的通知')
    expect(card101.text()).toContain('未读')
    expect(card101.text()).toContain('置顶')
    expect(card101.text()).toContain('紧急')
    expect(card101.text()).toContain('通知')
    expect(wrapper.find('[data-testid="feed-unread-101"]').exists()).toBe(true)
    const card102 = wrapper.find('[data-testid="feed-card-102"]')
    expect(card102.text()).toContain('已读')
    expect(card102.text()).toContain('已读于')
  })

  it('打开未读公告详情后自动标记已读，并同步刷新概览与列表', async () => {
    const wrapper = await mountView(['collaboration:announcement:list'])

    await wrapper.find('[data-testid="feed-card-open-101"]').trigger('click')
    await settle()

    expect(mocks.getAnnouncementDetailApi).toHaveBeenCalledWith(101)
    expect(mocks.markAnnouncementReadApi).toHaveBeenCalledWith(101)
    expect(wrapper.find('[data-testid="announcement-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="detail-content"]').text()).toContain('元旦放假时间')
    expect(wrapper.find('[data-testid="detail-read-state"]').text()).toBe('已读')
    expect(wrapper.find('[data-testid="detail-read-at"]').exists()).toBe(true)
    expect(mocks.getAnnouncementOverviewApi).toHaveBeenCalledTimes(2)
    expect(mocks.listAnnouncementsApi).toHaveBeenCalledTimes(2)
    expect(useToast().toasts.value.some((toast) => toast.title === '已标记为已读')).toBe(true)

    await wrapper.find('[data-testid="detail-close"]').trigger('click')
    expect(wrapper.find('[data-testid="announcement-detail"]').exists()).toBe(false)
  })

  it('打开已读公告不会重复调用标记已读接口', async () => {
    const wrapper = await mountView(['collaboration:announcement:list'])

    await wrapper.find('[data-testid="feed-card-open-102"]').trigger('click')
    await settle()

    expect(mocks.getAnnouncementDetailApi).toHaveBeenCalledWith(102)
    expect(mocks.markAnnouncementReadApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="detail-read-state"]').text()).toBe('已读')
  })

  it('支持全部标为已读并刷新数据', async () => {
    const wrapper = await mountView(['collaboration:announcement:list'])

    await wrapper.find('[data-testid="mark-all-read"]').trigger('click')
    await settle()

    expect(mocks.markAllAnnouncementsReadApi).toHaveBeenCalledTimes(1)
    expect(mocks.getAnnouncementOverviewApi).toHaveBeenCalledTimes(2)
    expect(mocks.listAnnouncementsApi).toHaveBeenCalledTimes(2)
    expect(useToast().toasts.value.some((toast) => toast.title === '已全部标为已读')).toBe(true)
  })

  it('筛选条件传参正确且支持重置与分页', async () => {
    const wrapper = await mountView(['collaboration:announcement:list'])

    await wrapper.find('[data-testid="feed-filter-read"]').setValue('UNREAD')
    await settle()
    expect(mocks.listAnnouncementsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ page: 1, readStatus: 'UNREAD', category: undefined, priority: undefined }),
      expect.any(AbortSignal),
    )

    await wrapper.find('[data-testid="feed-filter-category"]').setValue('POLICY')
    await wrapper.find('[data-testid="feed-filter-priority"]').setValue('IMPORTANT')
    await settle()
    await wrapper.find('[data-testid="feed-keyword"]').setValue('  假期  ')
    await wrapper.find('[data-testid="feed-search"]').trigger('click')
    await settle()
    expect(mocks.listAnnouncementsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        page: 1,
        readStatus: 'UNREAD',
        category: 'POLICY',
        priority: 'IMPORTANT',
        keyword: '假期',
      }),
      expect.any(AbortSignal),
    )

    await wrapper.find('[data-testid="feed-reset-filters"]').trigger('click')
    await settle()
    expect(mocks.listAnnouncementsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        page: 1,
        readStatus: 'ALL',
        category: undefined,
        priority: undefined,
        keyword: undefined,
      }),
      expect.any(AbortSignal),
    )

    mocks.listAnnouncementsApi.mockResolvedValue({
      total: 12,
      page: 1,
      size: 8,
      records: [makeSummary()],
    })
    await wrapper.find('[data-testid="feed-search"]').trigger('click')
    await settle()
    expect(wrapper.find('[data-testid="feed-pagination-next"]').attributes('disabled')).toBeUndefined()
    await wrapper.find('[data-testid="feed-pagination-next"]').trigger('click')
    await settle()
    expect(mocks.listAnnouncementsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ page: 2 }),
      expect.any(AbortSignal),
    )
  })

  it('列表加载失败展示错误并可重试，空列表展示空态', async () => {
    mocks.listAnnouncementsApi.mockRejectedValueOnce(new ApiError('数据库连接失败', 500, 500))
    const wrapper = await mountView(['collaboration:announcement:list'])

    expect(wrapper.find('[data-testid="feed-error"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="feed-error"]').text()).toContain('数据库连接失败')

    await wrapper.find('[data-testid="feed-retry"]').trigger('click')
    await settle()
    expect(wrapper.find('[data-testid="feed-list"]').exists()).toBe(true)

    mocks.listAnnouncementsApi.mockResolvedValueOnce({ total: 0, page: 1, size: 8, records: [] })
    await wrapper.find('[data-testid="feed-search"]').trigger('click')
    await settle()
    expect(wrapper.find('[data-testid="feed-empty"]').exists()).toBe(true)
  })

  it('没有任何公告权限时展示无权限提示且不发请求', async () => {
    const wrapper = await mountView([])
    expect(wrapper.find('[data-testid="announcement-no-permission"]').exists()).toBe(true)
    expect(mocks.getAnnouncementOverviewApi).not.toHaveBeenCalled()
    expect(mocks.listAnnouncementsApi).not.toHaveBeenCalled()
    expect(mocks.listManageAnnouncementsApi).not.toHaveBeenCalled()
  })
})

describe('AnnouncementCenterView 管理端', () => {
  async function openManage(permissions: string[] = ALL_PERMISSIONS) {
    const wrapper = await mountView(permissions)
    const manageTab = wrapper.find('[data-testid="ann-tab-manage"]')
    if (manageTab.exists()) {
      await manageTab.trigger('click')
      await settle()
    }
    return wrapper
  }

  it('管理列表按状态与权限渲染操作，并展示接收人统计', async () => {
    const wrapper = await openManage()
    expect(mocks.listManageAnnouncementsApi).toHaveBeenCalledWith(
      expect.objectContaining({ page: 1, size: 8 }),
      expect.any(AbortSignal),
    )

    const draft = wrapper.find('[data-testid="manage-card-201"]')
    expect(draft.text()).toContain('草稿')
    expect(wrapper.find('[data-testid="manage-edit-201"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-publish-201"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-delete-201"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-stats-201"]').exists()).toBe(false)

    const published = wrapper.find('[data-testid="manage-card-202"]')
    expect(published.text()).toContain('已发布')
    expect(wrapper.find('[data-testid="manage-total-202"]').text()).toBe('4')
    expect(wrapper.find('[data-testid="manage-read-202"]').text()).toBe('3')
    expect(wrapper.find('[data-testid="manage-unread-202"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="manage-rate-202"]').text()).toBe('75.00%')
    expect(wrapper.find('[data-testid="manage-withdraw-202"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-stats-202"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-edit-202"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-publish-202"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-delete-202"]').exists()).toBe(false)

    const withdrawn = wrapper.find('[data-testid="manage-card-203"]')
    expect(withdrawn.text()).toContain('已下架')
    expect(wrapper.find('[data-testid="manage-stats-203"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-withdraw-203"]').exists()).toBe(false)
  })

  it('仅管理权限且无列表/写/统计权限时默认进入管理页并只保留查看操作', async () => {
    const wrapper = await openManage(['collaboration:announcement:manage'])
    expect(mocks.getAnnouncementOverviewApi).not.toHaveBeenCalled()
    expect(mocks.listAnnouncementsApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="overview-published"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="create-announcement"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="mark-all-read"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-view-201"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-edit-201"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-publish-201"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-delete-201"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-stats-202"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-withdraw-202"]').exists()).toBe(false)
  })

  it('新建公告先本地校验，再提交整理后的草稿并刷新管理列表', async () => {
    const wrapper = await openManage()

    await wrapper.find('[data-testid="create-announcement"]').trigger('click')
    expect(wrapper.find('[data-testid="announcement-editor"]').exists()).toBe(true)

    await wrapper.find('[data-testid="editor-submit"]').trigger('click')
    await nextTick()
    expect(wrapper.find('[data-testid="editor-error-title"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="editor-error-content"]').exists()).toBe(true)
    expect(mocks.createAnnouncementApi).not.toHaveBeenCalled()

    await wrapper.find('[data-testid="editor-title"]').setValue('  元旦放假通知  ')
    await wrapper.find('[data-testid="editor-category"]').setValue('POLICY')
    await wrapper.find('[data-testid="editor-priority"]').setValue('URGENT')
    await wrapper.find('[data-testid="editor-summary"]').setValue('  放假三天  ')
    await wrapper.find('[data-testid="editor-content"]').setValue('  1 月 1 日至 1 月 3 日放假。  ')
    await wrapper.find('[data-testid="editor-pinned"]').setValue(true)
    await wrapper.find('[data-testid="editor-submit"]').trigger('click')
    await settle()

    expect(mocks.createAnnouncementApi).toHaveBeenCalledWith({
      title: '元旦放假通知',
      category: 'POLICY',
      priority: 'URGENT',
      pinned: true,
      summary: '放假三天',
      content: '1 月 1 日至 1 月 3 日放假。',
    })
    expect(wrapper.find('[data-testid="announcement-editor"]').exists()).toBe(false)
    expect(mocks.listManageAnnouncementsApi).toHaveBeenCalledTimes(2)
    expect(useToast().toasts.value.some((toast) => toast.title === '草稿已创建')).toBe(true)
  })

  it('编辑草稿先读取详情回填，再提交更新', async () => {
    mocks.getAnnouncementDetailApi.mockResolvedValueOnce(
      makeDetail({
        id: 201,
        noticeNo: DRAFT_ITEM.noticeNo,
        title: DRAFT_ITEM.title,
        category: DRAFT_ITEM.category,
        priority: DRAFT_ITEM.priority,
        pinned: DRAFT_ITEM.pinned,
        summary: DRAFT_ITEM.summary,
        content: '原始草稿正文',
        status: 'DRAFT',
        publishedAt: null,
      }),
    )
    const wrapper = await openManage()

    await wrapper.find('[data-testid="manage-edit-201"]').trigger('click')
    await settle()
    expect(mocks.getAnnouncementDetailApi).toHaveBeenCalledWith(201)
    const titleInput = wrapper.find('[data-testid="editor-title"]').element as HTMLInputElement
    const contentInput = wrapper.find('[data-testid="editor-content"]').element as HTMLTextAreaElement
    expect(titleInput.value).toBe('草稿：春节值班安排')
    expect(contentInput.value).toBe('原始草稿正文')

    await wrapper.find('[data-testid="editor-title"]').setValue('草稿：春节值班安排（修订）')
    await wrapper.find('[data-testid="editor-submit"]').trigger('click')
    await settle()

    expect(mocks.updateAnnouncementApi).toHaveBeenCalledWith(
      201,
      expect.objectContaining({
        title: '草稿：春节值班安排（修订）',
        content: '原始草稿正文',
        category: 'POLICY',
        priority: 'IMPORTANT',
      }),
    )
    expect(wrapper.find('[data-testid="announcement-editor"]').exists()).toBe(false)
  })

  it('发布公告经确认后调用发布接口并刷新列表与概览', async () => {
    const wrapper = await openManage()

    await wrapper.find('[data-testid="manage-publish-201"]').trigger('click')
    expect(wrapper.find('[data-testid="confirm-dialog"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="modal-title"]').text()).toBe('发布公告')
    await wrapper.find('[data-testid="confirm-submit"]').trigger('click')
    await settle()

    expect(mocks.publishAnnouncementApi).toHaveBeenCalledWith(201)
    expect(wrapper.find('[data-testid="confirm-dialog"]').exists()).toBe(false)
    expect(mocks.listManageAnnouncementsApi).toHaveBeenCalledTimes(2)
    expect(mocks.getAnnouncementOverviewApi).toHaveBeenCalledTimes(2)
    expect(mocks.listAnnouncementsApi).toHaveBeenCalledTimes(2)
    expect(useToast().toasts.value.some((toast) => toast.title === '公告已发布')).toBe(true)
  })

  it('发布失败时保留确认弹窗并展示后端错误信息', async () => {
    mocks.publishAnnouncementApi.mockRejectedValueOnce(new ApiError('仅草稿状态的公告可以发布', 409, 409))
    const wrapper = await openManage()

    await wrapper.find('[data-testid="manage-publish-201"]').trigger('click')
    await wrapper.find('[data-testid="confirm-submit"]').trigger('click')
    await settle()

    expect(wrapper.find('[data-testid="confirm-error"]').text()).toContain('仅草稿状态的公告可以发布')
    expect(wrapper.find('[data-testid="confirm-dialog"]').exists()).toBe(true)
    await wrapper.find('[data-testid="confirm-cancel"]').trigger('click')
    expect(wrapper.find('[data-testid="confirm-dialog"]').exists()).toBe(false)
  })

  it('下架公告填写原因并提交，删除草稿需确认', async () => {
    const wrapper = await openManage()

    await wrapper.find('[data-testid="manage-withdraw-202"]').trigger('click')
    expect(wrapper.find('[data-testid="modal-title"]').text()).toBe('下架公告')
    await wrapper.find('[data-testid="withdraw-reason-input"]').setValue('  内容需要更新  ')
    await wrapper.find('[data-testid="confirm-submit"]').trigger('click')
    await settle()
    expect(mocks.withdrawAnnouncementApi).toHaveBeenCalledWith(202, '  内容需要更新  ')
    expect(useToast().toasts.value.some((toast) => toast.title === '公告已下架')).toBe(true)

    await wrapper.find('[data-testid="manage-delete-201"]').trigger('click')
    expect(wrapper.find('[data-testid="modal-title"]').text()).toBe('删除公告草稿')
    await wrapper.find('[data-testid="confirm-submit"]').trigger('click')
    await settle()
    expect(mocks.deleteAnnouncementApi).toHaveBeenCalledWith(201)
    expect(useToast().toasts.value.some((toast) => toast.title === '公告草稿已删除')).toBe(true)
  })

  it('已读统计弹窗展示统计与接收人明细，支持状态、关键词筛选和分页', async () => {
    mocks.listAnnouncementReadersApi.mockResolvedValue({
      total: 15,
      page: 1,
      size: 10,
      records: READERS,
    })
    const wrapper = await openManage()

    await wrapper.find('[data-testid="manage-stats-202"]').trigger('click')
    await settle()

    expect(mocks.getAnnouncementStatsApi).toHaveBeenCalledWith(202)
    expect(mocks.listAnnouncementReadersApi).toHaveBeenCalledWith(
      202,
      { page: 1, size: 10, readStatus: 'ALL', keyword: undefined },
      expect.any(AbortSignal),
    )
    expect(wrapper.find('[data-testid="stats-total"]').text()).toBe('4')
    expect(wrapper.find('[data-testid="stats-read"]').text()).toBe('3')
    expect(wrapper.find('[data-testid="stats-unread"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="stats-rate"]').text()).toBe('75.00%')
    expect(wrapper.find('[data-testid="reader-row-1"]').text()).toContain('谢雨峰')
    expect(wrapper.find('[data-testid="reader-row-2"]').text()).toContain('未读')

    await wrapper.find('[data-testid="stats-filter-UNREAD"]').trigger('click')
    await settle()
    expect(mocks.listAnnouncementReadersApi).toHaveBeenLastCalledWith(
      202,
      { page: 1, size: 10, readStatus: 'UNREAD', keyword: undefined },
      expect.any(AbortSignal),
    )

    await wrapper.find('[data-testid="stats-reader-keyword"]').setValue('  谢  ')
    await wrapper.find('[data-testid="stats-reader-search"]').trigger('click')
    await settle()
    expect(mocks.listAnnouncementReadersApi).toHaveBeenLastCalledWith(
      202,
      { page: 1, size: 10, readStatus: 'UNREAD', keyword: '谢' },
      expect.any(AbortSignal),
    )

    await wrapper.find('[data-testid="stats-pagination-next"]').trigger('click')
    await settle()
    expect(mocks.listAnnouncementReadersApi).toHaveBeenLastCalledWith(
      202,
      { page: 2, size: 10, readStatus: 'UNREAD', keyword: '谢' },
      expect.any(AbortSignal),
    )
  })
})