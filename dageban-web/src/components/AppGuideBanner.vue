<script setup>
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import { showDialog } from 'vant'
import 'vant/es/dialog/style'
import { isIosBrowser, isNative, isStandalonePwa } from '@/platform/native'

const props = defineProps({
  /** 仅在手机 H5 或显式强制显示时出现（Capacitor 原生 App 内自动隐藏） */
  forceShow: { type: Boolean, default: false }
})

const route = useRoute()
const dismissed = ref(false)
const ios = computed(() => isIosBrowser())
const apkUrl = import.meta.env.VITE_APK_DOWNLOAD_URL || '/download/dageban.apk'
const appVersion = import.meta.env.VITE_APP_VERSION || '0.1.0-beta'
const scheme = import.meta.env.VITE_APP_SCHEME || 'dageban://'

const visible = computed(() => {
  if (dismissed.value || isNative() || isStandalonePwa()) return false
  return props.forceShow
})

function openOrDownload() {
  if (ios.value) {
    showDialog({
      title: '添加到主屏幕（iOS）',
      message: '点击 Safari 底部「分享」按钮，选择「添加到主屏幕」，即可像 App 一样全屏使用搭个伴。',
      confirmButtonText: '知道了'
    }).catch(() => {})
    return
  }
  const cleanPath = (route.fullPath || '/').replace(/^\/+/, '')
  const deepLink = `${scheme}${cleanPath}`
  const startedAt = Date.now()
  window.location.href = deepLink
  setTimeout(() => {
    if (Date.now() - startedAt < 1800 && !document.hidden) {
      window.location.href = apkUrl
    }
  }, 1200)
}
</script>

<template>
  <div v-if="visible" class="app-guide" data-testid="app-guide-banner">
    <span class="guide-logo">搭</span>
    <div class="guide-text">
      <strong>搭个伴 {{ ios ? 'H5 轻应用' : `Android ${appVersion}` }}</strong>
      <span>{{ ios ? 'Safari 点击「分享 → 添加到主屏幕」体验更佳' : 'App 支持持久登录、系统通知栏与原生定位' }}</span>
    </div>
    <button type="button" class="guide-btn" data-testid="app-guide-action" @click="openOrDownload">
      {{ ios ? '添加指引' : '打开 / 下载' }}
    </button>
    <button type="button" class="guide-close" aria-label="关闭引导" @click="dismissed = true">×</button>
  </div>
</template>

<style scoped>
.app-guide {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: #fff4ef;
  border-bottom: 1px solid #ffe0d1;
  font-size: 12px;
  color: #1f1f24;
}

.guide-logo {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  background: var(--dz-primary);
  color: #fff;
  font-weight: 700;
  flex-shrink: 0;
}

.guide-text {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.guide-text strong {
  font-size: 12px;
}

.guide-text span {
  font-size: 11px;
  color: #646566;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.guide-btn {
  padding: 5px 10px;
  border: none;
  border-radius: 999px;
  background: var(--dz-primary);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
  cursor: pointer;
}

.guide-close {
  border: none;
  background: transparent;
  color: #969799;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
}
</style>
