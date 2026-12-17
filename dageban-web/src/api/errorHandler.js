import { showDialog, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { ErrorCode } from './errorCodes'
import { loginRouteFor, needsAuth } from '@/router/guards'

/**
 * 全局业务错误处理策略（按 Issue #1 错误码表的「前端处理建议」）：
 *  - 40101：清除登录态；若当前页需要登录则跳转登录页（后台跳后台登录页）
 *  - 40301：强制退出登录 + 弹窗提示封禁，同样跳转登录页
 *  - 其余：轻提示
 */
export function createApiErrorHandler({ auth, router, notify = showToast, alert = showDialog } = {}) {
  function backToLogin() {
    const current = router?.currentRoute?.value
    if (current && needsAuth(current)) {
      router.replace(loginRouteFor(current))
    }
  }

  return function handleApiError(error) {
    switch (error.code) {
      case ErrorCode.UNAUTHORIZED:
        auth?.clear()
        notify(error.message)
        backToLogin()
        break
      case ErrorCode.BANNED:
        auth?.clear()
        alert({ title: '账号已被封禁', message: error.message || '账号已被封禁，如有疑问请联系管理员' })
        backToLogin()
        break
      default:
        notify(error.message)
    }
  }
}
