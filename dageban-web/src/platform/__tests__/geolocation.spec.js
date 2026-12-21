import { describe, expect, it, vi } from 'vitest'
import { resolveUserLocation } from '../geolocation'

describe('定位平台适配层（强定位门禁，废除学校中心假坐标）', () => {
  it('用户拒绝授予定位权限时返回 denied 且坐标为空（不伪造学校中心坐标）', async () => {
    const deniedGeo = {
      getCurrentPosition: vi.fn((_ok, err) => err({ code: 1, message: 'User denied Geolocation' }))
    }
    const res = await resolveUserLocation({ geo: deniedGeo, native: false })
    expect(res.status).toBe('denied')
    expect(res.source).toBe('denied')
    expect(res.lat).toBeNull()
    expect(res.lng).toBeNull()
  })

  it('环境不支持定位时返回 unavailable 且坐标为空', async () => {
    const res = await resolveUserLocation({ geo: null, native: false })
    expect(res.status).toBe('unavailable')
    expect(res.lat).toBeNull()
    expect(res.lng).toBeNull()
  })

  it('定位成功时执行 WGS-84 → GCJ-02 纠偏并返回 granted', async () => {
    const okGeo = {
      getCurrentPosition: vi.fn((ok) => ok({ coords: { latitude: 28.1802, longitude: 112.9445 } }))
    }
    const res = await resolveUserLocation({ geo: okGeo, native: false })
    expect(res.status).toBe('granted')
    expect(res.source).toBe('gps')
    expect(res.lng).not.toBe(112.9445)
  })
})
