<script setup>
import HealthCard from '@/components/HealthCard.vue'

const env = [
  { label: '运行模式', value: import.meta.env.MODE },
  { label: '接口前缀', value: import.meta.env.VITE_API_BASE || '同域（/api、/ws 由 Vite / Nginx 反代）' },
  { label: '统一响应', value: '{ code, message, data } · 分页 { records, total, page, size }' },
  { label: '鉴权方式', value: 'Authorization: Bearer <jwt>；WebSocket ?token=<jwt>' }
]

const roadmap = [
  { issue: '#4', title: '学信网最小隐私自动核验与后台人工审核台' },
  { issue: '#11', title: '局后评价与举报聊天取证裁决' },
  { issue: '#13', title: '用户检索、动态下架与敏感词库治理' }
]
</script>

<template>
  <div class="dashboard">
    <div class="panel">
      <h3 class="panel-title">服务连通性</h3>
      <HealthCard />
    </div>
    <div class="panel">
      <h3 class="panel-title">联调约定</h3>
      <dl class="env-list">
        <template v-for="item in env" :key="item.label">
          <dt>{{ item.label }}</dt>
          <dd>{{ item.value }}</dd>
        </template>
      </dl>
    </div>
    <div class="panel panel-wide">
      <h3 class="panel-title">后台模块落地计划</h3>
      <ul class="roadmap">
        <li v-for="item in roadmap" :key="item.issue">
          <span class="roadmap-issue">{{ item.issue }}</span>{{ item.title }}
        </li>
      </ul>
    </div>
  </div>
</template>

<style scoped>
.dashboard {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 20px;
}

.panel {
  padding: 20px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.04);
}

.panel-wide {
  grid-column: 1 / -1;
}

.panel-title {
  margin: 0 0 14px;
  font-size: 15px;
  color: #1f1f24;
}

.panel :deep(.health-card) {
  box-shadow: none;
  padding: 0;
}

.env-list {
  display: grid;
  grid-template-columns: 88px 1fr;
  row-gap: 10px;
  margin: 0;
  font-size: 13px;
}

.env-list dt {
  color: #969799;
}

.env-list dd {
  margin: 0;
  color: #3c3c43;
  word-break: break-all;
}

.roadmap {
  margin: 0;
  padding: 0;
  list-style: none;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  font-size: 13px;
  color: #3c3c43;
}

.roadmap-issue {
  display: inline-block;
  min-width: 36px;
  margin-right: 8px;
  color: var(--dz-primary);
  font-weight: 600;
}
</style>
