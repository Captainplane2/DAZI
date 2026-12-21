/** 出勤、6 档信誉等级、双 5 星匿名盲评与举报裁决常量及时间窗判定（#9～#11、#15） */

export const ATTENDANCE_STATUS_META = Object.freeze({
  0: { label: '待确认', type: 'warning' },
  1: { label: '已到场', type: 'success' },
  2: { label: '爽约', type: 'danger' }
})

export function attendanceStatusMeta(status) {
  if (status === null || status === undefined) return null
  return ATTENDANCE_STATUS_META[status] ?? null
}

/** 6 档信誉等级映射（区间 [0, 120]；学生端仅展示等级与分级预警，隐藏具体数字分值） */
export const CREDIT_LEVELS = Object.freeze({
  LONG_TERM_EXCELLENT: {
    code: 'LONG_TERM_EXCELLENT',
    label: '信誉长期极佳',
    type: 'success',
    tone: 'gold',
    restricted: false,
    warning: ''
  },
  EXCELLENT: {
    code: 'EXCELLENT',
    label: '信誉极好',
    type: 'success',
    tone: 'green',
    restricted: false,
    warning: ''
  },
  GOOD: {
    code: 'GOOD',
    label: '信誉良好',
    type: 'primary',
    tone: 'blue',
    restricted: false,
    warning: ''
  },
  NORMAL: {
    code: 'NORMAL',
    label: '信誉一般',
    type: 'warning',
    tone: 'amber',
    restricted: false,
    warning: '轻度预警：当前信誉一般，请注意按时履约，避免降级为信誉受限。'
  },
  LIMITED: {
    code: 'LIMITED',
    label: '信誉受限',
    type: 'danger',
    tone: 'orange',
    restricted: true,
    warning: '信誉受限预警：暂不可发起新组局，最多同时参与 1 个未结束组局，且不可在未报名聊天室发言。'
  },
  POOR: {
    code: 'POOR',
    label: '信誉极差',
    type: 'danger',
    tone: 'red',
    restricted: true,
    warning: '高危预警：当前信誉极差，再发生失信将触发账号冻结（首次 3 天，再次起 7 天）。'
  }
})

export function creditLevelFromScore(score) {
  const n = Number(score)
  if (!Number.isFinite(n)) return 'GOOD'
  if (n >= 110) return 'LONG_TERM_EXCELLENT'
  if (n >= 100) return 'EXCELLENT'
  if (n >= 75) return 'GOOD'
  if (n >= 60) return 'NORMAL'
  if (n >= 45) return 'LIMITED'
  return 'POOR'
}

export function creditLevelMeta(level, fallbackScore = null) {
  if (level && CREDIT_LEVELS[level]) return CREDIT_LEVELS[level]
  if (fallbackScore !== null && fallbackScore !== undefined) {
    return CREDIT_LEVELS[creditLevelFromScore(fallbackScore)]
  }
  return CREDIT_LEVELS.GOOD
}

export const CREDIT_REASON_LABELS = Object.freeze({
  COMPLETE: '正常完局履约',
  GOOD_REVIEW: '收到局后好评',
  LATE_QUIT: '过无责线退出',
  INITIATOR_CANCEL: '发起人过线取消',
  NO_SHOW: '出勤爽约',
  REPORT_PENALTY: '举报核实成立扣减',
  REPORT_REFUND: '误标爽约核实恢复',
  UNFREEZE_RECOVER: '信誉冻结到期恢复'
})

export function creditReasonLabel(type) {
  return CREDIT_REASON_LABELS[type] ?? type ?? '信誉变动'
}

/** 学生端脱敏流水方向标签（不展示具体加减分数值） */
export function creditDirectionMeta(changeVal, reasonType) {
  if (reasonType === 'UNFREEZE_RECOVER') return { label: '冻结恢复', kind: 'recover' }
  if (Number(changeVal) > 0) return { label: '信誉提升', kind: 'plus' }
  if (Number(changeVal) < 0) return { label: '信誉扣减', kind: 'minus' }
  return { label: '状态记录', kind: 'neutral' }
}

/** 对面向学生的通知内容脱敏，隐藏后端可能带入的具体数字信誉分 */
export function sanitizeStudentNoticeContent(type, content = '') {
  if (type === 'REPUTATION_RECOVERED') {
    return '信誉冻结期已结束，已恢复至信誉受限观察状态，按时履约可逐步恢复良好信誉。'
  }
  if (type === 'ATTENDANCE_PENALTY') {
    const clean = String(content || '')
      .replace(/[，,]?\s*信誉分变动\s*[+-]?\d+/g, '')
      .replace(/[，,]?\s*当前信誉分\s*\d+/g, '')
      .replace(/[，,]?\s*信用分变动\s*[+-]?\d+/g, '')
      .replace(/[，,]?\s*当前信用分\s*\d+/g, '')
      .trim()
    return clean ? `${clean}（信誉状态已更新，点击查看信誉记录）` : '你的信誉状态已更新，点击查看信誉记录。'
  }
  return String(content || '').replace(/信用/g, '信誉')
}

/** 5 星制成员互评与活动评价档位（#15） */
export const REVIEW_RATINGS = Object.freeze([
  { value: 5, stars: '★★★★★', label: '非常好', hint: '正向好评，24h 清算后提升对方信誉', type: 'success' },
  { value: 4, stars: '★★★★☆', label: '好评', hint: '正向好评，24h 清算后提升对方信誉', type: 'success' },
  { value: 3, stars: '★★★☆☆', label: '中评', hint: '客观记录，不直接扣减信誉', type: 'primary' },
  { value: 2, stars: '★★☆☆☆', label: '较差', hint: '不直接扣减信誉，仅用于匿名声誉与推荐避雷', type: 'warning' },
  { value: 1, stars: '★☆☆☆☆', label: '差评', hint: '不直接扣减信誉，仅用于匿名声誉与推荐避雷', type: 'danger' }
])

export function reviewRatingMeta(rating) {
  return REVIEW_RATINGS.find((r) => r.value === Number(rating)) ?? { value: 0, stars: '', label: '评价', type: 'default' }
}

export const FEEDBACK_GRADES = Object.freeze({
  EXCELLENT: { code: 'EXCELLENT', label: '非常精彩', type: 'success' },
  GREAT: { code: 'GREAT', label: '好评如潮', type: 'primary' },
  GOOD: { code: 'GOOD', label: '体验不错', type: 'warning' },
  MIXED: { code: 'MIXED', label: '褒贬不一', type: 'default' }
})

export function feedbackGradeMeta(grade, fallbackLabel = '') {
  if (grade && FEEDBACK_GRADES[grade]) return FEEDBACK_GRADES[grade]
  if (fallbackLabel) return { code: grade || '', label: fallbackLabel, type: 'primary' }
  return null
}

export const PRESET_REVIEW_TAGS = Object.freeze([
  '准时',
  '好相处',
  '靠谱',
  '氛围好',
  '沟通顺畅',
  '热心组织',
  '迟到',
  '临时变动多',
  '沟通不顺畅'
])

export const NEGATIVE_REVIEW_TAGS = Object.freeze(['迟到', '临时变动多', '沟通不顺畅'])

export const PRESET_FEEDBACK_TAGS = Object.freeze([
  '组织给力',
  '氛围超棒',
  '物超所值',
  '节奏舒适',
  '略显冷场',
  '与描述有出入'
])

export const REPORT_QUICK_REASONS = Object.freeze([
  '广告推销',
  '恶意骚扰',
  '爽约/放鸽子',
  '与描述不符',
  '其他'
])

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
 * 对称出勤点名阶段判定（Issue #15）：
 *  - windowMinutes 表示开场前后单侧时长 W（默认 约饭/自习 15、运动/桌游 30、出游/其他 90）
 *  - before:      now < startTime - W（未开窗）
 *  - waiting_min: [startTime - W, startTime) 但当前人数 < minPeople（未达最低成局人数，暂不可签到）
 *  - pre_start:   [startTime - W, startTime) 且 status IN (1, 2) 且 currentPeople >= minPeople（仅允许标已到场，禁标爽约）
 *  - window:      [startTime, min(endTime, startTime + W)) 且 status === 3（可标已到场/爽约，窗内可反复修改，提交不即时扣分）
 *  - closed:      超过出勤窗或组局已取消/已结束
 */
export function computeAttendancePhase(gathering, nowMs = Date.now()) {
  if (!gathering?.startTime || !gathering?.endTime || gathering.status === 5 || gathering.status === 4) {
    return { phase: 'closed', canMarkPresent: false, canMarkNoShow: false, remainingMs: 0, unlockNoShowMs: 0 }
  }
  const startMs = new Date(gathering.startTime).getTime()
  const endMs = new Date(gathering.endTime).getTime()
  const windowMinutes = gathering.attendanceWindowMinutes ?? 15
  const preOpenMs = startMs - windowMinutes * 60 * 1000
  const windowEndMs = Math.min(endMs, startMs + windowMinutes * 60 * 1000)

  if (nowMs < preOpenMs) {
    return {
      phase: 'before',
      canMarkPresent: false,
      canMarkNoShow: false,
      remainingMs: preOpenMs - nowMs,
      unlockNoShowMs: startMs - nowMs
    }
  }
  if (nowMs >= windowEndMs) {
    return { phase: 'closed', canMarkPresent: false, canMarkNoShow: false, remainingMs: 0, unlockNoShowMs: 0 }
  }
  if (nowMs < startMs) {
    const reachedMin = (gathering.currentPeople ?? 0) >= (gathering.minPeople ?? 2)
    if (![1, 2].includes(gathering.status) || !reachedMin) {
      return {
        phase: 'waiting_min',
        canMarkPresent: false,
        canMarkNoShow: false,
        remainingMs: startMs - nowMs,
        unlockNoShowMs: startMs - nowMs
      }
    }
    return {
      phase: 'pre_start',
      canMarkPresent: true,
      canMarkNoShow: false,
      remainingMs: windowEndMs - nowMs,
      unlockNoShowMs: startMs - nowMs
    }
  }
  if (gathering.status !== 3) {
    return { phase: 'closed', canMarkPresent: false, canMarkNoShow: false, remainingMs: 0, unlockNoShowMs: 0 }
  }
  return {
    phase: 'window',
    canMarkPresent: true,
    canMarkNoShow: true,
    remainingMs: windowEndMs - nowMs,
    unlockNoShowMs: 0
  }
}

/** 判断已结束组局是否处于 24 小时匿名盲评时间窗内（Issue #15） */
export function isInReviewWindow(gathering, nowMs = Date.now()) {
  if (!gathering?.endTime || gathering.status !== 4) return false
  if (gathering.feedbackSummary?.visible === true) return false
  const endMs = new Date(gathering.endTime).getTime()
  return nowMs >= endMs && nowMs < endMs + 24 * 3600 * 1000
}

export function formatCountdown(ms) {
  const totalSec = Math.max(0, Math.ceil(ms / 1000))
  const mins = Math.floor(totalSec / 60)
  const secs = totalSec % 60
  return `${mins} 分 ${String(secs).padStart(2, '0')} 秒`
}
