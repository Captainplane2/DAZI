<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getCreditLogs } from '@/api/credit'
import { creditDirectionMeta, creditLevelMeta, creditReasonLabel } from '@/constants/credit'
import { formatDateTime } from '@/constants/gatherings'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()

const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)

const levelMeta = computed(() =>
  creditLevelMeta(auth.profile?.creditLevel, auth.profile?.creditScore)
)
const isDormant = computed(() => Boolean(auth.profile?.reputationDormant))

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
    <section class="score-card" :class="`tone-${levelMeta.tone}`">
      <div class="score-label">当前信誉等级（学生端隐藏具体数字分值）</div>
      <div class="score-value" data-testid="credit-level-value">{{ levelMeta.label }}</div>

      <p v-if="levelMeta.warning" class="score-tip" data-testid="credit-restricted-tip">
        {{ levelMeta.warning }}
      </p>
      <p v-else class="score-tip">
        按时到场完局与收获 4～5 星好评将于活动结束满 24 小时后统一提升信誉；前两档保持近 60 天内至少 1 次正常完局即可保鲜等级。
      </p>

      <p v-if="isDormant" class="dormant-note" data-testid="credit-dormant-tip">
        提示：你近 60 天未参与线下组局，当前暂柔和展示为「信誉良好」（底分未扣减），完成 1 次正常履约后即自动恢复原高信誉等级。
      </p>
    </section>

    <section class="logs-card">
      <div class="logs-head">
        <strong>信誉变动记录（共 {{ total }} 条）</strong>
        <button type="button" class="refresh-btn" :disabled="loading" @click="load(page)">刷新</button>
      </div>

      <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载记录中…</van-loading></div>
      <van-empty v-else-if="records.length === 0" description="暂无信誉变动记录" />
      <ul v-else class="log-list" data-testid="credit-log-list">
        <li v-for="item in records" :key="item.id" class="log-row" :data-log-id="item.id">
          <div class="log-main">
            <div class="log-title">
              <strong>{{ creditReasonLabel(item.reasonType) }}</strong>
              <span class="log-delta" :class="`is-${creditDirectionMeta(item.changeVal, item.reasonType).kind}`">
                {{ creditDirectionMeta(item.changeVal, item.reasonType).label }}
              </span>
            </div>
            <div class="log-meta">
              <span>{{ formatDateTime(item.createdAt) }}</span>
            </div>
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

.score-card.tone-gold {
  background: linear-gradient(135deg, #c9890b, #f0b93c);
}

.score-card.tone-green {
  background: linear-gradient(135deg, #0b9b52, #3bc97c);
}

.score-card.tone-blue {
  background: linear-gradient(135deg, #2563eb, #60a5fa);
}

.score-card.tone-amber {
  background: linear-gradient(135deg, #d46b08, #faad14);
}

.score-card.tone-orange {
  background: linear-gradient(135deg, #d4380d, #fa8c16);
}

.score-card.tone-red {
  background: linear-gradient(135deg, #a8071a, #f5222d);
}

.score-label {
  font-size: 12px;
  opacity: 0.9;
}

.score-value {
  margin: 8px 0;
  font-size: 28px;
  font-weight: 700;
  line-height: 1.2;
}

.score-tip {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  opacity: 0.95;
}

.dormant-note {
  margin: 8px 0 0;
  padding: 8px 10px;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.18);
  font-size: 12px;
  line-height: 1.5;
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
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
}

.log-delta.is-plus {
  background: #e8fff1;
  color: #078344;
}

.log-delta.is-minus {
  background: #fff1f0;
  color: #cf1322;
}

.log-delta.is-recover {
  background: #edf5ff;
  color: #1664d8;
}

.log-delta.is-neutral {
  background: #f2f3f5;
  color: #646566;
}

.log-meta {
  display: flex;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 12px;
  color: #969799;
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
