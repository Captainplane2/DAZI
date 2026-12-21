import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import RegisterView from '../RegisterView.vue'
import { createAppRouter } from '@/router'
import * as authApi from '@/api/auth'

vi.mock('@/api/auth', () => ({ sendEmailCode: vi.fn(), register: vi.fn(), login: vi.fn() }))

async function mountRegister() {
  const router = createAppRouter(createMemoryHistory())
  await router.push('/register')
  await router.isReady()
  const wrapper = mount(RegisterView, { global: { plugins: [createPinia(), router] } })
  return { wrapper, router }
}

describe('校园邮箱注册页', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('邮箱与所选学校不匹配时不发送验证码', async () => {
    const { wrapper } = await mountRegister()
    await wrapper.find('input[name="email"]').setValue('s1@csu.edu.cn')
    await wrapper.find('[data-testid="send-code"]').trigger('click')
    await flushPromises()
    expect(authApi.sendEmailCode).not.toHaveBeenCalled()
  })

  it('发送成功后进入 60 秒冷却，倒计时结束可重发', async () => {
    vi.useFakeTimers()
    authApi.sendEmailCode.mockResolvedValue(null)
    const { wrapper } = await mountRegister()
    await wrapper.find('[data-school="CSU"]').trigger('click')
    await wrapper.find('input[name="email"]').setValue('s1@mail.csu.edu.cn')
    const button = () => wrapper.find('[data-testid="send-code"]')
    await button().trigger('click')
    await flushPromises()
    expect(authApi.sendEmailCode).toHaveBeenCalledWith({ email: 's1@mail.csu.edu.cn', schoolCode: 'CSU' })
    expect(button().text()).toContain('60s')
    expect(button().attributes('disabled')).toBeDefined()

    await vi.advanceTimersByTimeAsync(60_000)
    expect(button().text()).toBe('发送验证码')
    expect(button().attributes('disabled')).toBeUndefined()
  })

  it('发送失败（如 42901）不进入冷却', async () => {
    authApi.sendEmailCode.mockRejectedValue(Object.assign(new Error('操作过于频繁'), { code: 42901 }))
    const { wrapper } = await mountRegister()
    await wrapper.find('input[name="email"]').setValue('s1@hnu.edu.cn')
    await wrapper.find('[data-testid="send-code"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="send-code"]').text()).toBe('发送验证码')
  })

  it('未勾选用户协议与隐私政策时拦截提交，勾选后注册成功并跳转登录页', async () => {
    authApi.register.mockResolvedValue({ id: 3 })
    const { wrapper, router } = await mountRegister()
    await wrapper.find('input[name="email"]').setValue('s1@hnu.edu.cn')
    await wrapper.find('input[name="code"]').setValue('012345')
    await wrapper.find('input[name="password"]').setValue('password1')
    await wrapper.find('input[name="confirm"]').setValue('password1')

    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(authApi.register).not.toHaveBeenCalled()

    await wrapper.find('[data-testid="register-agree"]').setValue(true)
    await wrapper.find('form').trigger('submit')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.name).toBe('login')
    })
    expect(authApi.register).toHaveBeenCalledWith({ email: 's1@hnu.edu.cn', schoolCode: 'HNU', code: '012345', password: 'password1' })
    expect(router.currentRoute.value.query.email).toBe('s1@hnu.edu.cn')
  })
})
