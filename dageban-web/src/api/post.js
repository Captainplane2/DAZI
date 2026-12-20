import { http } from './http'

/**
 * POST /api/posts：{ content, images?, gatheringId? } → { id }
 * 需 Lv2，正文 1~500 字，最多 4 张 /uploads/... 图片，仅可挂本人未开始招募局
 */
export function publishPost({ content, images, gatheringId }, config) {
  const payload = { content }
  if (Array.isArray(images) && images.length > 0) payload.images = images
  if (gatheringId != null && gatheringId !== '') payload.gatheringId = Number(gatheringId)
  return http.post('/api/posts', payload, config)
}

/** GET /api/posts?schoolCode=&gatheringId=&page=1&size=20 */
export function listPosts({ schoolCode, gatheringId, page = 1, size = 20 } = {}, config) {
  const params = { page, size }
  if (schoolCode) params.schoolCode = schoolCode
  if (gatheringId != null && gatheringId !== '') params.gatheringId = Number(gatheringId)
  return http.get('/api/posts', { params, ...config })
}

/** GET /api/posts/{id} */
export function getPostDetail(id, config) {
  return http.get(`/api/posts/${encodeURIComponent(id)}`, config)
}

/** DELETE /api/posts/{id}：作者删除动态（1→2） */
export function deleteMyPost(id, config) {
  return http.delete(`/api/posts/${encodeURIComponent(id)}`, config)
}

/** DELETE /api/admin/posts/{id}：管理员下架动态（1→3，重复返 40902，通知作者 POST_REMOVED） */
export function adminTakeDownPost(id, config) {
  return http.delete(`/api/admin/posts/${encodeURIComponent(id)}`, config)
}
