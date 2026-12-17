import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { storage } from '@/platform/storage'
import { isJwtExpired } from '@/utils/jwt'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'

const TOKEN_KEY = 'dageban.token'

/** 登录态：JWT 持久化、当前用户资料与角色 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref('')
  const profile = ref(null)
  const isLoggedIn = computed(() => Boolean(token.value))
  const isAdmin = computed(() => profile.value?.role === 1)

  /** 启动时恢复登录态；本地已过期的 JWT 直接丢弃 */
  async function restore() {
    const saved = await storage.get(TOKEN_KEY)
    if (saved && !isJwtExpired(saved)) {
      token.value = saved
    } else if (saved) {
      await storage.remove(TOKEN_KEY)
    }
  }

  async function setToken(value) {
    token.value = value || ''
    await storage.set(TOKEN_KEY, token.value)
  }

  async function login(email, password) {
    const data = await authApi.login({ email: email.trim(), password })
    await setToken(data.token)
    try {
      return await fetchProfile()
    } catch (error) {
      clear()
      throw error
    }
  }

  async function fetchProfile() {
    profile.value = await userApi.getProfile()
    return profile.value
  }

  async function saveProfile(payload) {
    profile.value = await userApi.updateProfile(payload)
    return profile.value
  }

  function clear() {
    token.value = ''
    profile.value = null
    storage.remove(TOKEN_KEY)
  }

  return { token, profile, isLoggedIn, isAdmin, restore, setToken, login, fetchProfile, saveProfile, clear }
})
