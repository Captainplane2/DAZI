<script setup>
import { computed } from 'vue'
import {
  categoryIcon,
  costTypeLabel,
  formatDistance,
  formatTimeRange,
  gatheringStatusMeta,
  genderLimitLabel,
  schoolScopeLabel
} from '@/constants/gatherings'
import { schoolShortName } from '@/constants/schools'
import AvatarSlots from './AvatarSlots.vue'
import VerifyBadge from './VerifyBadge.vue'

const props = defineProps({
  gathering: { type: Object, required: true },
  roleTag: { type: String, default: '' }
})

const emit = defineEmits(['open'])

const statusMeta = computed(() => gatheringStatusMeta(props.gathering.status))
const host = computed(() => (props.gathering.members || []).find((m) => m.role === 1) || null)
const budgetText = computed(() => {
  const base = costTypeLabel(props.gathering.costType)
  if (props.gathering.budgetPerPerson != null && Number(props.gathering.budgetPerPerson) > 0) {
    return `${base} · 人均约 ¥${props.gathering.budgetPerPerson}`
  }
  return base
})
const distanceText = computed(() => formatDistance(props.gathering.distanceMeters))
</script>

<template>
  <article class="g-card" :data-gathering-id="gathering.id" data-testid="gathering-card" @click="emit('open', gathering.id)">
    <div class="g-head">
      <div class="g-tags">
        <span class="cat-pill">{{ categoryIcon(gathering.category) }} {{ gathering.category }}</span>
        <van-tag :type="statusMeta.type" round>{{ statusMeta.label }}</van-tag>
        <van-tag v-if="roleTag" type="primary" plain round>{{ roleTag }}</van-tag>
        <van-tag v-if="gathering.genderLimit !== 0" type="warning" plain round>{{ genderLimitLabel(gathering.genderLimit) }}</van-tag>
        <van-tag v-if="gathering.schoolScope === 1" plain round>{{ schoolShortName(gathering.initiatorSchool) }}本校</van-tag>
      </div>
      <span v-if="distanceText" class="g-dist" data-testid="gathering-distance">{{ distanceText }}</span>
    </div>

    <h3 class="g-title">{{ gathering.title }}</h3>

    <div class="g-meta">
      <div>🕒 {{ formatTimeRange(gathering.startTime, gathering.endTime) }}</div>
      <div>📍 {{ gathering.locationName }}</div>
      <div>💰 {{ budgetText }} · {{ schoolScopeLabel(gathering.schoolScope) }}</div>
    </div>

    <div v-if="host" class="g-host">
      <span class="host-name">发起人：{{ host.nickname }}</span>
      <VerifyBadge :verify-level="host.verifyLevel" :school-code="host.schoolCode" :gender="host.gender" />
    </div>

    <div class="g-slots">
      <AvatarSlots
        :members="gathering.members || []"
        :max-people="gathering.maxPeople"
        :current-people="gathering.currentPeople"
        :size="32"
      />
    </div>
  </article>
</template>

<style scoped>
.g-card {
  padding: 14px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 12px rgba(31, 31, 36, 0.05);
  cursor: pointer;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.g-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.g-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

.cat-pill {
  font-size: 12px;
  font-weight: 600;
  color: #1f1f24;
  background: #fff4ef;
  padding: 2px 8px;
  border-radius: 999px;
}

.g-dist {
  font-size: 12px;
  color: #646566;
  white-space: nowrap;
}

.g-title {
  margin: 0;
  font-size: 16px;
  color: #1f1f24;
  line-height: 1.4;
}

.g-meta {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: #646566;
}

.g-host {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12px;
  color: #646566;
}

.g-slots {
  padding-top: 8px;
  border-top: 1px solid #f2f3f5;
}
</style>
