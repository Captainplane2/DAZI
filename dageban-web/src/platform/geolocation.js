import { getSchoolCenter } from '@/constants/schools'
import { wgs84ToGcj02 } from '@/utils/geo'

/**
 * 平台适配层：获取当前用户 GCJ-02 位置（#8 Capacitor 封装时切至 @capacitor/geolocation）。
 * 浏览器定位拒绝、不支持或超时时，自动以所属高校默认中心坐标兜底且绝不抛错（TC-14）。
 */
export function resolveUserLocation(schoolCode, { geo = globalThis.navigator?.geolocation, timeout = 5000 } = {}) {
  const fallback = () => {
    const center = getSchoolCenter(schoolCode)
    return {
      lat: center.lat,
      lng: center.lng,
      source: 'school-fallback',
      landmark: center.landmark
    }
  }

  if (!geo || typeof geo.getCurrentPosition !== 'function') {
    return Promise.resolve(fallback())
  }

  return new Promise((resolve) => {
    let settled = false
    const done = (result) => {
      if (settled) return
      settled = true
      resolve(result)
    }

    try {
      geo.getCurrentPosition(
        (pos) => {
          try {
            const gcj = wgs84ToGcj02(pos.coords.latitude, pos.coords.longitude)
            done({ lat: gcj.lat, lng: gcj.lng, source: 'gps', landmark: '当前位置' })
          } catch {
            done(fallback())
          }
        },
        () => done(fallback()),
        { enableHighAccuracy: false, timeout, maximumAge: 60_000 }
      )
    } catch {
      done(fallback())
    }
  })
}
