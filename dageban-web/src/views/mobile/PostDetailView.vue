<script setup>
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import 'vant/es/image-preview/style'
import { deleteMyPost, getPostDetail } from '@/api/post'
import { joinGathering } from '@/api/gathering'
import { ErrorCode } from '@/api/errorCodes'
import { categoryIcon, formatDateTime, formatTimeRange, gatheringStatusMeta } from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import { resolveAssetUrl } from '@/platform/native'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import ReportModal from '@/components/ReportModal.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const post = ref(null)
const state = ref('loading')
const joining = ref(false)
const deleting = ref(false)
const reportShow = ref(false)

async function load(id = route.params.id) {
  state.value = 'loading'
  try {
    post.value = await getPostDetail(id, { silent: true })
    state.value = 'ok'
  } catch (err) {
    state.value = err.code === ErrorCode.NOT_FOUND ? 'missing' : 'error'
  }
}

function previewImages(index) {
  showImagePreview({
    images: (post.value?.images || []).map((src) => resolveAssetUrl(src)),
    startPosition: index
  })
}

async function onQuickJoin(force = false) {
  const g = post.value?.gathering
  if (!g) return
  joining.value = true
  try {
    await joinGathering(g.id, { force }, { silent: true })
    showSuccessToast('报名成功！已占好空位')
    await load()
  } catch (err) {
    if (err.code === ErrorCode.TIME_CONFLICT && !force) {
      const conflicts = err.data?.conflicts || []
      const lines = conflicts.map((c) => `• ${c.title}（${formatTimeRange(c.startTime, c.endTime)}）`).join('\n')
      joining.value = false
      try {
        await showConfirmDialog({
          title: '报名时间重叠',
          message: `该组局与你已加入的以下组局时间重叠：\n${lines || '已有未结束组局'}\n\n确认仍要同时报名吗？`,
          confirmButtonText: '确认仍要报名',
          cancelButtonText: '取消'
        })
        await onQuickJoin(true)
      } catch {
        // 取消
      }
      return
    }
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '报名失败')
      if (err.code === ErrorCode.INVALID_STATE) await load()
    }
  } finally {
    joining.value = false
  }
}

async function onDelete() {
  try {
    await showConfirmDialog({ title: '删除动态', message: '确定删除这条社区动态吗？删除后不可恢复。' })
  } catch {
    return
  }
  deleting.value = true
  try {
    await deleteMyPost(post.value.id, { silent: true })
    showSuccessToast('动态已删除')
    router.replace({ name: 'posts' })
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '删除失败')
    }
  } finally {
    deleting.value = false
  }
}

watch(() => route.params.id, (id) => id && load(id), { immediate: true })
</script>

<template>
  <div class="post-detail-page">
    <div v-if="state === 'loading'" class="center-pad"><van-loading>加载动态详情…</van-loading></div>
    <van-empty v-else-if="state === 'missing'" image="search" description="动态不存在或已被删除 / 下架" data-testid="post-missing" />
    <van-empty v-else-if="state === 'error'" image="network" description="动态加载失败">
      <van-button round size="small" type="primary" @click="load()">重试</van-button>
    </van-empty>
    <article v-else-if="post" class="detail-card" data-testid="post-detail-card">
      <div class="author-row" @click="router.push({ name: 'user-card', params: { id: post.authorId } })">
        <UserAvatar :src="post.avatar || ''" :name="post.nickname" :size="44" />
        <div>
          <div class="author-name">{{ post.nickname }}</div>
          <div class="author-sub">{{ schoolName(post.schoolCode) }} · {{ formatDateTime(post.createdAt) }}</div>
        </div>
      </div>

      <p class="detail-content">{{ post.content }}</p>

      <div v-if="post.images?.length" class="detail-images">
        <img
          v-for="(img, idx) in post.images"
          :key="img"
          :src="resolveAssetUrl(img)"
          alt="动态图片"
          @click="previewImages(idx)"
        />
      </div>

      <section
        v-if="post.gathering"
        class="attached-gathering"
        data-testid="detail-gathering-card"
        @click="router.push({ name: 'gathering-detail', params: { id: post.gathering.id } })"
      >
        <div class="g-head">
          <span class="cat-pill">{{ categoryIcon(post.gathering.category) }} {{ post.gathering.category }}</span>
          <van-tag :type="gatheringStatusMeta(post.gathering.status).type" round>
            {{ gatheringStatusMeta(post.gathering.status).label }}
          </van-tag>
          <strong class="g-seats">
            {{ post.gathering.remainingSeats > 0 ? `还差 ${post.gathering.remainingSeats} 人` : '已满员' }}（{{ post.gathering.currentPeople }}/{{ post.gathering.maxPeople }}）
          </strong>
        </div>
        <div class="g-title">{{ post.gathering.title }}</div>
        <div class="g-foot">
          <span>🕒 {{ formatTimeRange(post.gathering.startTime, post.gathering.endTime) }}</span>
          <van-button
            v-if="post.gathering.canJoin"
            size="mini"
            round
            type="primary"
            :loading="joining"
            data-testid="detail-quick-join"
            @click.stop="onQuickJoin(false)"
          >
            快捷报名
          </van-button>
          <span v-else class="g-link">查看组局 →</span>
        </div>
      </section>

      <div class="ops-row">
        <van-button
          v-if="post.authorId === auth.profile?.id"
          size="small"
          round
          plain
          type="danger"
          :loading="deleting"
          data-testid="detail-delete-post"
          @click="onDelete"
        >
          删除我的动态
        </van-button>
        <van-button
          v-else-if="!auth.isAdmin"
          size="small"
          round
          plain
          type="warning"
          data-testid="detail-report-post"
          @click="reportShow = true"
        >
          举报该动态
        </van-button>
      </div>
    </article>

    <ReportModal
      v-if="post"
      v-model:show="reportShow"
      :target-type="3"
      :target-id="post.id"
      :target-label="`${post.nickname} 的动态 #${post.id}`"
    />
  </div>
</template>

<style scoped>
.post-detail-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 64px 0;
}

.detail-card {
  padding: 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.author-row {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

.author-name {
  font-size: 15px;
  font-weight: 600;
  color: #1f1f24;
}

.author-sub {
  font-size: 12px;
  color: #969799;
}

.detail-content {
  margin: 0;
  font-size: 15px;
  line-height: 1.7;
  color: #1f1f24;
  white-space: pre-wrap;
  word-break: break-word;
}

.detail-images {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.detail-images img {
  width: 100%;
  border-radius: 10px;
  cursor: pointer;
}

.attached-gathering {
  padding: 12px;
  border-radius: 12px;
  background: #fff8f3;
  border: 1px solid #ffe4d6;
  display: flex;
  flex-direction: column;
  gap: 6px;
  cursor: pointer;
}

.g-head {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.cat-pill {
  font-size: 11px;
  font-weight: 600;
  background: #fff;
  padding: 2px 7px;
  border-radius: 999px;
}

.g-seats {
  margin-left: auto;
  font-size: 12px;
  color: var(--dz-primary);
}

.g-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.g-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: #646566;
}

.g-link {
  color: var(--dz-primary);
  font-weight: 600;
}

.ops-row {
  display: flex;
  justify-content: flex-end;
  padding-top: 8px;
  border-top: 1px solid #f2f3f5;
}
</style>
