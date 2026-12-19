import { Geolocation } from '@capacitor/geolocation'
import { getSchoolCenter } from '@/constants/schools'
import { wgs84ToGcj02 } from '@/utils/geo'
import { isNative } from './native'

/**
 * 平台适配层：获取当前用户 GCJ-02 位置。
 *  - Capacitor 5 原生端优先使用 @capacitor/geolocation
 *  - Web/H5 端使用 navigator.geolocation
 *  - 拒绝授予定位、不支持或超时时，自动以所属高校默认中心坐标兜底且绝不抛错（TC-14）
 */
export async function resolveUserLocation(
  schoolCode,
  { geo = globalThis.navigator?.geolocation, native = isNative(), timeout = 5000 } = {}
) {
  const fallback = () => {
    const center = getSchoolCenter(schoolCode)
    return {
      lat: center.lat,
      lng: center.lng,
      source: 'school-fallback',
      landmark: center.landmark
    }
  }

  if (native) {
    try {
      const pos = await Geolocation.getCurrentPosition({ enableHighAccuracy: false, timeout })
      const gcj = wgs84ToGcj02(pos.coords.latitude, pos.coords.longitude)
      return { lat: gcj.lat, lng: gcj.lng, source: 'gps', landmark: '当前位置' }
    } catch {
      return fallback()
    }
  }

  if (!geo || typeof geo.getCurrentPosition !== 'function') {
    return fallback()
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
