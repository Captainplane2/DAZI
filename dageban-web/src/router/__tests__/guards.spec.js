import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import * as userApi from '@/api/user'

vi.mock('@/api/user', () => ({ getProfile: vi.fn(), updateProfile: vi.fn(), getUserCard: vi.fn(), updateUserStatus: vi.fn() }))

const STUDENT = { id: 2, email: 's@hnu.edu.cn', nickname: '新同学', role: 0, schoolCode: 'HNU', verifyLevel: 1, gender: 0, creditScore: 80 }
const ADMIN = { ...STUDENT, id: 1, email: 'admin@example.org', role: 1, schoolCode: 'ADMIN' }

async function navigate(path, profile) {
  const auth = useAuthStore()
  if (profile) {
    auth.token = 'jwt'
    userApi.getProfile.mockResolvedValue(profile)
  }
  const router = createAppRouter(createMemoryHistory(), { auth })
  await router.push(path)
  return router.currentRoute.value
}

describe('登录与角色守卫', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
  })

  it('未登录访问「我的」跳转登录页并携带回跳地址', async () => {
    const route = await navigate('/me')
    expect(route.name).toBe('login')
    expect(route.query.redirect).toBe('/me')
  })

  it('广场首页无需登录', async () => {
    expect((await navigate('/')).name).toBe('home')
  })

  it('已登录学生可访问「我的」，并自动拉取资料', async () => {
    const route = await navigate('/me', STUDENT)
    expect(route.name).toBe('me')
    expect(useAuthStore().profile).toEqual(STUDENT)
  })

  it('已登录访问登录页回到「我的」', async () => {
    expect((await navigate('/login', STUDENT)).name).toBe('me')
  })

  it('未登录访问后台跳转后台登录页', async () => {
    const route = await navigate('/admin/users')
    expect(route.name).toBe('admin-login')
    expect(route.query.redirect).toBe('/admin/users')
  })

  it('学生访问后台被拦截到后台登录页并标记无权限', async () => {
    const route = await navigate('/admin', STUDENT)
    expect(route.name).toBe('admin-login')
    expect(route.query.denied).toBe('1')
  })

  it('管理员可进入后台；已登录管理员访问后台登录页直接回跳', async () => {
    expect((await navigate('/admin/users', ADMIN)).name).toBe('admin-users')
    setActivePinia(createPinia())
    expect((await navigate('/admin/login?redirect=/admin/users', ADMIN)).name).toBe('admin-users')
  })

  it('回跳地址不允许跨站', async () => {
    expect((await navigate('/admin/login?redirect=//evil.com', ADMIN)).name).toBe('admin-dashboard')
  })
})
