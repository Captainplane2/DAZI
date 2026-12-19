import { LocalNotifications } from '@capacitor/local-notifications'
import { isNative } from './native'

/**
 * 平台适配层：系统本地通知栏提醒。
 * Capacitor 5 Android 端收到 /ws/notify 事件时弹出系统通知栏；Web 端由页面顶部 NotifyBanner 负责展示。
 */
export async function presentNativeNotification(notice, { native = isNative() } = {}) {
  if (!native || !notice) return false
  try {
    const id = Math.abs(Number(notice.id) || Math.floor(Date.now() % 2_000_000_000)) || 1
    await LocalNotifications.schedule({
      notifications: [
        {
          id,
          title: notice.title || '搭个伴新通知',
          body: notice.content || '',
          extra: {
            notifyType: notice.type || notice.notifyType || '',
            refId: notice.refId ?? null
          }
        }
      ]
    })
    return true
  } catch {
    return false
  }
}
