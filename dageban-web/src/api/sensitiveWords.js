import { http } from './http'

/** GET /api/admin/sensitive-words */
export function listSensitiveWords({ page = 1, size = 20 } = {}, config) {
  return http.get('/api/admin/sensitive-words', { params: { page, size }, ...config })
}

/** POST /api/admin/sensitive-words：新增敏感词并热刷新内存 DFA */
export function addSensitiveWord(word, config) {
  return http.post('/api/admin/sensitive-words', { word }, config)
}

/** DELETE /api/admin/sensitive-words/{id} */
export function deleteSensitiveWord(id, config) {
  return http.delete(`/api/admin/sensitive-words/${encodeURIComponent(id)}`, config)
}
