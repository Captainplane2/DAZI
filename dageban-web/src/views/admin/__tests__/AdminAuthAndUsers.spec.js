import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import AdminLoginView from '../AdminLoginView.vue'
import UsersView from '../UsersView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'

vi.mock('@/api/auth', () => ({ login: vi.fn() }))
vi.mock('@/api/user', () => ({ getProfile: vi.fn(), getUserCard: vi.fn(), updateUserStatus: vi.fn() }))

describe('管理后台登录与封禁操作', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('学生账号在后台登录页会被拒并清除登录态', async () => {
    authApi.login.mockResolvedValue({ token: 'student-jwt' })
    userApi.getProfile.mockResolvedValue({ id: 2, email: 's@hnu.edu.cn', nickname: '新同学', role: 0, schoolCode: 'HNU' })
    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/login')
    const wrapper = mount(AdminLoginView, { global: { plugins: [pinia, router] } })
    await wrapper.find('input[type="email"]').setValue('s@hnu.edu.cn')
    await wrapper.find('input[type="password"]').setValue('password1')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[data-testid="login-error"]').text()).toContain('不是管理员')
    expect(useAuthStore(pinia).isLoggedIn).toBe(false)
  })

  it('管理员登录成功跳转后台首页', async () => {
    authApi.login.mockResolvedValue({ token: 'admin-jwt' })
    userApi.getProfile.mockResolvedValue({ id: 1, email: 'admin@example.org', nickname: '管理员', role: 1, schoolCode: 'ADMIN' })
    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/admin/login')
    const wrapper = mount(AdminLoginView, { global: { plugins: [pinia, router] } })
    await wrapper.find('input[type="email"]').setValue('admin@example.org')
    await wrapper.find('input[type="password"]').setValue('adminpass1')
    await wrapper.find('form').trigger('submit')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.name).toBe('admin-dashboard')
    })
  })

  it('后台用户管理可查询名片、封禁与解封', async () => {
    userApi.getUserCard.mockResolvedValue({ id: 5, nickname: '湖大同学', schoolCode: 'HNU', verifyLevel: 1 })
    userApi.updateUserStatus.mockResolvedValue(null)
    const wrapper = mount(UsersView)
    await wrapper.find('[data-testid="user-id"]').setValue('5')
    await wrapper.find('button:not([data-testid])').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="admin-user-card"]').text()).toContain('湖大同学')

    await wrapper.find('[data-testid="ban"]').trigger('click')
    await flushPromises()
    expect(userApi.updateUserStatus).toHaveBeenCalledWith('5', 2, { silent: true })
    expect(wrapper.find('[data-testid="admin-result"]').text()).toContain('已封禁')

    await wrapper.find('[data-testid="unban"]').trigger('click')
    await flushPromises()
    expect(userApi.updateUserStatus).toHaveBeenCalledWith('5', 1, { silent: true })
    expect(wrapper.find('[data-testid="admin-result"]').text()).toContain('已解封')
  })
})
