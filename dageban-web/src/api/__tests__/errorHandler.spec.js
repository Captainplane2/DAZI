import { createMemoryHistory } from 'vue-router'
import { describe, expect, it, vi } from 'vitest'
import { createApiErrorHandler } from '../errorHandler'
import { ApiError } from '../http'
import { createAppRouter } from '@/router'

async function setup(path = '/') {
  const router = createAppRouter(createMemoryHistory())
  await router.push(path)
  const auth = { clear: vi.fn() }
  const notify = vi.fn()
  const alert = vi.fn()
  const replace = vi.spyOn(router, 'replace')
  return { router, auth, notify, alert, replace, handle: createApiErrorHandler({ auth, router, notify, alert }) }
}

describe('全局错误处理策略', () => {
  it('40101：清除登录态并在受保护页跳转登录页（携带回跳地址）', async () => {
    const { auth, notify, replace, handle } = await setup('/me')
    handle(new ApiError({ code: 40101, message: '未登录' }))
    expect(auth.clear).toHaveBeenCalled()
    expect(notify).toHaveBeenCalledWith('未登录')
    expect(replace).toHaveBeenCalledWith({ name: 'login', query: { redirect: '/me' } })
  })

  it('40101：公开页面（如登录页自身）不跳转', async () => {
    const { replace, handle } = await setup('/login')
    handle(new ApiError({ code: 40101, message: '邮箱或密码错误' }))
    expect(replace).not.toHaveBeenCalled()
  })

  it('40301：强制退出、弹窗提示封禁，后台页跳转后台登录页', async () => {
    const { auth, alert, replace, handle } = await setup('/admin/users')
    handle(new ApiError({ code: 40301, message: '账号已被封禁' }))
    expect(auth.clear).toHaveBeenCalled()
    expect(alert).toHaveBeenCalledWith(expect.objectContaining({ title: '账号已被封禁' }))
    expect(replace).toHaveBeenCalledWith({ name: 'admin-login', query: { redirect: '/admin/users' } })
  })

  it('40303 等其他业务码仅轻提示，不清除登录态', async () => {
    const { auth, notify, replace, handle } = await setup('/me')
    handle(new ApiError({ code: 40303, message: '权限不足' }))
    expect(auth.clear).not.toHaveBeenCalled()
    expect(replace).not.toHaveBeenCalled()
    expect(notify).toHaveBeenCalledWith('权限不足')
  })
})
