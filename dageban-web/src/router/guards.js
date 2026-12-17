import { resolveLayout } from './layout'

/** 目标路由是否需要登录 */
export function needsAuth(route) {
  return route.matched.some((record) => record.meta.requiresAuth || record.meta.requiresAdmin)
}

export function needsAdmin(route) {
  return route.matched.some((record) => record.meta.requiresAdmin)
}

/** 登录页位置：后台区域跳 /admin/login，其余跳 /login，并携带回跳地址 */
export function loginRouteFor(route, extraQuery = {}) {
  const name = resolveLayout(route) === 'admin' ? 'admin-login' : 'login'
  return { name, query: { redirect: route.fullPath, ...extraQuery } }
}

/** 仅允许站内相对路径作为回跳地址，防止开放重定向 */
export function safeRedirect(value, fallback) {
  return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') ? value : fallback
}

/**
 * 登录与角色守卫：
 *  - requiresAuth：未登录跳登录页
 *  - requiresAdmin：未登录或非管理员（role != 1）跳 /admin/login
 *  - guestOnly：已登录访问登录/注册页时回到「我的」
 * 权限以服务端为准，前端守卫仅做体验层分流。
 */
export function setupAuthGuard(router, auth) {
  router.beforeEach(async (to) => {
    if (auth.isLoggedIn && !auth.profile) {
      try {
        await auth.fetchProfile()
      } catch {
        // 40101 / 40301 已由全局处理器清除登录态并提示
      }
    }

    if (to.name === 'admin-login' && auth.isAdmin) {
      return safeRedirect(to.query.redirect, '/admin')
    }
    if (to.meta.guestOnly && auth.isLoggedIn) {
      return { name: 'me' }
    }
    if (!needsAuth(to)) return true
    if (!auth.isLoggedIn) return loginRouteFor(to)
    if (needsAdmin(to) && !auth.isAdmin) return loginRouteFor(to, { denied: '1' })
    return true
  })
}
