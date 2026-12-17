import { createPinia, setActivePinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { useAuthStore } from '../auth'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'

vi.mock('@/api/auth', () => ({ login: vi.fn(), register: vi.fn(), sendEmailCode: vi.fn() }))
vi.mock('@/api/user', () => ({ getProfile: vi.fn(), updateProfile: vi.fn() }))

function jwt(exp) {
  return `h.${btoa(JSON.stringify({ userId: 2, role: 0, exp })).replace(/=+$/, '')}.s`
}

const PROFILE = { id: 2, email: 's@hnu.edu.cn', nickname: '新同学', avatar: null, role: 0, schoolCode: 'HNU', verifyLevel: 1, gender: 0, creditScore: 80 }

describe('登录态 store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.clearAllMocks()
  })

  it('登录：保存 JWT 并拉取资料', async () => {
    const token = jwt(Date.now() / 1000 + 3600)
    authApi.login.mockResolvedValue({ token })
    userApi.getProfile.mockResolvedValue(PROFILE)
    const auth = useAuthStore()
    await auth.login(' s@hnu.edu.cn ', 'password1')
    expect(authApi.login).toHaveBeenCalledWith({ email: 's@hnu.edu.cn', password: 'password1' })
    expect(auth.token).toBe(token)
    expect(auth.profile).toEqual(PROFILE)
    expect(auth.isAdmin).toBe(false)
    expect(localStorage.getItem('dageban.token')).toBe(token)
  })

  it('重启后恢复未过期 JWT，丢弃已过期 JWT', async () => {
    const valid = jwt(Date.now() / 1000 + 3600)
    localStorage.setItem('dageban.token', valid)
    const auth = useAuthStore()
    await auth.restore()
    expect(auth.token).toBe(valid)

    setActivePinia(createPinia())
    localStorage.setItem('dageban.token', jwt(Date.now() / 1000 - 1))
    const expired = useAuthStore()
    await expired.restore()
    expect(expired.isLoggedIn).toBe(false)
    expect(localStorage.getItem('dageban.token')).toBeNull()
  })

  it('更新资料始终显式传 avatar，退出清空本地状态', async () => {
    userApi.updateProfile.mockResolvedValue({ ...PROFILE, nickname: '小搭' })
    const auth = useAuthStore()
    await auth.setToken('t')
    await auth.saveProfile({ nickname: '小搭', avatar: '' })
    expect(userApi.updateProfile).toHaveBeenCalledWith({ nickname: '小搭', avatar: '' })
    expect(auth.profile.nickname).toBe('小搭')
    auth.clear()
    expect(auth.profile).toBeNull()
    expect(localStorage.getItem('dageban.token')).toBeNull()
  })
})
