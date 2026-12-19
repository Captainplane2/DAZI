import { describe, expect, it } from 'vitest'
import { computeTargetSize } from '../imageCompress'

describe('聊天图片尺寸压缩计算（长边 ≤ 1280px）', () => {
  it('大图按长边等比缩放到 1280px', () => {
    expect(computeTargetSize(4000, 3000)).toEqual({ width: 1280, height: 960 })
    expect(computeTargetSize(1500, 3000)).toEqual({ width: 640, height: 1280 })
  })

  it('长边不超过 1280px 时保持原尺寸', () => {
    expect(computeTargetSize(800, 600)).toEqual({ width: 800, height: 600 })
    expect(computeTargetSize(1280, 720)).toEqual({ width: 1280, height: 720 })
  })

  it('非法尺寸抛出异常', () => {
    expect(() => computeTargetSize(0, 100)).toThrow(RangeError)
  })
})
