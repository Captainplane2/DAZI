<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { getGatheringDetail, submitAttendance } from '@/api/gathering'
import { ErrorCode } from '@/api/errorCodes'
import { attendanceStatusMeta, computeAttendancePhase, formatCountdown } from '@/constants/credit'
import { formatDateTime, formatTimeRange } from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const gathering = ref(null)
const loading = ref(true)
const submittingId = ref(null)
const nowMs = ref(Date.now())
let ticker = null

const isInitiator = computed(() => Boolean(gathering.value && auth.profile && gathering.value.initiatorId === auth.profile.id))
const phaseInfo = computed(() => computeAttendancePhase(gathering.value, nowMs.value))
const participants = computed(() => (gathering.value?.members || []).filter((m) => m.role === 2))
const pendingParticipants = computed(() => participants.value.filter((m) => m.attendanceStatus === 0))

async function load() {
  loading.value = true
  try {
    gathering.value = await getGatheringDetail(route.params.id, { silent: true })
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err?.message || '组局信息加载失败')
    }
  } finally {
    loading.value = false
  }
}

async function markMember(member, status) {
  if (!gathering.value || !isInitiator.value) return
  if (status === 2) {
    if (!phaseInfo.value.canMarkNoShow) {
      showToast('开场 0～15 分钟缓冲期内锁定爽约标记，避免误伤轻微迟到同学')
      return
    }
    try {
      await showConfirmDialog({
        title: '确认标记爽约',
        message: `确认将「${member.nickname}」标记为爽约吗？\n提交后将扣除对方 10 信用分并锁定状态，不可重复修改。`,
        confirmButtonText: '确认爽约',
        cancelButtonText: '取消'
      })
    } catch {
      return
    }
  }
  submittingId.value = member.userId
  try {
    gathering.value = await submitAttendance(
      gathering.value.id,
      [{ userId: member.userId, attendanceStatus: status }],
      { silent: true }
    )
    showSuccessToast(status === 1 ? `已标记「${member.nickname}」到场` : `已标记「${member.nickname}」爽约`)
  } catch (err) {
    if (err.code === ErrorCode.INVALID_STATE || err.code === ErrorCode.TIME_WINDOW) {
      showToast(err.message)
      // 状态冲突或跨窗时刷新最新详情，不重放写操作
      await load()
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
    }
  } finally {
    submittingId.value = null
  }
}

async function markAllPresent() {
  if (!gathering.value || !phaseInfo.value.canMarkPresent || pendingParticipants.value.length === 0) return
  submittingId.value = 'ALL'
  try {
    const items = pendingParticipants.value.map((m) => ({ userId: m.userId, attendanceStatus: 1 }))
    gathering.value = await submitAttendance(gathering.value.id, items, { silent: true })
    showSuccessToast(`已批量确认 ${items.length} 位成员到场`)
  } catch (err) {
    if (err.code === ErrorCode.INVALID_STATE || err.code === ErrorCode.TIME_WINDOW) {
      showToast(err.message)
      await load()
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
    }
  } finally {
    submittingId.value = null
  }
}

onMounted(() => {
  load()
  ticker = setInterval(() => {
    nowMs.value = Date.now()
  }, 1000)
})

onBeforeUnmount(() => {
  if (ticker) clearInterval(ticker)
})
</script>

<template>
  <div class="attendance-page" data-testid="attendance-page">
    <div v-if="loading" class="center-pad"><van-loading>加载点名名单…</van-loading></div>
    <van-empty v-else-if="!gathering" description="未找到该组局" />
    <van-empty v-else-if="!isInitiator" image="error" description="仅组局发起人可进行现场出勤点名">
      <van-button round size="small" type="primary" @click="router.replace({ name: 'gathering-detail', params: { id: gathering.id } })">
        返回组局详情
      </van-button>
    </van-empty>

    <template v-else>
      <section class="summary-card">
        <h3>{{ gathering.title }}</h3>
        <p class="time-line">{{ formatTimeRange(gathering.startTime, gathering.endTime) }}</p>
        <div class="phase-banner" :class="`is-${phaseInfo.phase}`" data-testid="attendance-phase">
          <template v-if="phaseInfo.phase === 'buffer'">
            <strong>集合缓冲期（0～15 分钟）</strong>
            <span>当前仅可标记「已到场」；「爽约」按钮将于 {{ formatCountdown(phaseInfo.unlockNoShowMs) }} 后解锁，防止误伤轻微迟到同学。</span>
          </template>
          <template v-else-if="phaseInfo.phase === 'window'">
            <strong>出勤录入窗口开放中</strong>
            <span>剩余 {{ formatCountdown(phaseInfo.remainingMs) }} 截止；超时未标记成员将由系统自动归档为「已到场」。</span>
          </template>
          <template v-else-if="phaseInfo.phase === 'before'">
            <strong>尚未到达开场时间</strong>
            <span>距开场还有 {{ formatCountdown(phaseInfo.remainingMs) }}，开场后自动开启点名。</span>
          </template>
          <template v-else>
            <strong>出勤录入窗口已关闭</strong>
            <span>当前不可再提交出勤记录，未确认成员由系统自动归档为「已到场」。</span>
          </template>
        </div>
      </section>

      <section class="list-card">
        <div class="list-head">
          <strong>成员出勤名单（{{ participants.length }} 人）</strong>
          <div class="head-actions">
            <button
              v-if="phaseInfo.canMarkPresent && pendingParticipants.length > 0"
              type="button"
              class="mini-btn is-ok"
              :disabled="submittingId !== null"
              data-testid="mark-all-present"
              @click="markAllPresent"
            >
              全部已到场
            </button>
            <button type="button" class="mini-btn" @click="load">刷新</button>
          </div>
        </div>

        <van-empty v-if="participants.length === 0" description="暂无其他成员需要点名" />
        <ul v-else class="member-list">
          <li v-for="m in participants" :key="m.userId" class="member-row" :data-member-id="m.userId">
            <div class="member-top">
              <UserAvatar :src="m.avatar || ''" :name="m.nickname" :size="38" />
              <div class="member-info">
                <strong>{{ m.nickname }}</strong>
                <span>{{ schoolName(m.schoolCode) }}</span>
              </div>
              <van-tag v-if="attendanceStatusMeta(m.attendanceStatus)" :type="attendanceStatusMeta(m.attendanceStatus).type" round>
                {{ attendanceStatusMeta(m.attendanceStatus).label }}
              </van-tag>
            </div>

            <div v-if="m.attendanceStatus === 0" class="member-actions">
              <van-button
                size="small"
                round
                type="success"
                plain
                :disabled="!phaseInfo.canMarkPresent || submittingId !== null"
                :loading="submittingId === m.userId"
                :data-mark-present="m.userId"
                @click="markMember(m, 1)"
              >
                标记已到场
              </van-button>
              <van-button
                size="small"
                round
                type="danger"
                plain
                :disabled="!phaseInfo.canMarkNoShow || submittingId !== null"
                :loading="submittingId === m.userId"
                :data-mark-noshow="m.userId"
                @click="markMember(m, 2)"
              >
                {{ phaseInfo.phase === 'buffer' ? '爽约（缓冲期锁定）' : '标记爽约 (-10分)' }}
              </van-button>
            </div>
            <div v-else-if="m.attendanceAt" class="locked-time">
              已锁定 · {{ formatDateTime(m.attendanceAt) }}
            </div>
          </li>
        </ul>
      </section>
    </template>
  </div>
</template>

<style scoped>
.attendance-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 64px 0;
}

.summary-card,
.list-card {
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
}

.summary-card h3 {
  margin: 0 0 4px;
  font-size: 16px;
  color: #1f1f24;
}

.time-line {
  margin: 0 0 10px;
  font-size: 12px;
  color: #969799;
}

.phase-banner {
  padding: 10px 12px;
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  line-height: 1.5;
}

.phase-banner.is-buffer {
  background: #fff7e6;
  color: #ad6800;
}

.phase-banner.is-window {
  background: #f0fff4;
  color: #078344;
}

.phase-banner.is-before,
.phase-banner.is-closed {
  background: #f2f3f5;
  color: #646566;
}

.list-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 14px;
  color: #1f1f24;
}

.head-actions {
  display: flex;
  gap: 6px;
}

.mini-btn {
  padding: 3px 10px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.mini-btn.is-ok {
  border-color: #07c160;
  color: #07c160;
}

.member-list {
  list-style: none;
  margin: 12px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.member-row {
  padding-top: 12px;
  border-top: 1px solid #f2f3f5;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.member-top {
  display: flex;
  align-items: center;
  gap: 10px;
}

.member-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 14px;
  color: #1f1f24;
}

.member-info span {
  font-size: 12px;
  color: #969799;
}

.member-actions {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.locked-time {
  font-size: 12px;
  color: #969799;
}
</style>
