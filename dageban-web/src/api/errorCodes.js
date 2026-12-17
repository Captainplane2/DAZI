/**
 * 全局业务错误码（与 Issue #1 及后端 com.dageban.common.ErrorCode 一一对应，共 16 个）。
 * 任何增删须先更新 Issue #1，禁止前端私自扩展。
 */
export const ErrorCode = Object.freeze({
  SUCCESS: 0,
  VALIDATION: 40001,
  SENSITIVE_WORD: 40002,
  UNAUTHORIZED: 40101,
  BANNED: 40301,
  LEVEL_REQUIRED: 40302,
  FORBIDDEN: 40303,
  CREDIT_RESTRICTED: 40304,
  NOT_FOUND: 40401,
  TIME_CONFLICT: 40901,
  INVALID_STATE: 40902,
  LIMIT_EXCEEDED: 40903,
  DUPLICATE: 40904,
  TIME_WINDOW: 42201,
  RATE_LIMITED: 42901,
  INTERNAL: 50001
})

/** 错误码元信息：HTTP 状态、默认文案（后端 message 缺失时兜底） */
export const ERROR_META = Object.freeze({
  0: { http: 200, message: '成功' },
  40001: { http: 400, message: '请求参数校验失败' },
  40002: { http: 400, message: '内容包含敏感词，请修改后重试' },
  40101: { http: 401, message: '登录已失效，请重新登录' },
  40301: { http: 403, message: '账号已被封禁' },
  40302: { http: 403, message: '请先完成 Lv2 学信网学籍核验' },
  40303: { http: 403, message: '权限不足' },
  40304: { http: 403, message: '信用分受限或处于冻结期' },
  40401: { http: 404, message: '目标资源不存在' },
  40901: { http: 409, message: '与已加入的组局时间重叠' },
  40902: { http: 409, message: '组局已满员、已开始或状态不允许当前操作' },
  40903: { http: 409, message: '发起人不可退出或超出活跃组局上限' },
  40904: { http: 409, message: '重复绑定或重复操作' },
  42201: { http: 422, message: '超出业务时间窗约束' },
  42901: { http: 429, message: '操作过于频繁，请稍后再试' },
  50001: { http: 500, message: '服务开小差了，请稍后再试' }
})

/** 前端自定义：请求未到达服务端（断网、超时、代理不可达），不属于 16 个业务码 */
export const NETWORK_ERROR_CODE = -1

export function getErrorMeta(code) {
  return ERROR_META[code] ?? null
}
