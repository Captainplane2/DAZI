import { http } from './http'

/**
 * Profile：{ id, email, nickname, avatar, role, schoolCode, verifyLevel, gender, creditScore }
 * Card：   { id, nickname, avatar, schoolCode, verifyLevel, gender }
 */

/** GET /api/user/profile */
export function getProfile() {
  return http.get('/api/user/profile')
}

/** PUT /api/user/profile：avatar 省略会被后端清空，因此始终显式传入 */
export function updateProfile({ nickname, avatar }) {
  return http.put('/api/user/profile', { nickname, avatar: avatar || null })
}

/** GET /api/users/{id} → 公开名片 */
export function getUserCard(id, config) {
  return http.get(`/api/users/${encodeURIComponent(id)}`, config)
}

/** GET /api/admin/users?schoolCode=&status=&page=1&size=20（仅返回学生账号，ID 倒序） */
export function listAdminUsers({ schoolCode, status, page = 1, size = 20 } = {}, config) {
  const params = { page, size }
  if (schoolCode) params.schoolCode = schoolCode
  if (status != null && status !== '') params.status = Number(status)
  return http.get('/api/admin/users', { params, ...config })
}

/** PUT /api/admin/users/{id}/status：1 启用 / 2 封禁（仅管理员可操作学生） */
export function updateUserStatus(id, status, config) {
  return http.put(`/api/admin/users/${encodeURIComponent(id)}/status`, { status }, config)
}
