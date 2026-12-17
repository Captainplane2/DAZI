import axios from 'axios'
import { ErrorCode, NETWORK_ERROR_CODE, getErrorMeta } from './errorCodes'

/** 统一业务异常：携带后端业务码、提示文案、data（如 40901 的 conflicts）与 HTTP 状态 */
export class ApiError extends Error {
  constructor({ code, message, data = null, httpStatus = 0 }) {
    super(message || getErrorMeta(code)?.message || '未知错误')
    this.name = 'ApiError'
    this.code = code
    this.data = data
    this.httpStatus = httpStatus
  }
}

let tokenProvider = () => null
let errorHandler = null

/** 由 main.js 注入：返回当前 JWT（无则返回空） */
export function setTokenProvider(fn) {
  tokenProvider = typeof fn === 'function' ? fn : () => null
}

/** 由 main.js 注入：全局错误提示；单次请求传 { silent: true } 可跳过，由调用方自行处理 */
export function setApiErrorHandler(fn) {
  errorHandler = typeof fn === 'function' ? fn : null
}

/** 判断是否为 { code, message, data } 统一响应结构 */
export function isApiEnvelope(body) {
  return body !== null && typeof body === 'object' && typeof body.code === 'number' && 'message' in body
}

export const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE || '',
  timeout: 15000
})

http.interceptors.request.use((config) => {
  const token = tokenProvider()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

function rejectWith(apiError, config) {
  // 40101 未登录/过期与 40301 封禁即使请求传 silent: true 也必须触发全局退登处理
  const isAuthFatal = apiError.code === ErrorCode.UNAUTHORIZED || apiError.code === ErrorCode.BANNED
  if (errorHandler && (!config?.silent || isAuthFatal)) {
    errorHandler(apiError)
  }
  return Promise.reject(apiError)
}

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (!isApiEnvelope(body)) return body
    if (body.code === ErrorCode.SUCCESS) return body.data
    return rejectWith(
      new ApiError({ code: body.code, message: body.message, data: body.data ?? null, httpStatus: response.status }),
      response.config
    )
  },
  (error) => {
    const response = error.response
    const body = response?.data
    let apiError
    if (isApiEnvelope(body)) {
      apiError = new ApiError({
        code: body.code,
        message: body.message,
        data: body.data ?? null,
        httpStatus: response.status
      })
    } else if (response) {
      apiError = new ApiError({
        code: ErrorCode.INTERNAL,
        message: `服务异常（HTTP ${response.status}）`,
        httpStatus: response.status
      })
    } else {
      apiError = new ApiError({
        code: NETWORK_ERROR_CODE,
        message: error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络连接失败，请检查网络后重试'
      })
    }
    return rejectWith(apiError, error.config)
  }
)
