<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getUserCard } from '@/api/user'
import { getUserReviews } from '@/api/review'
import { ErrorCode } from '@/api/errorCodes'
import { feedbackGradeMeta, reviewRatingMeta } from '@/constants/credit'
import { categoryIcon, formatDateTime, formatTimeRange } from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'
import CreditLevelBadge from '@/components/CreditLevelBadge.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const card = ref(null)
const reviews = ref([])
const reviewTotal = ref(0)
const state = ref('loading')

const tagEntries = computed(() => {
  const counts = card.value?.tagCounts || {}
  return Object.entries(counts).sort((a, b) => Number(b[1]) - Number(a[1]))
})

const recentGatherings = computed(() => card.value?.recentGatherings || [])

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
        <div class="badge-row">
          <VerifyBadge :verify-level="card.verifyLevel" :school-code="card.schoolCode" :gender="card.gender" />
          <CreditLevelBadge v-if="card.creditLevel" :level="card.creditLevel" />
        </div>
        <div v-if="card.presetTags?.length || card.customTags?.length" class="interest-tags" data-testid="card-interest-tags">
          <span v-for="t in card.presetTags || []" :key="`p-${t}`" class="tag-pill">{{ t }}</span>
          <span v-for="t in card.customTags || []" :key="`c-${t}`" class="tag-pill is-custom">#{{ t }}</span>
        </div>
        <div v-if="tagEntries.length" class="tag-cloud" data-testid="card-tag-counts">
          <van-tag v-for="[tag, count] in tagEntries" :key="tag" plain round type="primary">
            {{ tag }} ×{{ count }}
          </van-tag>
        </div>
        <p v-if="auth.profile?.id === card.id" class="card-self">这是你的公开名片，他人仅能看到以上公开信息、近期成功活动简卡与匿名局后评价</p>
      </section>

      <section v-if="recentGatherings.length" class="recent-card" data-testid="recent-gatherings-section">
        <div class="reviews-head">近期成功活动经历（{{ recentGatherings.length }}）</div>
        <ul class="recent-list">
          <li
            v-for="g in recentGatherings"
            :key="g.id"
            class="recent-item"
            data-testid="recent-gathering-card"
            @click="router.push({ name: 'gathering-detail', params: { id: g.id } })"
          >
            <div class="recent-top">
              <div class="recent-left-tags">
                <span class="cat-pill">{{ categoryIcon(g.category) }} {{ g.category }}</span>
                <van-tag plain round :type="g.role === 1 ? 'primary' : 'success'">{{ g.role === 1 ? '发起' : '参与' }}</van-tag>
              </div>
              <van-tag
                v-if="feedbackGradeMeta(g.feedbackGrade, g.feedbackGradeLabel)"
                :type="feedbackGradeMeta(g.feedbackGrade, g.feedbackGradeLabel).type"
                round
                data-testid="recent-feedback-grade"
              >
                {{ feedbackGradeMeta(g.feedbackGrade, g.feedbackGradeLabel).label }}
              </van-tag>
            </div>
            <div class="recent-title">{{ g.title }}</div>
            <div class="recent-meta">
              <span>🕒 {{ formatTimeRange(g.startTime, g.endTime) }}</span>
              <span>{{ g.participantCount }} 人成局</span>
            </div>
            <div v-if="g.presetTags?.length || g.customTags?.length" class="recent-tags">
              <span v-for="t in g.presetTags || []" :key="`gp-${t}`" class="mini-tag">{{ t }}</span>
              <span v-for="t in g.customTags || []" :key="`gc-${t}`" class="mini-tag is-custom">#{{ t }}</span>
            </div>
          </li>
        </ul>
      </section>

      <section class="reviews-card" data-testid="user-reviews-section">
        <div class="reviews-head">收到的匿名局后评价（{{ reviewTotal }}）</div>
        <p class="anon-hint">所有评价全程匿名，于活动结束满 24 小时统一清算后公开。</p>
        <div v-if="reviews.length === 0" class="reviews-empty">暂无已公开的局后评价</div>
        <ul v-else class="review-list">
          <li v-for="rev in reviews" :key="rev.id" class="review-item" data-testid="user-review-item">
            <div class="review-top">
              <div class="review-left">
                <van-tag :type="reviewRatingMeta(rev.rating).type" round>
                  {{ rev.rating }}★ {{ reviewRatingMeta(rev.rating).label }}
                </van-tag>
                <span class="anon-author">匿名同局同伴</span>
              </div>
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
  padding: 24px 16px;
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

.badge-row {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 6px;
}

.interest-tags,
.tag-cloud {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px;
  margin-top: 4px;
}

.tag-pill {
  padding: 2px 8px;
  border-radius: 999px;
  background: #f2f3f5;
  color: #4b4c52;
  font-size: 11px;
}

.tag-pill.is-custom {
  background: #edf5ff;
  color: #1664d8;
}

.card-self {
  margin: 8px 0 0;
  font-size: 12px;
  color: #969799;
  text-align: center;
}

.recent-card,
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

.anon-hint {
  margin: 4px 0 0;
  font-size: 11px;
  color: #969799;
}

.recent-list {
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.recent-item {
  padding: 10px 12px;
  border-radius: 12px;
  background: #fafafa;
  border: 1px solid #f2f3f5;
  display: flex;
  flex-direction: column;
  gap: 6px;
  cursor: pointer;
}

.recent-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.recent-left-tags {
  display: flex;
  align-items: center;
  gap: 6px;
}

.cat-pill {
  font-size: 11px;
  font-weight: 600;
  background: #fff4ef;
  padding: 1px 7px;
  border-radius: 999px;
  color: #1f1f24;
}

.recent-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.recent-meta {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: #646566;
}

.recent-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.mini-tag {
  padding: 1px 6px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid #ebedf0;
  font-size: 10px;
  color: #646566;
}

.mini-tag.is-custom {
  color: #1664d8;
  border-color: #d6e4ff;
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

.review-left {
  display: flex;
  align-items: center;
  gap: 6px;
}

.anon-author {
  font-size: 11px;
  color: #969799;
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
