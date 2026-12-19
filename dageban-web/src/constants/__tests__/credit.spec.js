import { describe, expect, it } from 'vitest'
import { attendanceStatusMeta, computeAttendancePhase, isInReviewWindow } from '../credit'

const G = {
  status: 3,
  startTime: '2026-12-20T18:00:00',
  endTime: '2026-12-20T20:00:00',
  attendanceWindowMinutes: 30
}

describe('三段式出勤与 48h 评价时间窗纯函数（#9 & #11）', () => {
  it('空出勤状态返回 null，绝不误判为待确认 0', () => {
    expect(attendanceStatusMeta(null)).toBeNull()
    expect(attendanceStatusMeta(undefined)).toBeNull()
    expect(attendanceStatusMeta(0).label).toBe('待确认')
  })

  it('精确区分开场前、0–15m 缓冲期、15–30m 可标爽约窗与超时关闭（TC-08）', () => {
    const t0 = new Date('2026-12-20T18:00:00').getTime()
    expect(computeAttendancePhase(G, t0 - 60_000).phase).toBe('before')

    const buf = computeAttendancePhase(G, t0 + 5 * 60_000)
    expect(buf).toMatchObject({ phase: 'buffer', canMarkPresent: true, canMarkNoShow: false })

    const win = computeAttendancePhase(G, t0 + 15 * 60_000)
    expect(win).toMatchObject({ phase: 'window', canMarkPresent: true, canMarkNoShow: true })

    const closed = computeAttendancePhase(G, t0 + 30 * 60_000)
    expect(closed).toMatchObject({ phase: 'closed', canMarkPresent: false, canMarkNoShow: false })
  })

  it('48 小时评价时间窗边界判定', () => {
    const finished = { status: 4, endTime: '2026-12-20T20:00:00' }
    const end = new Date('2026-12-20T20:00:00').getTime()
    expect(isInReviewWindow(finished, end + 3600_000)).toBe(true)
    expect(isInReviewWindow(finished, end + 48 * 3600_000)).toBe(true)
    expect(isInReviewWindow(finished, end + 48 * 3600_000 + 1000)).toBe(false)
    expect(isInReviewWindow({ status: 3, endTime: '2026-12-20T20:00:00' }, end + 1000)).toBe(false)
  })
})
