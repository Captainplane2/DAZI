import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import VerifyView from '../VerifyView.vue'
import { useAuthStore } from '@/stores/auth'
import * as verifyApi from '@/api/verify'
import * as userApi from '@/api/user'

vi.mock('@/api/verify', () => ({ submitChsiVerify: vi.fn(), getNotifications: vi.fn() }))
vi.mock('@/api/user', () => ({ getProfile: vi.fn() }))

function setup(verifyLevel = 1) {
  const pinia = createPinia()
  const auth = useAuthStore(pinia)
  auth.token = 'jwt'
  auth.profile = {
    id: 2,
    email: 's1@hnu.edu.cn',
    nickname: '小搭',
    role: 0,
    schoolCode: 'HNU',
    verifyLevel,
    gender: verifyLevel === 2 ? 2 : 0,
    creditScore: 80
  }
  return { pinia, auth }
}

describe('学籍核验页（#4）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    verifyApi.getNotifications.mockResolvedValue({ records: [], total: 0, page: 1, size: 10 })
  })

  it('未勾选《学籍核验隐私声明》时不可提交，勾选并填 12 位码后提交转人工队列', async () => {
    verifyApi.submitChsiVerify.mockResolvedValue({
      id: 11,
      status: 3,
      schoolCode: '',
      gender: 0,
      validUntil: '',
      failReason: '',
      rejectReason: ''
    })
    const { pinia } = setup(1)
    const wrapper = mount(VerifyView, { global: { plugins: [pinia] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="privacy-statement"]').text()).toContain('仅核验四项必要信息')
    expect(wrapper.find('[data-testid="verify-submit"]').attributes('disabled')).toBeDefined()

    await wrapper.find('input[name="code"]').setValue('ABCD12345678')
    expect(wrapper.find('[data-testid="verify-submit"]').attributes('disabled')).toBeDefined()

    await wrapper.find('[data-testid="verify-consent"]').setValue(true)
    expect(wrapper.find('[data-testid="verify-submit"]').attributes('disabled')).toBeUndefined()

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(verifyApi.submitChsiVerify).toHaveBeenCalledWith({ consent: true, code: 'ABCD12345678' })
    expect(wrapper.find('[data-testid="verify-result"]').text()).toContain('人工审核队列')
  })

  it('自动通过时立即刷新用户资料升级 Lv2', async () => {
    verifyApi.submitChsiVerify.mockResolvedValue({
      id: 12,
      status: 1,
      schoolCode: 'HNU',
      gender: 2,
      validUntil: '2027-06-30',
      failReason: '',
      rejectReason: ''
    })
    userApi.getProfile.mockResolvedValue({
      id: 2,
      email: 's1@hnu.edu.cn',
      nickname: '小搭',
      role: 0,
      schoolCode: 'HNU',
      verifyLevel: 2,
      gender: 2,
      creditScore: 80
    })
    const { pinia, auth } = setup(1)
    const wrapper = mount(VerifyView, { global: { plugins: [pinia] } })
    await flushPromises()

    await wrapper.find('[data-testid="verify-consent"]').setValue(true)
    await wrapper.find('input[name="code"]').setValue('ABCD123456789012')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(userApi.getProfile).toHaveBeenCalled()
    expect(auth.profile.verifyLevel).toBe(2)
    expect(wrapper.find('[data-testid="lv2-active"]').exists()).toBe(true)
  })
})
