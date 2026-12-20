<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showImagePreview, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import 'vant/es/image-preview/style'
import { deleteMyPost, listPosts } from '@/api/post'
import { joinGathering } from '@/api/gathering'
import { ErrorCode } from '@/api/errorCodes'
import { categoryIcon, formatDateTime, formatTimeRange, gatheringStatusMeta } from '@/constants/gatherings'
import { SCHOOLS, schoolName } from '@/constants/schools'
import { resolveAssetUrl } from '@/platform/native'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import ReportModal from '@/components/ReportModal.vue'

const router = useRouter()
const auth = useAuthStore()

const schoolFilter = ref('')
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const joiningId = ref(null)
const deletingId = ref(null)

const reportShow = ref(false)
const reportTarget = ref({ id: null, label: '' })

async function load(targetPage = 1) {
  loading.value = true
  page.value = targetPage
  try {
    const res = await listPosts(
      { schoolCode: schoolFilter.value || undefined, page: page.value, size },
      { silent: true }
    )
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '社区动态加载失败')
    }
  } finally {
    loading.value = false
  }
}

function selectSchool(code) {
  schoolFilter.value = code
  load(1)
}

function previewImages(images, index) {
  showImagePreview({
    images: images.map((src) => resolveAssetUrl(src)),
    startPosition: index
  })
}

async function onQuickJoin(gathering, force = false) {
  if (!gathering) return
  joiningId.value = gathering.id
  try {
    await joinGathering(gathering.id, { force }, { silent: true })
    showSuccessToast('报名成功！已占好空位')
    await load(page.value)
  } catch (err) {
    if (err.code === ErrorCode.TIME_CONFLICT && !force) {
      const conflicts = err.data?.conflicts || []
      const lines = conflicts.map((c) => `• ${c.title}（${formatTimeRange(c.startTime, c.endTime)}）`).join('\n')
      joiningId.value = null
      try {
        await showConfirmDialog({
          title: '报名时间重叠',
          message: `该组局与你已加入的以下组局时间重叠：\n${lines || '已有未结束组局'}\n\n确认仍要同时报名吗？`,
          confirmButtonText: '确认仍要报名',
          cancelButtonText: '取消'
        })
        await onQuickJoin(gathering, true)
      } catch {
        // 用户取消二次确认
      }
      return
    }
    if (err.code === ErrorCode.LEVEL_REQUIRED) {
      showConfirmDialog({ title: '需要 Lv2 学籍核验', message: '该组局需完成 Lv2 学籍核验才可报名，是否前往核验？' })
        .then(() => router.push({ name: 'verify' }))
        .catch(() => {})
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '报名失败')
      if (err.code === ErrorCode.INVALID_STATE) await load(page.value)
    }
  } finally {
    joiningId.value = null
  }
}

async function onDelete(post) {
  try {
    await showConfirmDialog({ title: '删除动态', message: '确定删除这条社区动态吗？删除后不可恢复。' })
  } catch {
    return
  }
  deletingId.value = post.id
  try {
    await deleteMyPost(post.id, { silent: true })
    showSuccessToast('动态已删除')
    await load(page.value)
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '删除失败')
    }
  } finally {
    deletingId.value = null
  }
}

function openReport(post) {
  reportTarget.value = { id: post.id, label: `${post.nickname} 的动态 #${post.id}` }
  reportShow.value = true
}

onMounted(() => load(1))
</script>

<template>
  <div class="posts-page">
    <section class="posts-top">
      <div class="school-row" role="tablist" aria-label="按高校筛选动态">
        <button
          type="button"
          class="filter-chip"
          :class="{ 'is-active': schoolFilter === '' }"
          data-post-school=""
          @click="selectSchool('')"
        >
          三校全部
        </button>
        <button
          v-for="s in SCHOOLS"
          :key="s.code"
          type="button"
          class="filter-chip"
          :class="{ 'is-active': schoolFilter === s.code }"
          :data-post-school="s.code"
          @click="selectSchool(s.code)"
        >
          {{ s.name }}
        </button>
      </div>
      <van-button
        v-if="!auth.isAdmin"
        size="small"
        round
        type="primary"
        class="publish-btn"
        data-testid="go-post-publish"
        @click="router.push({ name: 'post-publish' })"
      >
        + 发动态
      </van-button>
    </section>

    <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载社区动态…</van-loading></div>
    <van-empty v-else-if="records.length === 0" image="search" description="暂时还没有动态，来分享你的搭子日常或晒个局吧">
      <van-button v-if="!auth.isAdmin" round size="small" type="primary" @click="router.push({ name: 'post-publish' })">
        发布第一条动态
      </van-button>
    </van-empty>

    <ul v-else class="post-list" data-testid="post-list">
      <li v-for="post in records" :key="post.id" class="post-card" :data-post-id="post.id">
        <div class="post-head">
          <div class="author-info" @click="router.push({ name: 'user-card', params: { id: post.authorId } })">
            <UserAvatar :src="post.avatar || ''" :name="post.nickname" :size="38" />
            <div>
              <div class="author-name">{{ post.nickname }}</div>
              <div class="author-sub">{{ schoolName(post.schoolCode) }} · {{ formatDateTime(post.createdAt) }}</div>
            </div>
          </div>
          <button
            v-if="post.authorId === auth.profile?.id"
            type="button"
            class="text-op is-danger"
            :disabled="deletingId === post.id"
            :data-delete-post="post.id"
            @click="onDelete(post)"
          >
            删除
          </button>
          <button
            v-else-if="!auth.isAdmin"
            type="button"
            class="text-op"
            :data-report-post="post.id"
            @click="openReport(post)"
          >
            举报
          </button>
        </div>

        <p class="post-content" @click="router.push({ name: 'post-detail', params: { id: post.id } })">{{ post.content }}</p>

        <div v-if="post.images?.length" class="image-grid" :class="`cols-${Math.min(post.images.length, 2)}`">
          <img
            v-for="(img, idx) in post.images"
            :key="img"
            :src="resolveAssetUrl(img)"
            alt="动态图片"
            class="post-img"
            @click="previewImages(post.images, idx)"
          />
        </div>

        <!-- 仅当后端返回可见挂局卡片时渲染 -->
        <section
          v-if="post.gathering"
          class="attached-gathering"
          data-testid="post-gathering-card"
          @click="router.push({ name: 'gathering-detail', params: { id: post.gathering.id } })"
        >
          <div class="g-head">
            <span class="cat-pill">{{ categoryIcon(post.gathering.category) }} {{ post.gathering.category }}</span>
            <van-tag :type="gatheringStatusMeta(post.gathering.status).type" round>
              {{ gatheringStatusMeta(post.gathering.status).label }}
            </van-tag>
            <strong class="g-seats" data-testid="post-gathering-seats">
              {{ post.gathering.remainingSeats > 0 ? `还差 ${post.gathering.remainingSeats} 人` : '已满员' }}（{{ post.gathering.currentPeople }}/{{ post.gathering.maxPeople }}）
            </strong>
          </div>
          <div class="g-title">{{ post.gathering.title }}</div>
          <div class="g-foot">
            <span class="g-time">🕒 {{ formatTimeRange(post.gathering.startTime, post.gathering.endTime) }}</span>
            <van-button
              v-if="post.gathering.canJoin"
              size="mini"
              round
              type="primary"
              :loading="joiningId === post.gathering.id"
              :data-quick-join="post.gathering.id"
              @click.stop="onQuickJoin(post.gathering, false)"
            >
              快捷报名
            </van-button>
            <span v-else class="g-detail-link">查看组局 →</span>
          </div>
        </section>

        <div class="post-foot">
          <router-link :to="{ name: 'post-detail', params: { id: post.id } }" class="detail-link">查看动态详情 →</router-link>
        </div>
      </li>
    </ul>

    <div v-if="total > size" class="pager">
      <van-button size="mini" :disabled="page <= 1 || loading" @click="load(page - 1)">上一页</van-button>
      <span>{{ page }} / {{ Math.ceil(total / size) }}</span>
      <van-button size="mini" :disabled="page * size >= total || loading" @click="load(page + 1)">下一页</van-button>
    </div>

    <ReportModal
      v-model:show="reportShow"
      :target-type="3"
      :target-id="reportTarget.id"
      :target-label="reportTarget.label"
    />
  </div>
</template>

<style scoped>
.posts-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.posts-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.school-row {
  display: flex;
  gap: 6px;
  overflow-x: auto;
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.school-row::-webkit-scrollbar {
  display: none;
}

.filter-chip {
  flex: 0 0 auto;
  padding: 5px 10px;
  border: 1px solid #ebedf0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #323233;
  cursor: pointer;
}

.filter-chip.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
  font-weight: 600;
}

.publish-btn {
  flex-shrink: 0;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 48px 0;
}

.post-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.post-card {
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.post-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.author-info {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

.author-name {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.author-sub {
  font-size: 11px;
  color: #969799;
}

.text-op {
  border: none;
  background: transparent;
  font-size: 12px;
  color: #969799;
  cursor: pointer;
}

.text-op.is-danger {
  color: #ee0a24;
}

.post-content {
  margin: 0;
  font-size: 14px;
  line-height: 1.6;
  color: #1f1f24;
  white-space: pre-wrap;
  word-break: break-word;
  cursor: pointer;
}

.image-grid {
  display: grid;
  gap: 6px;
}

.image-grid.cols-1 {
  grid-template-columns: 1fr;
}

.image-grid.cols-2 {
  grid-template-columns: repeat(2, 1fr);
}

.post-img {
  width: 100%;
  max-height: 180px;
  object-fit: cover;
  border-radius: 10px;
  cursor: pointer;
}

.attached-gathering {
  padding: 10px 12px;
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
  gap: 8px;
  font-size: 12px;
  color: #646566;
}

.g-detail-link {
  color: var(--dz-primary);
  font-weight: 600;
}

.post-foot {
  display: flex;
  justify-content: flex-end;
}

.detail-link {
  font-size: 12px;
  color: #969799;
  text-decoration: none;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  font-size: 12px;
  color: #646566;
}
</style>
