import { http } from './http'

/**
 * GET /api/friends?status=0|1&page=1&size=20
 * status: 0=收到的待审申请, 1=已同意好友（默认）
 * 记录：{ id, friendId, nickname, avatar, schoolCode, verifyLevel, sourceGatheringId, status, createdAt }
 * 注意：id 为好友关系记录主键（处理申请/删除好友须传 id，而非 friendId）
 */
export function listFriends({ status = 1, page = 1, size = 20 } = {}, config) {
  return http.get('/api/friends', { params: { status, page, size }, ...config })
}

/** POST /api/friends/apply：{ friendId, sourceGatheringId } → { id }（需 Lv2 且双方同局完局并到场） */
export function applyFriend({ friendId, sourceGatheringId }, config) {
  return http.post('/api/friends/apply', { friendId: Number(friendId), sourceGatheringId: Number(sourceGatheringId) }, config)
}

/** PUT /api/friends/{id}/handle：{ status: 1同意 | 2拒绝 }（接收人可为 Lv1） */
export function handleFriendRequest(id, status, config) {
  return http.put(`/api/friends/${encodeURIComponent(id)}/handle`, { status: Number(status) }, config)
}

/** DELETE /api/friends/{id}：按本人方向记录主键静默双向解除好友 */
export function removeFriend(id, config) {
  return http.delete(`/api/friends/${encodeURIComponent(id)}`, config)
}

/** POST /api/friends/invite：{ friendId, gatheringId } → null（需 Lv2 发起人，不占位、不自动报名） */
export function inviteFriend({ friendId, gatheringId }, config) {
  return http.post('/api/friends/invite', { friendId: Number(friendId), gatheringId: Number(gatheringId) }, config)
}
