import { describe, expect, it } from 'vitest'
import { ERROR_META, ErrorCode, getErrorMeta } from '../errorCodes'

// 与 Issue #1 及后端 ErrorCode 枚举逐一对齐
const SPEC_CODES = [0, 40001, 40002, 40101, 40301, 40302, 40303, 40304, 40401, 40901, 40902, 40903, 40904, 42201, 42901, 50001]

describe('全局错误码', () => {
  it('恰好包含 Issue #1 锁定的 16 个业务码', () => {
    expect(Object.values(ErrorCode).sort((a, b) => a - b)).toEqual(SPEC_CODES)
    expect(Object.keys(ERROR_META).map(Number).sort((a, b) => a - b)).toEqual(SPEC_CODES)
  })

  it('业务码前三位与 HTTP 状态一致', () => {
    for (const code of SPEC_CODES.filter((c) => c !== 0)) {
      expect(getErrorMeta(code).http).toBe(Math.floor(code / 100))
    }
    expect(getErrorMeta(0).http).toBe(200)
  })

  it('未知业务码返回 null', () => {
    expect(getErrorMeta(12345)).toBeNull()
  })
})
