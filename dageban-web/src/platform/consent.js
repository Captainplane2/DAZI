import { ref } from 'vue'
import { storage } from './storage'
import { isNative } from './native'

export const CONSENT_VERSION = 'v1.0'
const CONSENT_STORAGE_KEY = `dageban.privacy_consent.${CONSENT_VERSION}`

export const consentReady = ref(false)
export const hasConsent = ref(false)
export const consentDeclined = ref(false)

/** 启动时读取本地隐私政策同意状态（未同意前绝不提前触发定位、高德地图或通知权限） */
export async function initConsent() {
  const saved = await storage.get(CONSENT_STORAGE_KEY)
  hasConsent.value = saved === 'accepted'
  consentDeclined.value = false
  consentReady.value = true
  return hasConsent.value
}

export async function acceptConsent() {
  hasConsent.value = true
  consentDeclined.value = false
  consentReady.value = true
  await storage.set(CONSENT_STORAGE_KEY, 'accepted')
}

export function declineConsent() {
  hasConsent.value = false
  consentDeclined.value = true
  consentReady.value = true
  if (isNative()) {
    try {
      Promise.resolve(globalThis.Capacitor?.Plugins?.App?.exitApp?.()).catch(() => {})
    } catch {
      // 未注册 App 插件时保留阻断说明页
    }
  }
}

export function reopenConsentPrompt() {
  consentDeclined.value = false
}

export async function resetConsent() {
  hasConsent.value = false
  consentDeclined.value = false
  consentReady.value = false
  await storage.remove(CONSENT_STORAGE_KEY)
}
