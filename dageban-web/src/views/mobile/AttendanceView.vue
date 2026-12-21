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
      showToast('开场前签到期仅支持标记「已到场」，开场后才可标记爽约')
      return
    }
    try {
      await showConfirmDialog({
        title: '确认标记爽约',
        message: `确认将「${member.nickname}」标记为爽约吗？\n出勤窗关闭前随时可修改为已到场；信誉扣减将统一延后至活动结束满 24 小时清算。`,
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
    showSuccessToast(status === 1 ? `已更新「${member.nickname}」为已到场` : `已更新「${member.nickname}」为爽约（窗内可修改）`)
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
        <p class="time-line">
          {{ formatTimeRange(gathering.startTime, gathering.endTime) }} · 对称出勤窗：开场前后各 {{ gathering.attendanceWindowMinutes }} 分钟
        </p>
        <div class="phase-banner" :class="`is-${phaseInfo.phase}`" data-testid="attendance-phase">
          <template v-if="phaseInfo.phase === 'pre_start'">
            <strong>开场前签到期（提前 {{ gathering.attendanceWindowMinutes }} 分钟开放）</strong>
            <span>当前仅可标记「已到场」；「爽约」按钮将于开场时（{{ formatCountdown(phaseInfo.unlockNoShowMs) }}后）解锁。</span>
          </template>
          <template v-else-if="phaseInfo.phase === 'waiting_min'">
            <strong>尚未达到最低成局人数</strong>
            <span>当前人数未满 {{ gathering.minPeople }} 人，达标后即可提前签到。</span>
          </template>
          <template v-else-if="phaseInfo.phase === 'window'">
            <strong>出勤录入窗口开放中（可反复修改）</strong>
            <span>剩余 {{ formatCountdown(phaseInfo.remainingMs) }} 截止；窗内提交不即时扣信誉分，迟到同学到达后可随时改回「已到场」，统一于完局 24h 清算。</span>
          </template>
          <template v-else-if="phaseInfo.phase === 'before'">
            <strong>尚未到达提前签到窗口</strong>
            <span>距开场前 {{ gathering.attendanceWindowMinutes }} 分钟签到开放还有 {{ formatCountdown(phaseInfo.remainingMs) }}。</span>
          </template>
          <template v-else>
            <strong>出勤录入窗口已关闭</strong>
            <span>未标记成员已自动归档为「已到场」，信誉变动将于活动结束满 24 小时后统一清算。</span>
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

            <div v-if="phaseInfo.canMarkPresent" class="member-actions">
              <van-button
                size="small"
                round
                type="success"
                :plain="m.attendanceStatus !== 1"
                :disabled="!phaseInfo.canMarkPresent || submittingId !== null"
                :loading="submittingId === m.userId"
                :data-mark-present="m.userId"
                @click="markMember(m, 1)"
              >
                {{ m.attendanceStatus === 1 ? '已标到场' : '标记已到场' }}
              </van-button>
              <van-button
                size="small"
                round
                type="danger"
                :plain="m.attendanceStatus !== 2"
                :disabled="!phaseInfo.canMarkNoShow || submittingId !== null"
                :loading="submittingId === m.userId"
                :data-mark-noshow="m.userId"
                @click="markMember(m, 2)"
              >
                {{ phaseInfo.phase === 'pre_start' ? '爽约（开场后解锁）' : m.attendanceStatus === 2 ? '已标爽约' : '标记爽约' }}
              </van-button>
            </div>
            <div v-if="m.attendanceAt" class="locked-time">
              最近记录：{{ formatDateTime(m.attendanceAt) }}（{{ phaseInfo.canMarkPresent ? '出勤窗内可随时修改' : '已归档' }}）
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

.phase-banner.is-pre_start {
  background: #fff7e6;
  color: #ad6800;
}

.phase-banner.is-window {
  background: #f0fff4;
  color: #078344;
}

.phase-banner.is-before,
.phase-banner.is-waiting_min,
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
