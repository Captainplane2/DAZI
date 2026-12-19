import { Capacitor } from '@capacitor/core'
import { App } from '@capacitor/app'
import { Keyboard, KeyboardResize } from '@capacitor/keyboard'
import { LocalNotifications } from '@capacitor/local-notifications'

export function isNative() {
  try {
    return Capacitor.isNativePlatform()
  } catch {
    return false
  }
}

export function isNativeAndroid() {
  try {
    return isNative() && Capacitor.getPlatform() === 'android'
  } catch {
    return false
  }
}

export function isIosBrowser(ua = typeof navigator !== 'undefined' ? navigator.userAgent : '') {
  if (isNative()) return false
  return /iPhone|iPad|iPod/i.test(ua)
}

export function isStandalonePwa() {
  if (typeof window === 'undefined') return false
  return Boolean(window.navigator?.standalone || window.matchMedia?.('(display-mode: standalone)')?.matches)
}

/** 将相对路径（如 /uploads/...）按 VITE_API_BASE 解析，确保 Capacitor 原生端也能正确加载图片 */
export function resolveAssetUrl(path) {
  if (!path) return ''
  if (/^https?:\/\//i.test(path) || path.startsWith('data:') || path.startsWith('blob:')) return path
  const base = (import.meta.env.VITE_API_BASE || '').replace(/\/$/, '')
  return `${base}${path.startsWith('/') ? path : `/${path}`}`
}

/**
 * 解析深度链接（如 dageban://gatherings/12 或 https://host/gatherings/12）为站内相对路由。
 * 非法链接返回 null。
 */
export function parseDeepLinkPath(rawUrl) {
  if (!rawUrl || typeof rawUrl !== 'string') return null
  try {
    const scheme = (import.meta.env.VITE_APP_SCHEME || 'dageban://').replace(/:\/\/$/, '')
    const url = new URL(rawUrl)
    if (url.protocol === `${scheme}:`) {
      const joined = `/${[url.host, url.pathname.replace(/^\/+/, '')].filter(Boolean).join('/')}`
      return `${joined}${url.search || ''}`
    }
    if (url.protocol === 'https:' || url.protocol === 'http:') {
      return `${url.pathname}${url.search || ''}`
    }
  } catch {
    return null
  }
  return null
}

/** 初始化 Capacitor 5 原生能力（键盘防遮挡、本地通知权限、深度链接跳页）；Web 环境静默跳过 */
export async function initNativeApp({ router } = {}) {
  if (!isNative()) return
  try {
    await Keyboard.setResizeMode({ mode: KeyboardResize.Body })
  } catch {
    // 某些机型不支持动态切换，交由 capacitor.config.json 与 AndroidManifest adjustResize 兜底
  }
  try {
    const perm = await LocalNotifications.checkPermissions()
    if (perm.display !== 'granted') {
      await LocalNotifications.requestPermissions()
    }
  } catch {
    // 用户拒绝通知权限时不阻塞启动
  }
  if (router) {
    try {
      await App.addListener('appUrlOpen', ({ url }) => {
        const target = parseDeepLinkPath(url)
        if (target && target.startsWith('/') && !target.startsWith('//')) {
          router.push(target).catch(() => {})
        }
      })
    } catch {
      // 忽略监听异常
    }
  }
}
