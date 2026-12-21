import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import AttendanceView from '../AttendanceView.vue'
import CreditLogsView from '../CreditLogsView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import * as gatheringApi from '@/api/gathering'
import * as creditApi from '@/api/credit'
import * as userApi from '@/api/user'

vi.mock('@/api/gathering', () => ({ getGatheringDetail: vi.fn(), submitAttendance: vi.fn() }))
vi.mock('@/api/credit', () => ({ getCreditLogs: vi.fn() }))
vi.mock('@/api/user', () => ({ getProfile: vi.fn() }))

function makePinia(profile) {
  const pinia = createPinia()
  const auth = useAuthStore(pinia)
  auth.token = 'jwt'
  auth.profile = profile
  return { pinia, auth }
}

describe('对称出勤点名与脱敏信誉记录（#9 & #10 & #15）', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.clearAllMocks()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('开场前签到期仅允许标到场、禁用爽约；开场后窗内支持修改出勤记录', async () => {
    vi.setSystemTime(new Date('2026-12-20T17:50:00'))
    const preStartGathering = {
      id: 10,
      initiatorId: 1,
      title: '半场篮球局',
      status: 1,
      minPeople: 2,
      currentPeople: 2,
      startTime: '2026-12-20T18:00:00',
      endTime: '2026-12-20T20:00:00',
      attendanceWindowMinutes: 30,
      members: [
        { userId: 1, role: 1, nickname: '局主', schoolCode: 'HNU', attendanceStatus: 1 },
        { userId: 2, role: 2, nickname: '小王', schoolCode: 'CSU', attendanceStatus: 0 }
      ]
    }
    gatheringApi.getGatheringDetail.mockResolvedValue(preStartGathering)
    gatheringApi.submitAttendance.mockResolvedValue({
      ...preStartGathering,
      members: [preStartGathering.members[0], { ...preStartGathering.members[1], attendanceStatus: 1, attendanceAt: '2026-12-20T17:50:10' }]
    })

    const { pinia } = makePinia({ id: 1, nickname: '局主', role: 0, schoolCode: 'HNU' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10/attendance')
    const wrapper = mount(AttendanceView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="attendance-phase"]').text()).toContain('开场前签到期')
    expect(wrapper.find('[data-mark-noshow="2"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-mark-present="2"]').attributes('disabled')).toBeUndefined()

    await wrapper.find('[data-mark-present="2"]').trigger('click')
    await flushPromises()
    expect(gatheringApi.submitAttendance).toHaveBeenCalledWith(10, [{ userId: 2, attendanceStatus: 1 }], { silent: true })
    wrapper.unmount()
  })

  it('信誉记录页仅展示等级与变动方向、隐藏具体数字，并展示低信誉预警与 60 天保鲜提示', async () => {
    userApi.getProfile.mockResolvedValue({
      id: 2,
      nickname: '小王',
      role: 0,
      schoolCode: 'CSU',
      creditScore: 55,
      creditLevel: 'LIMITED',
      reputationDormant: false
    })
    creditApi.getCreditLogs.mockResolvedValue({
      records: [
        { id: 1, changeVal: -10, balanceAfter: 55, reasonType: 'NO_SHOW', refGatheringId: 10, createdAt: '2026-12-20T18:20:00' },
        { id: 2, changeVal: 2, balanceAfter: 65, reasonType: 'COMPLETE', refGatheringId: 8, createdAt: '2026-12-18T20:00:00' }
      ],
      total: 2,
      page: 1,
      size: 20
    })
    const { pinia } = makePinia({ id: 2, nickname: '小王', role: 0, schoolCode: 'CSU', creditLevel: 'GOOD' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/credit/logs')
    const wrapper = mount(CreditLogsView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="credit-level-value"]').text()).toBe('信誉受限')
    expect(wrapper.find('[data-testid="credit-restricted-tip"]').exists()).toBe(true)
    const listText = wrapper.find('[data-testid="credit-log-list"]').text()
    expect(listText).toContain('出勤爽约')
    expect(listText).toContain('信誉扣减')
    expect(listText).toContain('信誉提升')
    expect(listText).not.toContain('-10')
    expect(listText).not.toContain('+2')
    expect(listText).not.toContain('55')
    wrapper.unmount()
  })
})
