<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import { getNotifications, submitChsiVerify } from '@/api/verify'
import { useAuthStore } from '@/stores/auth'
import { GENDER_LABEL, schoolName } from '@/constants/schools'
import { formatDateTime, verifyStatusMeta } from '@/constants/gatherings'
import VerifyBadge from '@/components/VerifyBadge.vue'

const auth = useAuthStore()

const form = reactive({
  consent: false,
  code: ''
})

const submitting = ref(false)
const lastResult = ref(null)
const verifyNotices = ref([])
const loadingNotices = ref(false)

const CODE_PATTERN = /^(?:[A-Za-z0-9]{12}|[A-Za-z0-9]{16})$/

const isLv2 = computed(() => (auth.profile?.verifyLevel ?? 1) >= 2)
const canSubmit = computed(() => form.consent && CODE_PATTERN.test(form.code.trim()) && !submitting.value)
const resultMeta = computed(() => (lastResult.value ? verifyStatusMeta(lastResult.value.status) : null))

async function loadNotices() {
  loadingNotices.value = true
  try {
    const page = await getNotifications({ page: 1, size: 10 }, { silent: true })
    verifyNotices.value = (page?.records || []).filter((item) => item.type === 'VERIFY_RESULT')
  } catch {
    verifyNotices.value = []
  } finally {
    loadingNotices.value = false
  }
}

async function onSubmit() {
  const code = form.code.trim()
  if (!form.consent) {
    showToast('请先阅读并勾选《学籍核验隐私声明》')
    return
  }
  if (!CODE_PATTERN.test(code)) {
    showToast('请输入 12 位或 16 位学信网在线验证码')
    return
  }
  submitting.value = true
  try {
    const res = await submitChsiVerify({ consent: true, code })
    lastResult.value = res
    if (res.status === 1 || res.status === 4) {
      await auth.fetchProfile()
      showSuccessToast('学籍核验已通过，已升级为 Lv2')
    } else if (res.status === 3) {
      showSuccessToast('已转入人工审核队列')
    } else if (res.status === 2 || res.status === 5) {
      showToast(res.failReason || res.rejectReason || '学籍核验未通过，请修正后重试')
    }
    await loadNotices()
  } catch {
    // 40904 重复绑定、40001 参数错误等由全局错误处理器提示
  } finally {
    submitting.value = false
  }
}

onMounted(loadNotices)
</script>

<template>
  <div class="verify-page">
    <section class="status-card">
      <div class="status-head">
        <strong>当前认证状态</strong>
        <VerifyBadge
          :verify-level="auth.profile?.verifyLevel"
          :school-code="auth.profile?.schoolCode"
          :gender="auth.profile?.gender"
        />
      </div>
      <p v-if="isLv2" class="status-desc" data-testid="lv2-active">
        你已完成 Lv2 学籍核验（{{ schoolName(auth.profile?.schoolCode) }} · {{ GENDER_LABEL[auth.profile?.gender] || '已核验' }}），已解锁限性别组局、更高同时活跃上限与发动态权限。
      </p>
      <p v-else class="status-desc">
        完成学信网在线验证报告核验即可升级 Lv2，解锁仅限同性组局（同时可发起 3 局、参与 5 局）与发布动态权限。
      </p>
    </section>

    <section class="privacy-card" data-testid="privacy-statement">
      <h3>《学籍核验隐私声明》</h3>
      <ul>
        <li><strong>仅核验四项必要信息</strong>：学校归属（须与注册高校一致）、学籍在籍状态、报告有效期与性别。</li>
        <li><strong>绝不采集敏感隐私</strong>：不保存也不返回姓名、身份证号、照片、学号、专业与培养层次。</li>
        <li><strong>人工兜底即审即删</strong>：若遇学信网访问受限转入人工审核，原码将以 AES-256-GCM 加密暂存，管理员核对通过或驳回时同事务清空密文。</li>
      </ul>
      <label class="consent-row">
        <input v-model="form.consent" type="checkbox" data-testid="verify-consent" />
        <span>我已阅读并同意《学籍核验隐私声明》</span>
      </label>
    </section>

    <van-form class="verify-form" @submit="onSubmit">
      <van-cell-group inset>
        <van-field
          v-model="form.code"
          name="code"
          label="在线验证码"
          maxlength="16"
          clearable
          placeholder="请输入 12 位或 16 位字母数字"
          data-testid="verify-code"
        />
      </van-cell-group>
      <p class="field-hint">在学信网「学籍在线验证报告」中获取 12 位或 16 位在线验证码；同一报告码不可跨账号重复绑定。</p>
      <div class="submit-wrap">
        <van-button
          round
          block
          type="primary"
          native-type="submit"
          data-testid="verify-submit"
          :disabled="!canSubmit"
          :loading="submitting"
          loading-text="提交核验中…"
        >
          {{ isLv2 ? '重新提交核验 / 续期' : '提交学籍核验' }}
        </van-button>
      </div>
    </van-form>

    <section v-if="lastResult" class="result-card" data-testid="verify-result">
      <div class="result-head">
        <span>本次核验结果</span>
        <van-tag :type="resultMeta.type" round>{{ resultMeta.label }}</van-tag>
      </div>
      <p v-if="lastResult.status === 3" class="result-text">
        已进入人工审核队列（单号 #{{ lastResult.id }}），验证码已加密暂存，管理员核对完成后将自动通知你并清空密文。
      </p>
      <p v-else-if="lastResult.status === 1 || lastResult.status === 4" class="result-text">
        已通过核验：{{ schoolName(lastResult.schoolCode) }} · {{ GENDER_LABEL[lastResult.gender] || '' }}
        <span v-if="lastResult.validUntil">（有效期至 {{ lastResult.validUntil }}）</span>
      </p>
      <p v-else class="result-text is-danger">
        驳回原因：{{ lastResult.rejectReason || lastResult.failReason || '未通过核验，请核对后重新提交' }}
      </p>
    </section>

    <section class="notices-card">
      <div class="notices-head">
        <strong>核验通知记录</strong>
        <button type="button" class="refresh-btn" :disabled="loadingNotices" @click="loadNotices">刷新</button>
      </div>
      <div v-if="verifyNotices.length === 0" class="notices-empty">暂无学籍核验通知</div>
      <ul v-else class="notices-list">
        <li v-for="item in verifyNotices" :key="item.id" class="notice-item">
          <div class="notice-top">
            <strong>{{ item.title }}</strong>
            <span>{{ formatDateTime(item.createdAt) }}</span>
          </div>
          <p>{{ item.content }}</p>
        </li>
      </ul>
    </section>
  </div>
</template>

<style scoped>
.verify-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.status-card,
.privacy-card,
.result-card,
.notices-card {
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
}

.status-head,
.result-head,
.notices-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.status-desc {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: #646566;
}

.privacy-card h3 {
  margin: 0 0 8px;
  font-size: 15px;
  color: #1f1f24;
}

.privacy-card ul {
  margin: 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.7;
  color: #4b4c52;
}

.consent-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid #f2f3f5;
  font-size: 13px;
  color: #1f1f24;
  cursor: pointer;
}

.consent-row input {
  width: 16px;
  height: 16px;
  accent-color: var(--dz-primary);
}

.verify-form :deep(.van-cell-group--inset) {
  margin: 0;
}

.field-hint {
  margin: 8px 4px 0;
  font-size: 12px;
  line-height: 1.5;
  color: #969799;
}

.submit-wrap {
  margin-top: 14px;
}

.result-text {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: #323233;
}

.result-text.is-danger {
  color: #ee0a24;
}

.refresh-btn {
  padding: 2px 10px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.notices-empty {
  margin-top: 10px;
  font-size: 12px;
  color: #969799;
}

.notices-list {
  list-style: none;
  margin: 10px 0 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.notice-item {
  padding-top: 10px;
  border-top: 1px solid #f2f3f5;
}

.notice-top {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  color: #1f1f24;
}

.notice-top span {
  font-size: 11px;
  color: #969799;
}

.notice-item p {
  margin: 4px 0 0;
  font-size: 12px;
  color: #646566;
}
</style>
