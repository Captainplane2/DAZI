import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import FriendsView from '../FriendsView.vue'
import PostsView from '../PostsView.vue'
import PostPublishView from '../PostPublishView.vue'
import NotificationsView from '../NotificationsView.vue'
import FriendInviteModal from '@/components/FriendInviteModal.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'
import * as friendApi from '@/api/friend'
import * as postApi from '@/api/post'
import * as gatheringApi from '@/api/gathering'
import * as verifyApi from '@/api/verify'
import * as chatApi from '@/api/chat'

const vantMocks = vi.hoisted(() => ({
  showToast: vi.fn(),
  showSuccessToast: vi.fn(),
  showConfirmDialog: vi.fn().mockResolvedValue(undefined)
}))

vi.mock('vant', async () => {
  const actual = await vi.importActual('vant')
  return {
    ...actual,
    showToast: vantMocks.showToast,
    showSuccessToast: vantMocks.showSuccessToast,
    showConfirmDialog: vantMocks.showConfirmDialog
  }
})

vi.mock('@/api/friend', () => ({
  listFriends: vi.fn(),
  applyFriend: vi.fn(),
  handleFriendRequest: vi.fn(),
  removeFriend: vi.fn(),
  inviteFriend: vi.fn()
}))

vi.mock('@/api/post', () => ({
  listPosts: vi.fn(),
  publishPost: vi.fn(),
  getPostDetail: vi.fn(),
  deleteMyPost: vi.fn()
}))

vi.mock('@/api/gathering', () => ({
  joinGathering: vi.fn(),
  listMyGatherings: vi.fn()
}))

vi.mock('@/api/verify', () => ({
  getNotifications: vi.fn()
}))

vi.mock('@/api/chat', () => ({
  markNotificationsRead: vi.fn(),
  uploadChatImage: vi.fn()
}))

function setupAuth(pinia, profile) {
  setActivePinia(pinia)
  const auth = useAuthStore(pinia)
  auth.token = 'jwt-token'
  auth.profile = profile
  return auth
}

describe('第 5 批同局好友、定向邀约、挂局动态与通知路由（#12 / #13）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vantMocks.showConfirmDialog.mockResolvedValue(undefined)
  })

  it('FriendsView 解除好友传本人方向关系 ID（非 friendId），待审申请支持 Lv1 同意', async () => {
    friendApi.listFriends.mockImplementation(({ status }) => {
      if (status === 0) {
        return Promise.resolve({
          records: [
            {
              id: 88,
              friendId: 12,
              nickname: '湖大球友',
              avatar: null,
              schoolCode: 'HNU',
              verifyLevel: 2,
              sourceGatheringId: 7,
              status: 0,
              createdAt: '2026-12-20T10:00:00'
            }
          ],
          total: 1
        })
      }
      return Promise.resolve({
        records: [
          {
            id: 77,
            friendId: 15,
            nickname: '中南饭搭子',
            avatar: null,
            schoolCode: 'CSU',
            verifyLevel: 2,
            sourceGatheringId: 6,
            status: 1,
            createdAt: '2026-12-19T20:00:00'
          }
        ],
        total: 1
      })
    })
    friendApi.removeFriend.mockResolvedValue(null)
    friendApi.handleFriendRequest.mockResolvedValue(null)

    const pinia = createPinia()
    setupAuth(pinia, { id: 3, role: 0, verifyLevel: 1, schoolCode: 'HUNNU', nickname: '师大同学' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/friends')

    const wrapper = mount(FriendsView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="friends-list"]').text()).toContain('中南饭搭子')
    await wrapper.find('[data-remove-friend="77"]').trigger('click')
    await flushPromises()
    // 严格核对传入记录 ID 77 而非用户 friendId 15
    expect(friendApi.removeFriend).toHaveBeenCalledWith(77, { silent: true })

    await wrapper.find('[data-friends-tab="pending"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-accept-friend="88"]').trigger('click')
    await flushPromises()
    expect(friendApi.handleFriendRequest).toHaveBeenCalledWith(88, 1, { silent: true })
  })

  it('FriendInviteModal 收到 40303 原样展示后端提示并刷新好友列表', async () => {
    friendApi.listFriends.mockResolvedValue({
      records: [{ id: 77, friendId: 15, nickname: '旧好友', schoolCode: 'CSU', verifyLevel: 2, sourceGatheringId: 6, status: 1 }],
      total: 1
    })
    friendApi.inviteFriend.mockRejectedValue({ code: 40303, message: '已不是好友，请重新添加好友' })

    const pinia = createPinia()
    setupAuth(pinia, { id: 2, role: 0, verifyLevel: 2, schoolCode: 'HNU', nickname: '局主' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/9')

    const wrapper = mount(FriendInviteModal, {
      props: { show: false, gatheringId: 9, joinedUserIds: [2] },
      global: { plugins: [pinia, router], stubs: { 'van-popup': { template: '<div><slot /></div>' } } }
    })
    await wrapper.setProps({ show: true })
    await flushPromises()

    await wrapper.find('[data-send-invite="15"]').trigger('click')
    await flushPromises()

    expect(vantMocks.showToast).toHaveBeenCalledWith('已不是好友，请重新添加好友')
    expect(friendApi.listFriends).toHaveBeenCalledTimes(2)
  })

  it('PostsView 展示可见挂局卡片与空位、隐藏不可见挂局，并支持快捷报名与删除本人动态', async () => {
    postApi.listPosts.mockResolvedValue({
      records: [
        {
          id: 101,
          authorId: 2,
          nickname: '局主',
          schoolCode: 'HNU',
          content: '周五晚登高路火锅缺人！',
          images: ['/uploads/2026/12/11111111-1111-1111-1111-111111111111.jpg'],
          createdAt: '2026-12-20T12:00:00',
          gathering: {
            id: 21,
            title: '登高路火锅',
            category: '约饭',
            startTime: '2026-12-22T18:30:00',
            endTime: '2026-12-22T20:30:00',
            status: 1,
            currentPeople: 2,
            maxPeople: 4,
            remainingSeats: 2,
            canJoin: true
          }
        },
        {
          id: 102,
          authorId: 3,
          nickname: '同学乙',
          schoolCode: 'CSU',
          content: '挂了不可见本校局的纯文字动态',
          images: [],
          createdAt: '2026-12-20T12:05:00',
          gathering: null
        }
      ],
      total: 2
    })
    gatheringApi.joinGathering.mockResolvedValue({ id: 21 })
    postApi.deleteMyPost.mockResolvedValue(null)

    const pinia = createPinia()
    setupAuth(pinia, { id: 2, role: 0, verifyLevel: 2, schoolCode: 'HNU', nickname: '局主' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/posts')

    const wrapper = mount(PostsView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.findAll('[data-testid="post-gathering-card"]')).toHaveLength(1)
    expect(wrapper.find('[data-testid="post-gathering-seats"]').text()).toContain('还差 2 人')

    await wrapper.find('[data-quick-join="21"]').trigger('click')
    await flushPromises()
    expect(gatheringApi.joinGathering).toHaveBeenCalledWith(21, { force: false }, { silent: true })

    await wrapper.find('[data-delete-post="101"]').trigger('click')
    await flushPromises()
    expect(postApi.deleteMyPost).toHaveBeenCalledWith(101, { silent: true })
  })

  it('PostPublishView 对 Lv1 提示核验并在提交收到 40302 时引导核验', async () => {
    gatheringApi.listMyGatherings.mockResolvedValue({ records: [] })
    postApi.publishPost.mockRejectedValue({ code: 40302, message: '需要完成 Lv2 学籍核验' })

    const pinia = createPinia()
    setupAuth(pinia, { id: 4, role: 0, verifyLevel: 1, schoolCode: 'HNU', nickname: 'Lv1同学' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/posts/new')

    const wrapper = mount(PostPublishView, { global: { plugins: [pinia, router] } })
    await flushPromises()
    expect(wrapper.find('[data-testid="post-lv-banner"]').exists()).toBe(true)

    await wrapper.find('[data-testid="post-content"]').setValue('尝试发一条动态')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[data-testid="post-publish-error"]').text()).toContain('40302')
  })

  it('NotificationsView：FRIEND_REQUEST 跳待审、FRIEND_INVITE 跳局详情、POST_REMOVED 仅标记已读不跳转', async () => {
    verifyApi.getNotifications.mockResolvedValue({
      records: [
        { id: 1, type: 'POST_REMOVED', title: '动态已下架', content: '管理员已下架你的动态', refId: 99, isRead: 0, createdAt: '2026-12-20T12:00:00' },
        { id: 2, type: 'FRIEND_INVITE', title: '好友邀约', content: '好友邀请你参加组局', refId: 21, isRead: 0, createdAt: '2026-12-20T12:01:00' },
        { id: 3, type: 'FRIEND_REQUEST', title: '好友申请', content: '同局搭子申请添加你为好友', refId: 88, isRead: 0, createdAt: '2026-12-20T12:02:00' }
      ],
      total: 3
    })
    chatApi.markNotificationsRead.mockResolvedValue(null)

    const pinia = createPinia()
    setupAuth(pinia, { id: 2, role: 0, verifyLevel: 2, schoolCode: 'HNU', nickname: '局主' })
    useNotificationStore(pinia)
    const router = createAppRouter(createMemoryHistory())
    await router.push('/messages')
    await router.isReady()

    const wrapper = mount(NotificationsView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    // 点击 POST_REMOVED 严禁跳转已下架动态详情
    await wrapper.find('[data-notice-id="1"]').trigger('click')
    await flushPromises()
    expect(chatApi.markNotificationsRead).toHaveBeenCalledWith([1])
    expect(router.currentRoute.value.path).toBe('/messages')

    // 点击 FRIEND_INVITE 跳转关联组局详情
    await wrapper.find('[data-notice-id="2"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/gatherings/21')

    await router.push('/messages')
    await wrapper.find('[data-notice-id="3"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/friends?tab=pending')
  })
})
