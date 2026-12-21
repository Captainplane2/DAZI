<script setup>
import { computed, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useDesktop } from '@/composables/useDesktop'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'
import DesktopDownloadPanel from '@/components/DesktopDownloadPanel.vue'
import DesktopPhoneShowcase from '@/components/DesktopPhoneShowcase.vue'
import NotifyBanner from '@/components/NotifyBanner.vue'
import AppGuideBanner from '@/components/AppGuideBanner.vue'
import PrivacyConsentModal from '@/components/PrivacyConsentModal.vue'
import { consentReady, hasConsent } from '@/platform/consent'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const notifications = useNotificationStore()
const { isDesktop } = useDesktop()

const title = computed(() => route.meta.title || '搭个伴')
const activeTab = computed(() => route.meta.tab || '')
const showBack = computed(() => !route.meta.tab)
const fullHeight = computed(() => Boolean(route.meta.fullHeight))
const isStudent = computed(() => auth.isLoggedIn && !auth.isAdmin)
/** PC 宽屏游客访问首页时仅作纯展示引流模型，避免无效 Tab 跳转；手机端浏览器始终直接进入完整应用 */
const isDesktopShowcase = computed(() => isDesktop.value && route.name === 'home' && !auth.isLoggedIn)

const tabs = [
  { name: 'home', to: '/', icon: 'friends-o', label: '广场' },
  { name: 'posts', to: '/posts', icon: 'photo-o', label: '动态' },
  { name: 'messages', to: '/messages', icon: 'chat-o', label: '消息' },
  { name: 'me', to: '/me', icon: 'user-o', label: '我的' }
]

notifications.setOnKicked(() => {
  router.replace({ name: 'login' }).catch(() => {})
})

const canConnectRealtime = computed(() => isStudent.value && (!consentReady.value || hasConsent.value))

watch(
  canConnectRealtime,
  (active) => {
    if (active) notifications.connect()
    else notifications.reset()
  },
  { immediate: true }
)

onBeforeUnmount(() => {
  notifications.disconnect()
})

function goBack() {
  if (window.history.length > 1) router.back()
  else router.replace('/')
}
</script>

<template>
  <div class="mobile-stage" :class="{ 'is-desktop': isDesktop }" data-layout="mobile">
    <div class="mobile-frame" data-testid="mobile-frame">
      <DesktopPhoneShowcase v-if="isDesktopShowcase" />
      <div v-else class="mobile-viewport" :class="{ 'is-full-height': fullHeight }">
        <van-nav-bar
          :title="title"
          :left-arrow="showBack"
          fixed
          placeholder
          safe-area-inset-top
          :border="false"
          @click-left="showBack && goBack()"
        />
        <AppGuideBanner v-if="!isDesktop && route.name !== 'gathering-detail' && !fullHeight" force-show />
        <NotifyBanner />
        <main class="mobile-content" :class="{ 'is-full-height': fullHeight }">
          <router-view />
        </main>
        <van-tabbar v-if="activeTab" :model-value="activeTab" fixed placeholder safe-area-inset-bottom>
          <van-tabbar-item
            v-for="tab in tabs"
            :key="tab.name"
            :name="tab.name"
            :to="tab.to"
            :icon="tab.icon"
            :badge="tab.name === 'messages' && notifications.unreadCount > 0 ? notifications.unreadCount : ''"
          >
            {{ tab.label }}
          </van-tabbar-item>
        </van-tabbar>
      </div>
    </div>
    <aside v-if="isDesktop" class="desktop-aside" data-testid="desktop-aside">
      <DesktopDownloadPanel />
    </aside>
    <PrivacyConsentModal />
  </div>
</template>

<style scoped>
.mobile-stage {
  min-height: 100vh;
  background: var(--dz-page-bg);
}

.mobile-frame {
  min-height: 100vh;
  background: var(--dz-page-bg);
}

.mobile-viewport.is-full-height {
  height: 100vh;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.mobile-content {
  padding: 12px;
}

.mobile-content.is-full-height {
  flex: 1;
  min-height: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}

/* 桌面浏览器：420px 居中手机预览框 */
.mobile-stage.is-desktop {
  box-sizing: border-box;
  height: 100vh;
  min-height: 0;
  padding: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 64px;
  overflow: hidden;
  background:
    radial-gradient(circle at 15% 20%, rgba(255, 107, 61, 0.18), transparent 40%),
    radial-gradient(circle at 85% 80%, rgba(255, 179, 71, 0.2), transparent 45%),
    #fff8f3;
}

.is-desktop .mobile-frame {
  flex: 0 0 420px;
  width: 420px;
  height: min(880px, calc(100vh - 48px));
  min-height: 0;
  border-radius: 32px;
  overflow: hidden;
  border: 10px solid #1f1f24;
  box-shadow: 0 30px 80px rgba(31, 31, 36, 0.28);
  /* 使内部 position: fixed 的 Vant 导航栏 / 标签栏相对预览框定位 */
  transform: translateZ(0);
}

.is-desktop .mobile-viewport {
  height: 100%;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.is-desktop .mobile-viewport.is-full-height {
  height: 100%;
  overflow: hidden;
}

.desktop-aside {
  flex: 0 0 300px;
}
</style>
