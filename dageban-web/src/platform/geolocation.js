import { Geolocation } from '@capacitor/geolocation'
import { wgs84ToGcj02 } from '@/utils/geo'
import { isNative } from './native'

/**
 * 平台适配层：严格获取用户真实 GCJ-02 位置（废除学校中心假坐标兜底）：
 *  - Capacitor 5 原生端主动请求定位权限（requestPermissions）后再取位
 *  - Web/H5 端通过 navigator.geolocation 发起浏览器授权请求
 *  - 拒绝权限返回 { status: 'denied', lat: null, lng: null, source: 'denied', message }
 *  - 设备不支持/未开定位/超时返回 { status: 'unavailable', lat: null, lng: null, source: 'unavailable', message }
 */
export async function resolveUserLocation(
  _schoolCodeOrOpts,
  maybeOpts
) {
  const opts =
    typeof _schoolCodeOrOpts === 'object' && _schoolCodeOrOpts !== null
      ? _schoolCodeOrOpts
      : maybeOpts || {}
  const {
    geo = globalThis.navigator?.geolocation,
    native = isNative(),
    timeout = 6000,
    requestPermission = true
  } = opts

  const denied = (message = '定位权限已被拒绝，请在系统或浏览器设置中开启位置权限后重试') => ({
    status: 'denied',
    lat: null,
    lng: null,
    source: 'denied',
    landmark: '',
    message
  })

  const unavailable = (message = '暂未能获取定位，请检查设备定位服务是否开启后重试') => ({
    status: 'unavailable',
    lat: null,
    lng: null,
    source: 'unavailable',
    landmark: '',
    message
  })

  if (native) {
    try {
      let perm = await Geolocation.checkPermissions?.()
      const state = perm?.location || perm?.coarseLocation
      if (state !== 'granted') {
        if (!requestPermission) return denied()
        perm = await Geolocation.requestPermissions?.()
        const after = perm?.location || perm?.coarseLocation
        if (after && after !== 'granted') return denied()
      }
      const pos = await Geolocation.getCurrentPosition({ enableHighAccuracy: false, timeout })
      const gcj = wgs84ToGcj02(pos.coords.latitude, pos.coords.longitude)
      return {
        status: 'granted',
        lat: gcj.lat,
        lng: gcj.lng,
        source: 'gps',
        landmark: '当前位置',
        message: ''
      }
    } catch (err) {
      const msg = String(err?.message || '').toLowerCase()
      if (msg.includes('denied') || msg.includes('permission')) return denied()
      return unavailable()
    }
  }

  if (!geo || typeof geo.getCurrentPosition !== 'function') {
    return unavailable('当前浏览器不支持定位服务，无法提供距离与地图选点')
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
            done({
              status: 'granted',
              lat: gcj.lat,
              lng: gcj.lng,
              source: 'gps',
              landmark: '当前位置',
              message: ''
            })
          } catch {
            done(unavailable())
          }
        },
        (err) => {
          if (err && Number(err.code) === 1) done(denied())
          else done(unavailable())
        },
        { enableHighAccuracy: false, timeout, maximumAge: 60_000 }
      )
    } catch {
      done(unavailable())
    }
  })
}
