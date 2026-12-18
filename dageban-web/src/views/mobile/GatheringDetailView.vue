<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { cancelGathering, getGatheringDetail, joinGathering, quitGathering } from '@/api/gathering'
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

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const gathering = ref(null)
const state = ref('loading')
const errorText = ref('')
const acting = ref(false)

const statusMeta = computed(() => (gathering.value ? gatheringStatusMeta(gathering.value.status) : null))
const isInitiator = computed(() => Boolean(gathering.value && auth.profile && gathering.value.initiatorId === auth.profile.id))
const isJoined = computed(() =>
  Boolean(gathering.value && auth.profile && (gathering.value.members || []).some((m) => m.userId === auth.profile.id))
)
const isPastFreeCancel = computed(() => {
  if (!gathering.value?.startTime) return false
  const startMs = new Date(gathering.value.startTime).getTime()
  const deadlineMs = startMs - (gathering.value.freeCancelMinutes ?? 120) * 60 * 1000
  return Date.now() > deadlineMs
})

async function load(id = route.params.id) {
  state.value = 'loading'
  errorText.value = ''
  try {
    gathering.value = await getGatheringDetail(id, { silent: true })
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

watch(() => route.params.id, (id) => id && load(id), { immediate: true })
</script>

<template>
  <div class="detail-page">
    <div v-if="state === 'loading'" class="center-pad"><van-loading>加载组局详情…</van-loading></div>
    <van-empty v-else-if="state === 'missing'" image="search" description="组局不存在" />
    <van-empty v-else-if="state === 'forbidden'" image="error" :description="errorText" />
    <van-empty v-else-if="state === 'error'" image="network" :description="errorText">
      <van-button round size="small" type="primary" @click="load()">重试</van-button>
    </van-empty>

    <template v-else-if="gathering">
      <section class="card">
        <div class="head-tags">
          <span class="cat-pill">{{ categoryIcon(gathering.category) }} {{ gathering.category }}</span>
          <van-tag :type="statusMeta.type" round data-testid="detail-status">{{ statusMeta.label }}</van-tag>
          <van-tag v-if="gathering.genderLimit !== 0" type="warning" plain round>{{ genderLimitLabel(gathering.genderLimit) }}</van-tag>
          <van-tag plain round>{{ schoolScopeLabel(gathering.schoolScope) }}</van-tag>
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
          <dd>{{ gathering.minPeople }}～{{ gathering.maxPeople }} 人（当前 {{ gathering.currentPeople }} 人，剩余 {{ gathering.remainingPeople }} 空位）</dd>
          <dt>时间窗</dt>
          <dd>开场前 {{ gathering.freeCancelMinutes }} 分钟无责退出 · 开场后 {{ gathering.attendanceWindowMinutes }} 分钟出勤确认</dd>
          <dt>聊天室</dt>
          <dd>{{ ROOM_STATUS[gathering.roomStatus] || '已初始化' }}（实时群聊将在 #7 接入）</dd>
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
              </div>
              <div class="member-sub">{{ schoolName(m.schoolCode) }}</div>
            </div>
            <VerifyBadge :verify-level="m.verifyLevel" :school-code="m.schoolCode" :gender="m.gender" />
          </li>
        </ul>
      </section>

      <section class="action-bar" data-testid="detail-actions">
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
            立即报名占位（还差 {{ gathering.remainingPeople }} 人）
          </van-button>
          <div v-else class="status-note">
            {{ gathering.status === 2 ? '该组局已满员' : `该组局当前为「${statusMeta.label}」，暂不可报名` }}
          </div>
        </template>
      </section>
    </template>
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

.head-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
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

.action-bar {
  padding: 4px 0;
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
