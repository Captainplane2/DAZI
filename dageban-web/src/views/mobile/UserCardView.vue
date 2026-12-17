<script setup>
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { getUserCard } from '@/api/user'
import { ErrorCode } from '@/api/errorCodes'
import { schoolName } from '@/constants/schools'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'

const route = useRoute()
const auth = useAuthStore()
const card = ref(null)
const state = ref('loading')

async function load(id) {
  state.value = 'loading'
  card.value = null
  try {
    card.value = await getUserCard(id, { silent: true })
    state.value = 'ok'
  } catch (error) {
    state.value = error.code === ErrorCode.NOT_FOUND ? 'missing' : 'error'
  }
}

watch(() => route.params.id, (id) => id && load(id), { immediate: true })
</script>

<template>
  <div class="card-page">
    <div v-if="state === 'loading'" class="card-loading"><van-loading>加载中…</van-loading></div>
    <van-empty v-else-if="state === 'missing'" image="search" description="用户不存在" />
    <van-empty v-else-if="state === 'error'" image="network" description="名片加载失败">
      <van-button round size="small" type="primary" @click="load(route.params.id)">重试</van-button>
    </van-empty>
    <section v-else class="user-card" data-testid="user-card">
      <UserAvatar :src="card.avatar" :name="card.nickname" :size="80" />
      <h2 class="card-name">{{ card.nickname }}</h2>
      <div class="card-school">{{ schoolName(card.schoolCode) }}</div>
      <VerifyBadge :verify-level="card.verifyLevel" :school-code="card.schoolCode" :gender="card.gender" />
      <p v-if="auth.profile?.id === card.id" class="card-self">这是你的公开名片，他人仅能看到以上信息</p>
    </section>
  </div>
</template>

<style scoped>
.card-loading {
  display: grid;
  place-items: center;
  padding: 80px 0;
}

.user-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 32px 16px;
  border-radius: 18px;
  background: #fff;
  box-shadow: 0 4px 14px rgba(31, 31, 36, 0.06);
}

.card-name {
  margin: 8px 0 0;
  font-size: 20px;
  color: #1f1f24;
}

.card-school {
  font-size: 13px;
  color: #646566;
}

.card-self {
  margin: 12px 0 0;
  font-size: 12px;
  color: #969799;
}
</style>
