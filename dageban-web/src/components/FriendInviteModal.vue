<script setup>
import { computed, ref, watch } from 'vue'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import { useRouter } from 'vue-router'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { inviteFriend, listFriends } from '@/api/friend'
import { ErrorCode } from '@/api/errorCodes'
import { schoolName } from '@/constants/schools'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'

const props = defineProps({
  show: { type: Boolean, default: false },
  gatheringId: { type: [Number, String], required: true },
  joinedUserIds: { type: Array, default: () => [] }
})

const emit = defineEmits(['update:show', 'invited', 'refresh-gathering'])
const router = useRouter()

const loading = ref(false)
const friends = ref([])
const sendingId = ref(null)
const invitedIds = ref(new Set())

const joinedSet = computed(() => new Set(props.joinedUserIds.map(Number)))

async function loadFriends() {
  loading.value = true
  try {
    const res = await listFriends({ status: 1, page: 1, size: 50 }, { silent: true })
    friends.value = res?.records || []
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '好友列表加载失败')
    }
  } finally {
    loading.value = false
  }
}

watch(
  () => props.show,
  (val) => {
    if (val) {
      invitedIds.value = new Set()
      loadFriends()
    }
  }
)

async function onInvite(item) {
  if (sendingId.value != null) return
  sendingId.value = item.friendId
  try {
    await inviteFriend({ friendId: item.friendId, gatheringId: props.gatheringId }, { silent: true })
    invitedIds.value = new Set([...invitedIds.value, item.friendId])
    showSuccessToast(`已向 ${item.nickname} 发送定向邀约`)
    emit('invited', item.friendId)
  } catch (err) {
    if (err.code === ErrorCode.LEVEL_REQUIRED) {
      showConfirmDialog({ title: '需要 Lv2 学籍核验', message: '定向邀约搭子需先完成 Lv2 学籍核验，是否前往核验？' })
        .then(() => {
          emit('update:show', false)
          router.push({ name: 'verify' })
        })
        .catch(() => {})
    } else if (err.code === ErrorCode.FORBIDDEN) {
      // 必须原样展示后端 40303 文案（如「已不是好友，请重新添加好友」或学校/性别不符），并刷新好友列表
      showToast(err.message || '当前无法向该用户发送邀约')
      await loadFriends()
    } else if (err.code === ErrorCode.DUPLICATE) {
      showToast('对方已在该组局内')
      emit('refresh-gathering')
    } else if (err.code === ErrorCode.INVALID_STATE) {
      showToast(err.message || '组局状态已变化，暂不可邀约')
      emit('refresh-gathering')
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '邀约发送失败')
    }
  } finally {
    sendingId.value = null
  }
}
</script>

<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    closeable
    :style="{ maxHeight: '75vh' }"
    @update:show="emit('update:show', $event)"
  >
    <div class="invite-sheet" data-testid="friend-invite-modal">
      <div class="sheet-head">
        <h3>定向邀约搭子好友</h3>
        <p>好友将收到实时通知并可点击查看组局详情，邀约不占位也不自动报名。</p>
      </div>

      <div v-if="loading && friends.length === 0" class="sheet-center"><van-loading>加载好友中…</van-loading></div>
      <van-empty v-else-if="friends.length === 0" description="暂无已添加的搭子好友，共同完局后可互加好友" />
      <ul v-else class="friend-list" data-testid="invite-friend-list">
        <li v-for="f in friends" :key="f.id" class="friend-row" :data-invite-friend="f.friendId">
          <UserAvatar :src="f.avatar || ''" :name="f.nickname" :size="38" />
          <div class="friend-info">
            <div class="friend-name">{{ f.nickname }}</div>
            <div class="friend-sub">
              <span>{{ schoolName(f.schoolCode) }}</span>
              <VerifyBadge :verify-level="f.verifyLevel" :school-code="f.schoolCode" />
            </div>
          </div>
          <van-button
            size="small"
            round
            :type="joinedSet.has(f.friendId) || invitedIds.has(f.friendId) ? 'default' : 'primary'"
            :plain="!joinedSet.has(f.friendId) && !invitedIds.has(f.friendId)"
            :disabled="joinedSet.has(f.friendId) || invitedIds.has(f.friendId)"
            :loading="sendingId === f.friendId"
            :data-send-invite="f.friendId"
            @click="onInvite(f)"
          >
            {{ joinedSet.has(f.friendId) ? '已在局内' : invitedIds.has(f.friendId) ? '已邀约' : '发邀约' }}
          </van-button>
        </li>
      </ul>
    </div>
  </van-popup>
</template>

<style scoped>
.invite-sheet {
  padding: 18px 16px 24px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sheet-head h3 {
  margin: 0 0 4px;
  font-size: 16px;
  color: #1f1f24;
}

.sheet-head p {
  margin: 0;
  font-size: 12px;
  color: #969799;
}

.sheet-center {
  display: grid;
  place-items: center;
  padding: 36px 0;
}

.friend-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.friend-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border-radius: 12px;
  background: #f7f8fa;
}

.friend-info {
  flex: 1;
  min-width: 0;
}

.friend-name {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.friend-sub {
  margin-top: 2px;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #969799;
}
</style>
