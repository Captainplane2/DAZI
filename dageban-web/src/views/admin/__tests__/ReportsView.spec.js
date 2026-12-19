import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ReportsView from '../ReportsView.vue'
import * as reportApi from '@/api/report'

vi.mock('@/api/report', () => ({
  listAdminReports: vi.fn(),
  getAdminReportContext: vi.fn(),
  handleAdminReport: vi.fn()
}))

const PENDING_REPORT = {
  id: 21,
  reporterId: 2,
  targetType: 2,
  targetId: 1,
  gatheringId: 10,
  reason: '我按时到场发了位置卡片，但被发起人误标爽约',
  evidenceImgs: ['/uploads/2026/12/ev1.jpg'],
  status: 0,
  adminId: null,
  adminRemark: null,
  handledAt: null,
  createdAt: '2026-12-20T19:00:00'
}

describe('PC 管理后台举报取证与裁决台（#11 / TC-11）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('调阅完整聊天与位置记录，支持勾选误标爽约并提交核实成立裁决', async () => {
    reportApi.listAdminReports.mockResolvedValue({ records: [PENDING_REPORT], total: 1, page: 1, size: 20 })
    reportApi.getAdminReportContext.mockResolvedValue({
      report: PENDING_REPORT,
      gathering: {
        id: 10,
        initiatorId: 1,
        title: '周五晚火锅局',
        category: '约饭',
        status: 4,
        startTime: '2026-12-20T18:00:00',
        endTime: '2026-12-20T20:00:00',
        locationName: '东方红广场',
        lat: 28.1802,
        lng: 112.9445
      },
      messages: [
        { id: 101, senderId: 2, senderNickname: '小王', roleTag: 2, msgType: 1, content: '我已经到了', extra: null, createdAt: '2026-12-20T18:02:00' },
        { id: 102, senderId: 2, senderNickname: '小王', roleTag: 2, msgType: 3, content: '东方红广场', extra: { name: '东方红广场', address: '麓山南路', lat: 28.1802, lng: 112.9445 }, createdAt: '2026-12-20T18:03:00' }
      ]
    })
    reportApi.handleAdminReport.mockResolvedValue(null)

    const wrapper = mount(ReportsView)
    await flushPromises()

    await wrapper.find('[data-inspect-report="21"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="evidence-messages"]').text()).toContain('我已经到了')
    expect(wrapper.find('[data-testid="evidence-messages"]').text()).toContain('东方红广场')

    // 切到驳回时隐藏 wrongNoShow；切回核实成立后可显式勾选
    await wrapper.find('[data-testid="decision-reject"]').setValue(true)
    expect(wrapper.find('[data-testid="decision-wrong-noshow"]').exists()).toBe(false)

    await wrapper.find('[data-testid="decision-approve"]').setValue(true)
    await wrapper.find('[data-testid="decision-wrong-noshow"]').setValue(true)
    await wrapper.find('[data-testid="decision-remark"]').setValue('聊天与位置记录证实已按时到场，核实局主误标')
    await wrapper.find('[data-testid="handle-report-form"]').trigger('submit')
    await flushPromises()

    expect(reportApi.handleAdminReport).toHaveBeenCalledWith(
      21,
      { status: 1, adminRemark: '聊天与位置记录证实已按时到场，核实局主误标', wrongNoShow: true },
      { silent: true }
    )
  })
})
