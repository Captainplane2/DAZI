<script setup>
import { computed } from 'vue'
import { creditLevelMeta } from '@/constants/credit'

const props = defineProps({
  level: { type: String, default: '' },
  fallbackScore: { type: Number, default: null },
  compact: { type: Boolean, default: false }
})

const meta = computed(() => creditLevelMeta(props.level, props.fallbackScore))
</script>

<template>
  <span
    class="credit-pill"
    :class="[`tone-${meta.tone}`, { 'is-compact': compact }]"
    :data-credit-level="meta.code"
    data-testid="credit-level-badge"
  >
    {{ meta.label }}
  </span>
</template>

<style scoped>
.credit-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
  white-space: nowrap;
}

.credit-pill.is-compact {
  padding: 1px 6px;
  font-size: 10px;
}

.tone-gold {
  background: linear-gradient(135deg, #fff5d6, #ffe399);
  color: #8c5a00;
  border: 1px solid #f0c252;
}

.tone-green {
  background: #e8fff1;
  color: #078344;
}

.tone-blue {
  background: #edf5ff;
  color: #1664d8;
}

.tone-amber {
  background: #fff7e6;
  color: #ad6800;
}

.tone-orange {
  background: #fff1e6;
  color: #d4380d;
}

.tone-red {
  background: #fff1f0;
  color: #cf1322;
  border: 1px solid #ffa39e;
}
</style>
