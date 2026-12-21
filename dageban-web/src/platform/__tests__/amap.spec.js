import { describe, expect, it } from 'vitest'
import { resolveAmapServiceHost } from '../amap'

describe('高德地图代理地址解析', () => {
  it('同域部署未配置 VITE_API_BASE 时使用当前页面 origin', () => {
    expect(resolveAmapServiceHost({ apiBase: '', origin: 'https://dazi.example.com' })).toBe(
      'https://dazi.example.com/_AMapService'
    )
  })

  it('Capacitor Android 配置 VITE_API_BASE 时优先指向生产反代域名并去尾斜杠', () => {
    expect(
      resolveAmapServiceHost({
        apiBase: 'https://dazi.example.com/',
        origin: 'https://localhost'
      })
    ).toBe('https://dazi.example.com/_AMapService')
  })
})
