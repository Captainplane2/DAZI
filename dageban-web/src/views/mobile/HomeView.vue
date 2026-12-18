<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { listGatherings } from '@/api/gathering'
import { CATEGORIES, SCHOOL_SCOPES } from '@/constants/gatherings'
import { resolveUserLocation } from '@/platform/geolocation'
import { useAuthStore } from '@/stores/auth'
import GatheringCard from '@/components/GatheringCard.vue'
import HealthCard from '@/components/HealthCard.vue'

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

const isStudent = computed(() => auth.isLoggedIn && auth.profile && !auth.isAdmin)

async function initLocation() {
  if (!isStudent.value) return
  locationState.value = await resolveUserLocation(auth.profile.schoolCode)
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
    // GPS 定位成功传纠偏后的 GCJ-02；拒定位时也可不传（后端同样按所属高校中心兜底）或传学校中心坐标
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

watch(isStudent, (ok) => {
  if (ok) refreshAll()
})

onMounted(() => {
  if (isStudent.value) refreshAll()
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
        <p>登录三校校园邮箱后即可浏览岳麓山大学城实时组局、查看空位并一键报名。</p>
        <div class="guest-actions">
          <van-button round size="small" type="primary" :to="{ name: 'login' }">立即登录</van-button>
          <van-button round size="small" plain type="primary" :to="{ name: 'register' }">校园邮箱注册</van-button>
        </div>
      </section>
      <HealthCard />
    </template>

    <template v-else-if="auth.isAdmin">
      <section class="guest-card">
        <p>当前登录为平台管理员账号，请前往管理后台进行学籍审核与内容治理。</p>
        <van-button round size="small" type="primary" to="/admin">进入管理后台</van-button>
      </section>
      <HealthCard />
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
  padding: 16px;
  border-radius: 14px;
  background: #fff;
  font-size: 13px;
  color: #646566;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.guest-card p {
  margin: 0;
  line-height: 1.6;
}

.guest-actions {
  display: flex;
  gap: 10px;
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
