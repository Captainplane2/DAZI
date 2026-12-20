<script setup>
import { onMounted, ref } from 'vue'
import { adminTakeDownPost, listPosts } from '@/api/post'
import { formatDateTime } from '@/constants/gatherings'
import { SCHOOLS, schoolName } from '@/constants/schools'
import { resolveAssetUrl } from '@/platform/native'

const schoolFilter = ref('')
const gatheringIdInput = ref('')
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const busyId = ref(null)
const feedback = ref(null)

async function load(targetPage = 1) {
  loading.value = true
  page.value = targetPage
  const gid = gatheringIdInput.value.trim()
  if (gid && !/^\d+$/.test(gid)) {
    feedback.value = { type: 'error', text: '关联组局 ID 须为正整数' }
    loading.value = false
    return
  }
  try {
    const res = await listPosts(
      {
        schoolCode: schoolFilter.value || undefined,
        gatheringId: gid ? Number(gid) : undefined,
        page: page.value,
        size
      },
      { silent: true }
    )
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch (e) {
    feedback.value = { type: 'error', text: `动态列表加载失败：${e.message}（code=${e.code}）` }
  } finally {
    loading.value = false
  }
}

async function onTakeDown(row) {
  busyId.value = row.id
  feedback.value = null
  try {
    await adminTakeDownPost(row.id, { silent: true })
    feedback.value = {
      type: 'ok',
      text: `动态 #${row.id} 已下架，前台动态流已隐藏并已向作者推送 POST_REMOVED 通知`
    }
    await load(page.value)
  } catch (e) {
    feedback.value = { type: 'error', text: `下架失败：${e.message}（code=${e.code}）` }
    if (e.code === 40902 || e.code === 40401) await load(page.value)
  } finally {
    busyId.value = null
  }
}

onMounted(() => load(1))
</script>

<template>
  <div class="admin-posts">
    <section class="panel">
      <div class="panel-head">
        <div>
          <h3 class="panel-title">社区动态治理（当前正常展示 {{ total }} 条）</h3>
          <p class="panel-desc">下架违规动态后前台动态流立即隐藏、详情返回 40401，并自动向作者发送 POST_REMOVED 站内通知。</p>
        </div>
        <div class="filters">
          <select v-model="schoolFilter" class="select" data-testid="admin-post-school" @change="load(1)">
            <option value="">全部高校</option>
            <option v-for="s in SCHOOLS" :key="s.code" :value="s.code">{{ s.name }}</option>
          </select>
          <input
            v-model="gatheringIdInput"
            class="input"
            placeholder="按关联局 ID 筛选"
            data-testid="admin-post-gathering-id"
            @keyup.enter="load(1)"
          />
          <button type="button" class="btn" :disabled="loading" @click="load(1)">查询</button>
        </div>
      </div>

      <p v-if="feedback" class="feedback" :class="`is-${feedback.type}`" data-testid="admin-post-feedback">{{ feedback.text }}</p>

      <div v-if="loading && records.length === 0" class="empty">加载动态列表中…</div>
      <div v-else-if="records.length === 0" class="empty">当前筛选下暂无正常展示的社区动态</div>
      <table v-else class="table" data-testid="admin-posts-table">
        <thead>
          <tr>
            <th>动态 ID</th>
            <th>作者</th>
            <th>内容与配图</th>
            <th>关联组局</th>
            <th>发布时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in records" :key="row.id" :data-admin-post-row="row.id">
            <td>#{{ row.id }}</td>
            <td>
              <div><strong>{{ row.nickname }}</strong> (#{{ row.authorId }})</div>
              <div class="sub">{{ schoolName(row.schoolCode) }}</div>
            </td>
            <td class="content-cell">
              <div class="post-text">{{ row.content }}</div>
              <div v-if="row.images?.length" class="thumb-row">
                <a
                  v-for="img in row.images"
                  :key="img"
                  :href="resolveAssetUrl(img)"
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  <img :src="resolveAssetUrl(img)" alt="动态配图" class="thumb" />
                </a>
              </div>
            </td>
            <td>
              <template v-if="row.gathering">
                <div>#{{ row.gathering.id }} {{ row.gathering.title }}</div>
                <div class="sub">{{ row.gathering.currentPeople }}/{{ row.gathering.maxPeople }} 人</div>
              </template>
              <span v-else class="sub">-</span>
            </td>
            <td>{{ formatDateTime(row.createdAt) }}</td>
            <td>
              <button
                type="button"
                class="btn btn-danger"
                :disabled="busyId === row.id"
                :data-takedown-post="row.id"
                @click="onTakeDown(row)"
              >
                {{ busyId === row.id ? '处理中…' : '下架动态' }}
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
}

.panel-title {
  margin: 0 0 6px;
  font-size: 16px;
  color: #1f1f24;
}

.panel-desc {
  margin: 0 0 16px;
  font-size: 13px;
  color: #969799;
}

.filters {
  display: flex;
  gap: 8px;
  align-items: center;
}

.select,
.input {
  height: 34px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  font-size: 13px;
  background: #fff;
}

.input {
  width: 150px;
}

.btn {
  height: 34px;
  padding: 0 14px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  background: #fff;
  cursor: pointer;
  font-size: 13px;
}

.btn-danger {
  border-color: #ee0a24;
  color: #ee0a24;
}

.btn:disabled {
  opacity: 0.5;
  cursor: default;
}

.feedback {
  margin: 0 0 14px;
  font-size: 13px;
}

.feedback.is-ok {
  color: #078344;
}

.feedback.is-error {
  color: #cf1322;
}

.empty {
  padding: 32px 0;
  text-align: center;
  color: #969799;
  font-size: 13px;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.table th,
.table td {
  padding: 10px 12px;
  border-bottom: 1px solid #f2f3f5;
  text-align: left;
  vertical-align: top;
}

.table th {
  color: #969799;
  font-weight: 500;
}

.sub {
  font-size: 12px;
  color: #969799;
}

.content-cell {
  max-width: 340px;
}

.post-text {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.5;
}

.thumb-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}

.thumb {
  width: 48px;
  height: 48px;
  object-fit: cover;
  border-radius: 6px;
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
