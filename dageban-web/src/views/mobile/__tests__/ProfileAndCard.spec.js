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
vi.mock('@/api/review', () => ({ getUserReviews: vi.fn().mockResolvedValue({ records: [], total: 0, tagCounts: {} }) }))
vi.mock('@/api/tags', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, getTagCatalog: vi.fn().mockResolvedValue(actual.DEFAULT_TAG_CATALOG) }
})

const STUDENT = {
  id: 2,
  email: 's1@hnu.edu.cn',
  nickname: '岳麓小搭',
  avatar: null,
  role: 0,
  schoolCode: 'HNU',
  verifyLevel: 1,
  gender: 0,
  creditScore: 80,
  creditLevel: 'GOOD',
  reputationDormant: false,
  presetTags: ['火锅'],
  customTags: ['不吃香菜']
}

describe('个人中心、编辑资料与公开名片（#3 & #15）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('我的页面展示昵称、学校、Lv1、脱敏信誉等级（不暴露数字分）及 60 天保鲜提示', async () => {
    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = { ...STUDENT, reputationDormant: true }
    const router = createAppRouter(createMemoryHistory())
    await router.push('/me')
    const wrapper = mount(MeView, { global: { plugins: [pinia, router] } })
    expect(wrapper.find('[data-testid="me-nickname"]').text()).toBe('岳麓小搭')
    expect(wrapper.find('[data-testid="me-credit"]').text()).toBe('信誉良好')
    expect(wrapper.find('[data-testid="me-credit"]').text()).not.toContain('80')
    expect(wrapper.find('[data-testid="me-dormant-tip"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('湖南大学')
    expect(wrapper.text()).toContain('Lv1 · 校园邮箱已验证')
  })

  it('编辑资料提交裁剪后的昵称、头像与预设/自定义标签并回到「我的」', async () => {
    userApi.updateProfile.mockResolvedValue({
      ...STUDENT,
      nickname: '麓山球友',
      avatar: 'https://img.example.com/a.png',
      presetTags: ['火锅', '准时'],
      customTags: ['不吃香菜']
    })
    const pinia = createPinia()
    const auth = useAuthStore(pinia)
    auth.token = 'jwt'
    auth.profile = STUDENT
    const router = createAppRouter(createMemoryHistory())
    await router.push('/me/edit')
    const wrapper = mount(ProfileEditView, { global: { plugins: [pinia, router] } })
    await flushPromises()
    await wrapper.find('input[name="nickname"]').setValue(' 麓山球友 ')
    await wrapper.find('textarea[name="avatar"]').setValue(' https://img.example.com/a.png ')
    await wrapper.find('[data-preset-tag="准时"]').trigger('click')
    await wrapper.find('form').trigger('submit')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.name).toBe('me')
    })
    expect(userApi.updateProfile).toHaveBeenCalledWith({
      nickname: '麓山球友',
      avatar: 'https://img.example.com/a.png',
      presetTags: ['火锅', '准时'],
      customTags: ['不吃香菜']
    })
    expect(auth.profile.nickname).toBe('麓山球友')
  })

  it('公开名片展示信誉等级与近期成功活动简卡徽章，40401 时显示用户不存在', async () => {
    userApi.getUserCard.mockResolvedValueOnce({
      id: 9,
      nickname: '师大同学',
      avatar: null,
      schoolCode: 'HUNNU',
      verifyLevel: 2,
      gender: 2,
      creditLevel: 'LONG_TERM_EXCELLENT',
      presetTags: ['摄影'],
      customTags: ['胶片爱好者'],
      recentGatherings: [
        {
          id: 55,
          title: '岳麓山清晨拍日出',
          category: '出游',
          startTime: '2026-12-10T06:00:00',
          endTime: '2026-12-10T09:00:00',
          role: 1,
          presetTags: ['摄影'],
          customTags: [],
          participantCount: 4,
          feedbackGrade: 'EXCELLENT',
          feedbackGradeLabel: '非常精彩',
          feedbackCount: 3
        }
      ]
    })
    const pinia = createPinia()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/users/9')
    const wrapper = mount(UserCardView, { global: { plugins: [pinia, router] } })
    await flushPromises()
    expect(wrapper.find('[data-testid="user-card"]').text()).toContain('师大同学')
    expect(wrapper.find('[data-testid="user-card"]').text()).toContain('信誉长期极佳')
    expect(wrapper.find('[data-testid="recent-feedback-grade"]').text()).toBe('非常精彩')

    userApi.getUserCard.mockRejectedValueOnce(Object.assign(new Error('目标资源不存在'), { code: 40401 }))
    await router.push('/users/999')
    await flushPromises()
    expect(wrapper.text()).toContain('用户不存在')
  })
})
