import { http } from './http'

/** POST /api/verify/chsi：提交学信网 12/16 位在线验证码（须同意隐私声明） */
export function submitChsiVerify({ consent, code }, config) {
  return http.post('/api/verify/chsi', { consent: Boolean(consent), code: String(code).trim() }, config)
}

/** GET /api/notifications：站内通知列表（含 VERIFY_RESULT） */
export function getNotifications({ page = 1, size = 20 } = {}, config) {
  return http.get('/api/notifications', { params: { page, size }, ...config })
}

/** GET /api/admin/verifies：管理员学籍核验记录分页 */
export function listAdminVerifies({ page = 1, size = 20 } = {}, config) {
  return http.get('/api/admin/verifies', { params: { page, size }, ...config })
}

/** GET /api/admin/verifies/{id}/official-url：解密拼出学信网官方报告链接（供新标签页人工核对） */
export function getVerifyOfficialUrl(id, config) {
  return http.get(`/api/admin/verifies/${encodeURIComponent(id)}/official-url`, config)
}

/** POST /api/admin/verifies/{id}/retry：返回官方报告链接 { url } 供人工重核（严禁后端二次爬虫，记录保持待审 status=3） */
export function retryAdminVerify(id, config) {
  return http.post(`/api/admin/verifies/${encodeURIComponent(id)}/retry`, null, config)
}

/** POST /api/admin/verifies/{id}/approve：人工核验通过（录入性别 1男/2女，同事务清空密文） */
export function approveAdminVerify(id, gender, config) {
  return http.post(`/api/admin/verifies/${encodeURIComponent(id)}/approve`, { gender }, config)
}

/** POST /api/admin/verifies/{id}/reject：人工驳回（1..200 字原因，同事务清空密文） */
export function rejectAdminVerify(id, rejectReason, config) {
  return http.post(`/api/admin/verifies/${encodeURIComponent(id)}/reject`, { rejectReason }, config)
}
