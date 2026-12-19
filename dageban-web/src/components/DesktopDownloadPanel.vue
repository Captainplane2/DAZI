<script setup>
import { onMounted, ref } from 'vue'
import QRCode from 'qrcode'

const apkUrl = new URL(import.meta.env.VITE_APK_DOWNLOAD_URL || '/download/dageban.apk', window.location.origin).href
const appVersion = import.meta.env.VITE_APP_VERSION || '0.1.0-beta'
const qrDataUrl = ref('')

onMounted(async () => {
  try {
    qrDataUrl.value = await QRCode.toDataURL(apkUrl, { width: 184, margin: 1, color: { dark: '#1f1f24', light: '#ffffff' } })
  } catch {
    qrDataUrl.value = ''
  }
})
</script>

<template>
  <div class="download-panel">
    <div class="brand">
      <span class="brand-logo">搭</span>
      <div>
        <h1 class="brand-name">搭个伴</h1>
        <p class="brand-slogan">岳麓山大学城三校轻量组局小站</p>
      </div>
    </div>
    <p class="intro">湖大 · 中南 · 湖师大，随手开一个 2～8 人小局，约饭、打球、自习、出游都能找到同频搭子。</p>
    <div class="qr-card">
      <img v-if="qrDataUrl" :src="qrDataUrl" alt="Android 安装包下载二维码" class="qr-img" data-testid="apk-qr" />
      <div v-else class="qr-img qr-placeholder">二维码生成中</div>
      <div class="qr-text">
        <strong>扫码下载 Android 客户端</strong>
        <span class="version-line" data-testid="apk-version">版本：v{{ appVersion }} · Android 8.0+（Capacitor 5）</span>
        <span>支持持久登录、原生定位、系统通知栏与实时聊天室</span>
        <a :href="apkUrl" class="apk-link" download data-testid="apk-download-link">直接下载 APK 安装包 →</a>
      </div>
    </div>
    <p class="hint">iPhone 用户请用 Safari 打开本站，点击「分享 → 添加到主屏幕」即可全屏使用。</p>
    <router-link to="/admin" class="admin-entry">管理员入口 →</router-link>
  </div>
</template>

<style scoped>
.download-panel {
  color: #1f1f24;
}

.brand {
  display: flex;
  align-items: center;
  gap: 14px;
}

.brand-logo {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  display: grid;
  place-items: center;
  background: var(--dz-primary);
  color: #fff;
  font-size: 26px;
  font-weight: 700;
  box-shadow: 0 8px 20px rgba(255, 107, 61, 0.35);
}

.brand-name {
  margin: 0;
  font-size: 28px;
}

.brand-slogan {
  margin: 4px 0 0;
  font-size: 14px;
  color: #646566;
}

.intro {
  margin: 24px 0;
  font-size: 14px;
  line-height: 1.8;
  color: #3c3c43;
}

.qr-card {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 14px;
  padding: 18px;
  background: #fff;
  border-radius: 18px;
  box-shadow: 0 10px 30px rgba(31, 31, 36, 0.08);
}

.qr-img {
  width: 184px;
  height: 184px;
}

.qr-placeholder {
  display: grid;
  place-items: center;
  background: #f7f8fa;
  color: #969799;
  font-size: 13px;
}

.qr-text {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 13px;
  color: #646566;
}

.qr-text strong {
  font-size: 15px;
  color: #1f1f24;
}

.version-line {
  font-size: 12px;
  color: #969799;
}

.apk-link {
  margin-top: 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--dz-primary);
  text-decoration: none;
}

.hint {
  margin: 18px 0 10px;
  font-size: 12px;
  color: #969799;
  line-height: 1.6;
}

.admin-entry {
  font-size: 13px;
  color: var(--dz-primary);
  text-decoration: none;
}
</style>
