<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { listGatherings, listPreviewGatherings } from '@/api/gathering'
import {
  CATEGORIES,
  categoryIcon,
  formatTimeRange,
  gatheringStatusMeta,
  SCHOOL_SCOPES
} from '@/constants/gatherings'
import { resolveUserLocation } from '@/platform/geolocation'
import { useAuthStore } from '@/stores/auth'
import GatheringCard from '@/components/GatheringCard.vue'

const router = useRouter()
const auth = useAuthStore()

const filters = reactive({
  schoolScope: 2,
  category: '',
  sort: 'startTime'
})

const locationState = ref(null)
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const loadError = ref('')

// 游客预览模式（GET /api/gatherings?preview=true，仅 8 个公开字段）
const previewRecords = ref([])
const previewLoading = ref(false)
const previewCategory = ref('')

const isStudent = computed(() => auth.isLoggedIn && auth.profile && !auth.isAdmin)

async function initLocation() {
  if (!isStudent.value) return
  locationState.value = await resolveUserLocation(auth.profile.schoolCode)
}

async function fetchPreview() {
  if (auth.isLoggedIn) return
  previewLoading.value = true
  try {
    const res = await listPreviewGatherings(
      { page: 1, size: 20, category: previewCategory.value || undefined },
      { silent: true }
    )
    previewRecords.value = res?.records || []
  } catch {
    previewRecords.value = []
  } finally {
    previewLoading.value = false
  }
}

async function fetchSquare(targetPage = 1) {
  if (!isStudent.value) return
  loading.value = true
  loadError.value = ''
  page.value = targetPage
  try {
    const query = {
      page: page.value,
      size,
      schoolScope: filters.schoolScope,
      sort: filters.sort
    }
    if (filters.category) query.category = filters.category
    if (locationState.value?.source === 'gps') {
      query.lat = locationState.value.lat
      query.lng = locationState.value.lng
    }
    const res = await listGatherings(query, { silent: true })
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch (e) {
    loadError.value = e?.message || '广场加载失败'
  } finally {
    loading.value = false
  }
}

async function refreshAll() {
  if (!isStudent.value) return
  if (!locationState.value) await initLocation()
  await fetchSquare(1)
}

watch(
  () => [filters.schoolScope, filters.category, filters.sort],
  () => fetchSquare(1)
)

watch(previewCategory, () => fetchPreview())

watch(isStudent, (ok) => {
  if (ok) refreshAll()
  else if (!auth.isLoggedIn) fetchPreview()
})

onMounted(() => {
  if (isStudent.value) refreshAll()
  else if (!auth.isLoggedIn) fetchPreview()
})
</script>

<template>
  <div class="home">
    <section class="hero">
      <div class="hero-top">
        <div>
          <h2>一个人太无聊？来搭个伴 🎈</h2>
          <p>湖大 · 中南 · 湖师大，随手开一个 2～8 人小局</p>
        </div>
        <van-button
          v-if="isStudent"
          size="small"
          round
          color="#fff"
          class="hero-publish"
          data-testid="go-publish"
          @click="router.push({ name: 'gathering-publish' })"
        >
          + 发起组局
        </van-button>
      </div>
    </section>

    <template v-if="!auth.isLoggedIn">
      <section class="guest-card" data-testid="guest-prompt">
        <p>游客可预览三校正在招募的公开简卡；登录校园邮箱后即可查看集合详情、实时距离、进群咨询并一键报名。</p>
        <div class="guest-actions">
          <van-button round size="small" type="primary" :to="{ name: 'login' }">立即登录</van-button>
          <van-button round size="small" plain type="primary" :to="{ name: 'register' }">校园邮箱注册</van-button>
        </div>
      </section>

      <div class="category-row">
        <button
          type="button"
          class="cat-chip"
          :class="{ 'is-active': previewCategory === '' }"
          data-preview-category=""
          @click="previewCategory = ''"
        >
          全部
        </button>
        <button
          v-for="cat in CATEGORIES"
          :key="cat.value"
          type="button"
          class="cat-chip"
          :class="{ 'is-active': previewCategory === cat.value }"
          :data-preview-category="cat.value"
          @click="previewCategory = cat.value"
        >
          {{ cat.icon }} {{ cat.label }}
        </button>
      </div>

      <div v-if="previewLoading && previewRecords.length === 0" class="center-pad">
        <van-loading>加载公开组局…</van-loading>
      </div>
      <div v-else-if="previewRecords.length > 0" class="card-list" data-testid="guest-preview-list">
        <article
          v-for="item in previewRecords"
          :key="item.id"
          class="preview-card"
          :data-preview-id="item.id"
          @click="router.push({ name: 'gathering-detail', params: { id: item.id } })"
        >
          <div class="preview-head">
            <span class="cat-pill">{{ categoryIcon(item.category) }} {{ item.category }}</span>
            <van-tag :type="gatheringStatusMeta(item.status).type" round>{{ gatheringStatusMeta(item.status).label }}</van-tag>
          </div>
          <h3 class="preview-title">{{ item.title }}</h3>
          <div class="preview-meta">
            <span>🕒 {{ formatTimeRange(item.startTime, item.endTime) }}</span>
            <strong class="preview-seats">
              {{ item.maxPeople - item.currentPeople > 0 ? `还差 ${item.maxPeople - item.currentPeople} 人` : '已满员' }}（{{ item.currentPeople }}/{{ item.maxPeople }}）
            </strong>
          </div>
        </article>
      </div>

      <van-empty
        v-else
        image="search"
        description="当前分类暂无公开招募中的三校组局，登录后可查看本校局或发起新局"
      />
    </template>

    <template v-else-if="auth.isAdmin">
      <section class="guest-card">
        <p>当前登录为平台管理员账号，请前往管理后台进行学籍审核与内容治理。</p>
        <van-button round size="small" type="primary" to="/admin">进入管理后台</van-button>
      </section>
    </template>

    <template v-else>
      <section class="location-bar" data-testid="location-bar">
        <span v-if="locationState?.source === 'gps'">📍 已定位（GCJ-02 纠偏）</span>
        <span v-else-if="locationState">📍 未授予定位，按「{{ locationState.landmark }}」估算距离</span>
        <span v-else>📍 正在获取距离基准…</span>
        <router-link :to="{ name: 'my-gatherings' }" class="mine-link">我的组局 →</router-link>
      </section>

      <section class="filter-bar">
        <div class="segment" role="group" aria-label="学校范围">
          <button
            v-for="item in SCHOOL_SCOPES"
            :key="item.value"
            type="button"
            class="seg-btn"
            :class="{ 'is-active': filters.schoolScope === item.value }"
            :data-scope="item.value"
            @click="filters.schoolScope = item.value"
          >
            {{ item.label }}
          </button>
        </div>
        <div class="segment" role="group" aria-label="排序方式">
          <button
            type="button"
            class="seg-btn"
            :class="{ 'is-active': filters.sort === 'startTime' }"
            data-sort="startTime"
            @click="filters.sort = 'startTime'"
          >
            按时间
          </button>
          <button
            type="button"
            class="seg-btn"
            :class="{ 'is-active': filters.sort === 'distance' }"
            data-sort="distance"
            @click="filters.sort = 'distance'"
          >
            按距离
          </button>
        </div>
      </section>

      <div class="category-row">
        <button
          type="button"
          class="cat-chip"
          :class="{ 'is-active': filters.category === '' }"
          data-category=""
          @click="filters.category = ''"
        >
          全部
        </button>
        <button
          v-for="cat in CATEGORIES"
          :key="cat.value"
          type="button"
          class="cat-chip"
          :class="{ 'is-active': filters.category === cat.value }"
          :data-category="cat.value"
          @click="filters.category = cat.value"
        >
          {{ cat.icon }} {{ cat.label }}
        </button>
      </div>

      <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载组局广场…</van-loading></div>
      <van-empty v-else-if="loadError" image="network" :description="loadError">
        <van-button round size="small" type="primary" @click="fetchSquare(page)">重试</van-button>
      </van-empty>
      <van-empty v-else-if="records.length === 0" image="search" description="当前筛选下还没有招募中的组局">
        <van-button round size="small" type="primary" @click="router.push({ name: 'gathering-publish' })">我来开一局</van-button>
      </van-empty>
      <div v-else class="card-list" data-testid="square-list">
        <GatheringCard
          v-for="item in records"
          :key="item.id"
          :gathering="item"
          @open="(id) => router.push({ name: 'gathering-detail', params: { id } })"
        />
        <div v-if="total > size" class="pager">
          <van-button size="mini" :disabled="page <= 1 || loading" @click="fetchSquare(page - 1)">上一页</van-button>
          <span>{{ page }} / {{ Math.ceil(total / size) }}</span>
          <van-button size="mini" :disabled="page * size >= total || loading" @click="fetchSquare(page + 1)">下一页</van-button>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.hero {
  padding: 16px;
  border-radius: 16px;
  color: #fff;
  background: linear-gradient(135deg, #ff6b3d, #ffb347);
}

.hero-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.hero h2 {
  margin: 0 0 4px;
  font-size: 17px;
}

.hero p {
  margin: 0;
  font-size: 12px;
  opacity: 0.92;
}

.hero-publish {
  color: #ff6b3d !important;
  font-weight: 600;
  flex-shrink: 0;
}

.guest-card {
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  font-size: 13px;
  color: #646566;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.guest-card p {
  margin: 0;
  line-height: 1.6;
}

.guest-actions {
  display: flex;
  gap: 10px;
}

.preview-card {
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.preview-head {
  display: flex;
  align-items: center;
  gap: 6px;
}

.cat-pill {
  font-size: 12px;
  font-weight: 600;
  color: #1f1f24;
  background: #fff4ef;
  padding: 2px 8px;
  border-radius: 999px;
}

.preview-title {
  margin: 0;
  font-size: 15px;
  color: #1f1f24;
}

.preview-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: #646566;
}

.preview-seats {
  color: var(--dz-primary);
}

.location-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  border-radius: 10px;
  background: #fff;
  font-size: 12px;
  color: #646566;
}

.mine-link {
  color: var(--dz-primary);
  text-decoration: none;
  font-weight: 600;
  white-space: nowrap;
}

.filter-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.segment {
  display: inline-flex;
  padding: 3px;
  border-radius: 999px;
  background: #ebedf0;
}

.seg-btn {
  padding: 4px 10px;
  border: none;
  border-radius: 999px;
  background: transparent;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.seg-btn.is-active {
  background: #fff;
  color: var(--dz-primary);
  font-weight: 600;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
}

.category-row {
  display: flex;
  gap: 6px;
  overflow-x: auto;
  padding-bottom: 2px;
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.category-row::-webkit-scrollbar {
  display: none;
}

.cat-chip {
  flex: 0 0 auto;
  padding: 5px 11px;
  border: 1px solid #ebedf0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #323233;
  cursor: pointer;
}

.cat-chip.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
  font-weight: 600;
}

.card-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 48px 0;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 6px 0;
  font-size: 12px;
  color: #646566;
}
</style>
