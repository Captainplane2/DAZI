import { http } from './http'

/** GET /api/credit/logs：当前用户信用分变动流水（分页） */
export function getCreditLogs({ page = 1, size = 20 } = {}, config) {
  return http.get('/api/credit/logs', { params: { page, size }, ...config })
}
