<script setup>
import { onMounted, ref } from 'vue'
import { getUserCard, listAdminUsers, updateUserStatus } from '@/api/user'
import { SCHOOLS, schoolName } from '@/constants/schools'
import CreditLevelBadge from '@/components/CreditLevelBadge.vue'

const userId = ref('')
const card = ref(null)
const message = ref(null)
const busy = ref(false)

const schoolFilter = ref('')
const statusFilter = ref('')
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 20
const loadingList = ref(false)

function validId() {
  const id = userId.value.trim()
  if (!/^\d+$/.test(id)) {
    message.value = { type: 'error', text: '请输入有效的用户 ID（正整数）' }
    return null
  }
  return id
}

async function loadUsers(targetPage = 1) {
  loadingList.value = true
  page.value = targetPage
  try {
    const res = await listAdminUsers(
      {
        schoolCode: schoolFilter.value || undefined,
        status: statusFilter.value ? Number(statusFilter.value) : undefined,
        page: page.value,
        size
      },
      { silent: true }
    )
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch (e) {
    message.value = { type: 'error', text: `用户列表加载失败：${e.message}（code=${e.code}）` }
  } finally {
    loadingList.value = false
  }
}

async function run(task) {
  busy.value = true
  message.value = null
  try {
    await task()
  } catch (e) {
    message.value = { type: 'error', text: `${e.message}（code=${e.code}）` }
  } finally {
    busy.value = false
  }
}

function lookup() {
  const id = validId()
  if (!id) return
  card.value = null
  run(async () => {
    card.value = await getUserCard(id, { silent: true })
  })
}

function changeStatus(status, explicitId = null) {
  const id = explicitId != null ? String(explicitId) : validId()
  if (!id) return
  run(async () => {
    await updateUserStatus(id, status, { silent: true })
    message.value = {
      type: 'ok',
      text:
        status === 2
          ? `用户 ${id} 已封禁，缓存已同步且在线通知/聊天通道均已踢出（后续请求返回 40301）`
          : `用户 ${id} 已解封并恢复正常访问`
    }
    await loadUsers(page.value)
  })
}

onMounted(() => loadUsers(1))
</script>

<template>
  <div class="users">
    <div class="panel">
      <h3 class="panel-title">按 ID 快捷封禁 / 解封</h3>
      <p class="panel-desc">封禁立即写透 Redis 缓存并断开该用户通知与聊天双通道 WebSocket，后续受保护请求即时返回 40301。仅可操作学生账号。</p>
      <div class="toolbar">
        <input v-model="userId" class="id-input" placeholder="用户 ID" data-testid="user-id" @keyup.enter="lookup" />
        <button type="button" class="btn" :disabled="busy" @click="lookup">查询名片</button>
        <button type="button" class="btn btn-danger" :disabled="busy" data-testid="ban" @click="changeStatus(2)">封禁</button>
        <button type="button" class="btn btn-ok" :disabled="busy" data-testid="unban" @click="changeStatus(1)">解封</button>
      </div>
      <div v-if="card" class="card-row" data-testid="admin-user-card">
        <span>#{{ card.id }}</span>
        <strong>{{ card.nickname }}</strong>
        <span>{{ schoolName(card.schoolCode) }}</span>
        <span>Lv{{ card.verifyLevel }}</span>
      </div>
      <p v-if="message" class="result" :class="`is-${message.type}`" data-testid="admin-result">{{ message.text }}</p>
    </div>

    <div class="panel">
      <div class="list-head">
        <div>
          <h3 class="panel-title">学生账号列表（共 {{ total }} 人）</h3>
          <p class="panel-desc">支持按高校与状态筛选，按用户 ID 倒序展示。</p>
        </div>
        <div class="filters">
          <select v-model="schoolFilter" class="select" data-testid="filter-school" @change="loadUsers(1)">
            <option value="">全部高校</option>
            <option v-for="s in SCHOOLS" :key="s.code" :value="s.code">{{ s.name }}</option>
          </select>
          <select v-model="statusFilter" class="select" data-testid="filter-status" @change="loadUsers(1)">
            <option value="">全部状态</option>
            <option value="1">正常</option>
            <option value="2">已封禁</option>
          </select>
          <button type="button" class="btn" :disabled="loadingList" @click="loadUsers(page)">刷新</button>
        </div>
      </div>

      <div v-if="loadingList && records.length === 0" class="empty">加载学生列表中…</div>
      <div v-else-if="records.length === 0" class="empty">当前筛选下暂无学生账号</div>
      <table v-else class="table" data-testid="admin-users-table">
        <thead>
          <tr>
            <th>ID</th>
            <th>昵称</th>
            <th>高校</th>
            <th>认证等级</th>
            <th>信誉分 / 等级</th>
            <th>累计冻结</th>
            <th>状态</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in records" :key="row.id" :data-user-row="row.id">
            <td>#{{ row.id }}</td>
            <td><strong>{{ row.nickname }}</strong></td>
            <td>{{ schoolName(row.schoolCode) }}</td>
            <td>Lv{{ row.verifyLevel }}</td>
            <td>
              <span :class="{ 'is-low-credit': row.creditScore < 60 }">{{ row.creditScore }}</span>
              <CreditLevelBadge :level="row.creditLevel" :fallback-score="row.creditScore" compact style="margin-left: 6px" />
            </td>
            <td>{{ row.freezeCount ?? 0 }} 次</td>
            <td>
              <span class="badge" :class="row.status === 2 ? 'badge-danger' : 'badge-ok'">
                {{ row.status === 2 ? '已封禁' : '正常' }}
              </span>
            </td>
            <td>
              <button
                v-if="row.status === 1"
                type="button"
                class="btn btn-danger"
                :disabled="busy"
                :data-ban-row="row.id"
                @click="changeStatus(2, row.id)"
              >
                封禁
              </button>
              <button
                v-else
                type="button"
                class="btn btn-ok"
                :disabled="busy"
                :data-unban-row="row.id"
                @click="changeStatus(1, row.id)"
              >
                解封
              </button>
            </td>
          </tr>
        </tbody>
      </table>

      <div v-if="total > size" class="pager">
        <button type="button" class="btn" :disabled="page <= 1 || loadingList" @click="loadUsers(page - 1)">上一页</button>
        <span>第 {{ page }} / {{ Math.ceil(total / size) }} 页</span>
        <button type="button" class="btn" :disabled="page * size >= total || loadingList" @click="loadUsers(page + 1)">下一页</button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.users {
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

.panel-title {
  margin: 0 0 6px;
  font-size: 15px;
  color: #1f1f24;
}

.panel-desc {
  margin: 0 0 16px;
  font-size: 13px;
  color: #969799;
}

.toolbar,
.filters {
  display: flex;
  gap: 10px;
  align-items: center;
}

.list-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.id-input,
.select {
  height: 34px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  font-size: 13px;
  background: #fff;
}

.id-input {
  width: 200px;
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

.btn:disabled {
  opacity: 0.5;
  cursor: default;
}

.btn-danger {
  border-color: #ee0a24;
  color: #ee0a24;
}

.btn-ok {
  border-color: #07c160;
  color: #07c160;
}

.card-row {
  display: flex;
  gap: 16px;
  margin-top: 16px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f7f8fa;
  font-size: 13px;
}

.result {
  margin: 14px 0 0;
  font-size: 13px;
}

.result.is-ok {
  color: #078344;
}

.result.is-error {
  color: #cf1322;
}

.empty {
  padding: 28px 0;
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
}

.table th {
  color: #969799;
  font-weight: 500;
}

.is-low-credit {
  color: #cf1322;
  font-weight: 600;
}

.badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
}

.badge-ok {
  background: #e8fff1;
  color: #078344;
}

.badge-danger {
  background: #fff1f0;
  color: #cf1322;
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
