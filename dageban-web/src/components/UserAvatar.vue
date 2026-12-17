<script setup>
import { computed } from 'vue'

const props = defineProps({
  src: { type: String, default: '' },
  name: { type: String, default: '' },
  size: { type: Number, default: 56 }
})

const PALETTE = ['#ff6b3d', '#ffb347', '#4fc08d', '#3b82f6', '#a855f7', '#ec4899']
const initial = computed(() => (props.name || '?').trim().charAt(0).toUpperCase() || '?')
const color = computed(() => PALETTE[[...(props.name || '?')].reduce((sum, c) => sum + c.charCodeAt(0), 0) % PALETTE.length])
const style = computed(() => ({ width: `${props.size}px`, height: `${props.size}px`, fontSize: `${Math.round(props.size * 0.42)}px` }))
</script>

<template>
  <van-image v-if="src" :src="src" round fit="cover" :width="size" :height="size" class="user-avatar">
    <template #error><span class="avatar-fallback" :style="[style, { background: color }]">{{ initial }}</span></template>
  </van-image>
  <span v-else class="avatar-fallback" :style="[style, { background: color }]" data-testid="avatar-fallback">{{ initial }}</span>
</template>

<style scoped>
.avatar-fallback {
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  color: #fff;
  font-weight: 600;
  flex-shrink: 0;
}

.user-avatar {
  flex-shrink: 0;
}
</style>
