import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { showDialog } from 'vant'
import 'vant/es/dialog/style'
import { getNotifications } from '@/api/verify'
import { markNotificationsRead } from '@/api/chat'
import { createWsClient } from '@/utils/wsClient'
import { presentNativeNotification } from '@/platform/notifications'
import { useAuthStore } from './auth'

function normalizeNotice(raw) {
  return {
    id: raw.id,
    type: raw.type ?? raw.notifyType ?? 'SYSTEM',
    title: raw.title ?? '系统通知',
    content: raw.content ?? '',
    refId: raw.refId ?? null,
    isRead: Number(raw.isRead ?? 0),
    createdAt: raw.createdAt ?? ''
  }
}

/**
 * 全局实时通知状态（WS /ws/notify + REST /api/notifications）：
 *  - 维护未读数、通知列表与顶部实时提醒横幅
 *  - 收到 KICKED(BANNED) 立即清登录态并弹窗提示
 *  - 断线重连后自动补拉 REST 通知列表
 */
export const useNotificationStore = defineStore('notifications', () => {
  const records = ref([])
  const total = ref(0)
  const loading = ref(false)
  const connected = ref(false)
  const banner = ref(null)

  let client = null
  let bannerTimer = null
  let onKickedCallback = null

  const unreadCount = computed(() => records.value.filter((item) => item.isRead === 0).length)

  function setOnKicked(fn) {
    onKickedCallback = typeof fn === 'function' ? fn : null
  }

  function showBanner(notice) {
    banner.value = notice
    if (bannerTimer) clearTimeout(bannerTimer)
    bannerTimer = setTimeout(() => {
      if (banner.value?.id === notice.id) banner.value = null
    }, 5000)
  }

  function dismissBanner() {
    banner.value = null
    if (bannerTimer) clearTimeout(bannerTimer)
    bannerTimer = null
  }

  async function fetchList({ page = 1, size = 30 } = {}) {
    loading.value = true
    try {
      const res = await getNotifications({ page, size }, { silent: true })
      records.value = (res?.records || []).map(normalizeNotice)
      total.value = res?.total ?? records.value.length
    } catch {
      // 40101 / 40301 已由全局处理器处理
    } finally {
      loading.value = false
    }
  }

  function receiveLiveNotice(raw) {
    const notice = normalizeNotice(raw)
    const exists = records.value.some((item) => item.id === notice.id)
    if (!exists) {
      records.value = [notice, ...records.value]
      total.value += 1
    }
    showBanner(notice)
    presentNativeNotification(notice)
  }

  function connect() {
    const auth = useAuthStore()
    if (!auth.isLoggedIn || auth.isAdmin) return
    if (client) return
    fetchList()

    client = createWsClient({
      path: '/ws/notify',
      getToken: () => auth.token,
      onOpen: () => {
        connected.value = true
      },
      onClose: () => {
        connected.value = false
      },
      onReconnect: () => {
        fetchList()
      },
      onMessage: (frame) => {
        if (frame?.type === 'NOTIFY' && frame.data) {
          receiveLiveNotice(frame.data)
        } else if (frame?.type === 'KICKED') {
          disconnect()
          auth.clear()
          showDialog({
            title: '账号已被封禁',
            message: '当前账号已被管理员封禁，已强制退出登录。'
          }).catch(() => {})
          onKickedCallback?.(frame.reason)
        }
      }
    })
    client.connect()
  }

  function disconnect() {
    if (client) {
      client.stop()
      client = null
    }
    connected.value = false
    dismissBanner()
  }

  function reset() {
    disconnect()
    records.value = []
    total.value = 0
  }

  async function markRead(ids) {
    const targetIds = (Array.isArray(ids) ? ids : [ids]).filter((id) => Number.isInteger(Number(id)) && Number(id) > 0)
    if (targetIds.length === 0) return
    await markNotificationsRead(targetIds)
    const set = new Set(targetIds)
    records.value = records.value.map((item) => (set.has(item.id) ? { ...item, isRead: 1 } : item))
  }

  async function markAllRead() {
    const unreadIds = records.value.filter((item) => item.isRead === 0).map((item) => item.id)
    if (unreadIds.length > 0) await markRead(unreadIds)
  }

  return {
    records,
    total,
    loading,
    connected,
    banner,
    unreadCount,
    setOnKicked,
    dismissBanner,
    fetchList,
    receiveLiveNotice,
    connect,
    disconnect,
    reset,
    markRead,
    markAllRead
  }
})
