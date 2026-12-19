import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useNotificationStore } from '../notifications'
import * as verifyApi from '@/api/verify'
import * as chatApi from '@/api/chat'

vi.mock('@/api/verify', () => ({ getNotifications: vi.fn() }))
vi.mock('@/api/chat', () => ({ markNotificationsRead: vi.fn() }))
vi.mock('@/platform/notifications', () => ({ presentNativeNotification: vi.fn() }))

describe('全局实时通知 Store（#7）', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('实时推送 NOTIFY 增量更新未读红点与顶部横幅，并支持标记已读', async () => {
    verifyApi.getNotifications.mockResolvedValue({
      records: [{ id: 1, type: 'VERIFY_RESULT', title: '核验通过', content: '已升 Lv2', isRead: 1, createdAt: '2026-12-19T10:00:00' }],
      total: 1
    })
    chatApi.markNotificationsRead.mockResolvedValue(null)

    const store = useNotificationStore()
    await store.fetchList()
    expect(store.unreadCount).toBe(0)

    store.receiveLiveNotice({ id: 2, notifyType: 'GATHERING_FULL', title: '组局已满员', content: '篮球局已满', refId: 8 })
    expect(store.unreadCount).toBe(1)
    expect(store.banner?.title).toBe('组局已满员')
    expect(store.records[0]).toMatchObject({ id: 2, type: 'GATHERING_FULL', isRead: 0 })

    // 重复 id 去重
    store.receiveLiveNotice({ id: 2, notifyType: 'GATHERING_FULL', title: '组局已满员', content: '篮球局已满' })
    expect(store.records).toHaveLength(2)

    await store.markAllRead()
    expect(chatApi.markNotificationsRead).toHaveBeenCalledWith([2])
    expect(store.unreadCount).toBe(0)
  })
})
