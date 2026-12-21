<script setup>
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { showSuccessToast } from 'vant'
import 'vant/es/toast/style'
import { useNotificationStore } from '@/stores/notifications'
import { sanitizeStudentNoticeContent } from '@/constants/credit'
import { formatDateTime } from '@/constants/gatherings'

const router = useRouter()
const notifications = useNotificationStore()

function routeForNotice(item) {
  // POST_REMOVED 与 GATHERING_REMOVED 仅展示提醒，不跳已下架动态或被移出聊天室
  if (item.type === 'POST_REMOVED' || item.type === 'GATHERING_REMOVED') return null
  if (item.type === 'ATTENDANCE_PENALTY' || item.type === 'REPUTATION_RECOVERED') return { name: 'credit-logs' }
  if (item.type === 'FRIEND_REQUEST') return { name: 'friends', query: { tab: 'pending' } }
  if (item.type === 'FRIEND_INVITE' && item.refId) {
    return { name: 'gathering-detail', params: { id: item.refId } }
  }
  return null
}

function noticeHint(item) {
  if (item.type === 'FRIEND_REQUEST') return '查看好友申请 →'
  if (item.type === 'FRIEND_INVITE' && item.refId) return '查看受邀组局 →'
  if (item.type === 'ATTENDANCE_PENALTY' || item.type === 'REPUTATION_RECOVERED') return '查看信誉记录 →'
  if (item.type === 'POST_REMOVED') return '违规下架提醒'
  if (item.type === 'GATHERING_REMOVED') return '本局移出提醒（不影响信誉）'
  return ''
}

function displayContent(item) {
  return sanitizeStudentNoticeContent(item.type, item.content)
}

async function onMarkOne(item) {
  if (item.isRead === 0) {
    try {
      await notifications.markRead([item.id])
    } catch {
      // 全局处理
    }
  }
  const target = routeForNotice(item)
  if (target) router.push(target)
}

async function onMarkAll() {
  if (notifications.unreadCount === 0) return
  try {
    await notifications.markAllRead()
    showSuccessToast('已全部标为已读')
  } catch {
    // 全局处理
  }
}

onMounted(() => {
  notifications.fetchList()
})
</script>

<template>
  <div class="messages-page">
    <section class="section-head">
      <div class="head-left">
        <span>站内通知（{{ notifications.total }}）</span>
        <span class="ws-dot" :class="{ 'is-online': notifications.connected }" data-testid="ws-notify-status">
          {{ notifications.connected ? '实时在线' : '轮询同步' }}
        </span>
      </div>
      <div class="head-actions">
        <button
          v-if="notifications.unreadCount > 0"
          type="button"
          class="action-btn is-primary"
          data-testid="mark-all-read"
          @click="onMarkAll"
        >
          全部已读 ({{ notifications.unreadCount }})
        </button>
        <button type="button" class="action-btn" :disabled="notifications.loading" @click="notifications.fetchList()">刷新</button>
      </div>
    </section>

    <div v-if="notifications.loading && notifications.records.length === 0" class="center-pad">
      <van-loading>加载通知中…</van-loading>
    </div>
    <van-empty v-else-if="notifications.records.length === 0" description="暂时还没有新通知" />
    <ul v-else class="notice-list" data-testid="notification-list">
      <li
        v-for="item in notifications.records"
        :key="item.id"
        class="notice-card"
        :class="{ 'is-unread': item.isRead === 0 }"
        :data-notice-id="item.id"
        @click="onMarkOne(item)"
      >
        <div class="notice-row">
          <div class="notice-title">
            <span v-if="item.isRead === 0" class="unread-dot" data-testid="unread-dot" />
            <strong>{{ item.title }}</strong>
          </div>
          <span class="notice-time">{{ formatDateTime(item.createdAt) }}</span>
        </div>
        <p class="notice-content">{{ displayContent(item) }}</p>
        <div v-if="noticeHint(item)" class="notice-hint" :class="{ 'is-muted': item.type === 'POST_REMOVED' || item.type === 'GATHERING_REMOVED' }" data-testid="notice-hint">
          {{ noticeHint(item) }}
        </div>
      </li>
    </ul>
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
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #323233;
}

.head-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ws-dot {
  padding: 2px 7px;
  border-radius: 999px;
  background: #f2f3f5;
  color: #969799;
  font-size: 11px;
  font-weight: 500;
}

.ws-dot.is-online {
  background: #e8fff1;
  color: #07c160;
}

.head-actions {
  display: flex;
  gap: 6px;
}

.action-btn {
  padding: 4px 10px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.action-btn.is-primary {
  border-color: var(--dz-primary);
  color: var(--dz-primary);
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
  cursor: pointer;
}

.notice-card.is-unread {
  border-left: 3px solid var(--dz-primary);
}

.notice-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: #1f1f24;
}

.notice-title {
  display: flex;
  align-items: center;
  gap: 6px;
}

.unread-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #ee0a24;
  flex-shrink: 0;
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

.notice-hint {
  margin-top: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--dz-primary);
}

.notice-hint.is-muted {
  color: #969799;
  font-weight: 500;
}
</style>
