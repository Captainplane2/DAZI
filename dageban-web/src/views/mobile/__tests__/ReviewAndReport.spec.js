import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import UserCardView from '../UserCardView.vue'
import ReviewModal from '@/components/ReviewModal.vue'
import ReportModal from '@/components/ReportModal.vue'
import { createAppRouter } from '@/router'
import * as userApi from '@/api/user'
import * as reviewApi from '@/api/review'
import * as reportApi from '@/api/report'

vi.mock('@/api/user', () => ({ getUserCard: vi.fn() }))
vi.mock('@/api/review', () => ({ createReview: vi.fn(), getUserReviews: vi.fn() }))
vi.mock('@/api/report', () => ({ createReport: vi.fn() }))
vi.mock('@/api/chat', () => ({ uploadChatImage: vi.fn() }))

describe('局后标签评价、举报申诉与公开名片标签（#11）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('公开名片展示 tagCounts 标签统计与收到的评价列表（TC-10）', async () => {
    userApi.getUserCard.mockResolvedValue({
      id: 9,
      nickname: '湖大球友',
      avatar: null,
      schoolCode: 'HNU',
      verifyLevel: 2,
      gender: 1,
      tagCounts: { 准时: 2, 迟到: 1 }
    })
    reviewApi.getUserReviews.mockResolvedValue({
      records: [
        { id: 1, gatheringId: 5, fromUserId: 2, toUserId: 9, rating: 3, tags: ['迟到'], comment: '稍微晚了十分钟', createdAt: '2026-12-20T21:00:00' }
      ],
      total: 1,
      tagCounts: { 准时: 2, 迟到: 1 }
    })

    const router = createAppRouter(createMemoryHistory())
    await router.push('/users/9')
    const wrapper = mount(UserCardView, { global: { plugins: [createPinia(), router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="card-tag-counts"]').text()).toContain('准时 ×2')
    expect(wrapper.find('[data-testid="card-tag-counts"]').text()).toContain('迟到 ×1')
    expect(wrapper.find('[data-testid="user-reviews-section"]').text()).toContain('稍微晚了十分钟')
  })

  it('ReviewModal 提交差评与「迟到」标签，ReportModal 提交举报工单', async () => {
    reviewApi.createReview.mockResolvedValue(null)
    const revWrap = mount(ReviewModal, {
      props: { show: true, gatheringId: 10, targetMember: { userId: 9, nickname: '湖大球友' } }
    })
    await revWrap.find('[data-review-rating="3"]').trigger('click')
    await revWrap.find('[data-review-tag="迟到"]').trigger('click')
    await revWrap.find('[data-testid="review-comment"]').setValue('迟到十分钟但到了')
    await revWrap.find('[data-testid="review-submit"]').trigger('click')
    await flushPromises()
    expect(reviewApi.createReview).toHaveBeenCalledWith(
      { gatheringId: 10, toUserId: 9, rating: 3, tags: ['迟到'], comment: '迟到十分钟但到了' },
      { silent: true }
    )

    reportApi.createReport.mockResolvedValue({ id: 33 })
    const repWrap = mount(ReportModal, {
      props: { show: true, targetType: 2, targetId: 1, gatheringId: 10, appealHint: true }
    })
    await repWrap.find('[data-testid="report-reason"]').setValue('已准时到场但被局主误标爽约')
    await repWrap.find('[data-testid="report-submit"]').trigger('click')
    await flushPromises()
    expect(reportApi.createReport).toHaveBeenCalledWith(
      { targetType: 2, targetId: 1, gatheringId: 10, reason: '已准时到场但被局主误标爽约', evidenceImgs: [] },
      { silent: true }
    )
  })
})
