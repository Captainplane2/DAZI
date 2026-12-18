<script setup>
import { computed } from 'vue'
import UserAvatar from './UserAvatar.vue'

const props = defineProps({
  members: { type: Array, default: () => [] },
  maxPeople: { type: Number, default: 4 },
  currentPeople: { type: Number, default: 1 },
  size: { type: Number, default: 36 },
  clickable: { type: Boolean, default: false }
})

const emit = defineEmits(['select-member'])

const remaining = computed(() => Math.max(0, props.maxPeople - Math.max(props.currentPeople, props.members.length)))
const emptyCount = computed(() => Math.max(0, props.maxPeople - props.members.length))
</script>

<template>
  <div class="slots-wrap" data-testid="avatar-slots">
    <div class="slots">
      <div
        v-for="member in members"
        :key="member.userId"
        class="slot slot-filled"
        :class="{ 'is-clickable': clickable }"
        :title="member.nickname"
        @click.stop="clickable && emit('select-member', member.userId)"
      >
        <UserAvatar :src="member.avatar || ''" :name="member.nickname" :size="size" />
        <span v-if="member.role === 1" class="host-badge">局主</span>
        <span v-else-if="member.verifyLevel >= 2" class="lv2-dot" title="Lv2 已核验">✓</span>
      </div>
      <div
        v-for="n in emptyCount"
        :key="`empty-${n}`"
        class="slot slot-empty"
        :style="{ width: `${size}px`, height: `${size}px` }"
        data-testid="empty-slot"
      >
        +
      </div>
    </div>
    <span class="slot-summary" :class="{ 'is-full': remaining === 0 }" data-testid="slot-summary">
      {{ remaining > 0 ? `还差 ${remaining} 人` : '已满员' }}（{{ currentPeople }}/{{ maxPeople }}）
    </span>
  </div>
</template>

<style scoped>
.slots-wrap {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.slots {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.slot {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.slot-filled.is-clickable {
  cursor: pointer;
}

.slot-empty {
  border: 1.5px dashed #dcdee0;
  border-radius: 50%;
  color: #c8c9cc;
  font-size: 16px;
  font-weight: 500;
  background: #fafafa;
}

.host-badge {
  position: absolute;
  bottom: -4px;
  left: 50%;
  transform: translateX(-50%);
  padding: 0 4px;
  border-radius: 6px;
  background: var(--dz-primary);
  color: #fff;
  font-size: 9px;
  line-height: 14px;
  white-space: nowrap;
}

.lv2-dot {
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  background: #07c160;
  color: #fff;
  font-size: 9px;
  display: grid;
  place-items: center;
  border: 1.5px solid #fff;
}

.slot-summary {
  font-size: 12px;
  font-weight: 600;
  color: var(--dz-primary);
}

.slot-summary.is-full {
  color: #969799;
}
</style>
