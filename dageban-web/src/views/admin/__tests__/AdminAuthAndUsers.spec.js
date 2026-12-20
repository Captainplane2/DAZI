import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import AdminLoginView from '../AdminLoginView.vue'
import UsersView from '../UsersView.vue'
import AdminPostsView from '../PostsView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import * as authApi from '@/api/auth'
import * as userApi from '@/api/user'
import * as postApi from '@/api/post'

vi.mock('@/api/auth', () => ({ login: vi.fn() }))
vi.mock('@/api/user', () => ({
  getProfile: vi.fn(),
  getUserCard: vi.fn(),
  listAdminUsers: vi.fn(),
  updateUserStatus: vi.fn()
}))
vi.mock('@/api/post', () => ({
  listPosts: vi.fn(),
  adminTakeDownPost: vi.fn()
}))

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

  it('后台用户管理可查询名片、筛选学生列表并封禁与解封', async () => {
    userApi.listAdminUsers.mockResolvedValue({
      records: [
        { id: 5, nickname: '湖大同学', avatar: null, schoolCode: 'HNU', verifyLevel: 2, creditScore: 80, status: 1 },
        { id: 6, nickname: '封禁同学', avatar: null, schoolCode: 'CSU', verifyLevel: 1, creditScore: 45, status: 2 }
      ],
      total: 2,
      page: 1,
      size: 20
    })
    userApi.getUserCard.mockResolvedValue({ id: 5, nickname: '湖大同学', schoolCode: 'HNU', verifyLevel: 1 })
    userApi.updateUserStatus.mockResolvedValue(null)
    const wrapper = mount(UsersView)
    await flushPromises()
    expect(userApi.listAdminUsers).toHaveBeenCalledWith(
      { schoolCode: undefined, status: undefined, page: 1, size: 20 },
      { silent: true }
    )
    expect(wrapper.find('[data-testid="admin-users-table"]').text()).toContain('湖大同学')

    await wrapper.find('[data-testid="filter-school"]').setValue('HNU')
    await flushPromises()
    expect(userApi.listAdminUsers).toHaveBeenLastCalledWith(
      { schoolCode: 'HNU', status: undefined, page: 1, size: 20 },
      { silent: true }
    )

    await wrapper.find('[data-testid="user-id"]').setValue('5')
    await wrapper.find('.toolbar button:not([data-testid])').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="admin-user-card"]').text()).toContain('湖大同学')

    await wrapper.find('[data-testid="ban"]').trigger('click')
    await flushPromises()
    expect(userApi.updateUserStatus).toHaveBeenCalledWith('5', 2, { silent: true })
    expect(wrapper.find('[data-testid="admin-result"]').text()).toContain('已封禁')

    await wrapper.find('[data-unban-row="6"]').trigger('click')
    await flushPromises()
    expect(userApi.updateUserStatus).toHaveBeenCalledWith('6', 1, { silent: true })
    expect(wrapper.find('[data-testid="admin-result"]').text()).toContain('已解封')
  })

  it('后台动态治理可筛选列表并下架违规动态', async () => {
    postApi.listPosts.mockResolvedValue({
      records: [
        {
          id: 31,
          authorId: 5,
          nickname: '湖大同学',
          schoolCode: 'HNU',
          content: '周末打球顺便发一条动态',
          images: [],
          createdAt: '2026-12-20T10:00:00',
          gathering: { id: 9, title: '羽毛球局', currentPeople: 2, maxPeople: 4 }
        }
      ],
      total: 1,
      page: 1,
      size: 20
    })
    postApi.adminTakeDownPost.mockResolvedValue(null)
    const wrapper = mount(AdminPostsView)
    await flushPromises()
    expect(wrapper.find('[data-testid="admin-posts-table"]').text()).toContain('周末打球顺便发一条动态')

    await wrapper.find('[data-takedown-post="31"]').trigger('click')
    await flushPromises()
    expect(postApi.adminTakeDownPost).toHaveBeenCalledWith(31, { silent: true })
    expect(wrapper.find('[data-testid="admin-post-feedback"]').text()).toContain('POST_REMOVED')
  })
})
