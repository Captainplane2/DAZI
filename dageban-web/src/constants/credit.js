/** 出勤、信用分、局后评价与举报裁决常量及纯时间窗判定（#9、#10、#11） */

export const ATTENDANCE_STATUS_META = Object.freeze({
  0: { label: '待确认', type: 'warning' },
  1: { label: '已到场', type: 'success' },
  2: { label: '爽约', type: 'danger' }
})

export function attendanceStatusMeta(status) {
  if (status === null || status === undefined) return null
  return ATTENDANCE_STATUS_META[status] ?? null
}

export const CREDIT_REASON_LABELS = Object.freeze({
  COMPLETE: '正常完局履约',
  GOOD_REVIEW: '收到局后好评',
  LATE_QUIT: '过无责线退出',
  INITIATOR_CANCEL: '发起人过线取消',
  NO_SHOW: '现场标记爽约',
  REPORT_PENALTY: '举报核实成立扣分',
  REPORT_REFUND: '误标爽约核实退分'
})

export function creditReasonLabel(type) {
  return CREDIT_REASON_LABELS[type] ?? type ?? '信用变动'
}

export const REVIEW_RATINGS = Object.freeze([
  { value: 1, label: '好评', hint: '对方 +1 信用分（单局封顶 +3）', type: 'success' },
  { value: 2, label: '中评', hint: '不影响信用分', type: 'primary' },
  { value: 3, label: '差评', hint: '迟到请打「迟到」标签，不扣爽约分', type: 'danger' }
])

export function reviewRatingMeta(rating) {
  return REVIEW_RATINGS.find((r) => r.value === rating) ?? { label: '评价', type: 'default' }
}

export const PRESET_REVIEW_TAGS = Object.freeze(['准时', '好相处', '靠谱', '氛围好', '沟通顺畅', '迟到'])

export const REPORT_TARGET_TYPES = Object.freeze({
  1: '普通成员',
  2: '发起人',
  3: '社区动态',
  4: '聊天消息'
})

export const REPORT_STATUS_META = Object.freeze({
  0: { label: '待处理', type: 'warning' },
  1: { label: '核实成立', type: 'success' },
  2: { label: '已驳回', type: 'default' }
})

export function reportStatusMeta(status) {
  return REPORT_STATUS_META[status] ?? { label: `状态 ${status}`, type: 'default' }
}

/**
 * 三段式出勤点名阶段判定（Issue #9 / TC-08）：
 *  - before: 开场前
 *  - buffer: 开场 0～15 分钟缓冲期（仅允许标已到场，锁定「爽约」按钮）
 *  - window: 开场满 15 分钟至 min(endTime, startTime + attendanceWindowMinutes)（可标已到场/爽约）
 *  - closed: 超过出勤窗或组局非进行中
 */
export function computeAttendancePhase(gathering, nowMs = Date.now()) {
  if (!gathering?.startTime || !gathering?.endTime || gathering.status !== 3) {
    return { phase: 'closed', canMarkPresent: false, canMarkNoShow: false, remainingMs: 0, unlockNoShowMs: 0 }
  }
  const startMs = new Date(gathering.startTime).getTime()
  const endMs = new Date(gathering.endTime).getTime()
  const windowMinutes = gathering.attendanceWindowMinutes ?? 30
  const bufferEndMs = startMs + 15 * 60 * 1000
  const windowEndMs = Math.min(endMs, startMs + windowMinutes * 60 * 1000)

  if (nowMs < startMs) {
    return { phase: 'before', canMarkPresent: false, canMarkNoShow: false, remainingMs: startMs - nowMs, unlockNoShowMs: bufferEndMs - nowMs }
  }
  if (nowMs >= windowEndMs) {
    return { phase: 'closed', canMarkPresent: false, canMarkNoShow: false, remainingMs: 0, unlockNoShowMs: 0 }
  }
  if (nowMs < bufferEndMs) {
    return {
      phase: 'buffer',
      canMarkPresent: true,
      canMarkNoShow: false,
      remainingMs: windowEndMs - nowMs,
      unlockNoShowMs: bufferEndMs - nowMs
    }
  }
  return {
    phase: 'window',
    canMarkPresent: true,
    canMarkNoShow: true,
    remainingMs: windowEndMs - nowMs,
    unlockNoShowMs: 0
  }
}

/** 判断已结束组局是否处于 48 小时评价时间窗内（Issue #11） */
export function isInReviewWindow(gathering, nowMs = Date.now()) {
  if (!gathering?.endTime || gathering.status !== 4) return false
  const endMs = new Date(gathering.endTime).getTime()
  return nowMs >= endMs && nowMs <= endMs + 48 * 3600 * 1000
}

export function formatCountdown(ms) {
  const totalSec = Math.max(0, Math.ceil(ms / 1000))
  const mins = Math.floor(totalSec / 60)
  const secs = totalSec % 60
  return `${mins} 分 ${String(secs).padStart(2, '0')} 秒`
}
