import { describe, expect, it, vi } from 'vitest'
import { resolveUserLocation } from '../geolocation'
import { getSchoolCenter } from '@/constants/schools'

describe('定位平台适配层（TC-14 拒定位降级）', () => {
  it('用户拒绝授予定位权限时自动按所属高校默认中心坐标兜底且不抛错', async () => {
    const deniedGeo = {
      getCurrentPosition: vi.fn((_ok, err) => err({ code: 1, message: 'User denied Geolocation' }))
    }
    const res = await resolveUserLocation('CSU', { geo: deniedGeo })
    const csu = getSchoolCenter('CSU')
    expect(res).toEqual({
      lat: csu.lat,
      lng: csu.lng,
      source: 'school-fallback',
      landmark: csu.landmark
    })
  })

  it('环境不支持定位时自动按高校默认坐标兜底', async () => {
    const res = await resolveUserLocation('HUNNU', { geo: null })
    const hunnu = getSchoolCenter('HUNNU')
    expect(res.source).toBe('school-fallback')
    expect(res.lat).toBe(hunnu.lat)
    expect(res.lng).toBe(hunnu.lng)
  })

  it('定位成功时执行 WGS-84 → GCJ-02 纠偏', async () => {
    const okGeo = {
      getCurrentPosition: vi.fn((ok) => ok({ coords: { latitude: 28.1802, longitude: 112.9445 } }))
    }
    const res = await resolveUserLocation('HNU', { geo: okGeo })
    expect(res.source).toBe('gps')
    expect(res.lng).not.toBe(112.9445)
  })
})
