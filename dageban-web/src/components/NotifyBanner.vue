<script setup>
import { useRouter } from 'vue-router'
import { useNotificationStore } from '@/stores/notifications'

const router = useRouter()
const notifications = useNotificationStore()

function openNotice() {
  notifications.dismissBanner()
  router.push({ name: 'messages' })
}
</script>

<template>
  <transition name="van-slide-down">
    <div v-if="notifications.banner" class="notify-banner" data-testid="notify-banner" @click="openNotice">
      <div class="banner-body">
        <strong>🔔 {{ notifications.banner.title }}</strong>
        <span>{{ notifications.banner.content }}</span>
      </div>
      <button type="button" class="banner-close" aria-label="关闭提醒" @click.stop="notifications.dismissBanner">×</button>
    </div>
  </transition>
</template>

<style scoped>
.notify-banner {
  position: sticky;
  top: 46px;
  z-index: 20;
  margin: 8px 12px 0;
  padding: 10px 12px;
  border-radius: 12px;
  background: #1f1f24;
  color: #fff;
  box-shadow: 0 8px 24px rgba(31, 31, 36, 0.25);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  cursor: pointer;
}

.banner-body {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  font-size: 12px;
}

.banner-body strong {
  font-size: 13px;
}

.banner-body span {
  opacity: 0.85;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.banner-close {
  border: none;
  background: transparent;
  color: #fff;
  font-size: 18px;
  line-height: 1;
  opacity: 0.7;
  cursor: pointer;
}
</style>
