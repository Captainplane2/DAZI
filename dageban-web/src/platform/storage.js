import { Preferences } from '@capacitor/preferences'
import { isNative } from './native'

/**
 * 平台适配层：持久存储。
 * Capacitor 5 原生端使用 @capacitor/preferences（持久化登录态），Web 端回退 localStorage。
 */
function local() {
  try {
    return typeof window !== 'undefined' ? window.localStorage : null
  } catch {
    return null
  }
}

export const storage = {
  async get(key) {
    if (isNative()) {
      const { value } = await Preferences.get({ key })
      return value ?? null
    }
    return local()?.getItem(key) ?? null
  },
  async set(key, value) {
    if (isNative()) {
      await Preferences.set({ key, value: String(value ?? '') })
      return
    }
    local()?.setItem(key, value)
  },
  async remove(key) {
    if (isNative()) {
      await Preferences.remove({ key })
      return
    }
    local()?.removeItem(key)
  }
}
