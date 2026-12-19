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

describe('现场出勤点名与信用流水（#9 & #10）', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.clearAllMocks()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('开场 0–15 分钟缓冲期禁用爽约按钮，满 15 分钟后允许提交点名（TC-08）', async () => {
    vi.setSystemTime(new Date('2026-12-20T18:05:00'))
    const ongoing = {
      id: 10,
      initiatorId: 1,
      title: '半场篮球局',
      status: 3,
      startTime: '2026-12-20T18:00:00',
      endTime: '2026-12-20T20:00:00',
      attendanceWindowMinutes: 30,
      members: [
        { userId: 1, role: 1, nickname: '局主', schoolCode: 'HNU', attendanceStatus: 1 },
        { userId: 2, role: 2, nickname: '小王', schoolCode: 'CSU', attendanceStatus: 0 }
      ]
    }
    gatheringApi.getGatheringDetail.mockResolvedValue(ongoing)
    gatheringApi.submitAttendance.mockResolvedValue({
      ...ongoing,
      members: [ongoing.members[0], { ...ongoing.members[1], attendanceStatus: 1, attendanceAt: '2026-12-20T18:05:10' }]
    })

    const { pinia } = makePinia({ id: 1, nickname: '局主', role: 0, schoolCode: 'HNU' })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10/attendance')
    const wrapper = mount(AttendanceView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="attendance-phase"]').text()).toContain('集合缓冲期')
    expect(wrapper.find('[data-mark-noshow="2"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-mark-present="2"]').attributes('disabled')).toBeUndefined()

    await wrapper.find('[data-mark-present="2"]').trigger('click')
    await flushPromises()
    expect(gatheringApi.submitAttendance).toHaveBeenCalledWith(10, [{ userId: 2, attendanceStatus: 1 }], { silent: true })
    wrapper.unmount()
  })

  it('信用流水页刷新最新余额，低于 60 展示受限提示并渲染正负流水', async () => {
    userApi.getProfile.mockResolvedValue({ id: 2, nickname: '小王', role: 0, schoolCode: 'CSU', creditScore: 55 })
    creditApi.getCreditLogs.mockResolvedValue({
      records: [
        { id: 1, changeVal: -10, balanceAfter: 55, reasonType: 'NO_SHOW', refGatheringId: 10, remark: '爽约扣分', createdAt: '2026-12-20T18:20:00' },
        { id: 2, changeVal: 2, balanceAfter: 65, reasonType: 'COMPLETE', refGatheringId: 8, remark: '完局加分', createdAt: '2026-12-18T20:00:00' }
      ],
      total: 2,
      page: 1,
      size: 20
    })
    const { pinia } = makePinia({ id: 2, nickname: '小王', role: 0, schoolCode: 'CSU', creditScore: 80 })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/credit/logs')
    const wrapper = mount(CreditLogsView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="credit-score-value"]').text()).toBe('55')
    expect(wrapper.find('[data-testid="credit-restricted-tip"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="credit-log-list"]').text()).toContain('现场标记爽约')
    expect(wrapper.find('[data-testid="credit-log-list"]').text()).toContain('+2')
    wrapper.unmount()
  })
})
