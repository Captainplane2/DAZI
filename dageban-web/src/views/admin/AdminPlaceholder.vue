<script setup>
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <div class="admin-placeholder">
    <template v-if="route.meta.notFound">
      <h3>404 · 页面不存在</h3>
      <router-link :to="{ name: 'admin-dashboard' }">返回运行概览</router-link>
    </template>
    <template v-else>
      <h3>{{ route.meta.title }}</h3>
      <p>该模块将在 {{ route.meta.issue }} 切片中实现，当前仅为宽屏后台路由壳。</p>
    </template>
  </div>
</template>

<style scoped>
.admin-placeholder {
  padding: 48px;
  background: #fff;
  border-radius: 12px;
  text-align: center;
  color: #646566;
}

.admin-placeholder h3 {
  margin: 0 0 10px;
  color: #1f1f24;
}

.admin-placeholder a {
  color: var(--dz-primary);
}
</style>
