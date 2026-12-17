<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

function logout() {
  auth.clear()
  router.replace({ name: 'admin-login' })
}

const menus = computed(() =>
  (router.options.routes.find((r) => r.path === '/admin')?.children || [])
    .filter((child) => child.meta?.menu)
    .map((child) => ({ name: child.name, title: child.meta.title, icon: child.meta.icon, issue: child.meta.issue }))
)
</script>

<template>
  <div class="admin-layout" data-layout="admin">
    <aside class="admin-sider">
      <div class="admin-brand">
        <span class="admin-logo">搭</span>
        <div>
          <div class="admin-brand-name">搭个伴</div>
          <div class="admin-brand-sub">管理后台</div>
        </div>
      </div>
      <nav class="admin-menu">
        <router-link
          v-for="item in menus"
          :key="item.name"
          :to="{ name: item.name }"
          class="admin-menu-item"
          exact-active-class="is-active"
        >
          <span class="admin-menu-icon">{{ item.icon }}</span>
          <span>{{ item.title }}</span>
          <span v-if="item.issue" class="admin-menu-issue">{{ item.issue }}</span>
        </router-link>
      </nav>
    </aside>
    <section class="admin-main">
      <header class="admin-header">
        <h1 class="admin-title">{{ route.meta.title }}</h1>
        <div class="admin-header-actions">
          <router-link to="/" class="admin-header-link">移动端预览 →</router-link>
          <template v-if="auth.profile">
            <span class="admin-user">{{ auth.profile.email }}</span>
            <button type="button" class="admin-logout" data-testid="admin-logout" @click="logout">退出</button>
          </template>
        </div>
      </header>
      <main class="admin-content">
        <router-view />
      </main>
    </section>
  </div>
</template>

<style scoped>
.admin-layout {
  display: flex;
  min-width: 1024px;
  min-height: 100vh;
  background: #f3f4f7;
}

.admin-sider {
  flex: 0 0 232px;
  background: #1f1f24;
  color: #c9cad3;
  display: flex;
  flex-direction: column;
}

.admin-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  height: 64px;
  padding: 0 20px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}

.admin-logo {
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: grid;
  place-items: center;
  background: var(--dz-primary);
  color: #fff;
  font-weight: 700;
}

.admin-brand-name {
  color: #fff;
  font-weight: 600;
  font-size: 16px;
}

.admin-brand-sub {
  font-size: 12px;
  opacity: 0.6;
}

.admin-menu {
  padding: 12px 10px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.admin-menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  color: inherit;
  text-decoration: none;
  font-size: 14px;
  transition: background 0.15s;
}

.admin-menu-item:hover {
  background: rgba(255, 255, 255, 0.06);
}

.admin-menu-item.is-active {
  background: var(--dz-primary);
  color: #fff;
}

.admin-menu-icon {
  width: 18px;
  text-align: center;
}

.admin-menu-issue {
  margin-left: auto;
  font-size: 11px;
  opacity: 0.55;
}

.admin-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.admin-header {
  height: 64px;
  padding: 0 28px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #ebedf0;
}

.admin-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1f1f24;
}

.admin-header-link {
  font-size: 13px;
  color: var(--dz-primary);
  text-decoration: none;
}

.admin-header-actions {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
}

.admin-user {
  color: #646566;
}

.admin-logout {
  padding: 4px 12px;
  border: 1px solid #dcdee0;
  border-radius: 6px;
  background: #fff;
  color: #646566;
  cursor: pointer;
}

.admin-content {
  padding: 24px 28px;
}
</style>
