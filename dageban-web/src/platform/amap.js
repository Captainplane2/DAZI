/**
 * 高德地图 Web JS API 2.0 懒加载器：
 *  - 加载前写入 window._AMapSecurityConfig.serviceHost = origin + '/_AMapService'
 *  - 浏览器侧只持公开的 VITE_AMAP_KEY，绝不接触安全密钥 securityJsCode
 */
let loaderPromise = null

export function hasAmapKey() {
  return Boolean((import.meta.env.VITE_AMAP_KEY || '').trim())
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
    serviceHost: `${window.location.origin}/_AMapService`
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
