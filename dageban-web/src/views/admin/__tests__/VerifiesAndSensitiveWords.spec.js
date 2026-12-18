import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import VerifiesView from '../VerifiesView.vue'
import SensitiveWordsView from '../SensitiveWordsView.vue'
import * as verifyApi from '@/api/verify'
import * as wordsApi from '@/api/sensitiveWords'

vi.mock('@/api/verify', () => ({
  listAdminVerifies: vi.fn(),
  getVerifyOfficialUrl: vi.fn(),
  retryAdminVerify: vi.fn(),
  approveAdminVerify: vi.fn(),
  rejectAdminVerify: vi.fn()
}))

vi.mock('@/api/sensitiveWords', () => ({
  listSensitiveWords: vi.fn(),
  addSensitiveWord: vi.fn(),
  deleteSensitiveWord: vi.fn()
}))

describe('后台学籍审核台（#4）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    window.open = vi.fn()
  })

  it('可打开学信网官方报告链接、选择性别通过或填写原因驳回', async () => {
    verifyApi.listAdminVerifies.mockResolvedValue({
      records: [
        { id: 7, status: 3, schoolCode: '', gender: 0, validUntil: '', failReason: '', rejectReason: '' }
      ],
      total: 1,
      page: 1,
      size: 20
    })
    verifyApi.getVerifyOfficialUrl.mockResolvedValue({ url: 'https://www.chsi.com.cn/xlcx/bg.do?reportCode=ABC' })
    verifyApi.retryAdminVerify.mockResolvedValue({ url: 'https://www.chsi.com.cn/xlcx/bg.do?reportCode=ABC' })
    verifyApi.approveAdminVerify.mockResolvedValue({ id: 7, status: 4, schoolCode: 'HNU', gender: 2 })
    verifyApi.rejectAdminVerify.mockResolvedValue({ id: 7, status: 5, rejectReason: '学校不符' })

    const wrapper = mount(VerifiesView)
    await flushPromises()

    await wrapper.find('[data-testid="open-official"]').trigger('click')
    await flushPromises()
    expect(verifyApi.getVerifyOfficialUrl).toHaveBeenCalledWith(7, { silent: true })
    expect(window.open).toHaveBeenCalledWith('https://www.chsi.com.cn/xlcx/bg.do?reportCode=ABC', '_blank', 'noopener,noreferrer')

    // 重试仅重新打开官方报告链接，不移除待审记录（状态仍为 3）
    await wrapper.find('[data-testid="retry-verify"]').trigger('click')
    await flushPromises()
    expect(verifyApi.retryAdminVerify).toHaveBeenCalledWith(7, { silent: true })
    expect(window.open).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-verify-id="7"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="approve-verify"]').exists()).toBe(true)

    // 驳回未填理由拦截
    await wrapper.find('[data-testid="reject-verify"]').trigger('click')
    expect(verifyApi.rejectAdminVerify).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="verify-feedback"]').text()).toContain('1～200')

    // 选择女并通过
    await wrapper.find('[data-testid="approve-gender"]').setValue('2')
    await wrapper.find('[data-testid="approve-verify"]').trigger('click')
    await flushPromises()
    expect(verifyApi.approveAdminVerify).toHaveBeenCalledWith(7, 2, { silent: true })

    // 填写理由并驳回
    await wrapper.find('[data-testid="reject-reason"]').setValue('学校不符')
    await wrapper.find('[data-testid="reject-verify"]').trigger('click')
    await flushPromises()
    expect(verifyApi.rejectAdminVerify).toHaveBeenCalledWith(7, '学校不符', { silent: true })
  })
})

describe('后台敏感词库（#5）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('支持查询、新增与删除敏感词', async () => {
    wordsApi.listSensitiveWords.mockResolvedValue({ records: [{ id: 1, word: '违禁词' }], total: 1, page: 1, size: 20 })
    wordsApi.addSensitiveWord.mockResolvedValue({ id: 2, word: '刷单' })
    wordsApi.deleteSensitiveWord.mockResolvedValue(null)

    const wrapper = mount(SensitiveWordsView)
    await flushPromises()
    expect(wrapper.find('[data-testid="word-list"]').text()).toContain('违禁词')

    await wrapper.find('[data-testid="word-input"]').setValue('刷单')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(wordsApi.addSensitiveWord).toHaveBeenCalledWith('刷单', { silent: true })

    await wrapper.find('[data-delete-word="1"]').trigger('click')
    await flushPromises()
    expect(wordsApi.deleteSensitiveWord).toHaveBeenCalledWith(1, { silent: true })
  })
})
