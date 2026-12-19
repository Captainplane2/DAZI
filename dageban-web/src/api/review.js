import { http } from './http'

/** POST /api/reviews：完局 48 小时内提交同局评价 */
export function createReview({ gatheringId, toUserId, rating, tags = [], comment = null }, config) {
  return http.post(
    '/api/reviews',
    {
      gatheringId: Number(gatheringId),
      toUserId: Number(toUserId),
      rating: Number(rating),
      tags,
      comment: comment && comment.trim() ? comment.trim() : null
    },
    config
  )
}

/** GET /api/users/{id}/reviews：查看某用户收到的评价列表及全量 tagCounts */
export function getUserReviews(userId, { page = 1, size = 20 } = {}, config) {
  return http.get(`/api/users/${encodeURIComponent(userId)}/reviews`, { params: { page, size }, ...config })
}
