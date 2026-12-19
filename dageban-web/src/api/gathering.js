import { http } from './http'

/** POST /api/gatherings：发布组局（同事务自动加入为发起人并创建聊天室） */
export function publishGathering(payload, config) {
  return http.post('/api/gatherings', payload, config)
}

/** GET /api/gatherings：组局广场列表（支持 category/schoolScope/sort/lat/lng 与分页） */
export function listGatherings({ page = 1, size = 20, category, schoolScope = 2, sort = 'startTime', lat, lng } = {}, config) {
  const params = { page, size, schoolScope, sort }
  if (category) params.category = category
  if (lat != null && lng != null) {
    params.lat = lat
    params.lng = lng
  }
  return http.get('/api/gatherings', { params, ...config })
}

/** GET /api/gatherings/mine：我发起或已加入的组局列表 */
export function listMyGatherings({ page = 1, size = 20 } = {}, config) {
  return http.get('/api/gatherings/mine', { params: { page, size }, ...config })
}

/** GET /api/gatherings?preview=true：匿名游客广场简卡列表（仅 8 个公开字段） */
export function listPreviewGatherings({ page = 1, size = 20, category } = {}, config) {
  const params = { preview: true, page, size }
  if (category) params.category = category
  return http.get('/api/gatherings', { params, ...config })
}

/** GET /api/gatherings/{id}?preview=true：匿名 H5 分享落地页简卡（仅 8 个公开字段） */
export function getPreviewGathering(id, config) {
  return http.get(`/api/gatherings/${encodeURIComponent(id)}`, { params: { preview: true }, ...config })
}

/** GET /api/gatherings/{id}：组局详情（含 members、remainingPeople、roomStatus） */
export function getGatheringDetail(id, config) {
  return http.get(`/api/gatherings/${encodeURIComponent(id)}`, config)
}

/** POST /api/gatherings/{id}/join：报名入局（撞局 40901 后传 force: true 二次确认） */
export function joinGathering(id, { force = false } = {}, config) {
  return http.post(`/api/gatherings/${encodeURIComponent(id)}/join`, { force: Boolean(force) }, config)
}

/** POST /api/gatherings/{id}/quit：普通成员退出（发起人调用会返 40903） */
export function quitGathering(id, config) {
  return http.post(`/api/gatherings/${encodeURIComponent(id)}/quit`, null, config)
}

/** POST /api/gatherings/{id}/cancel：发起人取消组局 */
export function cancelGathering(id, config) {
  return http.post(`/api/gatherings/${encodeURIComponent(id)}/cancel`, null, config)
}

/** PUT /api/gatherings/{id}/attendance：发起人提交三段式现场出勤点名 → 更新后的组局详情 */
export function submitAttendance(id, items, config) {
  return http.put(`/api/gatherings/${encodeURIComponent(id)}/attendance`, { items }, config)
}
