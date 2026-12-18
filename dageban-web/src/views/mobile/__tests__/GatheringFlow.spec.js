import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import HomeView from '../HomeView.vue'
import GatheringPublishView from '../GatheringPublishView.vue'
import GatheringDetailView from '../GatheringDetailView.vue'
import { createAppRouter } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/api/http'
import * as gatheringApi from '@/api/gathering'
import * as geoPlatform from '@/platform/geolocation'
import * as amapPlatform from '@/platform/amap'

vi.mock('@/api/gathering', () => ({
  listGatherings: vi.fn(),
  listMyGatherings: vi.fn(),
  publishGathering: vi.fn(),
  getGatheringDetail: vi.fn(),
  joinGathering: vi.fn(),
  quitGathering: vi.fn(),
  cancelGathering: vi.fn()
}))

vi.mock('@/platform/geolocation', () => ({ resolveUserLocation: vi.fn() }))
vi.mock('@/platform/amap', () => ({ hasAmapKey: vi.fn(() => false), loadAmap: vi.fn() }))

const mockShowConfirmDialog = vi.fn()
vi.mock('vant', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, showConfirmDialog: (...args) => mockShowConfirmDialog(...args) }
})

const SAMPLE_GATHERING = {
  id: 10,
  initiatorId: 99,
  initiatorSchool: 'HNU',
  category: '运动',
  title: '北操场半场篮球 3 缺 2',
  description: '带深浅球衣',
  startTime: '2026-12-25T18:00:00',
  endTime: '2026-12-25T20:00:00',
  freeCancelMinutes: 120,
  attendanceWindowMinutes: 60,
  minPeople: 2,
  maxPeople: 4,
  currentPeople: 2,
  remainingPeople: 2,
  genderLimit: 0,
  schoolScope: 2,
  costType: 4,
  budgetPerPerson: null,
  locationName: '湖大北操场',
  address: '麓山南路',
  distanceMeters: 420,
  status: 1,
  roomStatus: 1,
  members: [
    { gatheringId: 10, userId: 99, role: 1, nickname: '局主阿明', avatar: null, schoolCode: 'HNU', verifyLevel: 2, gender: 1 },
    { gatheringId: 10, userId: 100, role: 2, nickname: '小王', avatar: null, schoolCode: 'CSU', verifyLevel: 1, gender: 0 }
  ]
}

function makeStudent(overrides = {}) {
  const pinia = createPinia()
  const auth = useAuthStore(pinia)
  auth.token = 'jwt'
  auth.profile = {
    id: 2,
    email: 's1@hnu.edu.cn',
    nickname: '小搭',
    role: 0,
    schoolCode: 'HNU',
    verifyLevel: 1,
    gender: 0,
    creditScore: 80,
    ...overrides
  }
  return { pinia, auth }
}

describe('组局广场、发局与报名撞局流转（#5 & #6）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    geoPlatform.resolveUserLocation.mockResolvedValue({
      lat: 28.1802,
      lng: 112.9445,
      source: 'school-fallback',
      landmark: '湖大东方红广场'
    })
  })

  it('广场拒定位降级显示高校中心基准、拼单槽位并支持筛选排序（TC-14）', async () => {
    gatheringApi.listGatherings.mockResolvedValue({ records: [SAMPLE_GATHERING], total: 1, page: 1, size: 20 })
    const { pinia } = makeStudent()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    const wrapper = mount(HomeView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="location-bar"]').text()).toContain('湖大东方红广场')
    expect(wrapper.find('[data-testid="gathering-distance"]').text()).toBe('420m')
    expect(wrapper.findAll('[data-testid="empty-slot"]')).toHaveLength(2)
    expect(wrapper.find('[data-testid="slot-summary"]').text()).toContain('还差 2 人')

    await wrapper.find('[data-scope="1"]').trigger('click')
    await wrapper.find('[data-sort="distance"]').trigger('click')
    await wrapper.find('[data-category="运动"]').trigger('click')
    await flushPromises()

    const lastCall = gatheringApi.listGatherings.mock.calls.at(-1)[0]
    expect(lastCall).toMatchObject({ schoolScope: 1, sort: 'distance', category: '运动' })
  })

  it('发局切换活动类型自动带出默认出勤时限，Lv1 禁用限性别，手动地点按学校兜底', async () => {
    gatheringApi.publishGathering.mockResolvedValue({ ...SAMPLE_GATHERING, id: 25 })
    const { pinia } = makeStudent({ verifyLevel: 1 })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/new')
    const wrapper = mount(GatheringPublishView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="publish-attendance-window"]').element.value).toBe('30')
    await wrapper.find('[data-publish-category="运动"]').trigger('click')
    expect(wrapper.find('[data-testid="publish-attendance-window"]').element.value).toBe('60')
    await wrapper.find('[data-publish-category="出游"]').trigger('click')
    expect(wrapper.find('[data-testid="publish-attendance-window"]').element.value).toBe('90')

    expect(wrapper.find('[data-gender-limit="2"]').attributes('disabled')).toBeDefined()

    await wrapper.find('input[name="title"]').setValue('周末岳麓山徒步')
    await wrapper.find('input[name="locationName"]').setValue('湖大东方红广场集合')
    await wrapper.find('form').trigger('submit')
    await vi.waitFor(() => {
      expect(router.currentRoute.value.name).toBe('gathering-detail')
    })

    const sent = gatheringApi.publishGathering.mock.calls[0][0]
    expect(sent).toMatchObject({
      category: '出游',
      title: '周末岳麓山徒步',
      attendanceWindowMinutes: 90,
      locationName: '湖大东方红广场集合',
      lat: null,
      lng: null
    })
  })

  it('报名撞局返回 40901 时弹窗展示冲突局名，用户二次确认传 force=true 成功入局（TC-04）', async () => {
    gatheringApi.getGatheringDetail.mockResolvedValue(SAMPLE_GATHERING)
    gatheringApi.joinGathering
      .mockRejectedValueOnce(
        new ApiError({
          code: 40901,
          message: '报名时间重叠',
          data: { conflicts: [{ id: 88, title: '晚饭火锅局', startTime: '2026-12-25T18:30:00', endTime: '2026-12-25T20:30:00' }] },
          httpStatus: 409
        })
      )
      .mockResolvedValueOnce({ ...SAMPLE_GATHERING, currentPeople: 3, remainingPeople: 1 })
    mockShowConfirmDialog.mockResolvedValue('confirm')

    const { pinia } = makeStudent({ id: 2 })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/10')
    const wrapper = mount(GatheringDetailView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    await wrapper.find('[data-testid="btn-join"]').trigger('click')
    await flushPromises()

    expect(mockShowConfirmDialog).toHaveBeenCalledWith(
      expect.objectContaining({
        title: '报名时间重叠',
        message: expect.stringContaining('晚饭火锅局')
      })
    )
    expect(gatheringApi.joinGathering).toHaveBeenNthCalledWith(1, 10, { force: false }, { silent: true })
    expect(gatheringApi.joinGathering).toHaveBeenNthCalledWith(2, 10, { force: true }, { silent: true })
  })

  it('发起人仅见取消按钮（无退出按钮，TC-01）；已入局普通成员可见退出按钮（TC-03）', async () => {
    gatheringApi.getGatheringDetail.mockResolvedValue(SAMPLE_GATHERING)
    const { pinia: hostPinia } = makeStudent({ id: 99 })
    const r1 = createAppRouter(createMemoryHistory())
    await r1.push('/gatherings/10')
    const hostWrapper = mount(GatheringDetailView, { global: { plugins: [hostPinia, r1] } })
    await flushPromises()
    expect(hostWrapper.find('[data-testid="btn-cancel"]').exists()).toBe(true)
    expect(hostWrapper.find('[data-testid="btn-quit"]').exists()).toBe(false)

    const { pinia: memPinia } = makeStudent({ id: 100 })
    const r2 = createAppRouter(createMemoryHistory())
    await r2.push('/gatherings/10')
    const memWrapper = mount(GatheringDetailView, { global: { plugins: [memPinia, r2] } })
    await flushPromises()
    expect(memWrapper.find('[data-testid="btn-quit"]').exists()).toBe(true)
    expect(memWrapper.find('[data-testid="btn-cancel"]').exists()).toBe(false)
  })
})
