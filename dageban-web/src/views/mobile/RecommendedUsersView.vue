<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getRecommendedUsers } from '@/api/tags'
import { categoryIcon, formatTimeRange } from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import UserAvatar from '@/components/UserAvatar.vue'
import CreditLevelBadge from '@/components/CreditLevelBadge.vue'

const router = useRouter()

const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const loading = ref(false)
const errorText = ref('')

async function load(targetPage = 1) {
  loading.value = true
  errorText.value = ''
  page.value = targetPage
  try {
    const res = await getRecommendedUsers({ page: page.value, size }, { silent: true })
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch (e) {
    errorText.value = e?.message || '推荐搭子加载失败'
  } finally {
    loading.value = false
  }
}

onMounted(() => load(1))
</script>

<template>
  <div class="rec-users-page" data-testid="recommended-users-page">
    <section class="intro-banner">
      <div>
        <strong>✨ 同频搭子推荐</strong>
        <p>基于兴趣标签、历史履约与匿名评价匹配；先跟 TA 组一局，完局到场后即可加为搭子好友。</p>
      </div>
      <van-button size="mini" round plain type="primary" :to="{ name: 'profile-edit' }">编辑标签</van-button>
    </section>

    <div v-if="loading && records.length === 0" class="center-pad"><van-loading>寻找同频搭子…</van-loading></div>
    <van-empty v-else-if="errorText" image="network" :description="errorText">
      <van-button round size="small" type="primary" @click="load(page)">重试</van-button>
    </van-empty>
    <van-empty v-else-if="records.length === 0" image="search" description="暂时还没有新的同频搭子推荐，先去补充兴趣标签或逛逛组局广场吧">
      <van-button round size="small" type="primary" :to="{ name: 'profile-edit' }">设置兴趣标签</van-button>
    </van-empty>

    <div v-else class="peer-list">
      <article
        v-for="item in records"
        :key="item.userId"
        class="peer-card"
        :data-recommended-user="item.userId"
        data-testid="recommended-user-card"
      >
        <div class="peer-head" @click="router.push({ name: 'user-card', params: { id: item.userId } })">
          <UserAvatar :src="item.avatar || ''" :name="item.nickname" :size="46" />
          <div class="peer-info">
            <div class="peer-name-row">
              <strong>{{ item.nickname }}</strong>
              <CreditLevelBadge :level="item.creditLevel" compact />
            </div>
            <div class="peer-school">{{ schoolName(item.schoolCode) }}</div>
          </div>
          <span class="view-card">名片 →</span>
        </div>

        <div v-if="item.recommendReasons?.length" class="peer-reasons">
          <span v-for="r in item.recommendReasons" :key="r" class="reason-pill">✨ {{ r }}</span>
        </div>

        <div v-if="item.commonTags?.length" class="common-tags">
          <span class="tag-label">共同标签：</span>
          <span v-for="t in item.commonTags" :key="t" class="tag-pill">{{ t }}</span>
        </div>

        <div
          v-if="item.gathering"
          class="peer-gathering"
          data-testid="recommended-user-gathering"
          @click="router.push({ name: 'gathering-detail', params: { id: item.gathering.id } })"
        >
          <div class="pg-top">
            <span class="pg-cat">{{ categoryIcon(item.gathering.category) }} {{ item.gathering.category }}</span>
            <span class="pg-seats">
              {{ item.gathering.maxPeople - item.gathering.currentPeople > 0 ? `还差 ${item.gathering.maxPeople - item.gathering.currentPeople} 人` : '已满员' }}
            </span>
          </div>
          <div class="pg-title">{{ item.gathering.title }}</div>
          <div class="pg-time">🕒 {{ formatTimeRange(item.gathering.startTime, item.gathering.endTime) }} · 点击跟局 →</div>
        </div>
      </article>

      <div v-if="total > size" class="pager">
        <van-button size="mini" :disabled="page <= 1 || loading" @click="load(page - 1)">上一页</van-button>
        <span>{{ page }} / {{ Math.ceil(total / size) }}</span>
        <van-button size="mini" :disabled="page * size >= total || loading" @click="load(page + 1)">下一页</van-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rec-users-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.intro-banner {
  padding: 12px 14px;
  border-radius: 14px;
  background: linear-gradient(135deg, #fff4ef, #fff);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  box-shadow: 0 2px 8px rgba(31, 31, 36, 0.04);
}

.intro-banner strong {
  font-size: 14px;
  color: #1f1f24;
}

.intro-banner p {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #646566;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 48px 0;
}

.peer-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.peer-card {
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.peer-head {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

.peer-info {
  flex: 1;
  min-width: 0;
}

.peer-name-row {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  font-size: 15px;
  color: #1f1f24;
}

.peer-school {
  margin-top: 2px;
  font-size: 12px;
  color: #969799;
}

.view-card {
  font-size: 12px;
  color: var(--dz-primary);
  font-weight: 600;
}

.peer-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.reason-pill {
  padding: 2px 8px;
  border-radius: 6px;
  background: #fff8eb;
  color: #ad6800;
  font-size: 11px;
}

.common-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  font-size: 12px;
}

.tag-label {
  color: #969799;
  font-size: 11px;
}

.tag-pill {
  padding: 1px 8px;
  border-radius: 999px;
  background: #fff4ef;
  color: var(--dz-primary);
  font-size: 11px;
}

.peer-gathering {
  padding: 10px 12px;
  border-radius: 10px;
  background: #f7f8fa;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pg-top {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
}

.pg-cat {
  font-weight: 600;
  color: #323233;
}

.pg-seats {
  color: var(--dz-primary);
  font-weight: 600;
}

.pg-title {
  font-size: 13px;
  font-weight: 600;
  color: #1f1f24;
}

.pg-time {
  font-size: 11px;
  color: #646566;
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
