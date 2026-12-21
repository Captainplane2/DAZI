/** 组局业务常量与格式化工具（与 Issue #1 §7.5、#15 及后端 PublishRequest/GatheringView 对齐） */
export const CATEGORIES = Object.freeze([
  { value: '约饭', label: '约饭', icon: '🍜', defaultAttendance: 15 },
  { value: '自习', label: '自习', icon: '📚', defaultAttendance: 15 },
  { value: '运动', label: '运动', icon: '🏀', defaultAttendance: 30 },
  { value: '桌游', label: '桌游', icon: '🎲', defaultAttendance: 30 },
  { value: '出游', label: '出游', icon: '🏞️', defaultAttendance: 90 },
  { value: '其他', label: '其他', icon: '✨', defaultAttendance: 90 }
])

export function defaultAttendanceWindow(category) {
  return CATEGORIES.find((c) => c.value === category)?.defaultAttendance ?? 90
}

export function categoryIcon(category) {
  return CATEGORIES.find((c) => c.value === category)?.icon ?? '✨'
}

export const COST_TYPES = Object.freeze([
  { value: 1, label: 'AA 制' },
  { value: 2, label: '各自消费' },
  { value: 3, label: '发起人请客' },
  { value: 4, label: '免费' }
])

export function costTypeLabel(value) {
  return COST_TYPES.find((c) => c.value === value)?.label ?? 'AA 制'
}

export const GENDER_LIMITS = Object.freeze([
  { value: 0, label: '性别不限' },
  { value: 1, label: '仅限男生' },
  { value: 2, label: '仅限女生' }
])

export function genderLimitLabel(value) {
  return GENDER_LIMITS.find((g) => g.value === value)?.label ?? '性别不限'
}

export const SCHOOL_SCOPES = Object.freeze([
  { value: 2, label: '三校均可' },
  { value: 1, label: '仅限本校' }
])

export function schoolScopeLabel(value) {
  return value === 1 ? '仅限本校' : '三校均可'
}

export const GATHERING_STATUS = Object.freeze({
  1: { label: '招募中', type: 'primary' },
  2: { label: '已满人', type: 'warning' },
  3: { label: '进行中', type: 'success' },
  4: { label: '已结束', type: 'default' },
  5: { label: '已取消', type: 'danger' }
})

export function gatheringStatusMeta(status) {
  return GATHERING_STATUS[status] ?? { label: '未知', type: 'default' }
}

export const ROOM_STATUS = Object.freeze({
  1: '开放咨询',
  2: '仅成员可见',
  3: '已转只读'
})

/** 学籍核验状态（兼容后端自动通过 1 与人工通过 4） */
export const VERIFY_STATUS = Object.freeze({
  0: { label: '待核验', type: 'default' },
  1: { label: '已通过', type: 'success' },
  2: { label: '自动驳回', type: 'danger' },
  3: { label: '待人工审核', type: 'warning' },
  4: { label: '人工通过', type: 'success' },
  5: { label: '人工驳回', type: 'danger' }
})

export function verifyStatusMeta(status) {
  return VERIFY_STATUS[status] ?? { label: `状态 ${status}`, type: 'default' }
}

function pad(n) {
  return String(n).padStart(2, '0')
}

/** 转为后端 LocalDateTime 接收的本地 ISO 字符串（YYYY-MM-DDTHH:mm:ss，无 Z 后缀） */
export function toLocalIsoDateTime(input) {
  const date = input instanceof Date ? input : new Date(input)
  if (Number.isNaN(date.getTime())) return ''
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

/** 转为 <input type="datetime-local"> 的 YYYY-MM-DDTHH:mm 值 */
export function toDateTimeLocalValue(input) {
  const iso = toLocalIsoDateTime(input)
  return iso ? iso.slice(0, 16) : ''
}

/** 格式化单时间戳：12-20 18:00 */
export function formatDateTime(value) {
  if (!value) return ''
  const s = String(value).replace('T', ' ')
  return s.length >= 16 ? s.slice(5, 16) : s
}

/** 格式化起止时间段：12-20 18:00 - 20:00（跨天则保留结束日期） */
export function formatTimeRange(start, end) {
  if (!start) return ''
  const s = String(start).replace('T', ' ')
  const e = end ? String(end).replace('T', ' ') : ''
  if (!e) return s.slice(5, 16)
  const sameDay = s.slice(0, 10) === e.slice(0, 10)
  return `${s.slice(5, 16)} - ${sameDay ? e.slice(11, 16) : e.slice(5, 16)}`
}

export function formatDistance(meters) {
  if (typeof meters !== 'number' || Number.isNaN(meters)) return ''
  if (meters < 1000) return `${Math.round(meters)}m`
  return `${(meters / 1000).toFixed(1)}km`
}
