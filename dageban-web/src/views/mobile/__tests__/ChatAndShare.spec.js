import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ChatRoomView from '../ChatRoomView.vue'
import GatheringDetailView from '../GatheringDetailView.vue'
import HomeView from '../HomeView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/api/http'
import * as chatApi from '@/api/chat'
import * as gatheringApi from '@/api/gathering'

let latestWsHandlers = null
const mockWsSend = vi.fn(() => true)
const mockWsStop = vi.fn()

vi.mock('@/utils/wsClient', () => ({
  createWsClient: vi.fn((opts) => {
    latestWsHandlers = opts
    return {
      connect: () => opts.onOpen?.(),
      send: (...args) => mockWsSend(...args),
      stop: () => mockWsStop()
    }
  })
}))

vi.mock('@/api/chat', () => ({
  getChatMessages: vi.fn(),
  uploadChatImage: vi.fn(),
  markNotificationsRead: vi.fn()
}))

vi.mock('@/api/gathering', () => ({
  getGatheringDetail: vi.fn(),
  getPreviewGathering: vi.fn(),
  listPreviewGatherings: vi.fn(),
  listGatherings: vi.fn(),
  joinGathering: vi.fn(),
  quitGathering: vi.fn(),
  cancelGathering: vi.fn()
}))

vi.mock('@/api/health', () => ({ fetchHealth: vi.fn().mockResolvedValue({ service: 'dageban-server' }) }))

const DETAIL = {
  id: 10,
  initiatorId: 99,
  title: '周五晚火锅局',
  category: '约饭',
  status: 1,
  roomStatus: 1,
  startTime: '2026-12-25T18:00:00',
  endTime: '2026-12-25T20:00:00',
  currentPeople: 2,
  maxPeople: 4,
  members: []
}

describe('临时聊天室与 H5 分享落地页（#7 & #8）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    latestWsHandlers = null
  })

  it('聊天室展示角色标签、支持发文字、接收 SYSTEM/ROOM_LOCKED 锁房断连（TC-06）', async () => {
    gatheringApi.getGatheringDetail.mockResolvedValue(DETAIL)
    chatApi.getChatMessages.mockResolvedValue([
      {
        id: 5,
        roomId: 1,
        senderId: 99,
        senderNickname: '局主',
        senderAvatar: null,
        roleTag: 1,
        msgType: 1,
        content: '大家准时到',
        extra: null,
        createdAt: '2026-12-19T12:00:00'
      },
      {
        id: 6,
        roomId: 1,
        senderId: 7,
        senderNickname: '路人同学',
        senderAvatar: null,
        roleTag: 3,
        msgType: 3,
        content: '东方红广场',
        extra: { poiId: 'p1', name: '东方红广场', address: '麓山南路', lat: 28.1802, lng: 112.9445 },
        createdAt: '2026-12-19T12:01:00'
      }
    ])

    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = { id: 7, nickname: '路人同学', role: 0, schoolCode: 'HNU' }
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10/chat')

    const wrapper = mount(ChatRoomView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    const tags = wrapper.findAll('[data-testid="role-tag"]').map((t) => t.text())
    expect(tags).toEqual(['发起人', '咨询中'])
    expect(wrapper.find('[data-testid="location-card"]').text()).toContain('东方红广场')

    await wrapper.find('[data-testid="chat-input"]').setValue('请问 AA 大概多少？')
    await wrapper.find('[data-testid="chat-send"]').trigger('click')
    expect(mockWsSend).toHaveBeenCalledWith(expect.objectContaining({ type: 'TEXT', content: '请问 AA 大概多少？' }))

    // 兼容后端扁平 { type: 'SYSTEM', content } 帧
    await latestWsHandlers.onMessage({ type: 'SYSTEM', content: '人数已满，聊天室已切换为仅成员可见' })
    expect(wrapper.find('[data-testid="system-message"]').text()).toContain('仅成员可见')

    // 收到 ROOM_LOCKED 后立即展示锁房面板并停止 WS
    await latestWsHandlers.onMessage({ type: 'ROOM_LOCKED', reason: 'FULL' })
    expect(mockWsStop).toHaveBeenCalled()
    expect(wrapper.find('[data-testid="room-locked-panel"]').exists()).toBe(true)
  })

  it('非成员查锁房历史收到 40303 时直接展示锁房拦截页（TC-06）', async () => {
    gatheringApi.getGatheringDetail.mockResolvedValue({ ...DETAIL, status: 2, roomStatus: 2 })
    chatApi.getChatMessages.mockRejectedValue(new ApiError({ code: 40303, message: '权限不足', httpStatus: 403 }))

    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = { id: 8, nickname: '游客学生', role: 0, schoolCode: 'HNU' }
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10/chat')

    const wrapper = mount(ChatRoomView, { global: { plugins: [pinia, router] } })
    await flushPromises()
    expect(wrapper.find('[data-testid="room-locked-panel"]').exists()).toBe(true)
  })

  it('游客访问 H5 分享链接走 ?preview=true 展示 8 字段简卡、实时空位、App 引导条与回跳登录 CTA（#8）', async () => {
    gatheringApi.getPreviewGathering.mockResolvedValue({
      id: 10,
      title: '周五晚火锅局',
      category: '约饭',
      startTime: '2026-12-25T18:00:00',
      endTime: '2026-12-25T20:00:00',
      status: 1,
      currentPeople: 2,
      maxPeople: 4
    })

    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10')

    const wrapper = mount(GatheringDetailView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(gatheringApi.getPreviewGathering).toHaveBeenCalledWith('10', { silent: true })
    expect(gatheringApi.getGatheringDetail).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="app-guide-banner"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="share-preview-card"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="share-vacancies"]').text()).toContain('还差 2 人')
    expect(wrapper.find('[data-testid="share-go-login"]').exists()).toBe(true)
  })

  it('游客访问首页加载公开简卡列表并支持分类筛选（#8）', async () => {
    gatheringApi.listPreviewGatherings.mockResolvedValue({
      records: [
        {
          id: 11,
          title: '操场夜跑',
          category: '运动',
          startTime: '2026-12-25T19:00:00',
          endTime: '2026-12-25T20:30:00',
          status: 1,
          currentPeople: 1,
          maxPeople: 4
        }
      ],
      total: 1
    })

    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/')

    const wrapper = mount(HomeView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(gatheringApi.listPreviewGatherings).toHaveBeenCalled()
    expect(wrapper.find('[data-testid="guest-preview-list"]').text()).toContain('操场夜跑')

    await wrapper.find('[data-preview-category="运动"]').trigger('click')
    await flushPromises()
    expect(gatheringApi.listPreviewGatherings).toHaveBeenLastCalledWith(
      expect.objectContaining({ category: '运动' }),
      { silent: true }
    )
  })
})
