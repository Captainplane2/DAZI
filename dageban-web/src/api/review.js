import { http } from './http'

/** POST /api/reviews：完局 24 小时内提交 5 星匿名同局互评（可选 absent 未到场） */
export function createReview({ gatheringId, toUserId, rating, tags = [], comment = null, absent = false }, config) {
  return http.post(
    '/api/reviews',
    {
      gatheringId: Number(gatheringId),
      toUserId: Number(toUserId),
      rating: Number(rating),
      tags,
      comment: comment && comment.trim() ? comment.trim() : null,
      absent: Boolean(absent)
    },
    config
  )
}

/** GET /api/users/{id}/reviews：查看某用户收到的已公开匿名评价及全量 tagCounts */
export function getUserReviews(userId, { page = 1, size = 20 } = {}, config) {
  return http.get(`/api/users/${encodeURIComponent(userId)}/reviews`, { params: { page, size }, ...config })
}

/** POST /api/gatherings/{id}/feedback：完局 24 小时内已到场非发起人提交独立 5 星活动整体评价 */
export function submitGatheringFeedback(
  gatheringId,
  { overallScore, tags = [], tagMatch = null, wantAgain = null, comment = null },
  config
) {
  const payload = {
    overallScore: Number(overallScore),
    tags,
    comment: comment && comment.trim() ? comment.trim() : null
  }
  if (tagMatch !== null && tagMatch !== undefined && tagMatch !== '') payload.tagMatch = Number(tagMatch)
  if (wantAgain !== null && wantAgain !== undefined && wantAgain !== '') payload.wantAgain = Number(wantAgain)
  return http.post(`/api/gatherings/${encodeURIComponent(gatheringId)}/feedback`, payload, config)
}

/** GET /api/gatherings/{id}/feedback：查看活动整体评价统计与 24h 清算后公开的匿名评价列表 */
export function getGatheringFeedback(gatheringId, { page = 1, size = 20 } = {}, config) {
  return http.get(`/api/gatherings/${encodeURIComponent(gatheringId)}/feedback`, {
    params: { page, size },
    ...config
  })
}
