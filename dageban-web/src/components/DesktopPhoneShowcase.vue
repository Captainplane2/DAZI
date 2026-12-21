<script setup>
import { computed, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import { listPreviewGatherings } from '@/api/gathering'
import { CATEGORIES, categoryIcon, formatTimeRange, gatheringStatusMeta } from '@/constants/gatherings'

const FALLBACK_CARDS = [
  {
    id: 'demo-1',
    category: '约饭',
    title: '登高路潮汕牛肉火锅拼桌',
    timeText: '今晚 18:30 - 20:30',
    status: 1,
    currentPeople: 2,
    maxPeople: 4
  },
  {
    id: 'demo-2',
    category: '运动',
    title: '中南南校羽毛球养生双打',
    timeText: '今晚 19:30 - 21:30',
    status: 1,
    currentPeople: 3,
    maxPeople: 4
  },
  {
    id: 'demo-3',
    category: '自习',
    title: '湖大图书馆三楼考研沉浸自习',
    timeText: '明天 09:00 - 12:00',
    status: 1,
    currentPeople: 3,
    maxPeople: 6
  },
  {
    id: 'demo-4',
    category: '桌游',
    title: '麓山南路阿瓦隆 / 狼人杀周末局',
    timeText: '明晚 19:00 - 22:30',
    status: 1,
    currentPeople: 5,
    maxPeople: 8
  }
]

const selectedCategory = ref('')
const liveRecords = ref([])
const usingLive = ref(false)

const displayCards = computed(() => {
  const source = usingLive.value ? liveRecords.value : FALLBACK_CARDS
  if (!selectedCategory.value) return source
  return source.filter((item) => item.category === selectedCategory.value)
})

function cardTime(item) {
  if (item.timeText) return item.timeText
  return formatTimeRange(item.startTime, item.endTime)
}

function remindDownload() {
  showToast('请用手机扫码下载 Android 客户端，或使用手机浏览器访问参与组局')
}

onMounted(async () => {
  try {
    const res = await listPreviewGatherings({ page: 1, size: 12 }, { silent: true })
    const list = res?.records || []
    if (list.length > 0) {
      liveRecords.value = list
      usingLive.value = true
    }
  } catch {
    // PC 引流展示页静默降级为内置示例，不暴露后端连接报错
  }
})
</script>

<template>
  <div class="showcase" data-testid="desktop-phone-showcase">
    <header class="showcase-header">
      <span class="showcase-title">搭个伴 · 组局广场</span>
      <span class="showcase-badge" data-testid="showcase-mode-badge">
        {{ usingLive ? '实时公开局' : '界面预览' }}
      </span>
    </header>

    <div class="showcase-body">
      <section class="hero">
        <h2>一个人太无聊？来搭个伴 🎈</h2>
        <p>湖大 · 中南 · 湖师大，随手开一个 2～8 人小局</p>
        <div class="hero-tags">
          <span>三校邮箱认证</span>
          <span>双向信誉护航</span>
          <span>成局临时群聊</span>
        </div>
      </section>

      <div class="category-row" role="tablist" aria-label="组局分类预览">
        <button
          type="button"
          class="cat-chip"
          :class="{ 'is-active': selectedCategory === '' }"
          data-showcase-category=""
          @click="selectedCategory = ''"
        >
          全部
        </button>
        <button
          v-for="cat in CATEGORIES"
          :key="cat.value"
          type="button"
          class="cat-chip"
          :class="{ 'is-active': selectedCategory === cat.value }"
          :data-showcase-category="cat.value"
          @click="selectedCategory = cat.value"
        >
          {{ cat.icon }} {{ cat.label }}
        </button>
      </div>

      <div v-if="displayCards.length > 0" class="card-list" data-testid="showcase-card-list">
        <article
          v-for="item in displayCards"
          :key="item.id"
          class="preview-card"
          data-testid="showcase-card"
          @click="remindDownload"
        >
          <div class="preview-head">
            <span class="cat-pill">{{ categoryIcon(item.category) }} {{ item.category }}</span>
            <van-tag :type="gatheringStatusMeta(item.status).type" round>
              {{ gatheringStatusMeta(item.status).label }}
            </van-tag>
          </div>
          <h3 class="preview-title">{{ item.title }}</h3>
          <div class="preview-meta">
            <span>🕒 {{ cardTime(item) }}</span>
            <strong class="preview-seats">
              {{ item.maxPeople - item.currentPeople > 0 ? `还差 ${item.maxPeople - item.currentPeople} 人` : '已满员' }}（{{ item.currentPeople }}/{{ item.maxPeople }}）
            </strong>
          </div>
        </article>
      </div>
      <div v-else class="empty-tip">当前分类暂无招募中的演示局，切换其他分类看看吧</div>
    </div>

    <footer class="showcase-footer">
      <span>仅作移动端界面预览 · 请使用右侧二维码下载或手机浏览器打开</span>
    </footer>
  </div>
</template>

<style scoped>
.showcase {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--dz-page-bg);
}

.showcase-header {
  flex: 0 0 auto;
  height: 46px;
  padding: 0 16px;
  background: #fff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #f2f3f5;
}

.showcase-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f1f24;
}

.showcase-badge {
  font-size: 11px;
  font-weight: 600;
  color: var(--dz-primary);
  background: #fff4ef;
  padding: 2px 8px;
  border-radius: 999px;
}

.showcase-body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  scrollbar-width: none;
}

.showcase-body::-webkit-scrollbar {
  display: none;
}

.hero {
  padding: 16px;
  border-radius: 16px;
  color: #fff;
  background: linear-gradient(135deg, #ff6b3d, #ffb347);
}

.hero h2 {
  margin: 0 0 4px;
  font-size: 17px;
}

.hero p {
  margin: 0;
  font-size: 12px;
  opacity: 0.94;
}

.hero-tags {
  margin-top: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.hero-tags span {
  font-size: 11px;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.22);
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

.preview-card {
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 8px;
  transition: transform 0.15s ease;
}

.preview-card:hover {
  transform: translateY(-1px);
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

.empty-tip {
  padding: 28px 16px;
  text-align: center;
  font-size: 13px;
  color: #969799;
  background: #fff;
  border-radius: 14px;
}

.showcase-footer {
  flex: 0 0 auto;
  padding: 11px 14px;
  background: #fff;
  border-top: 1px solid #f2f3f5;
  text-align: center;
  font-size: 11px;
  color: #969799;
}
</style>
