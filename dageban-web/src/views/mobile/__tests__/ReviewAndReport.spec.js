import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import UserCardView from '../UserCardView.vue'
import ReviewModal from '@/components/ReviewModal.vue'
import FeedbackModal from '@/components/FeedbackModal.vue'
import ReportModal from '@/components/ReportModal.vue'
import { createAppRouter } from '@/router'
import * as userApi from '@/api/user'
import * as reviewApi from '@/api/review'
import * as reportApi from '@/api/report'

vi.mock('@/api/user', () => ({ getUserCard: vi.fn() }))
vi.mock('@/api/review', () => ({
  createReview: vi.fn(),
  getUserReviews: vi.fn(),
  submitGatheringFeedback: vi.fn()
}))
vi.mock('@/api/report', () => ({ createReport: vi.fn() }))
vi.mock('@/api/chat', () => ({ uploadChatImage: vi.fn() }))

describe('5 星匿名盲评、独立活动评价、广告快捷举报与名片标签（#11 & #15）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('公开名片展示 tagCounts 标签统计与收到的 5 星匿名评价列表（TC-10）', async () => {
    userApi.getUserCard.mockResolvedValue({
      id: 9,
      nickname: '湖大球友',
      avatar: null,
      schoolCode: 'HNU',
      verifyLevel: 2,
      gender: 1,
      creditLevel: 'GOOD',
      tagCounts: { 准时: 2, 迟到: 1 }
    })
    reviewApi.getUserReviews.mockResolvedValue({
      records: [
        { id: 1, gatheringId: 5, toUserId: 9, rating: 4, tags: ['迟到'], comment: '稍微晚了十分钟', createdAt: '2026-12-20T21:00:00' }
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
    expect(wrapper.find('[data-testid="user-reviews-section"]').text()).toContain('4★ 好评')
    expect(wrapper.find('[data-testid="user-reviews-section"]').text()).toContain('稍微晚了十分钟')
  })

  it('ReviewModal 提交 5 星评价/absent、FeedbackModal 提交活动评价、ReportModal 支持广告推销快捷理由', async () => {
    reviewApi.createReview.mockResolvedValue(null)
    const revWrap = mount(ReviewModal, {
      props: { show: true, gatheringId: 10, targetMember: { userId: 9, nickname: '湖大球友' }, participantCount: 4 }
    })
    await revWrap.find('[data-review-rating="2"]').trigger('click')
    await revWrap.find('[data-review-tag="迟到"]').trigger('click')
    await revWrap.find('[data-testid="review-absent"]').setValue(true)
    await revWrap.find('[data-testid="review-comment"]').setValue('全程未到场')
    await revWrap.find('[data-testid="review-submit"]').trigger('click')
    await flushPromises()
    expect(reviewApi.createReview).toHaveBeenCalledWith(
      { gatheringId: 10, toUserId: 9, rating: 2, tags: ['迟到'], comment: '全程未到场', absent: true },
      { silent: true }
    )

    reviewApi.submitGatheringFeedback.mockResolvedValue(null)
    const fbWrap = mount(FeedbackModal, {
      props: { show: true, gatheringId: 10, gatheringTitle: '周五火锅局' }
    })
    await fbWrap.find('[data-feedback-score="5"]').trigger('click')
    await fbWrap.find('[data-feedback-tag="氛围超棒"]').trigger('click')
    await fbWrap.find('[data-testid="feedback-comment"]').setValue('组织得很周到')
    await fbWrap.find('[data-testid="feedback-submit"]').trigger('click')
    await flushPromises()
    expect(reviewApi.submitGatheringFeedback).toHaveBeenCalledWith(
      10,
      { overallScore: 5, tags: ['氛围超棒'], tagMatch: 1, wantAgain: 1, comment: '组织得很周到' },
      { silent: true }
    )

    reportApi.createReport.mockResolvedValue({ id: 33 })
    const repWrap = mount(ReportModal, {
      props: { show: true, targetType: 4, targetId: 88, gatheringId: 10 }
    })
    await repWrap.find('[data-report-quick="广告推销"]').trigger('click')
    await repWrap.find('[data-testid="report-submit"]').trigger('click')
    await flushPromises()
    expect(reportApi.createReport).toHaveBeenCalledWith(
      { targetType: 4, targetId: 88, gatheringId: 10, reason: '【广告推销】', evidenceImgs: [] },
      { silent: true }
    )
  })
})
