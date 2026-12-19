<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getCreditLogs } from '@/api/credit'
import { creditReasonLabel } from '@/constants/credit'
import { formatDateTime } from '@/constants/gatherings'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()

const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)

const score = computed(() => auth.profile?.creditScore ?? 80)
const isRestricted = computed(() => score.value < 60)

async function load(targetPage = 1) {
  loading.value = true
  page.value = targetPage
  try {
    const [, res] = await Promise.all([
      auth.fetchProfile().catch(() => null),
      getCreditLogs({ page: page.value, size }, { silent: true })
    ])
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 40101 / 40301 已全局处理
  } finally {
    loading.value = false
  }
}

onMounted(() => load(1))
</script>

<template>
  <div class="credit-page" data-testid="credit-logs-page">
    <section class="score-card" :class="{ 'is-low': isRestricted }">
      <div class="score-label">当前信用分（范围 0～100）</div>
      <div class="score-value" data-testid="credit-score-value">{{ score }}</div>
      <p v-if="isRestricted" class="score-tip" data-testid="credit-restricted-tip">
        当前信用分低于 60：禁止发起新组局且最多同时参与 1 个未结束组局；若因扣分跌破 40 分将冻结 7 天（解冻后正向加分不触发重冻，具体冻结状态以操作时服务端判定为准）。
      </p>
      <p v-else class="score-tip">
        信用良好：按时到场完局 +2 分（结束 48h 结算），收到好评 +1 分/条（单局封顶 +3）；过无责线退出 -5，爽约 -10。
      </p>
    </section>

    <section class="logs-card">
      <div class="logs-head">
        <strong>信用分变动流水（共 {{ total }} 条）</strong>
        <button type="button" class="refresh-btn" :disabled="loading" @click="load(page)">刷新</button>
      </div>

      <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载流水中…</van-loading></div>
      <van-empty v-else-if="records.length === 0" description="暂无信用分变动记录" />
      <ul v-else class="log-list" data-testid="credit-log-list">
        <li v-for="item in records" :key="item.id" class="log-row" :data-log-id="item.id">
          <div class="log-main">
            <div class="log-title">
              <strong>{{ creditReasonLabel(item.reasonType) }}</strong>
              <span class="log-delta" :class="item.changeVal >= 0 ? 'is-plus' : 'is-minus'">
                {{ item.changeVal >= 0 ? `+${item.changeVal}` : item.changeVal }}
              </span>
            </div>
            <div class="log-meta">
              <span>余额：{{ item.balanceAfter }}</span>
              <span>{{ formatDateTime(item.createdAt) }}</span>
            </div>
            <p v-if="item.remark" class="log-remark">{{ item.remark }}</p>
            <button
              v-if="item.refGatheringId"
              type="button"
              class="ref-link"
              @click="router.push({ name: 'gathering-detail', params: { id: item.refGatheringId } })"
            >
              查看关联组局 #{{ item.refGatheringId }} →
            </button>
          </div>
        </li>
      </ul>

      <div v-if="total > size" class="pager">
        <van-button size="mini" :disabled="page <= 1 || loading" @click="load(page - 1)">上一页</van-button>
        <span>{{ page }} / {{ Math.ceil(total / size) }}</span>
        <van-button size="mini" :disabled="page * size >= total || loading" @click="load(page + 1)">下一页</van-button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.credit-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.score-card {
  padding: 18px 16px;
  border-radius: 16px;
  color: #fff;
  background: linear-gradient(135deg, #ff6b3d, #ffb347);
}

.score-card.is-low {
  background: linear-gradient(135deg, #d93829, #f58220);
}

.score-label {
  font-size: 12px;
  opacity: 0.9;
}

.score-value {
  margin: 6px 0;
  font-size: 40px;
  font-weight: 700;
  line-height: 1.1;
}

.score-tip {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.94;
}

.logs-card {
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
}

.logs-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  color: #1f1f24;
}

.refresh-btn {
  padding: 3px 10px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 40px 0;
}

.log-list {
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.log-row {
  padding-top: 10px;
  border-top: 1px solid #f2f3f5;
}

.log-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  color: #1f1f24;
}

.log-delta {
  font-size: 16px;
  font-weight: 700;
}

.log-delta.is-plus {
  color: #07c160;
}

.log-delta.is-minus {
  color: #ee0a24;
}

.log-meta {
  display: flex;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 12px;
  color: #969799;
}

.log-remark {
  margin: 4px 0 0;
  font-size: 12px;
  color: #646566;
}

.ref-link {
  margin-top: 4px;
  padding: 0;
  border: none;
  background: transparent;
  color: var(--dz-primary);
  font-size: 12px;
  cursor: pointer;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 12px;
  font-size: 12px;
  color: #646566;
}
</style>
