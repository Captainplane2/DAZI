import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import PrivacyConsentModal from '@/components/PrivacyConsentModal.vue'
import RecommendedUsersView from '../RecommendedUsersView.vue'
import ChatRoomView from '../ChatRoomView.vue'
import ReportsView from '@/views/admin/ReportsView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { initConsent, resetConsent } from '@/platform/consent'
import * as tagsApi from '@/api/tags'
import * as chatApi from '@/api/chat'
import * as gatheringApi from '@/api/gathering'
import * as reportApi from '@/api/report'

let latestWsHandlers = null
const mockWsClient = { connect: vi.fn(), stop: vi.fn(), send: vi.fn(() => true) }

vi.mock('@/utils/wsClient', () => ({
  createWsClient: vi.fn((opts) => {
    latestWsHandlers = opts
    return mockWsClient
  })
}))
vi.mock('@/api/tags', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, getRecommendedUsers: vi.fn() }
})
vi.mock('@/api/chat', () => ({
  getChatMessages: vi.fn(),
  uploadChatImage: vi.fn(),
  recallChatMessage: vi.fn(),
  blockGatheringUser: vi.fn()
}))
vi.mock('@/api/gathering', () => ({ getGatheringDetail: vi.fn() }))
vi.mock('@/api/report', () => ({
  listAdminReports: vi.fn(),
  getAdminReportContext: vi.fn(),
  handleAdminReport: vi.fn()
}))
vi.mock('@/api/post', () => ({ adminTakeDownPost: vi.fn() }))

const mockShowConfirmDialog = vi.fn(() => Promise.resolve())
vi.mock('vant', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, showConfirmDialog: (...args) => mockShowConfirmDialog(...args) }
})

describe('第 6 批 #15 新增能力：隐私弹窗、同频推荐、聊天治理与后台撤回取证', () => {
  beforeEach(async () => {
    vi.clearAllMocks()
    latestWsHandlers = null
    localStorage.clear()
    await resetConsent()
  })

  it('首次启动弹出《用户协议》《隐私政策》弹窗，同意后持久化且不再拦截', async () => {
    await initConsent()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    const wrapper = mount(PrivacyConsentModal, { global: { plugins: [createPinia(), router] } })
    expect(wrapper.find('[data-testid="privacy-consent-modal"]').exists()).toBe(true)

    await wrapper.find('[data-testid="consent-decline"]').trigger('click')
    expect(wrapper.find('[data-testid="consent-declined-screen"]').exists()).toBe(true)

    await wrapper.find('[data-testid="consent-reopen"]').trigger('click')
    await wrapper.find('[data-testid="consent-accept"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="privacy-consent-modal"]').exists()).toBe(false)
  })

  it('同频搭子推荐页展示信誉等级（无数字）、共同标签与 TA 的招募组局', async () => {
    tagsApi.getRecommendedUsers.mockResolvedValue({
      records: [
        {
          userId: 8,
          nickname: '羽毛球搭子',
          avatar: null,
          schoolCode: 'HNU',
          creditLevel: 'EXCELLENT',
          commonTags: ['羽毛球', '准时'],
          recommendReasons: ['共同兴趣：羽毛球', '同校同学'],
          gathering: {
            id: 42,
            title: '周五晚羽球双打',
            category: '运动',
            startTime: '2026-12-26T19:00:00',
            endTime: '2026-12-26T21:00:00',
            status: 1,
            currentPeople: 2,
            maxPeople: 4
          }
        }
      ],
      total: 1,
      page: 1,
      size: 10
    })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/recommendations/users')
    const wrapper = mount(RecommendedUsersView, { global: { plugins: [createPinia(), router] } })
    await flushPromises()

    const card = wrapper.find('[data-testid="recommended-user-card"]')
    expect(card.text()).toContain('羽毛球搭子')
    expect(card.text()).toContain('信誉极好')
    expect(card.text()).toContain('共同兴趣：羽毛球')
    expect(wrapper.find('[data-testid="recommended-user-gathering"]').text()).toContain('周五晚羽球双打')
  })

  it('聊天室支持访客禁图与首次发言小字提示、开局分隔线、RECALL 实时撤回与 BLOCKED 锁房', async () => {
    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = { id: 3, nickname: '咨询路人', role: 0, schoolCode: 'HNU' }

    gatheringApi.getGatheringDetail.mockResolvedValue({
      id: 10,
      initiatorId: 1,
      title: '周末火锅局',
      status: 1,
      roomStatus: 1,
      startTime: '2026-12-26T18:00:00',
      members: [{ userId: 1, role: 1, nickname: '局主' }]
    })
    chatApi.getChatMessages.mockResolvedValue([])

    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10/chat')
    const wrapper = mount(ChatRoomView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    // 访客隐藏图片与位置按钮
    expect(wrapper.find('[data-testid="send-image-btn"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="send-location-btn"]').exists()).toBe(false)

    // 访客首次发言收到服务端回执后仅在本人窗口插入 5 条提示
    await latestWsHandlers.onMessage({
      type: 'MESSAGE',
      data: { id: 101, senderId: 3, senderNickname: '咨询路人', roleTag: 3, msgType: 1, content: '请问人均多少？', createdAt: '2026-12-26T17:30:00' }
    })
    expect(wrapper.find('[data-testid="guest-limit-hint"]').text()).toContain('您在加入组局前最多只能发送 5 条消息')

    // 收到 RECALL 帧后隐藏原文并渲染撤回提示
    await latestWsHandlers.onMessage({
      type: 'RECALL',
      data: { messageId: 101, recalledBy: 1, recalledByInitiator: true }
    })
    expect(wrapper.find('[data-testid="recalled-message"]').text()).toContain('发起人撤回了一条消息')
    expect(wrapper.text()).not.toContain('请问人均多少？')

    // 收到 BLOCKED 锁房帧立即提示并断开
    await latestWsHandlers.onMessage({ type: 'ROOM_LOCKED', reason: 'BLOCKED' })
    expect(wrapper.find('[data-testid="room-locked-panel"]').text()).toContain('禁止再进入本局聊天室')
    wrapper.unmount()

    // 已开局聊天室正式成员可见开局前后时间分隔线
    auth.profile = { id: 1, nickname: '局主', role: 0, schoolCode: 'HNU' }
    gatheringApi.getGatheringDetail.mockResolvedValue({
      id: 11,
      initiatorId: 1,
      title: '进行中局',
      status: 3,
      roomStatus: 2,
      startTime: '2026-12-26T18:00:00',
      members: [{ userId: 1, role: 1, nickname: '局主' }]
    })
    chatApi.getChatMessages.mockResolvedValue([
      { id: 202, senderId: 1, senderNickname: '局主', roleTag: 1, msgType: 1, content: '开局后集合在二楼', createdAt: '2026-12-26T18:05:00' },
      { id: 201, senderId: 1, senderNickname: '局主', roleTag: 1, msgType: 1, content: '开局前约定南门见', createdAt: '2026-12-26T17:40:00' }
    ])
    await router.push('/gatherings/11/chat')
    const w2 = mount(ChatRoomView, { global: { plugins: [pinia, router] } })
    await flushPromises()
    expect(w2.find('[data-testid="chat-start-divider"]').text()).toContain('以上为开局前咨询记录')
    w2.unmount()
  })

  it('管理后台举报取证台完整展示已撤回消息原文并标注红色「已撤回」标签', async () => {
    reportApi.listAdminReports.mockResolvedValue({
      records: [{ id: 7, reporterId: 2, targetType: 4, targetId: 301, gatheringId: 10, reason: '【广告推销】加微信兼职', status: 0, createdAt: '2026-12-26T17:35:00' }],
      total: 1,
      page: 1,
      size: 20
    })
    reportApi.getAdminReportContext.mockResolvedValue({
      report: { id: 7, reporterId: 2, targetType: 4, targetId: 301, gatheringId: 10, reason: '【广告推销】加微信兼职', status: 0, createdAt: '2026-12-26T17:35:00' },
      gathering: { id: 10, title: '周末火锅局', category: '约饭', status: 1, startTime: '2026-12-26T18:00:00', endTime: '2026-12-26T20:00:00', locationName: '登高路', lat: 28.18, lng: 112.94 },
      messages: [
        { id: 301, senderId: 9, senderNickname: '广告号', roleTag: 3, msgType: 1, content: '扫码加微信日结兼职', createdAt: '2026-12-26T17:30:00', recalled: 1, recalledBy: 9, recalledAt: '2026-12-26T17:31:00' }
      ]
    })

    const wrapper = mount(ReportsView)
    await flushPromises()
    await wrapper.find('[data-inspect-report="7"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="evidence-recalled-badge"]').text()).toContain('已撤回')
    expect(wrapper.find('[data-testid="evidence-messages"]').text()).toContain('扫码加微信日结兼职')
  })
})
