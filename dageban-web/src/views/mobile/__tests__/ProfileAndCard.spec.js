import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import MeView from '../MeView.vue'
import ProfileEditView from '../ProfileEditView.vue'
import UserCardView from '../UserCardView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import * as userApi from '@/api/user'

vi.mock('@/api/user', () => ({ getProfile: vi.fn(), updateProfile: vi.fn(), getUserCard: vi.fn(), updateUserStatus: vi.fn() }))

const STUDENT = {
  id: 2,
  email: 's1@hnu.edu.cn',
  nickname: '岳麓小搭',
  avatar: null,
  role: 0,
  schoolCode: 'HNU',
  verifyLevel: 1,
  gender: 0,
  creditScore: 80
}

describe('个人中心、编辑资料与公开名片', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('我的页面展示昵称、学校、Lv1 与初始信用分 80', async () => {
    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = STUDENT
    const router = createAppRouter(createMemoryHistory())
    await router.push('/me')
    const wrapper = mount(MeView, { global: { plugins: [pinia, router] } })
    expect(wrapper.find('[data-testid="me-nickname"]').text()).toBe('岳麓小搭')
    expect(wrapper.find('[data-testid="me-credit"]').text()).toBe('80')
    expect(wrapper.text()).toContain('湖南大学')
    expect(wrapper.text()).toContain('Lv1 · 校园邮箱已验证')
  })

  it('编辑资料提交裁剪后的昵称与头像并回到「我的」', async () => {
    userApi.updateProfile.mockResolvedValue({ ...STUDENT, nickname: '麓山球友', avatar: 'https://img.example.com/a.png' })
    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = STUDENT
    const router = createAppRouter(createMemoryHistory())
    await router.push('/me/edit')
    const wrapper = mount(ProfileEditView, { global: { plugins: [pinia, router] } })
    await wrapper.find('input[name="nickname"]').setValue(' 麓山球友 ')
    await wrapper.find('textarea[name="avatar"]').setValue(' https://img.example.com/a.png ')
    await wrapper.find('form').trigger('submit')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.name).toBe('me')
    })
    expect(userApi.updateProfile).toHaveBeenCalledWith({ nickname: '麓山球友', avatar: 'https://img.example.com/a.png' })
    expect(auth.profile.nickname).toBe('麓山球友')
  })

  it('公开名片仅渲染公开字段，40401 时显示用户不存在', async () => {
    userApi.getUserCard.mockResolvedValueOnce({
      id: 9,
      nickname: '师大同学',
      avatar: null,
      schoolCode: 'HUNNU',
      verifyLevel: 2,
      gender: 2
    })
    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/users/9')
    const wrapper = mount(UserCardView, { global: { plugins: [pinia, router] } })
    await flushPromises()
    expect(wrapper.find('[data-testid="user-card"]').text()).toContain('师大同学')
    expect(wrapper.text()).toContain('湖南师范大学')
    expect(wrapper.text()).toContain('学籍已核验 · 湖师大 女')

    userApi.getUserCard.mockRejectedValueOnce(Object.assign(new Error('目标资源不存在'), { code: 40401 }))
    await router.push('/users/999')
    await flushPromises()
    expect(wrapper.text()).toContain('用户不存在')
  })
})
