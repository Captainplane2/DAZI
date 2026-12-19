import { describe, expect, it, vi } from 'vitest'
import { isIosBrowser, parseDeepLinkPath, resolveAssetUrl } from '../native'
import { presentNativeNotification } from '../notifications'
import { LocalNotifications } from '@capacitor/local-notifications'

vi.mock('@capacitor/local-notifications', () => ({
  LocalNotifications: {
    schedule: vi.fn().mockResolvedValue({}),
    checkPermissions: vi.fn().mockResolvedValue({ display: 'granted' }),
    requestPermissions: vi.fn().mockResolvedValue({ display: 'granted' })
  }
}))

describe('Capacitor 平台适配与深度链接（#8）', () => {
  it('解析 dageban:// 与 https:// 深度链接为站内路由', () => {
    expect(parseDeepLinkPath('dageban://gatherings/42')).toBe('/gatherings/42')
    expect(parseDeepLinkPath('https://dazi.example.com/gatherings/42?from=wx')).toBe('/gatherings/42?from=wx')
    expect(parseDeepLinkPath('not-a-url')).toBeNull()
  })

  it('准确识别 iOS 浏览器以展示添加到主屏幕指引', () => {
    expect(isIosBrowser('Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X)')).toBe(true)
    expect(isIosBrowser('Mozilla/5.0 (Linux; Android 14; Pixel 8)')).toBe(false)
  })

  it('Android 原生端触发系统本地通知栏，Web 端不调用原生插件', async () => {
    expect(await presentNativeNotification({ id: 9, title: '成局提醒', content: '已满员' }, { native: false })).toBe(false)
    expect(LocalNotifications.schedule).not.toHaveBeenCalled()

    expect(await presentNativeNotification({ id: 9, title: '成局提醒', content: '已满员', notifyType: 'GATHERING_FULL', refId: 10 }, { native: true })).toBe(true)
    expect(LocalNotifications.schedule).toHaveBeenCalledWith(
      expect.objectContaining({
        notifications: [expect.objectContaining({ id: 9, title: '成局提醒', body: '已满员' })]
      })
    )
  })

  it('相对上传路径正确解析', () => {
    expect(resolveAssetUrl('/uploads/2026/12/a.jpg')).toContain('/uploads/2026/12/a.jpg')
    expect(resolveAssetUrl('https://cdn.example.com/a.jpg')).toBe('https://cdn.example.com/a.jpg')
  })
})
