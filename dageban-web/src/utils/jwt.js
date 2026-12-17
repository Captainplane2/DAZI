/** 解析 JWT 载荷（仅用于本地判断过期，不做任何鉴权决策；以服务端校验为准） */
export function decodeJwtPayload(token) {
  try {
    const part = token.split('.')[1]
    const base64 = part.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(part.length / 4) * 4, '=')
    const json = decodeURIComponent(
      Array.from(atob(base64), (c) => `%${c.charCodeAt(0).toString(16).padStart(2, '0')}`).join('')
    )
    return JSON.parse(json)
  } catch {
    return null
  }
}

/** 无法解析或 exp 已到期均视为过期 */
export function isJwtExpired(token, now = Date.now()) {
  const payload = token ? decodeJwtPayload(token) : null
  if (!payload || typeof payload.exp !== 'number') return true
  return payload.exp * 1000 <= now
}
