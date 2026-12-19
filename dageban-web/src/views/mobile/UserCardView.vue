<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { getUserCard } from '@/api/user'
import { getUserReviews } from '@/api/review'
import { ErrorCode } from '@/api/errorCodes'
import { reviewRatingMeta } from '@/constants/credit'
import { formatDateTime } from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'

const route = useRoute()
const auth = useAuthStore()
const card = ref(null)
const reviews = ref([])
const reviewTotal = ref(0)
const state = ref('loading')

const tagEntries = computed(() => {
  const counts = card.value?.tagCounts || {}
  return Object.entries(counts).sort((a, b) => Number(b[1]) - Number(a[1]))
})

async function load(id) {
  state.value = 'loading'
  card.value = null
  reviews.value = []
  reviewTotal.value = 0
  try {
    card.value = await getUserCard(id, { silent: true })
    state.value = 'ok'
    try {
      const rev = await getUserReviews(id, { page: 1, size: 20 }, { silent: true })
      reviews.value = rev?.records || []
      reviewTotal.value = rev?.total || 0
    } catch {
      reviews.value = []
    }
  } catch (error) {
    state.value = error.code === ErrorCode.NOT_FOUND ? 'missing' : 'error'
  }
}

watch(() => route.params.id, (id) => id && load(id), { immediate: true })
</script>

<template>
  <div class="card-page">
    <div v-if="state === 'loading'" class="card-loading"><van-loading>加载中…</van-loading></div>
    <van-empty v-else-if="state === 'missing'" image="search" description="用户不存在" />
    <van-empty v-else-if="state === 'error'" image="network" description="名片加载失败">
      <van-button round size="small" type="primary" @click="load(route.params.id)">重试</van-button>
    </van-empty>
    <template v-else>
      <section class="user-card" data-testid="user-card">
        <UserAvatar :src="card.avatar" :name="card.nickname" :size="80" />
        <h2 class="card-name">{{ card.nickname }}</h2>
        <div class="card-school">{{ schoolName(card.schoolCode) }}</div>
        <VerifyBadge :verify-level="card.verifyLevel" :school-code="card.schoolCode" :gender="card.gender" />
        <div v-if="tagEntries.length" class="tag-cloud" data-testid="card-tag-counts">
          <van-tag v-for="[tag, count] in tagEntries" :key="tag" plain round type="primary">
            {{ tag }} ×{{ count }}
          </van-tag>
        </div>
        <p v-if="auth.profile?.id === card.id" class="card-self">这是你的公开名片，他人仅能看到以上公开信息与局后评价</p>
      </section>

      <section class="reviews-card" data-testid="user-reviews-section">
        <div class="reviews-head">收到的局后评价（{{ reviewTotal }}）</div>
        <div v-if="reviews.length === 0" class="reviews-empty">暂无局后评价</div>
        <ul v-else class="review-list">
          <li v-for="rev in reviews" :key="rev.id" class="review-item">
            <div class="review-top">
              <van-tag :type="reviewRatingMeta(rev.rating).type" round>{{ reviewRatingMeta(rev.rating).label }}</van-tag>
              <span class="review-time">{{ formatDateTime(rev.createdAt) }}</span>
            </div>
            <div v-if="rev.tags?.length" class="review-tags">
              <van-tag v-for="t in rev.tags" :key="t" plain round>{{ t }}</van-tag>
            </div>
            <p v-if="rev.comment" class="review-comment">{{ rev.comment }}</p>
          </li>
        </ul>
      </section>
    </template>
  </div>
</template>

<style scoped>
.card-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.card-loading {
  display: grid;
  place-items: center;
  padding: 80px 0;
}

.user-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 28px 16px;
  border-radius: 18px;
  background: #fff;
  box-shadow: 0 4px 14px rgba(31, 31, 36, 0.06);
}

.card-name {
  margin: 8px 0 0;
  font-size: 20px;
  color: #1f1f24;
}

.card-school {
  font-size: 13px;
  color: #646566;
}

.tag-cloud {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px;
  margin-top: 6px;
}

.card-self {
  margin: 8px 0 0;
  font-size: 12px;
  color: #969799;
}

.reviews-card {
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
}

.reviews-head {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.reviews-empty {
  margin-top: 12px;
  font-size: 12px;
  color: #969799;
}

.review-list {
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.review-item {
  padding-top: 10px;
  border-top: 1px solid #f2f3f5;
}

.review-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.review-time {
  font-size: 11px;
  color: #969799;
}

.review-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.review-comment {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.5;
  color: #323233;
}
</style>
