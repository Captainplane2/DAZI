<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listMyGatherings } from '@/api/gathering'
import { useAuthStore } from '@/stores/auth'
import GatheringCard from '@/components/GatheringCard.vue'

const router = useRouter()
const auth = useAuthStore()

const records = ref([])
const total = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await listMyGatherings({ page: 1, size: 30 })
    records.value = res?.records || []
    total.value = res?.total || 0
  } catch {
    // 全局处理
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="mine-page">
    <div class="mine-head">
      <span>共参与 {{ total }} 个组局</span>
      <van-button size="mini" round type="primary" @click="router.push({ name: 'gathering-publish' })">+ 发起新局</van-button>
    </div>

    <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载中…</van-loading></div>
    <van-empty v-else-if="records.length === 0" description="你还没有发起或报名任何组局">
      <van-button round size="small" type="primary" to="/">去组局广场看看</van-button>
    </van-empty>
    <div v-else class="card-list" data-testid="my-gatherings-list">
      <GatheringCard
        v-for="item in records"
        :key="item.id"
        :gathering="item"
        :role-tag="item.initiatorId === auth.profile?.id ? '我发起的' : '我报名的'"
        @open="(id) => router.push({ name: 'gathering-detail', params: { id } })"
      />
    </div>
  </div>
</template>

<style scoped>
.mine-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mine-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: #646566;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 48px 0;
}

.card-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
</style>
