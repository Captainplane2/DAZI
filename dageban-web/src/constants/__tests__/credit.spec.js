import { describe, expect, it } from 'vitest'
import {
  attendanceStatusMeta,
  computeAttendancePhase,
  creditLevelMeta,
  isInReviewWindow,
  sanitizeStudentNoticeContent
} from '../credit'

const G = {
  status: 3,
  minPeople: 2,
  currentPeople: 2,
  startTime: '2026-12-20T18:00:00',
  endTime: '2026-12-20T20:00:00',
  attendanceWindowMinutes: 30
}

describe('对称出勤窗、24h 评价时间窗与 6 档信誉纯函数（#9 & #11 & #15）', () => {
  it('空出勤状态返回 null，绝不误判为待确认 0', () => {
    expect(attendanceStatusMeta(null)).toBeNull()
    expect(attendanceStatusMeta(undefined)).toBeNull()
    expect(attendanceStatusMeta(0).label).toBe('待确认')
  })

  it('精确区分未开窗、开场前人数不足、开场前仅签到、开场后可修改与超时关闭（#15 对称窗）', () => {
    const t0 = new Date('2026-12-20T18:00:00').getTime()
    expect(computeAttendancePhase({ ...G, status: 1 }, t0 - 31 * 60_000).phase).toBe('before')

    const waitingMin = computeAttendancePhase({ ...G, status: 1, currentPeople: 1 }, t0 - 10 * 60_000)
    expect(waitingMin).toMatchObject({ phase: 'waiting_min', canMarkPresent: false, canMarkNoShow: false })

    const preStart = computeAttendancePhase({ ...G, status: 1, currentPeople: 2 }, t0 - 10 * 60_000)
    expect(preStart).toMatchObject({ phase: 'pre_start', canMarkPresent: true, canMarkNoShow: false })

    const win = computeAttendancePhase(G, t0 + 5 * 60_000)
    expect(win).toMatchObject({ phase: 'window', canMarkPresent: true, canMarkNoShow: true })

    const closed = computeAttendancePhase(G, t0 + 30 * 60_000)
    expect(closed).toMatchObject({ phase: 'closed', canMarkPresent: false, canMarkNoShow: false })
  })

  it('24 小时匿名盲评时间窗边界判定与信誉通知脱敏', () => {
    const finished = { status: 4, endTime: '2026-12-20T20:00:00' }
    const end = new Date('2026-12-20T20:00:00').getTime()
    expect(isInReviewWindow(finished, end + 3600_000)).toBe(true)
    expect(isInReviewWindow(finished, end + 24 * 3600_000 - 1000)).toBe(true)
    expect(isInReviewWindow(finished, end + 24 * 3600_000)).toBe(false)
    expect(isInReviewWindow({ ...finished, feedbackSummary: { visible: true } }, end + 1000)).toBe(false)
    expect(isInReviewWindow({ status: 3, endTime: '2026-12-20T20:00:00' }, end + 1000)).toBe(false)

    expect(creditLevelMeta('LONG_TERM_EXCELLENT').label).toBe('信誉长期极佳')
    expect(creditLevelMeta('POOR').restricted).toBe(true)
    const sanitized = sanitizeStudentNoticeContent('ATTENDANCE_PENALTY', '出勤结果：爽约，信誉分变动 -10，当前信誉分 70')
    expect(sanitized).not.toContain('-10')
    expect(sanitized).not.toContain('70')
  })
})
