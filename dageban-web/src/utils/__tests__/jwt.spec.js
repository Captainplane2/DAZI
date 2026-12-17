import { describe, expect, it } from 'vitest'
import { decodeJwtPayload, isJwtExpired } from '../jwt'

function fakeJwt(payload) {
  const encode = (obj) => btoa(JSON.stringify(obj)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_')
  return `${encode({ alg: 'HS256' })}.${encode(payload)}.sig`
}

describe('JWT 本地过期判断', () => {
  it('解析载荷', () => {
    expect(decodeJwtPayload(fakeJwt({ userId: 7, role: 0, exp: 100 }))).toMatchObject({ userId: 7, role: 0 })
  })

  it('按 exp 判断是否过期', () => {
    const now = 1_800_000_000_000
    expect(isJwtExpired(fakeJwt({ exp: now / 1000 + 60 }), now)).toBe(false)
    expect(isJwtExpired(fakeJwt({ exp: now / 1000 }), now)).toBe(true)
  })

  it('无法解析视为过期', () => {
    expect(isJwtExpired('garbage')).toBe(true)
    expect(isJwtExpired('')).toBe(true)
  })
})
