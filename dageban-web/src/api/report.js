import { http } from './http'

/**
 * POST /api/reports：提交举报/误标申诉工单 → { id }
 * targetType: 1 普通成员 / 2 发起人 / 3 动态 / 4 聊天消息
 */
export function createReport({ targetType, targetId, gatheringId = null, reason, evidenceImgs = [] }, config) {
  const payload = {
    targetType: Number(targetType),
    targetId: Number(targetId),
    reason: String(reason || '').trim(),
    evidenceImgs
  }
  if (gatheringId != null) payload.gatheringId = Number(gatheringId)
  return http.post('/api/reports', payload, config)
}

/** GET /api/admin/reports：管理员分页查看举报工单（省略 status 查全部） */
export function listAdminReports({ status, page = 1, size = 20 } = {}, config) {
  const params = { page, size }
  if (status !== undefined && status !== null && status !== '') params.status = status
  return http.get('/api/admin/reports', { params, ...config })
}

/** GET /api/admin/reports/{id}/context：管理员取证视图（举报详情 + 关联组局 + 升序全量聊天与位置记录） */
export function getAdminReportContext(id, config) {
  return http.get(`/api/admin/reports/${encodeURIComponent(id)}/context`, config)
}

/** PUT /api/admin/reports/{id}/handle：管理员裁决（status: 1 成立 / 2 驳回；仅局主误标传 wrongNoShow=true） */
export function handleAdminReport(id, { status, adminRemark, wrongNoShow = false }, config) {
  return http.put(
    `/api/admin/reports/${encodeURIComponent(id)}/handle`,
    {
      status: Number(status),
      adminRemark: String(adminRemark || '').trim(),
      wrongNoShow: Boolean(wrongNoShow)
    },
    config
  )
}
