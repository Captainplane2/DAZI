<script setup>
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { handleFriendRequest, listFriends, removeFriend } from '@/api/friend'
import { ErrorCode } from '@/api/errorCodes'
import { formatDateTime } from '@/constants/gatherings'
import { schoolName } from '@/constants/schools'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'

const route = useRoute()
const router = useRouter()

const activeTab = ref(route.query.tab === 'pending' ? 'pending' : 'friends')
const records = ref([])
const total = ref(0)
const pendingCount = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const actingId = ref(null)

async function refreshPendingCount() {
  try {
    const res = await listFriends({ status: 0, page: 1, size: 1 }, { silent: true })
    pendingCount.value = res?.total || 0
  } catch {
    // 忽略计数拉取异常
  }
}

async function load(targetPage = 1) {
  loading.value = true
  page.value = targetPage
  const status = activeTab.value === 'pending' ? 0 : 1
  try {
    const res = await listFriends({ status, page: page.value, size }, { silent: true })
    records.value = res?.records || []
    total.value = res?.total || 0
    if (status === 0) pendingCount.value = total.value
    else await refreshPendingCount()
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '加载失败')
    }
  } finally {
    loading.value = false
  }
}

async function onHandle(item, status) {
  actingId.value = item.id
  try {
    await handleFriendRequest(item.id, status, { silent: true })
    showSuccessToast(status === 1 ? `已添加 ${item.nickname} 为搭子好友` : '已拒绝该好友申请')
    await load(1)
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '处理失败')
      if (err.code === ErrorCode.INVALID_STATE || err.code === ErrorCode.NOT_FOUND) await load(1)
    }
  } finally {
    actingId.value = null
  }
}

async function onRemove(item) {
  try {
    await showConfirmDialog({
      title: '解除搭子好友',
      message: `确定解除与「${item.nickname}」的好友关系吗？解除为静默双向操作，不会通知对方，也不影响已有组局与群聊。`
    })
  } catch {
    return
  }
  actingId.value = item.id
  try {
    // 必须传本人方向的好友关系主键 item.id，而不是 item.friendId
    await removeFriend(item.id, { silent: true })
    showSuccessToast('已解除好友关系')
    await load(1)
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '解除失败')
      if (err.code === ErrorCode.NOT_FOUND || err.code === ErrorCode.INVALID_STATE) await load(1)
    }
  } finally {
    actingId.value = null
  }
}

function switchTab(tab) {
  if (activeTab.value === tab) return
  activeTab.value = tab
  load(1)
}

watch(
  () => route.query.tab,
  (val) => {
    const next = val === 'pending' ? 'pending' : 'friends'
    if (next !== activeTab.value) {
      activeTab.value = next
      load(1)
    }
  }
)

onMounted(() => load(1))
</script>

<template>
  <div class="friends-page">
    <div class="tab-bar" role="tablist">
      <button
        type="button"
        class="tab-btn"
        :class="{ 'is-active': activeTab === 'friends' }"
        data-friends-tab="friends"
        @click="switchTab('friends')"
      >
        我的搭子
      </button>
      <button
        type="button"
        class="tab-btn"
        :class="{ 'is-active': activeTab === 'pending' }"
        data-friends-tab="pending"
        @click="switchTab('pending')"
      >
        待审申请
        <span v-if="pendingCount > 0" class="pending-badge" data-testid="pending-count">{{ pendingCount }}</span>
      </button>
    </div>

    <p class="tip-bar">
      共同完局并到场的同学可互加搭子好友（Lv2 可主动申请，Lv1 可接收并同意）。
    </p>

    <div v-if="loading && records.length === 0" class="center-pad"><van-loading>加载中…</van-loading></div>
    <van-empty
      v-else-if="records.length === 0"
      :description="activeTab === 'pending' ? '暂无待处理的好友申请' : '还没有搭子好友，去已结束的组局详情里添加同局搭子吧'"
    />
    <ul v-else class="friend-list" :data-testid="activeTab === 'pending' ? 'pending-list' : 'friends-list'">
      <li v-for="item in records" :key="item.id" class="friend-card" :data-friendship-id="item.id">
        <div class="friend-top" @click="router.push({ name: 'user-card', params: { id: item.friendId } })">
          <UserAvatar :src="item.avatar || ''" :name="item.nickname" :size="44" />
          <div class="friend-meta">
            <div class="friend-name-row">
              <strong>{{ item.nickname }}</strong>
              <VerifyBadge :verify-level="item.verifyLevel" :school-code="item.schoolCode" />
            </div>
            <div class="friend-sub">
              <span>{{ schoolName(item.schoolCode) }}</span>
              <span>· {{ formatDateTime(item.createdAt) }}</span>
            </div>
          </div>
        </div>

        <div class="friend-bottom">
          <router-link
            :to="{ name: 'gathering-detail', params: { id: item.sourceGatheringId } }"
            class="source-link"
          >
            来源组局 #{{ item.sourceGatheringId }} →
          </router-link>
          <div v-if="activeTab === 'pending'" class="friend-ops">
            <van-button
              size="mini"
              round
              type="primary"
              :loading="actingId === item.id"
              :data-accept-friend="item.id"
              @click="onHandle(item, 1)"
            >
              同意
            </van-button>
            <van-button
              size="mini"
              round
              plain
              type="danger"
              :loading="actingId === item.id"
              :data-reject-friend="item.id"
              @click="onHandle(item, 2)"
            >
              拒绝
            </van-button>
          </div>
          <div v-else class="friend-ops">
            <van-button
              size="mini"
              round
              plain
              type="danger"
              :loading="actingId === item.id"
              :data-remove-friend="item.id"
              @click="onRemove(item)"
            >
              解除好友
            </van-button>
          </div>
        </div>
      </li>
    </ul>

    <div v-if="total > size" class="pager">
      <van-button size="mini" :disabled="page <= 1 || loading" @click="load(page - 1)">上一页</van-button>
      <span>{{ page }} / {{ Math.ceil(total / size) }}</span>
      <van-button size="mini" :disabled="page * size >= total || loading" @click="load(page + 1)">下一页</van-button>
    </div>
  </div>
</template>

<style scoped>
.friends-page {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.tab-bar {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px;
  padding: 4px;
  background: #ebedf0;
  border-radius: 999px;
}

.tab-btn {
  position: relative;
  height: 34px;
  border: none;
  border-radius: 999px;
  background: transparent;
  font-size: 13px;
  color: #646566;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}

.tab-btn.is-active {
  background: #fff;
  color: var(--dz-primary);
  font-weight: 600;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.08);
}

.pending-badge {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 999px;
  background: #ee0a24;
  color: #fff;
  font-size: 11px;
  line-height: 18px;
}

.tip-bar {
  margin: 0;
  padding: 8px 12px;
  border-radius: 10px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  line-height: 1.5;
}

.center-pad {
  display: grid;
  place-items: center;
  padding: 48px 0;
}

.friend-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.friend-card {
  padding: 12px 14px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 8px rgba(31, 31, 36, 0.05);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.friend-top {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
}

.friend-meta {
  flex: 1;
  min-width: 0;
}

.friend-name-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: #1f1f24;
}

.friend-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #969799;
}

.friend-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 8px;
  border-top: 1px solid #f2f3f5;
}

.source-link {
  font-size: 12px;
  color: var(--dz-primary);
  text-decoration: none;
}

.friend-ops {
  display: flex;
  gap: 8px;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  font-size: 12px;
  color: #646566;
}
</style>
