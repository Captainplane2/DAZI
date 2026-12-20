<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showImagePreview, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/image-preview/style'
import { getChatMessages, uploadChatImage } from '@/api/chat'
import { getGatheringDetail } from '@/api/gathering'
import { ErrorCode } from '@/api/errorCodes'
import { formatDateTime, ROOM_STATUS } from '@/constants/gatherings'
import { getSchoolCenter } from '@/constants/schools'
import { createWsClient } from '@/utils/wsClient'
import { compressImageFile } from '@/utils/imageCompress'
import { resolveAssetUrl } from '@/platform/native'
import { useAuthStore } from '@/stores/auth'
import UserAvatar from '@/components/UserAvatar.vue'
import LocationPicker from '@/components/LocationPicker.vue'
import ReportModal from '@/components/ReportModal.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const gatheringId = computed(() => route.params.id)
const gathering = ref(null)
const messages = ref([])
const loading = ref(true)
const loadingMore = ref(false)
const hasMore = ref(false)
const connected = ref(false)
const lockedReason = ref('')
const readonlyNotice = ref('')
const textInput = ref('')
const uploading = ref(false)
const showLocationSheet = ref(false)
const pickedLocation = ref({ poiId: '', locationName: '', address: '', lat: null, lng: null })
const reportMsgShow = ref(false)
const reportMsgTarget = ref(null)

function reportMessage(msg) {
  reportMsgTarget.value = msg
  reportMsgShow.value = true
}

const listEl = ref(null)
const fileInputEl = ref(null)
let wsClient = null

const ROLE_TAG_META = Object.freeze({
  1: { label: '发起人', type: 'primary' },
  2: { label: '成员', type: 'success' },
  3: { label: '咨询中', type: 'warning' }
})

const canSend = computed(() => !lockedReason.value && !readonlyNotice.value && connected.value)

function makeClientMsgId() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  return `msg-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

function mergeMessages(incoming, { prepend = false } = {}) {
  const ordered = [...incoming].sort((a, b) => a.id - b.id)
  const existingIds = new Set(messages.value.filter((m) => m.id != null).map((m) => m.id))
  const unique = ordered.filter((m) => m.id == null || !existingIds.has(m.id))
  if (prepend) {
    messages.value = [...unique, ...messages.value]
  } else {
    messages.value = [...messages.value, ...unique]
  }
}

async function scrollToBottom() {
  await nextTick()
  if (listEl.value) {
    listEl.value.scrollTop = listEl.value.scrollHeight
  }
}

function lockMessageFor(reason) {
  if (reason === 'FULL') return '组局已满员，聊天室已切换为仅正式成员可见'
  if (reason === 'ONGOING') return '组局已开始，聊天室已切换为仅正式成员可见'
  if (reason === 'READONLY') return '聊天室已转为只读模式'
  return '当前无权访问该聊天室'
}

async function loadHistory({ beforeId = null, silent = true } = {}) {
  const rows = await getChatMessages(gatheringId.value, { beforeId, limit: 20 }, { silent })
  const list = Array.isArray(rows) ? rows : []
  hasMore.value = list.length >= 20
  mergeMessages(list, { prepend: beforeId != null })
  return list
}

async function loadOlder() {
  const oldest = messages.value.find((m) => m.id != null)
  if (!oldest || loadingMore.value) return
  loadingMore.value = true
  try {
    await loadHistory({ beforeId: oldest.id })
  } catch (err) {
    if (err.code === ErrorCode.FORBIDDEN) {
      lockedReason.value = 'FULL'
      wsClient?.stop()
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
    }
  } finally {
    loadingMore.value = false
  }
}

function connectSocket() {
  if (wsClient) wsClient.stop()
  wsClient = createWsClient({
    path: `/ws/chat/${gatheringId.value}`,
    getToken: () => auth.token,
    onOpen: () => {
      connected.value = true
    },
    onClose: () => {
      connected.value = false
    },
    onReconnect: async () => {
      try {
        await loadHistory()
        await scrollToBottom()
      } catch (err) {
        if (err.code === ErrorCode.FORBIDDEN) {
          lockedReason.value = 'FULL'
          wsClient?.stop()
        }
      }
    },
    onMessage: async (frame) => {
      if (!frame) return
      if (frame.type === 'MESSAGE' && frame.data) {
        mergeMessages([frame.data])
        await scrollToBottom()
      } else if (frame.type === 'SYSTEM') {
        const content = frame.data?.content ?? frame.content ?? ''
        if (content) {
          messages.value = [
            ...messages.value,
            {
              id: null,
              localKey: `sys-${Date.now()}-${Math.random()}`,
              msgType: 4,
              roleTag: 4,
              content,
              createdAt: frame.data?.createdAt || ''
            }
          ]
          await scrollToBottom()
        }
      } else if (frame.type === 'ROOM_LOCKED') {
        lockedReason.value = frame.reason || 'FULL'
        wsClient?.stop()
        showToast(lockMessageFor(lockedReason.value))
      } else if (frame.type === 'KICKED') {
        wsClient?.stop()
        if (auth.isLoggedIn) {
          auth.clear()
          showToast('当前账号已被管理员封禁，已强制退出登录')
          router.replace({ name: 'login' }).catch(() => {})
        }
      } else if (frame.type === 'ERROR') {
        if (frame.code === ErrorCode.FORBIDDEN && String(frame.message || '').includes('只读')) {
          readonlyNotice.value = frame.message
        }
        showToast(frame.message || '消息发送失败')
      }
    }
  })
  wsClient.connect()
}

function sendText() {
  const content = textInput.value.trim()
  if (!content || !canSend.value) return
  if (content.length > 1000) {
    showToast('单条消息最多 1000 字')
    return
  }
  const ok = wsClient?.send({ type: 'TEXT', content, clientMsgId: makeClientMsgId() })
  if (ok) textInput.value = ''
  else showToast('连接尚未就绪，请稍后重试')
}

function triggerImagePick() {
  if (!canSend.value || uploading.value) return
  fileInputEl.value?.click()
}

async function onImageSelected(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return
  uploading.value = true
  try {
    const compressed = await compressImageFile(file)
    const uploaded = await uploadChatImage(compressed)
    const url = uploaded?.url
    if (url) {
      wsClient?.send({ type: 'IMAGE', content: url, clientMsgId: makeClientMsgId() })
    }
  } catch (err) {
    if (err?.code !== ErrorCode.UNAUTHORIZED && err?.code !== ErrorCode.BANNED) {
      showToast(err?.message || '图片发送失败')
    }
  } finally {
    uploading.value = false
  }
}

function openLocationPicker() {
  if (!canSend.value) return
  pickedLocation.value = { poiId: '', locationName: '', address: '', lat: null, lng: null }
  showLocationSheet.value = true
}

function sendPickedLocation() {
  const loc = pickedLocation.value
  const name = (loc.locationName || '').trim()
  if (!name) {
    showToast('请先选择或填写位置名称')
    return
  }
  const fallbackCenter = getSchoolCenter(auth.profile?.schoolCode)
  const lat = loc.lat != null ? Number(loc.lat) : fallbackCenter.lat
  const lng = loc.lng != null ? Number(loc.lng) : fallbackCenter.lng
  // 严格满足后端 ChatService.java extra 恰好 5 个非空键的校验
  const ok = wsClient?.send({
    type: 'LOCATION',
    content: name,
    extra: {
      poiId: String(loc.poiId || ''),
      name,
      address: String((loc.address || '').trim()),
      lat,
      lng
    },
    clientMsgId: makeClientMsgId()
  })
  if (ok) showLocationSheet.value = false
}

function previewImage(url) {
  showImagePreview([resolveAssetUrl(url)])
}

async function init() {
  loading.value = true
  lockedReason.value = ''
  readonlyNotice.value = ''
  try {
    gathering.value = await getGatheringDetail(gatheringId.value, { silent: true })
    if (gathering.value?.roomStatus === 3 || gathering.value?.status === 5) {
      readonlyNotice.value = '聊天室已转为只读，仅可查阅历史消息'
    }
  } catch {
    // 详情读取失败不影响历史消息权限判断
  }
  try {
    await loadHistory()
    connectSocket()
    await scrollToBottom()
  } catch (err) {
    if (err.code === ErrorCode.FORBIDDEN) {
      lockedReason.value = gathering.value?.status === 3 ? 'ONGOING' : 'FULL'
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err?.message || '进入聊天室失败')
    }
  } finally {
    loading.value = false
  }
}

onMounted(init)
onBeforeUnmount(() => wsClient?.stop())
</script>

<template>
  <div class="chat-page" data-testid="chat-room">
    <header class="chat-status-bar">
      <span class="chat-title">{{ gathering?.title || `组局 #${gatheringId}` }}</span>
      <span class="room-pill" :class="{ 'is-online': connected }">
        {{ lockedReason ? '已锁房' : readonlyNotice ? '只读' : connected ? (ROOM_STATUS[gathering?.roomStatus] || '在线') : '连接中…' }}
      </span>
    </header>

    <div v-if="loading" class="center-pad"><van-loading>正在进入聊天室…</van-loading></div>

    <div v-else-if="lockedReason" class="locked-panel" data-testid="room-locked-panel">
      <van-empty image="error" :description="lockMessageFor(lockedReason)">
        <van-button round size="small" type="primary" @click="router.replace({ name: 'gathering-detail', params: { id: gatheringId } })">
          返回组局详情
        </van-button>
      </van-empty>
    </div>

    <template v-else>
      <div ref="listEl" class="msg-list" data-testid="chat-message-list">
        <div v-if="hasMore" class="load-more-wrap">
          <button type="button" class="load-more-btn" :disabled="loadingMore" data-testid="load-older" @click="loadOlder">
            {{ loadingMore ? '加载中…' : '加载更早消息' }}
          </button>
        </div>

        <div v-if="messages.length === 0" class="empty-chat">暂无消息，打个招呼约好集合细节吧～</div>

        <template v-for="msg in messages" :key="msg.id ?? msg.localKey">
          <div v-if="msg.msgType === 4" class="sys-row" data-testid="system-message">
            <span>{{ msg.content }}</span>
          </div>
          <div
            v-else
            class="msg-row"
            :class="{ 'is-mine': msg.senderId === auth.profile?.id }"
            :data-msg-id="msg.id"
          >
            <UserAvatar
              :src="resolveAssetUrl(msg.senderAvatar)"
              :name="msg.senderNickname"
              :size="34"
              @click="router.push({ name: 'user-card', params: { id: msg.senderId } })"
            />
            <div class="msg-col">
              <div class="msg-meta">
                <span class="sender-name">{{ msg.senderNickname }}</span>
                <van-tag
                  v-if="ROLE_TAG_META[msg.roleTag]"
                  :type="ROLE_TAG_META[msg.roleTag].type"
                  plain
                  round
                  data-testid="role-tag"
                >
                  {{ ROLE_TAG_META[msg.roleTag].label }}
                </van-tag>
                <span class="msg-time">{{ formatDateTime(msg.createdAt) }}</span>
                <button
                  v-if="msg.id != null && msg.senderId !== auth.profile?.id"
                  type="button"
                  class="msg-report-btn"
                  @click="reportMessage(msg)"
                >
                  举报
                </button>
              </div>

              <div v-if="msg.msgType === 1" class="bubble bubble-text">{{ msg.content }}</div>
              <div v-else-if="msg.msgType === 2" class="bubble bubble-img" @click="previewImage(msg.content)">
                <img :src="resolveAssetUrl(msg.content)" alt="聊天图片" class="chat-img" />
              </div>
              <div v-else-if="msg.msgType === 3" class="bubble bubble-loc" data-testid="location-card">
                <div class="loc-title">📍 {{ msg.extra?.name || msg.content }}</div>
                <div v-if="msg.extra?.address" class="loc-addr">{{ msg.extra.address }}</div>
                <div v-if="msg.extra?.lat != null" class="loc-coord">
                  {{ Number(msg.extra.lat).toFixed(4) }}, {{ Number(msg.extra.lng).toFixed(4) }}
                </div>
              </div>
            </div>
          </div>
        </template>
      </div>

      <div v-if="readonlyNotice" class="readonly-bar" data-testid="room-readonly-bar">{{ readonlyNotice }}</div>

      <footer class="composer" data-testid="chat-composer">
        <input ref="fileInputEl" type="file" accept="image/jpeg,image/png,image/*" class="hidden-file" @change="onImageSelected" />
        <button type="button" class="tool-btn" :disabled="!canSend || uploading" title="发送图片" data-testid="send-image-btn" @click="triggerImagePick">
          {{ uploading ? '…' : '🖼️' }}
        </button>
        <button type="button" class="tool-btn" :disabled="!canSend" title="发送位置" data-testid="send-location-btn" @click="openLocationPicker">
          📍
        </button>
        <input
          v-model="textInput"
          type="text"
          class="text-input"
          maxlength="1000"
          :disabled="!canSend"
          :placeholder="readonlyNotice ? '聊天室已只读' : '说点什么…'"
          data-testid="chat-input"
          @keyup.enter="sendText"
        />
        <button type="button" class="send-btn" :disabled="!canSend || !textInput.trim()" data-testid="chat-send" @click="sendText">
          发送
        </button>
      </footer>
    </template>

    <van-popup v-model:show="showLocationSheet" position="bottom" round :style="{ maxHeight: '80vh', padding: '14px' }">
      <div class="sheet-head">
        <strong>发送高德位置卡片</strong>
        <button type="button" class="sheet-close" @click="showLocationSheet = false">关闭</button>
      </div>
      <LocationPicker v-model="pickedLocation" :school-code="auth.profile?.schoolCode || 'HNU'" />
      <van-button round block type="primary" class="sheet-submit" data-testid="confirm-send-location" @click="sendPickedLocation">
        发送该位置卡片
      </van-button>
    </van-popup>
    <ReportModal
      v-model:show="reportMsgShow"
      :target-type="4"
      :target-id="reportMsgTarget?.id"
      :target-label="reportMsgTarget ? `${reportMsgTarget.senderNickname} 的聊天消息` : ''"
      :gathering-id="gatheringId"
    />
  </div>
</template>

<style scoped>
.chat-page {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background: #f3f4f6;
}

.chat-status-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  background: #fff;
  border-bottom: 1px solid #ebedf0;
  font-size: 13px;
}

.chat-title {
  font-weight: 600;
  color: #1f1f24;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.room-pill {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 999px;
  background: #f2f3f5;
  color: #646566;
  font-size: 11px;
}

.room-pill.is-online {
  background: #e8fff1;
  color: #07c160;
}

.center-pad,
.locked-panel {
  flex: 1;
  display: grid;
  place-items: center;
  padding: 24px;
}

.msg-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.load-more-wrap {
  text-align: center;
}

.load-more-btn {
  padding: 4px 12px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.empty-chat {
  margin: auto 0;
  text-align: center;
  font-size: 12px;
  color: #969799;
}

.sys-row {
  text-align: center;
}

.sys-row span {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 999px;
  background: rgba(0, 0, 0, 0.06);
  color: #646566;
  font-size: 11px;
}

.msg-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.msg-row.is-mine {
  flex-direction: row-reverse;
}

.msg-col {
  max-width: 74%;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.msg-row.is-mine .msg-col {
  align-items: flex-end;
}

.msg-meta {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: wrap;
  font-size: 11px;
  color: #969799;
}

.sender-name {
  color: #646566;
  font-weight: 500;
}

.msg-report-btn {
  padding: 0;
  border: none;
  background: transparent;
  color: #969799;
  font-size: 11px;
  cursor: pointer;
}

.msg-report-btn:hover {
  color: #ee0a24;
}

.bubble {
  border-radius: 12px;
  background: #fff;
  color: #1f1f24;
  font-size: 14px;
  line-height: 1.5;
  word-break: break-word;
  box-shadow: 0 1px 4px rgba(31, 31, 36, 0.05);
}

.bubble-text {
  padding: 8px 12px;
}

.msg-row.is-mine .bubble-text {
  background: var(--dz-primary);
  color: #fff;
}

.bubble-img {
  padding: 4px;
  cursor: pointer;
}

.chat-img {
  display: block;
  max-width: 200px;
  max-height: 220px;
  border-radius: 8px;
  object-fit: cover;
}

.bubble-loc {
  padding: 10px 12px;
  min-width: 180px;
}

.loc-title {
  font-weight: 600;
  font-size: 13px;
}

.loc-addr {
  margin-top: 2px;
  font-size: 12px;
  color: #646566;
}

.loc-coord {
  margin-top: 4px;
  font-size: 11px;
  color: #969799;
}

.readonly-bar {
  padding: 8px 12px;
  background: #fff7e6;
  color: #ad6800;
  font-size: 12px;
  text-align: center;
}

.composer {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 10px;
  padding-bottom: calc(8px + env(safe-area-inset-bottom, 0px));
  background: #fff;
  border-top: 1px solid #ebedf0;
}

.hidden-file {
  display: none;
}

.tool-btn {
  width: 34px;
  height: 34px;
  border: 1px solid #ebedf0;
  border-radius: 8px;
  background: #f7f8fa;
  font-size: 16px;
  cursor: pointer;
  flex-shrink: 0;
}

.tool-btn:disabled {
  opacity: 0.45;
  cursor: default;
}

.text-input {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 999px;
  font-size: 14px;
  outline: none;
}

.text-input:focus {
  border-color: var(--dz-primary);
}

.send-btn {
  height: 34px;
  padding: 0 14px;
  border: none;
  border-radius: 999px;
  background: var(--dz-primary);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  flex-shrink: 0;
}

.send-btn:disabled {
  opacity: 0.45;
  cursor: default;
}

.sheet-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 15px;
}

.sheet-close {
  border: none;
  background: transparent;
  color: #969799;
  font-size: 13px;
  cursor: pointer;
}

.sheet-submit {
  margin-top: 12px;
}
</style>
