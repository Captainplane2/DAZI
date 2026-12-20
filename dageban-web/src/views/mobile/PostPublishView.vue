<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { publishPost } from '@/api/post'
import { listMyGatherings } from '@/api/gathering'
import { uploadChatImage } from '@/api/chat'
import { ErrorCode } from '@/api/errorCodes'
import { formatTimeRange } from '@/constants/gatherings'
import { compressImageFile } from '@/utils/imageCompress'
import { resolveAssetUrl } from '@/platform/native'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()

const content = ref('')
const images = ref([])
const selectedGatheringId = ref('')
const myRecruiting = ref([])
const uploading = ref(false)
const submitting = ref(false)
const errorTip = ref('')
const fileInputEl = ref(null)

const needVerify = computed(() => (auth.profile?.verifyLevel ?? 1) < 2)

async function loadMyRecruiting() {
  try {
    const res = await listMyGatherings({ page: 1, size: 50 }, { silent: true })
    const now = Date.now()
    myRecruiting.value = (res?.records || []).filter(
      (g) =>
        g.initiatorId === auth.profile?.id &&
        g.status === 1 &&
        g.currentPeople < g.maxPeople &&
        new Date(g.startTime).getTime() > now
    )
  } catch {
    myRecruiting.value = []
  }
}

async function onPickImages(event) {
  const files = Array.from(event.target?.files || [])
  if (event.target) event.target.value = ''
  if (!files.length) return
  const slots = 4 - images.value.length
  if (slots <= 0) {
    showToast('最多上传 4 张图片')
    return
  }
  uploading.value = true
  try {
    for (const file of files.slice(0, slots)) {
      const compressed = await compressImageFile(file)
      const res = await uploadChatImage(compressed, { silent: true })
      if (res?.url) images.value = [...images.value, res.url]
    }
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message || '图片上传失败')
    }
  } finally {
    uploading.value = false
  }
}

function removeImage(idx) {
  images.value = images.value.filter((_, i) => i !== idx)
}

async function onSubmit() {
  errorTip.value = ''
  const text = content.value.trim()
  if (!text || [...text].length > 500) {
    errorTip.value = '动态正文须为 1～500 字'
    return
  }
  submitting.value = true
  try {
    await publishPost(
      {
        content: text,
        images: images.value,
        gatheringId: selectedGatheringId.value ? Number(selectedGatheringId.value) : undefined
      },
      { silent: true }
    )
    showSuccessToast('动态发布成功')
    router.replace({ name: 'posts' })
  } catch (err) {
    if (err.code === ErrorCode.LEVEL_REQUIRED) {
      errorTip.value = '发布社区动态需先完成 Lv2 学籍核验（code=40302）'
      showConfirmDialog({ title: '需要 Lv2 学籍核验', message: '完成学信网学籍核验升级 Lv2 后即可发布社区动态，是否前往核验？' })
        .then(() => router.push({ name: 'verify' }))
        .catch(() => {})
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      errorTip.value = err.message || '动态发布失败'
      showToast(errorTip.value)
    }
  } finally {
    submitting.value = false
  }
}

onMounted(loadMyRecruiting)
</script>

<template>
  <div class="publish-post-page">
    <div v-if="needVerify" class="lv-banner" data-testid="post-lv-banner">
      <span>当前为 Lv1 邮箱认证，发布社区动态需先升级 Lv2 学籍核验。</span>
      <router-link :to="{ name: 'verify' }" class="lv-link">去核验 →</router-link>
    </div>

    <form class="form-card" @submit.prevent="onSubmit">
      <div class="field">
        <label class="field-label" for="post-content">动态内容（1～500 字）</label>
        <textarea
          id="post-content"
          v-model="content"
          class="textarea"
          rows="5"
          maxlength="500"
          placeholder="记录局后日常、分享球馆/自习室体验，或给正在招募的组局喊人…"
          data-testid="post-content"
        />
        <div class="counter">{{ [...content.trim()].length }} / 500</div>
      </div>

      <div class="field">
        <div class="field-label">配图（可选，最多 4 张）</div>
        <div class="img-row">
          <div v-for="(img, idx) in images" :key="img" class="img-box">
            <img :src="resolveAssetUrl(img)" alt="已上传图片" />
            <button type="button" class="img-del" @click="removeImage(idx)">×</button>
          </div>
          <button
            v-if="images.length < 4"
            type="button"
            class="img-add"
            :disabled="uploading"
            data-testid="post-add-image"
            @click="fileInputEl?.click()"
          >
            {{ uploading ? '上传中…' : '+ 添加图片' }}
          </button>
        </div>
        <input ref="fileInputEl" type="file" accept="image/*" multiple class="hidden-input" @change="onPickImages" />
      </div>

      <div class="field">
        <label class="field-label" for="post-gathering">挂载自己发起的招募中组局（可选）</label>
        <select id="post-gathering" v-model="selectedGatheringId" class="select" data-testid="post-gathering-select">
          <option value="">不挂载组局</option>
          <option v-for="g in myRecruiting" :key="g.id" :value="String(g.id)">
            #{{ g.id }} {{ g.title }}（{{ g.currentPeople }}/{{ g.maxPeople }} · {{ formatTimeRange(g.startTime, g.endTime) }}）
          </option>
        </select>
        <p v-if="myRecruiting.length === 0" class="field-hint">你当前没有未开始的招募中组局可挂载。</p>
      </div>

      <p v-if="errorTip" class="error-tip" data-testid="post-publish-error">{{ errorTip }}</p>

      <van-button
        round
        block
        type="primary"
        native-type="submit"
        :loading="submitting"
        data-testid="post-publish-submit"
      >
        发布动态
      </van-button>
    </form>
  </div>
</template>

<style scoped>
.publish-post-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.lv-banner {
  padding: 10px 12px;
  border-radius: 12px;
  background: #fff7e6;
  border: 1px solid #ffd591;
  font-size: 12px;
  color: #ad6800;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.lv-link {
  color: var(--dz-primary);
  font-weight: 600;
  text-decoration: none;
  white-space: nowrap;
}

.form-card {
  padding: 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.05);
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  font-size: 13px;
  font-weight: 600;
  color: #1f1f24;
}

.textarea {
  width: 100%;
  box-sizing: border-box;
  padding: 10px 12px;
  border: 1px solid #dcdee0;
  border-radius: 10px;
  font-size: 14px;
  line-height: 1.5;
  resize: vertical;
  font-family: inherit;
}

.counter {
  text-align: right;
  font-size: 11px;
  color: #969799;
}

.img-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
}

.img-box {
  position: relative;
  aspect-ratio: 1;
  border-radius: 8px;
  overflow: hidden;
  background: #f7f8fa;
}

.img-box img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.img-del {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 18px;
  height: 18px;
  border: none;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.6);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
}

.img-add {
  aspect-ratio: 1;
  border: 1px dashed #c8c9cc;
  border-radius: 8px;
  background: #fafafa;
  font-size: 11px;
  color: #646566;
  cursor: pointer;
}

.hidden-input {
  display: none;
}

.select {
  height: 38px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 10px;
  background: #fff;
  font-size: 13px;
  color: #1f1f24;
}

.field-hint {
  margin: 0;
  font-size: 11px;
  color: #969799;
}

.error-tip {
  margin: 0;
  font-size: 12px;
  color: #ee0a24;
}
</style>
