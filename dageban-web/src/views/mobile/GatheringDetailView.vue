<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import {
  cancelGathering,
  getGatheringDetail,
  getPreviewGathering,
  joinGathering,
  quitGathering
} from '@/api/gathering'
import { ErrorCode } from '@/api/errorCodes'
import {
  categoryIcon,
  costTypeLabel,
  formatTimeRange,
  gatheringStatusMeta,
  genderLimitLabel,
  ROOM_STATUS,
  schoolScopeLabel
} from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import { useAuthStore } from '@/stores/auth'
import AvatarSlots from '@/components/AvatarSlots.vue'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'
import AppGuideBanner from '@/components/AppGuideBanner.vue'
import ReviewModal from '@/components/ReviewModal.vue'
import ReportModal from '@/components/ReportModal.vue'
import FriendInviteModal from '@/components/FriendInviteModal.vue'
import { applyFriend } from '@/api/friend'
import { attendanceStatusMeta, isInReviewWindow } from '@/constants/credit'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const gathering = ref(null)
const previewMode = ref(false)
const state = ref('loading')
const errorText = ref('')
const acting = ref(false)
const reviewedIds = ref(new Set())
const appliedFriendIds = ref(new Set())
const reviewModalShow = ref(false)
const reviewTarget = ref(null)
const reportModalShow = ref(false)
const reportConfig = ref({ targetType: 2, targetId: null, targetLabel: '', appealHint: false })
const inviteModalShow = ref(false)

const statusMeta = computed(() => (gathering.value ? gatheringStatusMeta(gathering.value.status) : null))
const remainingPeople = computed(() => {
  if (!gathering.value) return 0
  return gathering.value.remainingPeople ?? Math.max(0, gathering.value.maxPeople - gathering.value.currentPeople)
})
const isInitiator = computed(() => Boolean(gathering.value && auth.profile && gathering.value.initiatorId === auth.profile.id))
const isJoined = computed(() =>
  Boolean(gathering.value && auth.profile && (gathering.value.members || []).some((m) => m.userId === auth.profile.id))
)
const myMember = computed(() =>
  (gathering.value?.members || []).find((m) => m.userId === auth.profile?.id) || null
)
const initiatorMember = computed(() =>
  (gathering.value?.members || []).find((m) => m.role === 1) || null
)
const canReviewPeers = computed(() => Boolean(isJoined.value && isInReviewWindow(gathering.value)))
const canReportMembers = computed(() => Boolean(isJoined.value && gathering.value && [3, 4].includes(gathering.value.status)))
const canApplyFriend = computed(() => Boolean(isJoined.value && !auth.isAdmin && gathering.value?.status === 4))
const canInviteFriends = computed(() => {
  if (!isInitiator.value || !gathering.value || auth.isAdmin) return false
  return (
    gathering.value.status === 1 &&
    remainingPeople.value > 0 &&
    new Date(gathering.value.startTime).getTime() > Date.now()
  )
})
const canEnterChat = computed(() => {
  if (previewMode.value || !gathering.value || auth.isAdmin) return false
  if (isJoined.value) return true
  return gathering.value.roomStatus === 1 && gathering.value.status === 1
})
const isPastFreeCancel = computed(() => {
  if (!gathering.value?.startTime) return false
  const startMs = new Date(gathering.value.startTime).getTime()
  const deadlineMs = startMs - (gathering.value.freeCancelMinutes ?? 120) * 60 * 1000
  return Date.now() > deadlineMs
})

async function load(id = route.params.id) {
  state.value = 'loading'
  errorText.value = ''
  previewMode.value = !auth.isLoggedIn
  try {
    gathering.value = previewMode.value
      ? await getPreviewGathering(id, { silent: true })
      : await getGatheringDetail(id, { silent: true })
    state.value = 'ok'
  } catch (err) {
    if (err.code === ErrorCode.NOT_FOUND) {
      state.value = 'missing'
    } else if (err.code === ErrorCode.FORBIDDEN) {
      state.value = 'forbidden'
      errorText.value = '该组局仅限发起人所属高校同学查看'
    } else {
      state.value = 'error'
      errorText.value = err?.message || '组局详情加载失败'
    }
  }
}

async function onShareLink() {
  const url = `${window.location.origin}/gatherings/${gathering.value.id}`
  const shareText = `【搭个伴】${gathering.value.title}（还差 ${remainingPeople.value} 人）${url}`
  try {
    if (navigator.share) {
      await navigator.share({ title: gathering.value.title, text: shareText, url })
      return
    }
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(url)
      showSuccessToast('分享链接已复制，可发到微信/QQ 群')
      return
    }
  } catch {
    // 取消分享或剪贴板不可用
  }
  showToast(url)
}

async function onJoin(force = false) {
  if (!gathering.value) return
  acting.value = true
  try {
    gathering.value = await joinGathering(gathering.value.id, { force }, { silent: true })
    showSuccessToast('报名成功！已占好空位')
  } catch (err) {
    if (err.code === ErrorCode.TIME_CONFLICT && !force) {
      const conflicts = err.data?.conflicts || []
      const lines = conflicts.map((c) => `• ${c.title}（${formatTimeRange(c.startTime, c.endTime)}）`).join('\n')
      acting.value = false
      try {
        await showConfirmDialog({
          title: '报名时间重叠',
          message: `该组局与你已加入的以下组局时间重叠：\n${lines || '已有未结束组局'}\n\n确认仍要同时报名吗？`,
          confirmButtonText: '确认仍要报名',
          cancelButtonText: '取消'
        })
        await onJoin(true)
      } catch {
        // 用户取消二次确认
      }
      return
    }
    if (err.code === ErrorCode.LEVEL_REQUIRED) {
      showConfirmDialog({ title: '需要 Lv2 学籍核验', message: '该限性别组局需先完成 Lv2 学籍核验，是否立即前往核验？' })
        .then(() => router.push({ name: 'verify' }))
        .catch(() => {})
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
      if (err.code === ErrorCode.INVALID_STATE) {
        load()
      }
    }
  } finally {
    acting.value = false
  }
}

async function onQuit() {
  if (!gathering.value) return
  const msg = isPastFreeCancel.value
    ? '已超过无责退出时限，现在退出将扣除 5 信用分，确认退出吗？'
    : '当前在无责退出时限内，退出不扣信用分，确认退出吗？'
  try {
    await showConfirmDialog({ title: '退出组局', message: msg })
  } catch {
    return
  }
  acting.value = true
  try {
    gathering.value = await quitGathering(gathering.value.id, { silent: true })
    showSuccessToast('已退出组局')
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
    }
  } finally {
    acting.value = false
  }
}

async function onCancel() {
  if (!gathering.value) return
  const others = Math.max(0, (gathering.value.currentPeople || 1) - 1)
  let msg = '确定要取消本次组局吗？'
  if (others === 0) {
    msg = '当前局内仅有你一人（N=0），取消不扣信用分，确定取消吗？'
  } else if (isPastFreeCancel.value) {
    const penalty = Math.min(20, 5 + 3 * others)
    msg = `已过无责取消线且已有 ${others} 位同学报名，取消将按规则扣除 ${penalty} 信用分并通知所有成员，确定取消吗？`
  } else {
    msg = `当前在无责取消线内，取消将通知已报名的 ${others} 位同学，确定取消吗？`
  }
  try {
    await showConfirmDialog({ title: '取消组局', message: msg })
  } catch {
    return
  }
  acting.value = true
  try {
    gathering.value = await cancelGathering(gathering.value.id, { silent: true })
    showSuccessToast('组局已取消')
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
    }
  } finally {
    acting.value = false
  }
}

function openMemberCard(userId) {
  router.push({ name: 'user-card', params: { id: userId } })
}

function openChat() {
  router.push({ name: 'gathering-chat', params: { id: gathering.value.id } })
}

function openAttendance() {
  router.push({ name: 'gathering-attendance', params: { id: gathering.value.id } })
}

function openReviewFor(member) {
  reviewTarget.value = member
  reviewModalShow.value = true
}

function onReviewed(userId) {
  reviewedIds.value = new Set([...reviewedIds.value, userId])
}

function openReportFor(member, { appealHint = false } = {}) {
  reportConfig.value = {
    targetType: member.role === 1 ? 2 : 1,
    targetId: member.userId,
    targetLabel: `${member.nickname}（${member.role === 1 ? '发起人' : '成员'}）`,
    appealHint
  }
  reportModalShow.value = true
}

async function onApplyFriend(member) {
  if (!gathering.value) return
  try {
    await applyFriend({ friendId: member.userId, sourceGatheringId: gathering.value.id }, { silent: true })
    appliedFriendIds.value = new Set([...appliedFriendIds.value, member.userId])
    showSuccessToast(`已向 ${member.nickname} 发送好友申请`)
  } catch (err) {
    if (err.code === ErrorCode.LEVEL_REQUIRED) {
      showConfirmDialog({ title: '需要 Lv2 学籍核验', message: '主动发起搭子好友申请需先完成 Lv2 学籍核验，是否前往核验？' })
        .then(() => router.push({ name: 'verify' }))
        .catch(() => {})
    } else if (err.code === ErrorCode.DUPLICATE) {
      appliedFriendIds.value = new Set([...appliedFriendIds.value, member.userId])
      showToast('你们已是好友或已有待处理的好友申请')
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '好友申请发送失败')
    }
  }
}

watch(
  () => [route.params.id, auth.isLoggedIn],
  ([id]) => id && load(id),
  { immediate: true }
)
</script>

<template>
  <div class="detail-page">
    <AppGuideBanner v-if="previewMode" force-show />

    <div v-if="state === 'loading'" class="center-pad"><van-loading>加载组局详情…</van-loading></div>
    <van-empty v-else-if="state === 'missing'" image="search" description="组局不存在或仅限本校浏览" />
    <van-empty v-else-if="state === 'forbidden'" image="error" :description="errorText" />
    <van-empty v-else-if="state === 'error'" image="network" :description="errorText">
      <van-button round size="small" type="primary" @click="load()">重试</van-button>
    </van-empty>

    <!-- H5 分享匿名简卡落地页（?preview=true，仅 8 个公开字段） -->
    <template v-else-if="gathering && previewMode">
      <section class="card" data-testid="share-preview-card">
        <div class="head-tags">
          <span class="cat-pill">{{ categoryIcon(gathering.category) }} {{ gathering.category }}</span>
          <van-tag :type="statusMeta.type" round data-testid="detail-status">{{ statusMeta.label }}</van-tag>
          <van-tag type="primary" plain round>分享预览</van-tag>
        </div>
        <h2 class="title" data-testid="detail-title">{{ gathering.title }}</h2>
        <dl class="info-list">
          <dt>活动时间</dt>
          <dd>{{ formatTimeRange(gathering.startTime, gathering.endTime) }}</dd>
          <dt>实时空位</dt>
          <dd data-testid="share-vacancies">
            {{ remainingPeople > 0 ? `还差 ${remainingPeople} 人` : '已满员' }}（当前 {{ gathering.currentPeople }}/{{ gathering.maxPeople }} 人）
          </dd>
        </dl>
        <p class="preview-privacy">为保护岳麓山大学城三校同学隐私，集合地点、成员名片与临时聊天室仅对已登录在校学生可见。</p>
      </section>

      <section class="action-bar share-actions" data-testid="share-login-cta">
        <van-button
          round
          block
          type="primary"
          data-testid="share-go-login"
          :to="{ name: 'login', query: { redirect: route.fullPath } }"
        >
          登录校园邮箱，查看详情并报名
        </van-button>
        <van-button
          round
          block
          plain
          type="primary"
          data-testid="share-go-register"
          :to="{ name: 'register', query: { redirect: route.fullPath } }"
        >
          还没有账号？三校邮箱注册
        </van-button>
      </section>
    </template>

    <!-- 已登录完整组局详情 -->
    <template v-else-if="gathering">
      <section class="card">
        <div class="head-row">
          <div class="head-tags">
            <span class="cat-pill">{{ categoryIcon(gathering.category) }} {{ gathering.category }}</span>
            <van-tag :type="statusMeta.type" round data-testid="detail-status">{{ statusMeta.label }}</van-tag>
            <van-tag v-if="gathering.genderLimit !== 0" type="warning" plain round>{{ genderLimitLabel(gathering.genderLimit) }}</van-tag>
            <van-tag plain round>{{ schoolScopeLabel(gathering.schoolScope) }}</van-tag>
          </div>
          <button type="button" class="share-btn" data-testid="share-btn" @click="onShareLink">分享</button>
        </div>
        <h2 class="title" data-testid="detail-title">{{ gathering.title }}</h2>
        <p v-if="gathering.description" class="desc">{{ gathering.description }}</p>

        <dl class="info-list">
          <dt>活动时间</dt>
          <dd>{{ formatTimeRange(gathering.startTime, gathering.endTime) }}</dd>
          <dt>集合地点</dt>
          <dd>
            <div>{{ gathering.locationName }}</div>
            <div v-if="gathering.address" class="sub-info">{{ gathering.address }}</div>
          </dd>
          <dt>费用方式</dt>
          <dd>
            {{ costTypeLabel(gathering.costType) }}
            <span v-if="gathering.budgetPerPerson != null && Number(gathering.budgetPerPerson) > 0">
              （人均参考 ¥{{ gathering.budgetPerPerson }}）
            </span>
          </dd>
          <dt>人数规模</dt>
          <dd>{{ gathering.minPeople }}～{{ gathering.maxPeople }} 人（当前 {{ gathering.currentPeople }} 人，剩余 {{ remainingPeople }} 空位）</dd>
          <dt>时间窗</dt>
          <dd>开场前 {{ gathering.freeCancelMinutes }} 分钟无责退出 · 开场后 {{ gathering.attendanceWindowMinutes }} 分钟出勤确认</dd>
          <dt>聊天室</dt>
          <dd>{{ ROOM_STATUS[gathering.roomStatus] || '已初始化' }}</dd>
        </dl>
      </section>

      <section class="card">
        <div class="section-title">已入局成员</div>
        <AvatarSlots
          :members="gathering.members || []"
          :max-people="gathering.maxPeople"
          :current-people="gathering.currentPeople"
          :size="40"
          clickable
          @select-member="openMemberCard"
        />
        <ul class="member-list">
          <li v-for="m in gathering.members || []" :key="m.userId" class="member-row" @click="openMemberCard(m.userId)">
            <UserAvatar :src="m.avatar || ''" :name="m.nickname" :size="36" />
            <div class="member-info">
              <div class="member-name">
                <strong>{{ m.nickname }}</strong>
                <van-tag v-if="m.role === 1" type="primary" plain round>发起人</van-tag>
                <van-tag
                  v-if="attendanceStatusMeta(m.attendanceStatus)"
                  :type="attendanceStatusMeta(m.attendanceStatus).type"
                  round
                  data-testid="member-attendance-tag"
                >
                  {{ attendanceStatusMeta(m.attendanceStatus).label }}
                </van-tag>
              </div>
              <div class="member-sub">{{ schoolName(m.schoolCode) }}</div>
            </div>
            <div class="member-right">
              <VerifyBadge :verify-level="m.verifyLevel" :school-code="m.schoolCode" :gender="m.gender" />
              <div v-if="m.userId !== auth.profile?.id && (canReviewPeers || canReportMembers || canApplyFriend)" class="member-ops" @click.stop>
                <button
                  v-if="canApplyFriend"
                  type="button"
                  class="op-btn is-friend"
                  :disabled="appliedFriendIds.has(m.userId)"
                  :data-add-friend="m.userId"
                  @click="onApplyFriend(m)"
                >
                  {{ appliedFriendIds.has(m.userId) ? '已申请' : '加搭子' }}
                </button>
                <button
                  v-if="canReviewPeers"
                  type="button"
                  class="op-btn is-review"
                  :disabled="reviewedIds.has(m.userId)"
                  :data-review-member="m.userId"
                  @click="openReviewFor(m)"
                >
                  {{ reviewedIds.has(m.userId) ? '已评价' : '评价' }}
                </button>
                <button
                  v-if="canReportMembers"
                  type="button"
                  class="op-btn is-report"
                  :data-report-member="m.userId"
                  @click="openReportFor(m)"
                >
                  举报
                </button>
              </div>
            </div>
          </li>
        </ul>
      </section>

      <section v-if="myMember?.attendanceStatus === 2 && initiatorMember" class="appeal-banner" data-testid="wrong-noshow-banner">
        <p>你已被标记为「爽约」（-10 分）。如你实际已到场被误标，可提交申诉由管理员调阅聊天记录裁决退分。</p>
        <van-button
          size="small"
          round
          type="danger"
          plain
          data-testid="btn-appeal-noshow"
          @click="openReportFor(initiatorMember, { appealHint: true })"
        >
          申诉被误标爽约
        </van-button>
      </section>

      <section class="action-bar" data-testid="detail-actions">
        <van-button
          v-if="canInviteFriends"
          round
          block
          plain
          type="success"
          data-testid="btn-invite-friends"
          @click="inviteModalShow = true"
        >
          一键定向邀约搭子好友
        </van-button>
        <van-button
          v-if="isInitiator && gathering.status === 3"
          round
          block
          type="success"
          data-testid="btn-attendance"
          @click="openAttendance"
        >
          现场出勤点名（三段式时间窗）
        </van-button>
        <van-button
          v-if="canEnterChat"
          round
          block
          plain
          type="primary"
          class="chat-entry-btn"
          data-testid="btn-enter-chat"
          @click="openChat"
        >
          {{ isJoined ? '进入组局聊天室' : '进群咨询（招募期开放）' }}
        </van-button>
        <div v-else-if="!auth.isAdmin" class="chat-locked-tip">
          聊天室当前为「{{ ROOM_STATUS[gathering.roomStatus] || '仅成员可见' }}」，非成员暂不可进入
        </div>

        <template v-if="isInitiator">
          <van-button
            v-if="gathering.status === 1 || gathering.status === 2"
            round
            block
            type="danger"
            plain
            :loading="acting"
            data-testid="btn-cancel"
            @click="onCancel"
          >
            取消组局
          </van-button>
          <div v-else class="status-note">当前状态为「{{ statusMeta.label }}」，不可取消</div>
        </template>

        <template v-else-if="isJoined">
          <van-button
            v-if="gathering.status === 1 || gathering.status === 2"
            round
            block
            type="warning"
            plain
            :loading="acting"
            data-testid="btn-quit"
            @click="onQuit"
          >
            退出组局
          </van-button>
          <div v-else class="status-note">已入局 · 当前状态为「{{ statusMeta.label }}」</div>
        </template>

        <template v-else>
          <van-button
            v-if="gathering.status === 1"
            round
            block
            type="primary"
            :loading="acting"
            data-testid="btn-join"
            @click="onJoin(false)"
          >
            立即报名占位（还差 {{ remainingPeople }} 人）
          </van-button>
          <div v-else class="status-note">
            {{ gathering.status === 2 ? '该组局已满员' : `该组局当前为「${statusMeta.label}」，暂不可报名` }}
          </div>
        </template>
      </section>
    </template>

    <ReviewModal
      v-if="gathering"
      v-model:show="reviewModalShow"
      :gathering-id="gathering.id"
      :target-member="reviewTarget"
      @submitted="onReviewed"
    />
    <ReportModal
      v-if="gathering"
      v-model:show="reportModalShow"
      :target-type="reportConfig.targetType"
      :target-id="reportConfig.targetId"
      :target-label="reportConfig.targetLabel"
      :gathering-id="gathering.id"
      :appeal-hint="reportConfig.appealHint"
    />
    <FriendInviteModal
      v-if="gathering"
      v-model:show="inviteModalShow"
      :gathering-id="gathering.id"
      :joined-user-ids="(gathering.members || []).map((m) => m.userId)"
      @refresh-gathering="load()"
    />
  </div>
</template>

<style scoped>
.detail-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-bottom: 16px;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 64px 0;
}

.card {
  padding: 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
}

.head-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}

.head-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.share-btn {
  padding: 3px 10px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
  flex-shrink: 0;
}

.cat-pill {
  font-size: 12px;
  font-weight: 600;
  background: #fff4ef;
  padding: 2px 8px;
  border-radius: 999px;
}

.title {
  margin: 10px 0 6px;
  font-size: 18px;
  color: #1f1f24;
}

.desc {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.6;
  color: #4b4c52;
  white-space: pre-wrap;
}

.preview-privacy {
  margin: 12px 0 0;
  padding: 10px;
  border-radius: 10px;
  background: #f7f8fa;
  font-size: 12px;
  line-height: 1.6;
  color: #646566;
}

.info-list {
  display: grid;
  grid-template-columns: 72px 1fr;
  row-gap: 8px;
  column-gap: 8px;
  margin: 12px 0 0;
  padding-top: 12px;
  border-top: 1px solid #f2f3f5;
  font-size: 13px;
}

.info-list dt {
  color: #969799;
}

.info-list dd {
  margin: 0;
  color: #323233;
  word-break: break-word;
}

.sub-info {
  margin-top: 2px;
  font-size: 12px;
  color: #969799;
}

.section-title {
  margin-bottom: 10px;
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.member-list {
  list-style: none;
  margin: 12px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.member-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-top: 10px;
  border-top: 1px solid #f2f3f5;
  cursor: pointer;
}

.member-info {
  flex: 1;
  min-width: 0;
}

.member-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: #1f1f24;
}

.member-sub {
  font-size: 12px;
  color: #969799;
}

.member-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
}

.member-ops {
  display: flex;
  gap: 6px;
}

.op-btn {
  padding: 2px 8px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 11px;
  cursor: pointer;
}

.op-btn.is-friend {
  border-color: #07c160;
  color: #07c160;
}

.op-btn.is-review {
  border-color: var(--dz-primary);
  color: var(--dz-primary);
}

.op-btn.is-report {
  border-color: #ee0a24;
  color: #ee0a24;
}

.op-btn:disabled {
  opacity: 0.5;
  cursor: default;
}

.appeal-banner {
  padding: 12px 14px;
  border-radius: 14px;
  background: #fff1f0;
  border: 1px solid #ffccc7;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  font-size: 12px;
  color: #cf1322;
}

.appeal-banner p {
  margin: 0;
  line-height: 1.5;
}

.action-bar {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 4px 0;
}

.chat-locked-tip {
  font-size: 12px;
  color: #969799;
  text-align: center;
}

.status-note {
  padding: 12px;
  border-radius: 12px;
  background: #f2f3f5;
  color: #646566;
  font-size: 13px;
  text-align: center;
}
</style>
