import { http } from './http'

/** GET /api/gatherings/{id}/messages：游标分页历史消息（返回倒序数组，前端按 id 升序展示） */
export function getChatMessages(gatheringId, { beforeId, limit = 20 } = {}, config) {
  const params = { limit }
  if (beforeId != null) params.beforeId = beforeId
  return http.get(`/api/gatherings/${encodeURIComponent(gatheringId)}/messages`, { params, ...config })
}

/** POST /api/files/upload：上传图片（≤ 5MB，JPG/PNG）→ { url: '/uploads/YYYY/MM/uuid.jpg' } */
export function uploadChatImage(file, config) {
  const form = new FormData()
  form.append('file', file)
  return http.post('/api/files/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    ...config
  })
}

/** PUT /api/notifications/read：批量标记通知已读 */
export function markNotificationsRead(ids, config) {
  return http.put('/api/notifications/read', { ids }, config)
}
