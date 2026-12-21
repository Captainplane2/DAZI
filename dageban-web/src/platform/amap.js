/**
 * 高德地图 Web JS API 2.0 懒加载器：
 *  - 加载前写入 window._AMapSecurityConfig.serviceHost = (VITE_API_BASE || origin) + '/_AMapService'
 *    保证同域 H5 走当前站点反代，Capacitor Android 本地壳（https://localhost）也能正确指向生产反代域名
 *  - 浏览器侧只持公开的 VITE_AMAP_KEY，绝不接触安全密钥 securityJsCode
 */
let loaderPromise = null

export function hasAmapKey() {
  return Boolean((import.meta.env.VITE_AMAP_KEY || '').trim())
}

export function resolveAmapServiceHost({
  apiBase = import.meta.env.VITE_API_BASE || '',
  origin = typeof window !== 'undefined' ? window.location.origin : ''
} = {}) {
  const base = String(apiBase || origin || '')
    .trim()
    .replace(/\/+$/, '')
  return `${base}/_AMapService`
}

export function loadAmap({ plugins = ['AMap.PlaceSearch', 'AMap.Geocoder'] } = {}) {
  if (typeof window === 'undefined') {
    return Promise.reject(new Error('仅浏览器环境支持高德地图'))
  }
  if (window.AMap) return Promise.resolve(window.AMap)

  const key = (import.meta.env.VITE_AMAP_KEY || '').trim()
  if (!key) {
    return Promise.reject(new Error('未配置高德地图 Key'))
  }

  if (loaderPromise) return loaderPromise

  window._AMapSecurityConfig = {
    serviceHost: resolveAmapServiceHost()
  }

  loaderPromise = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    const query = new URLSearchParams({
      v: '2.0',
      key,
      plugin: plugins.join(',')
    })
    script.src = `https://webapi.amap.com/maps?${query.toString()}`
    script.async = true
    script.onload = () => {
      if (window.AMap) resolve(window.AMap)
      else {
        loaderPromise = null
        reject(new Error('高德地图脚本加载异常'))
      }
    }
    script.onerror = () => {
      loaderPromise = null
      reject(new Error('高德地图脚本网络加载失败'))
    }
    document.head.appendChild(script)
  })

  return loaderPromise
}
