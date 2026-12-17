import { http } from './http'

/** POST /api/auth/email-code：发送 6 位注册验证码（60 秒冷却、5 分钟有效） */
export function sendEmailCode({ email, schoolCode }) {
  return http.post('/api/auth/email-code', { email, schoolCode })
}

/** POST /api/auth/register → Profile（注册后需另行登录） */
export function register({ email, schoolCode, code, password }) {
  return http.post('/api/auth/register', { email, schoolCode, code: String(code), password })
}

/** POST /api/auth/login → { token }（24 小时有效） */
export function login({ email, password }) {
  return http.post('/api/auth/login', { email, password })
}
