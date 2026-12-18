<script setup>
import { onMounted, reactive, ref } from 'vue'
import { approveAdminVerify, getVerifyOfficialUrl, listAdminVerifies, rejectAdminVerify, retryAdminVerify } from '@/api/verify'
import { GENDER_LABEL, schoolName } from '@/constants/schools'
import { verifyStatusMeta } from '@/constants/gatherings'

const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const busyId = ref(null)
const feedback = ref(null)
const lastOfficialUrl = ref('')

// 按记录 ID 保存管理员选择的性别与驳回理由
const selectedGender = reactive({})
const rejectReasons = reactive({})

async function load(targetPage = page.value) {
  loading.value = true
  page.value = targetPage
  try {
    const res = await listAdminVerifies({ page: page.value, size }, { silent: true })
    records.value = res?.records || []
    total.value = res?.total || 0
    for (const row of records.value) {
      if (!(row.id in selectedGender)) selectedGender[row.id] = 1
      if (!(row.id in rejectReasons)) rejectReasons[row.id] = ''
    }
  } catch (e) {
    feedback.value = { type: 'error', text: `${e.message}（code=${e.code}）` }
  } finally {
    loading.value = false
  }
}

async function openOfficial(row) {
  busyId.value = row.id
  feedback.value = null
  try {
    const res = await getVerifyOfficialUrl(row.id, { silent: true })
    const url = res?.url || ''
    lastOfficialUrl.value = url
    if (url) {
      window.open(url, '_blank', 'noopener,noreferrer')
      feedback.value = { type: 'ok', text: `已为记录 #${row.id} 打开学信网官方报告链接（请人工核对学校、在籍状态、有效期与性别）` }
    }
  } catch (e) {
    feedback.value = { type: 'error', text: `获取官方链接失败：${e.message}（code=${e.code}）` }
  } finally {
    busyId.value = null
  }
}

async function onRetry(row) {
  busyId.value = row.id
  feedback.value = null
  try {
    const res = await retryAdminVerify(row.id, { silent: true })
    const url = res?.url || ''
    lastOfficialUrl.value = url
    if (url) {
      window.open(url, '_blank', 'noopener,noreferrer')
      feedback.value = { type: 'ok', text: `已重新获取记录 #${row.id} 官方报告链接并在新标签页打开，记录保持待人工审核状态` }
    }
  } catch (e) {
    feedback.value = { type: 'error', text: `重新打开官方报告失败：${e.message}（code=${e.code}）` }
  } finally {
    busyId.value = null
  }
}

async function onApprove(row) {
  const gender = Number(selectedGender[row.id] || 1)
  busyId.value = row.id
  feedback.value = null
  try {
    await approveAdminVerify(row.id, gender, { silent: true })
    feedback.value = { type: 'ok', text: `记录 #${row.id} 已人工通过（性别：${GENDER_LABEL[gender]}），原码密文已清空并已发送通知` }
    await load()
  } catch (e) {
    feedback.value = { type: 'error', text: `审批通过失败：${e.message}（code=${e.code}）` }
  } finally {
    busyId.value = null
  }
}

async function onReject(row) {
  const reason = (rejectReasons[row.id] || '').trim()
  if (!reason || reason.length > 200) {
    feedback.value = { type: 'error', text: '驳回理由须为 1～200 个字符' }
    return
  }
  busyId.value = row.id
  feedback.value = null
  try {
    await rejectAdminVerify(row.id, reason, { silent: true })
    feedback.value = { type: 'ok', text: `记录 #${row.id} 已驳回，原码密文已清空并已通知学生` }
    await load()
  } catch (e) {
    feedback.value = { type: 'error', text: `驳回失败：${e.message}（code=${e.code}）` }
  } finally {
    busyId.value = null
  }
}

onMounted(() => load(1))
</script>

<template>
  <div class="verifies">
    <div class="panel">
      <div class="panel-head">
        <div>
          <h3 class="panel-title">学信网学籍审核台（共 {{ total }} 条）</h3>
          <p class="panel-desc">仅核对学校、在籍状态、报告有效期与性别四项，不存储学生姓名/身份证/照片/学号；审批或驳回同事务清空密文。</p>
        </div>
        <button type="button" class="btn" :disabled="loading" @click="load(page)">刷新列表</button>
      </div>

      <p v-if="feedback" class="feedback" :class="`is-${feedback.type}`" data-testid="verify-feedback">
        {{ feedback.text }}
        <a v-if="lastOfficialUrl && feedback.type === 'ok'" :href="lastOfficialUrl" target="_blank" rel="noopener noreferrer">如被拦截点此打开</a>
      </p>

      <div v-if="loading && records.length === 0" class="empty">加载中…</div>
      <div v-else-if="records.length === 0" class="empty">暂无核验记录</div>
      <table v-else class="table" data-testid="verifies-table">
        <thead>
          <tr>
            <th>ID</th>
            <th>状态</th>
            <th>学校</th>
            <th>性别</th>
            <th>有效期</th>
            <th>原因</th>
            <th>人工审核操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in records" :key="row.id" :data-verify-id="row.id">
            <td>#{{ row.id }}</td>
            <td>
              <span class="badge" :class="`badge-${verifyStatusMeta(row.status).type}`">
                {{ verifyStatusMeta(row.status).label }}
              </span>
            </td>
            <td>{{ row.schoolCode ? schoolName(row.schoolCode) : '-' }}</td>
            <td>{{ GENDER_LABEL[row.gender] || '-' }}</td>
            <td>{{ row.validUntil || '-' }}</td>
            <td class="reason-cell">{{ row.rejectReason || row.failReason || '-' }}</td>
            <td>
              <div v-if="row.status === 3" class="action-group">
                <button type="button" class="btn" :disabled="busyId === row.id" data-testid="open-official" @click="openOfficial(row)">
                  打开官方报告
                </button>
                <button type="button" class="btn" :disabled="busyId === row.id" data-testid="retry-verify" @click="onRetry(row)">
                  重开报告
                </button>
                <select v-model.number="selectedGender[row.id]" class="select" data-testid="approve-gender">
                  <option :value="1">男</option>
                  <option :value="2">女</option>
                </select>
                <button type="button" class="btn btn-ok" :disabled="busyId === row.id" data-testid="approve-verify" @click="onApprove(row)">
                  通过
                </button>
                <input
                  v-model="rejectReasons[row.id]"
                  class="reason-input"
                  maxlength="200"
                  placeholder="驳回原因（必填）"
                  data-testid="reject-reason"
                />
                <button type="button" class="btn btn-danger" :disabled="busyId === row.id" data-testid="reject-verify" @click="onReject(row)">
                  驳回
                </button>
              </div>
              <span v-else class="done-text">已处理（密文已清空）</span>
            </td>
          </tr>
        </tbody>
      </table>

      <div v-if="total > size" class="pager">
        <button type="button" class="btn" :disabled="page <= 1 || loading" @click="load(page - 1)">上一页</button>
        <span>第 {{ page }} / {{ Math.ceil(total / size) }} 页</span>
        <button type="button" class="btn" :disabled="page * size >= total || loading" @click="load(page + 1)">下一页</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.panel {
  padding: 20px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.04);
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.panel-title {
  margin: 0 0 6px;
  font-size: 16px;
  color: #1f1f24;
}

.panel-desc {
  margin: 0;
  font-size: 13px;
  color: #969799;
}

.feedback {
  margin: 0 0 14px;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 13px;
}

.feedback.is-ok {
  background: #f0fff4;
  color: #078344;
}

.feedback.is-error {
  background: #fff1f0;
  color: #cf1322;
}

.feedback a {
  margin-left: 8px;
  color: var(--dz-primary);
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.table th,
.table td {
  padding: 10px 8px;
  border-bottom: 1px solid #ebedf0;
  text-align: left;
  vertical-align: middle;
}

.table th {
  color: #646566;
  font-weight: 600;
  background: #fafafa;
}

.reason-cell {
  max-width: 180px;
  word-break: break-word;
  color: #646566;
}

.action-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.select,
.reason-input {
  height: 30px;
  padding: 0 8px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  font-size: 12px;
}

.reason-input {
  width: 150px;
}

.btn {
  height: 30px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  background: #fff;
  font-size: 12px;
  cursor: pointer;
}

.btn:disabled {
  opacity: 0.5;
  cursor: default;
}

.btn-ok {
  border-color: #07c160;
  color: #07c160;
}

.btn-danger {
  border-color: #ee0a24;
  color: #ee0a24;
}

.badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
}

.badge-warning {
  background: #fff7e6;
  color: #d46b08;
}

.badge-success {
  background: #f0fff4;
  color: #078344;
}

.badge-danger {
  background: #fff1f0;
  color: #cf1322;
}

.badge-default {
  background: #f2f3f5;
  color: #646566;
}

.done-text,
.empty {
  color: #969799;
  font-size: 12px;
}

.empty {
  padding: 36px 0;
  text-align: center;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 16px;
  font-size: 13px;
}
</style>
