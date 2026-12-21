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
import * as tagsApi from '@/api/tags'
import * as geoPlatform from '@/platform/geolocation'

vi.mock('@/api/gathering', () => ({
  listGatherings: vi.fn(),
  listMyGatherings: vi.fn(),
  publishGathering: vi.fn(),
  getGatheringDetail: vi.fn(),
  joinGathering: vi.fn(),
  quitGathering: vi.fn(),
  cancelGathering: vi.fn()
}))

vi.mock('@/api/tags', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, getTagCatalog: vi.fn().mockResolvedValue(actual.DEFAULT_TAG_CATALOG) }
})

vi.mock('@/platform/geolocation', () => ({ resolveUserLocation: vi.fn() }))
vi.mock('@/platform/amap', () => ({ hasAmapKey: vi.fn(() => false), loadAmap: vi.fn() }))

const mockShowConfirmDialog = vi.fn()
const mockShowDialog = vi.fn(() => Promise.resolve())
vi.mock('vant', async (importOriginal) => {
  const actual = await importOriginal()
  return {
    ...actual,
    showConfirmDialog: (...args) => mockShowConfirmDialog(...args),
    showDialog: (...args) => mockShowDialog(...args)
  }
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
  attendanceWindowMinutes: 30,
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
  creditLevel: 'EXCELLENT',
  presetTags: ['篮球', '准时'],
  customTags: ['养生打法'],
  recommendReasons: ['符合你的兴趣：篮球'],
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
    creditLevel: 'GOOD',
    ...overrides
  }
  return { pinia, auth }
}

describe('组局广场、发局、强定位门禁与报名撞局流转（#5 & #6 & #15）', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    geoPlatform.resolveUserLocation.mockResolvedValue({
      status: 'denied',
      lat: null,
      lng: null,
      source: 'denied',
      message: '定位权限已被拒绝'
    })
  })

  it('广场拒定位时隐藏假距离、拦截按距离排序并展示开启定位引导，授权后放行真实距离排序', async () => {
    gatheringApi.listGatherings.mockResolvedValue({ records: [SAMPLE_GATHERING], total: 1, page: 1, size: 20 })
    const { pinia } = makeStudent()
    const router = createAppRouter(createMemoryHistory())
    await router.push('/')
    const wrapper = mount(HomeView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="location-bar"]').text()).toContain('未开启定位权限，已隐藏距离')
    expect(wrapper.find('[data-testid="gathering-distance"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="recommend-reasons"]').text()).toContain('符合你的兴趣：篮球')
    expect(wrapper.findAll('[data-testid="empty-slot"]')).toHaveLength(2)

    // 拒绝定位状态下点击「按距离」被拦截弹窗提示，保持原排序不查假距离
    await wrapper.find('[data-sort="distance"]').trigger('click')
    await flushPromises()
    expect(mockShowDialog).toHaveBeenCalledWith(expect.objectContaining({ title: '需要开启定位权限' }))
    expect(gatheringApi.listGatherings.mock.calls.at(-1)[0].sort).toBe('recommend')

    // 开启真实定位后允许切换「按距离」并显示距离与传入真实坐标
    geoPlatform.resolveUserLocation.mockResolvedValue({
      status: 'granted',
      lat: 28.1802,
      lng: 112.9445,
      source: 'gps',
      landmark: '当前位置'
    })
    await wrapper.find('[data-sort="distance"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="gathering-distance"]').text()).toBe('420m')
    expect(gatheringApi.listGatherings.mock.calls.at(-1)[0]).toMatchObject({
      sort: 'distance',
      lat: 28.1802,
      lng: 112.9445
    })
  })

  it('发局默认对称出勤单侧时限为 15/30/90，拒定位锁定选点面板，授予定位并选点后带标签提交', async () => {
    gatheringApi.publishGathering.mockResolvedValue({ ...SAMPLE_GATHERING, id: 25 })
    const { pinia } = makeStudent({ verifyLevel: 1 })
    const router = createAppRouter(createMemoryHistory())
    await router.push('/gatherings/new')
    const wrapper = mount(GatheringPublishView, { global: { plugins: [pinia, router] } })
    await flushPromises()

    expect(wrapper.find('[data-testid="publish-attendance-window"]').element.value).toBe('15')
    await wrapper.find('[data-publish-category="运动"]').trigger('click')
    expect(wrapper.find('[data-testid="publish-attendance-window"]').element.value).toBe('30')
    await wrapper.find('[data-publish-category="出游"]').trigger('click')
    expect(wrapper.find('[data-testid="publish-attendance-window"]').element.value).toBe('90')
    expect(wrapper.find('[data-gender-limit="2"]').attributes('disabled')).toBeDefined()

    // 拒定位时锁住地图选点，无法提交假坐标
    expect(wrapper.find('[data-testid="location-locked-panel"]').exists()).toBe(true)

    // 授予定位后解锁，使用当前定位点并选择预设+自定义标签发布
    geoPlatform.resolveUserLocation.mockResolvedValue({
      status: 'granted',
      lat: 28.1802,
      lng: 112.9445,
      source: 'gps',
      landmark: '当前位置'
    })
    await wrapper.find('[data-testid="request-location-btn"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-testid="use-current-location"]').trigger('click')
    await wrapper.find('[data-preset-tag="徒步"]').trigger('click')
    await wrapper.find('[data-testid="custom-tag-input"]').setValue('轻装出行')
    await wrapper.find('[data-testid="custom-tag-add"]').trigger('click')
    await wrapper.find('input[name="title"]').setValue('周末岳麓山徒步')
    await wrapper.find('form').trigger('submit')

    await vi.waitFor(() => {
      expect(router.currentRoute.value.name).toBe('gathering-detail')
    })

    const sent = gatheringApi.publishGathering.mock.calls[0][0]
    expect(sent).toMatchObject({
      category: '出游',
      title: '周末岳麓山徒步',
      attendanceWindowMinutes: 90,
      presetTags: ['徒步'],
      customTags: ['轻装出行'],
      lat: 28.1802,
      lng: 112.9445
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
