<script setup>
import { ref } from 'vue'
import { getUserCard, updateUserStatus } from '@/api/user'
import { schoolName } from '@/constants/schools'

const userId = ref('')
const card = ref(null)
const message = ref(null)
const busy = ref(false)

function validId() {
  const id = userId.value.trim()
  if (!/^\d+$/.test(id)) {
    message.value = { type: 'error', text: '请输入有效的用户 ID（正整数）' }
    return null
  }
  return id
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

function changeStatus(status) {
  const id = validId()
  if (!id) return
  run(async () => {
    await updateUserStatus(id, status, { silent: true })
    message.value = { type: 'ok', text: status === 2 ? `用户 ${id} 已封禁，其下一次请求将被拒绝（40301）` : `用户 ${id} 已解封` }
  })
}
</script>

<template>
  <div class="users">
    <div class="panel">
      <h3 class="panel-title">账号封禁 / 解封</h3>
      <p class="panel-desc">按用户 ID 操作：封禁立即写透缓存，该学生下一次任意请求返回 40301 并被强制退出。仅可操作学生账号。</p>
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
    <div class="panel panel-muted">用户检索列表（<code>GET /api/admin/users</code>）将在 #13 切片实现。</div>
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

.panel-muted {
  color: #969799;
  font-size: 13px;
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

.toolbar {
  display: flex;
  gap: 10px;
}

.id-input {
  width: 200px;
  height: 34px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  font-size: 14px;
}

.btn {
  height: 34px;
  padding: 0 16px;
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
  color: #07c160;
}

.result.is-error {
  color: #ee0a24;
}
</style>
