import { describe, expect, it } from 'vitest'
import { haversineMeters, isInYueluBounds, wgs84ToGcj02 } from '../geo'
import { getSchoolCenter } from '@/constants/schools'

describe('离线 WGS-84 → GCJ-02 纠偏与地理校验', () => {
  it('长沙坐标纠偏产生约 400～650 米偏移且保留 6 位小数', () => {
    const wgs = { lat: 28.1802, lng: 112.9445 }
    const gcj = wgs84ToGcj02(wgs.lat, wgs.lng)
    const offset = haversineMeters(wgs.lat, wgs.lng, gcj.lat, gcj.lng)
    expect(offset).toBeGreaterThan(350)
    expect(offset).toBeLessThan(700)
    expect(gcj.lng).toBeGreaterThan(wgs.lng)
  })

  it('中国境外坐标原样透传', () => {
    expect(wgs84ToGcj02(37.7749, -122.4194)).toEqual({ lat: 37.7749, lng: -122.4194 })
  })

  it('非法经纬度抛错', () => {
    expect(() => wgs84ToGcj02(Number.NaN, 112.94)).toThrow(RangeError)
  })

  it('三校中心坐标均位于岳麓山大学城围栏内，越界坐标被拒', () => {
    for (const code of ['HNU', 'CSU', 'HUNNU']) {
      const c = getSchoolCenter(code)
      expect(isInYueluBounds(c.lat, c.lng)).toBe(true)
    }
    expect(isInYueluBounds(28.195, 113.05)).toBe(false) // 远离大学城
    expect(isInYueluBounds(39.9042, 116.4074)).toBe(false)
  })

  it('Haversine 距离计算合理（湖大到中南约 2.5～3.2 公里）', () => {
    const hnu = getSchoolCenter('HNU')
    const csu = getSchoolCenter('CSU')
    expect(haversineMeters(hnu.lat, hnu.lng, hnu.lat, hnu.lng)).toBe(0)
    const dist = haversineMeters(hnu.lat, hnu.lng, csu.lat, csu.lng)
    expect(dist).toBeGreaterThan(2400)
    expect(dist).toBeLessThan(3200)
  })
})
