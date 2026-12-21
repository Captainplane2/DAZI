import { http } from './http'

/**
 * Profile：{ id, email, nickname, avatar, role, schoolCode, verifyLevel, gender,
 *            creditScore, freezeCount, presetTags, customTags, creditLevel, reputationDormant }
 * Card：   { id, nickname, avatar, schoolCode, verifyLevel, gender,
 *            tagCounts, presetTags, customTags, creditLevel, recentGatherings }
 */

/** GET /api/user/profile */
export function getProfile() {
  return http.get('/api/user/profile')
}

/** PUT /api/user/profile：avatar 省略会被后端清空；presetTags/customTags 省略或 null 保留原值，空数组清空 */
export function updateProfile({ nickname, avatar, presetTags, customTags }) {
  const body = { nickname, avatar: avatar || null }
  if (presetTags !== undefined) body.presetTags = presetTags
  if (customTags !== undefined) body.customTags = customTags
  return http.put('/api/user/profile', body)
}

/** GET /api/users/{id} → 公开名片（不含他人数字信誉分） */
export function getUserCard(id, config) {
  return http.get(`/api/users/${encodeURIComponent(id)}`, config)
}

/** GET /api/admin/users?schoolCode=&status=&page=1&size=20（仅返回学生账号，ID 倒序，含数字信誉分与 freezeCount） */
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
