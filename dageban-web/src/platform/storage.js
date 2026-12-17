/**
 * 平台适配层：持久存储。
 * 当前为浏览器 localStorage 实现；#8 Capacitor 封装时切换为 @capacitor/preferences，
 * 因此对外统一为异步 API，调用方无需改动。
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
    return local()?.getItem(key) ?? null
  },
  async set(key, value) {
    local()?.setItem(key, value)
  },
  async remove(key) {
    local()?.removeItem(key)
  }
}
