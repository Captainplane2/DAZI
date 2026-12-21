<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { getAdminReportContext, handleAdminReport, listAdminReports } from '@/api/report'
import { adminTakeDownPost } from '@/api/post'
import { REPORT_TARGET_TYPES, reportStatusMeta } from '@/constants/credit'
import { formatDateTime, formatTimeRange, gatheringStatusMeta } from '@/constants/gatherings'
import { resolveAssetUrl } from '@/platform/native'

const statusFilter = ref(0)
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const feedback = ref(null)

const selectedId = ref(null)
const context = ref(null)
const loadingContext = ref(false)
const handling = ref(false)
const takingDown = ref(false)

const decision = reactive({
  status: 1,
  adminRemark: '',
  wrongNoShow: false
})

const ROLE_LABELS = Object.freeze({ 1: '发起人', 2: '成员', 3: '咨询中', 4: '系统' })

const canCheckWrongNoShow = computed(
  () =>
    decision.status === 1 &&
    context.value?.report?.status === 0 &&
    context.value?.report?.targetType === 2 &&
    context.value?.report?.gatheringId != null
)

watch(
  () => decision.status,
  (val) => {
    if (val !== 1) decision.wrongNoShow = false
  }
)

async function load(targetPage = 1) {
  loading.value = true
  page.value = targetPage
  try {
    const res = await listAdminReports(
      { status: statusFilter.value, page: page.value, size },
      { silent: true }
    )
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch (e) {
    feedback.value = { type: 'error', text: `${e.message}（code=${e.code}）` }
  } finally {
    loading.value = false
  }
}

async function openContext(id) {
  selectedId.value = id
  loadingContext.value = true
  feedback.value = null
  decision.status = 1
  decision.adminRemark = ''
  decision.wrongNoShow = false
  try {
    context.value = await getAdminReportContext(id, { silent: true })
  } catch (e) {
    context.value = null
    feedback.value = { type: 'error', text: `调阅取证上下文失败：${e.message}（code=${e.code}）` }
  } finally {
    loadingContext.value = false
  }
}

async function onHandle() {
  if (!context.value?.report) return
  const remark = decision.adminRemark.trim()
  if (!remark || remark.length > 200) {
    feedback.value = { type: 'error', text: '裁决备注须为 1～200 个字符' }
    return
  }
  handling.value = true
  feedback.value = null
  try {
    const useWrongNoShow = canCheckWrongNoShow.value && decision.wrongNoShow
    await handleAdminReport(
      context.value.report.id,
      { status: decision.status, adminRemark: remark, wrongNoShow: useWrongNoShow },
      { silent: true }
    )
    feedback.value = {
      type: 'ok',
      text:
        decision.status === 1
          ? `工单 #${context.value.report.id} 已裁决核实成立（责任方 -15 分${useWrongNoShow ? '，并恢复举报人到场与退分' : ''}），已向举报人推送通知`
          : `工单 #${context.value.report.id} 已驳回并通知举报人`
    }
    await load(page.value)
    await openContext(context.value.report.id)
  } catch (e) {
    feedback.value = { type: 'error', text: `裁决失败：${e.message}（code=${e.code}）` }
    await load(page.value)
  } finally {
    handling.value = false
  }
}

function switchFilter(val) {
  statusFilter.value = val
  load(1)
}

async function onTakeDownReportedPost() {
  const postId = context.value?.report?.targetId
  if (!postId) return
  takingDown.value = true
  feedback.value = null
  try {
    await adminTakeDownPost(postId, { silent: true })
    feedback.value = { type: 'ok', text: `被举报动态 #${postId} 已下架并通知作者（POST_REMOVED），请继续在下方裁决举报工单` }
  } catch (e) {
    feedback.value = { type: 'error', text: `动态下架失败：${e.message}（code=${e.code}）` }
  } finally {
    takingDown.value = false
  }
}

onMounted(() => load(1))
</script>

<template>
  <div class="reports-layout">
    <section class="panel">
      <div class="panel-head">
        <div>
          <h3 class="panel-title">举报工单与聊天取证裁决台（共 {{ total }} 条）</h3>
          <p class="panel-desc">支持按状态筛选工单，一键调阅关联组局完整聊天与位置记录；核实成立扣责任方 15 分，误标申诉勾选后退还被误扣爽约分。</p>
        </div>
        <div class="filter-group">
          <button type="button" class="btn" :class="{ 'is-active': statusFilter === 0 }" data-filter-status="0" @click="switchFilter(0)">待处理</button>
          <button type="button" class="btn" :class="{ 'is-active': statusFilter === 1 }" data-filter-status="1" @click="switchFilter(1)">核实成立</button>
          <button type="button" class="btn" :class="{ 'is-active': statusFilter === 2 }" data-filter-status="2" @click="switchFilter(2)">已驳回</button>
          <button type="button" class="btn" :class="{ 'is-active': statusFilter === null }" data-filter-status="all" @click="switchFilter(null)">全部</button>
        </div>
      </div>

      <p v-if="feedback" class="feedback" :class="`is-${feedback.type}`" data-testid="report-feedback">{{ feedback.text }}</p>

      <div v-if="loading && records.length === 0" class="empty">加载工单中…</div>
      <div v-else-if="records.length === 0" class="empty">当前状态下暂无举报工单</div>
      <table v-else class="table" data-testid="reports-table">
        <thead>
          <tr>
            <th>工单 ID</th>
            <th>状态</th>
            <th>目标类型 / ID</th>
            <th>关联局</th>
            <th>举报人</th>
            <th>理由摘要</th>
            <th>提交时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in records" :key="row.id" :class="{ 'is-selected': selectedId === row.id }" :data-report-id="row.id">
            <td>#{{ row.id }}</td>
            <td>
              <span class="badge" :class="`badge-${reportStatusMeta(row.status).type}`">{{ reportStatusMeta(row.status).label }}</span>
            </td>
            <td>{{ REPORT_TARGET_TYPES[row.targetType] }} #{{ row.targetId }}</td>
            <td>{{ row.gatheringId ? `#${row.gatheringId}` : '-' }}</td>
            <td>#{{ row.reporterId }}</td>
            <td class="reason-cell">{{ row.reason }}</td>
            <td>{{ formatDateTime(row.createdAt) }}</td>
            <td>
              <button type="button" class="btn btn-primary" :data-inspect-report="row.id" @click="openContext(row.id)">
                {{ row.status === 0 ? '取证与裁决' : '查看详情' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>

      <div v-if="total > size" class="pager">
        <button type="button" class="btn" :disabled="page <= 1 || loading" @click="load(page - 1)">上一页</button>
        <span>第 {{ page }} / {{ Math.ceil(total / size) }} 页</span>
        <button type="button" class="btn" :disabled="page * size >= total || loading" @click="load(page + 1)">下一页</button>
      </div>
    </section>

    <section v-if="selectedId" class="panel context-panel" data-testid="report-context-panel">
      <div v-if="loadingContext" class="empty">正在调阅关联组局与完整聊天记录…</div>
      <template v-else-if="context">
        <div class="ctx-head">
          <h3>工单 #{{ context.report.id }} 取证上下文</h3>
          <span class="badge" :class="`badge-${reportStatusMeta(context.report.status).type}`">
            {{ reportStatusMeta(context.report.status).label }}
          </span>
        </div>

        <div class="ctx-grid">
          <div class="ctx-block">
            <h4>举报内容与证据图</h4>
            <p class="ctx-meta">
              举报人 #{{ context.report.reporterId }} → {{ REPORT_TARGET_TYPES[context.report.targetType] }} #{{ context.report.targetId }}
            </p>
            <p class="ctx-reason">{{ context.report.reason }}</p>
            <div v-if="context.report.evidenceImgs?.length" class="evidence-row">
              <a
                v-for="img in context.report.evidenceImgs"
                :key="img"
                :href="resolveAssetUrl(img)"
                target="_blank"
                rel="noopener noreferrer"
                class="evidence-thumb"
              >
                <img :src="resolveAssetUrl(img)" alt="证据截图" />
              </a>
            </div>
            <p v-if="context.report.adminRemark" class="ctx-handled">
              已裁决备注：{{ context.report.adminRemark }}（{{ formatDateTime(context.report.handledAt) }}）
            </p>
            <div v-if="context.report.targetType === 3" class="post-takedown-bar">
              <button
                type="button"
                class="btn btn-danger"
                :disabled="takingDown"
                data-testid="takedown-reported-post"
                @click="onTakeDownReportedPost"
              >
                {{ takingDown ? '下架中…' : `直接下架动态 #${context.report.targetId}` }}
              </button>
              <span class="ctx-meta">下架动态独立于工单裁决，不自动扣分</span>
            </div>
          </div>

          <div class="ctx-block">
            <h4>关联组局信息</h4>
            <template v-if="context.gathering">
              <p class="ctx-meta">
                #{{ context.gathering.id }} · {{ context.gathering.category }} · {{ gatheringStatusMeta(context.gathering.status).label }}
              </p>
              <p><strong>{{ context.gathering.title }}</strong></p>
              <p class="ctx-meta">时间：{{ formatTimeRange(context.gathering.startTime, context.gathering.endTime) }}</p>
              <p class="ctx-meta">地点：{{ context.gathering.locationName }}（{{ context.gathering.lat }}, {{ context.gathering.lng }}）</p>
            </template>
            <p v-else class="ctx-meta">无关联组局</p>
          </div>
        </div>

        <div class="ctx-block chat-evidence">
          <h4>关联组局完整聊天与位置记录（共 {{ context.messages?.length || 0 }} 条，按 ID 升序，含已撤回原文）</h4>
          <div v-if="!context.messages?.length" class="empty">该局暂无聊天记录</div>
          <ul v-else class="evidence-messages" data-testid="evidence-messages">
            <li v-for="m in context.messages" :key="m.id" class="ev-msg" :class="{ 'is-recalled': Boolean(m.recalled) }">
              <div class="ev-top">
                <strong>{{ m.senderNickname || `用户 #${m.senderId}` }}</strong>
                <span class="ev-role">{{ ROLE_LABELS[m.roleTag] || m.roleTag }}</span>
                <span v-if="Boolean(m.recalled)" class="ev-recalled-tag" data-testid="evidence-recalled-badge">
                  已撤回{{ m.recalledBy ? `（操作人 #${m.recalledBy}${m.recalledAt ? ` · ${formatDateTime(m.recalledAt)}` : ''}）` : '' }}
                </span>
                <span class="ev-time">#{{ m.id }} · {{ formatDateTime(m.createdAt) }}</span>
              </div>
              <div v-if="m.msgType === 1" class="ev-body">{{ m.content }}</div>
              <div v-else-if="m.msgType === 2" class="ev-body">
                <a :href="resolveAssetUrl(m.content)" target="_blank" rel="noopener noreferrer">
                  <img :src="resolveAssetUrl(m.content)" alt="聊天图片证据" class="ev-img" />
                </a>
              </div>
              <div v-else-if="m.msgType === 3" class="ev-body ev-loc">
                📍 {{ m.extra?.name || m.content }}（{{ m.extra?.address || '' }} · {{ m.extra?.lat }}, {{ m.extra?.lng }}）
              </div>
              <div v-else class="ev-body ev-sys">[系统] {{ m.content }}</div>
            </li>
          </ul>
        </div>

        <form v-if="context.report.status === 0" class="handle-form" data-testid="handle-report-form" @submit.prevent="onHandle">
          <h4>裁决操作</h4>
          <div class="radio-row">
            <label>
              <input v-model.number="decision.status" type="radio" :value="1" data-testid="decision-approve" />
              <span>核实成立（扣责任方 15 信誉分）</span>
            </label>
            <label>
              <input v-model.number="decision.status" type="radio" :value="2" data-testid="decision-reject" />
              <span>驳回举报（不扣分）</span>
            </label>
          </div>

          <label v-if="canCheckWrongNoShow" class="wrong-noshow-row">
            <input v-model="decision.wrongNoShow" type="checkbox" data-testid="decision-wrong-noshow" />
            <span>确认属局主误标举报人爽约（同步恢复举报人出勤为已到场并退还被扣信誉分，最多 10 分）</span>
          </label>

          <textarea
            v-model="decision.adminRemark"
            rows="3"
            maxlength="200"
            class="remark-input"
            placeholder="填写裁决理由与处理说明（必填，1～200 字，将通知举报人）"
            data-testid="decision-remark"
          />
          <div class="handle-actions">
            <button type="submit" class="btn btn-primary" :disabled="handling" data-testid="decision-submit">
              {{ handling ? '提交裁决中…' : '确认提交裁决' }}
            </button>
          </div>
        </form>
      </template>
    </section>
  </div>
</template>

<style scoped>
.reports-layout {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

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
  margin-bottom: 14px;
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

.filter-group {
  display: flex;
  gap: 6px;
  flex-shrink: 0;
}

.feedback {
  margin: 0 0 12px;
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
}

.table th {
  color: #646566;
  background: #fafafa;
}

.table tr.is-selected {
  background: #fff8f3;
}

.reason-cell {
  max-width: 240px;
  word-break: break-word;
}

.btn {
  height: 30px;
  padding: 0 12px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  background: #fff;
  font-size: 12px;
  cursor: pointer;
}

.btn.is-active,
.btn-primary {
  border-color: var(--dz-primary);
  background: var(--dz-primary);
  color: #fff;
}

.btn:disabled {
  opacity: 0.5;
  cursor: default;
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

.badge-default {
  background: #f2f3f5;
  color: #646566;
}

.empty {
  padding: 28px 0;
  text-align: center;
  color: #969799;
  font-size: 13px;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 14px;
  font-size: 13px;
}

.ctx-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.ctx-head h3 {
  margin: 0;
  font-size: 16px;
}

.ctx-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 16px;
}

.ctx-block {
  padding: 14px;
  border-radius: 10px;
  background: #fafafa;
}

.ctx-block h4 {
  margin: 0 0 8px;
  font-size: 14px;
  color: #1f1f24;
}

.ctx-meta {
  margin: 0 0 6px;
  font-size: 12px;
  color: #646566;
}

.ctx-reason {
  margin: 0 0 8px;
  font-size: 13px;
  line-height: 1.6;
  color: #1f1f24;
}

.ctx-handled {
  margin: 8px 0 0;
  font-size: 12px;
  color: #078344;
}

.post-takedown-bar {
  margin-top: 10px;
  display: flex;
  align-items: center;
  gap: 10px;
}

.btn-danger {
  border-color: #ee0a24;
  color: #ee0a24;
}

.evidence-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.evidence-thumb img {
  width: 68px;
  height: 68px;
  object-fit: cover;
  border-radius: 6px;
  border: 1px solid #ebedf0;
}

.chat-evidence {
  margin-bottom: 16px;
}

.evidence-messages {
  list-style: none;
  margin: 0;
  padding: 0;
  max-height: 320px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ev-msg {
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid #ebedf0;
  font-size: 13px;
}

.ev-msg.is-recalled {
  background: #fff8f8;
  border-color: #ffccc7;
}

.ev-recalled-tag {
  padding: 1px 6px;
  border-radius: 999px;
  background: #fff1f0;
  color: #cf1322;
  font-size: 11px;
  font-weight: 600;
}

.ev-top {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 4px;
  font-size: 12px;
}

.ev-role {
  padding: 1px 6px;
  border-radius: 999px;
  background: #fff4ef;
  color: var(--dz-primary);
  font-size: 11px;
}

.ev-time {
  margin-left: auto;
  color: #969799;
}

.ev-body {
  color: #323233;
  word-break: break-word;
}

.ev-img {
  max-width: 160px;
  max-height: 140px;
  border-radius: 6px;
}

.ev-loc {
  color: #078344;
}

.ev-sys {
  color: #969799;
  font-style: italic;
}

.handle-form {
  padding-top: 14px;
  border-top: 1px solid #ebedf0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.handle-form h4 {
  margin: 0;
  font-size: 14px;
}

.radio-row {
  display: flex;
  gap: 20px;
  font-size: 13px;
}

.radio-row label,
.wrong-noshow-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
}

.wrong-noshow-row {
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff7e6;
  color: #ad6800;
  font-size: 13px;
}

.remark-input {
  width: 100%;
  padding: 8px 10px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  font-size: 13px;
  font-family: inherit;
}

.handle-actions {
  display: flex;
  justify-content: flex-end;
}
</style>
