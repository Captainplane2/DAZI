import { AxiosError } from 'axios'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, http, setApiErrorHandler, setTokenProvider } from '../http'
import { NETWORK_ERROR_CODE } from '../errorCodes'

function respond(status, data) {
  return vi.fn(async (config) => {
    const response = { data, status, statusText: String(status), headers: {}, config }
    if (status >= 200 && status < 300) return response
    throw new AxiosError('Request failed', 'ERR_BAD_RESPONSE', config, null, response)
  })
}

describe('统一响应请求层', () => {
  const originalAdapter = http.defaults.adapter
  let handler

  beforeEach(() => {
    handler = vi.fn()
    setApiErrorHandler(handler)
    setTokenProvider(() => null)
  })

  afterEach(() => {
    http.defaults.adapter = originalAdapter
    setApiErrorHandler(null)
  })

  it('code=0 时直接返回 data', async () => {
    http.defaults.adapter = respond(200, { code: 0, message: 'ok', data: { service: 'dageban-server' } })
    await expect(http.get('/api/health')).resolves.toEqual({ service: 'dageban-server' })
    expect(handler).not.toHaveBeenCalled()
  })

  it('HTTP 409 + 业务码 40901 抛出 ApiError 并保留 conflicts', async () => {
    const conflicts = [{ id: 1, title: '羽毛球', startTime: '2026-12-18 18:00', endTime: '2026-12-18 20:00' }]
    http.defaults.adapter = respond(409, { code: 40901, message: '报名时间重叠', data: { conflicts } })
    const error = await http.post('/api/gatherings/1/join', { force: false }).catch((e) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ code: 40901, httpStatus: 409, message: '报名时间重叠' })
    expect(error.data.conflicts).toEqual(conflicts)
    expect(handler).toHaveBeenCalledWith(error)
  })

  it('silent 请求不触发普通错误的全局提示，但 40101 / 40301 仍强制触发全局退登', async () => {
    http.defaults.adapter = respond(500, { code: 50001, message: '服务端未预期异常', data: null })
    const error = await http.get('/api/health', { silent: true }).catch((e) => e)
    expect(error.code).toBe(50001)
    expect(handler).not.toHaveBeenCalled()

    http.defaults.adapter = respond(403, { code: 40301, message: '账号已被封禁', data: null })
    const banned = await http.get('/api/users/2', { silent: true }).catch((e) => e)
    expect(banned.code).toBe(40301)
    expect(handler).toHaveBeenCalledWith(banned)
  })

  it('非统一结构的 HTTP 错误归一为 50001', async () => {
    http.defaults.adapter = respond(502, '<html>Bad Gateway</html>')
    const error = await http.get('/api/health').catch((e) => e)
    expect(error).toMatchObject({ code: 50001, httpStatus: 502 })
  })

  it('请求未到达服务端时返回网络错误码', async () => {
    http.defaults.adapter = vi.fn(async (config) => {
      throw new AxiosError('Network Error', 'ERR_NETWORK', config)
    })
    const error = await http.get('/api/health').catch((e) => e)
    expect(error.code).toBe(NETWORK_ERROR_CODE)
  })

  it('已登录时自动携带 Bearer JWT', async () => {
    setTokenProvider(() => 'jwt-token')
    const adapter = respond(200, { code: 0, message: 'ok', data: null })
    http.defaults.adapter = adapter
    await http.get('/api/user/profile')
    expect(adapter.mock.calls[0][0].headers.Authorization).toBe('Bearer jwt-token')
  })
})
