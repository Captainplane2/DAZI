<script setup>
import { onMounted, ref } from 'vue'
import { fetchHealth } from '@/api/health'

const status = ref('loading')
const service = ref('')
const latency = ref(0)
const error = ref(null)

async function check() {
  status.value = 'loading'
  error.value = null
  const startedAt = performance.now()
  try {
    const data = await fetchHealth()
    service.value = data?.service || ''
    latency.value = Math.round(performance.now() - startedAt)
    status.value = 'ok'
  } catch (e) {
    error.value = e
    status.value = 'fail'
  }
}

onMounted(check)
defineExpose({ check })
</script>

<template>
  <div class="health-card" :class="`is-${status}`" data-testid="health-card">
    <div class="health-head">
      <span class="health-dot" />
      <span class="health-title">后端健康检查</span>
      <span class="health-path">GET /api/health</span>
    </div>
    <div class="health-body">
      <template v-if="status === 'loading'">正在连接服务端…</template>
      <template v-else-if="status === 'ok'">
        <div>连接正常 · code=0 · message=ok</div>
        <div class="health-meta">服务：{{ service }} · 耗时 {{ latency }} ms</div>
      </template>
      <template v-else>
        <div>连接失败（code={{ error?.code }}）</div>
        <div class="health-meta">{{ error?.message }}</div>
      </template>
    </div>
    <button type="button" class="health-retry" :disabled="status === 'loading'" @click="check">重新检测</button>
  </div>
</template>

<style scoped>
.health-card {
  position: relative;
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 4px 14px rgba(31, 31, 36, 0.06);
  font-size: 13px;
  color: #3c3c43;
}

.health-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.health-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #c8c9cc;
}

.is-ok .health-dot {
  background: #07c160;
  box-shadow: 0 0 0 4px rgba(7, 193, 96, 0.15);
}

.is-fail .health-dot {
  background: #ee0a24;
  box-shadow: 0 0 0 4px rgba(238, 10, 36, 0.12);
}

.health-title {
  font-weight: 600;
  color: #1f1f24;
}

.health-path {
  margin-left: auto;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  color: #969799;
}

.health-meta {
  margin-top: 4px;
  color: #969799;
  font-size: 12px;
}

.health-retry {
  margin-top: 10px;
  padding: 4px 12px;
  border: 1px solid var(--dz-primary);
  border-radius: 999px;
  background: transparent;
  color: var(--dz-primary);
  font-size: 12px;
  cursor: pointer;
}

.health-retry:disabled {
  opacity: 0.5;
  cursor: default;
}
</style>
