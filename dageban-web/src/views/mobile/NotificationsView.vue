<script setup>
import { onMounted, ref } from 'vue'
import { getNotifications } from '@/api/verify'
import { formatDateTime } from '@/constants/gatherings'

const records = ref([])
const total = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await getNotifications({ page: 1, size: 30 })
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 全局处理
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="messages-page">
    <section class="section-head">
      <span>站内通知（{{ total }}）</span>
      <button type="button" class="refresh-btn" :disabled="loading" @click="load">刷新</button>
    </section>

    <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载通知中…</van-loading></div>
    <van-empty v-else-if="records.length === 0" description="暂时还没有新通知" />
    <ul v-else class="notice-list" data-testid="notification-list">
      <li v-for="item in records" :key="item.id" class="notice-card">
        <div class="notice-row">
          <strong>{{ item.title }}</strong>
          <span class="notice-time">{{ formatDateTime(item.createdAt) }}</span>
        </div>
        <p class="notice-content">{{ item.content }}</p>
      </li>
    </ul>

    <div class="ws-hint">实时通知推送（/ws/notify）与组局临时聊天室将在 #7 切片接入。</div>
  </div>
</template>

<style scoped>
.messages-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  color: #323233;
}

.refresh-btn {
  padding: 4px 12px;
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
  padding: 48px 0;
}

.notice-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.notice-card {
  padding: 12px 14px;
  border-radius: 12px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(31, 31, 36, 0.05);
}

.notice-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: #1f1f24;
}

.notice-time {
  font-size: 11px;
  color: #969799;
}

.notice-content {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.5;
  color: #646566;
}

.ws-hint {
  padding: 10px 12px;
  border-radius: 10px;
  background: #fff7e6;
  color: #ad6800;
  font-size: 12px;
  text-align: center;
}
</style>
