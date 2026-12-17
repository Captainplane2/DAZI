import { http } from './http'

/** GET /api/health → { service: 'dageban-server' } */
export function fetchHealth() {
  return http.get('/api/health', { silent: true })
}
