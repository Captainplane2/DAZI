<script setup>
import { reactive, ref, watch } from 'vue'
import { showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import { createReview } from '@/api/review'
import { ErrorCode } from '@/api/errorCodes'
import { PRESET_REVIEW_TAGS, REVIEW_RATINGS } from '@/constants/credit'

const props = defineProps({
  show: { type: Boolean, default: false },
  gatheringId: { type: [Number, String], required: true },
  targetMember: { type: Object, default: null }
})

const emit = defineEmits(['update:show', 'submitted'])

const form = reactive({
  rating: 1,
  tags: [],
  customTag: '',
  comment: ''
})
const submitting = ref(false)

watch(
  () => props.show,
  (open) => {
    if (open) {
      form.rating = 1
      form.tags = []
      form.customTag = ''
      form.comment = ''
    }
  }
)

function toggleTag(tag) {
  const idx = form.tags.indexOf(tag)
  if (idx >= 0) form.tags.splice(idx, 1)
  else if (form.tags.length < 20) form.tags.push(tag)
}

function addCustomTag() {
  const clean = form.customTag.trim()
  if (!clean || clean.length > 30) return
  if (!form.tags.includes(clean) && form.tags.length < 20) {
    form.tags.push(clean)
  }
  form.customTag = ''
}

async function onSubmit() {
  if (!props.targetMember) return
  if (form.comment.trim().length > 200) {
    showToast('评价内容最多 200 字')
    return
  }
  submitting.value = true
  try {
    await createReview(
      {
        gatheringId: props.gatheringId,
        toUserId: props.targetMember.userId,
        rating: form.rating,
        tags: [...form.tags],
        comment: form.comment
      },
      { silent: true }
    )
    showSuccessToast('评价提交成功')
    emit('submitted', props.targetMember.userId)
    emit('update:show', false)
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
      if (err.code === ErrorCode.DUPLICATE) {
        emit('submitted', props.targetMember.userId)
        emit('update:show', false)
      }
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <van-popup
    :show="show"
    position="bottom"
    round
    :style="{ padding: '16px', maxHeight: '85vh', overflowY: 'auto' }"
    @update:show="(v) => emit('update:show', v)"
  >
    <div class="modal-head">
      <strong>评价同局同伴：{{ targetMember?.nickname }}</strong>
      <button type="button" class="close-btn" @click="emit('update:show', false)">关闭</button>
    </div>

    <div class="section">
      <div class="label">评分</div>
      <div class="rating-grid">
        <button
          v-for="item in REVIEW_RATINGS"
          :key="item.value"
          type="button"
          class="rating-btn"
          :class="{ 'is-active': form.rating === item.value }"
          :data-review-rating="item.value"
          @click="form.rating = item.value"
        >
          <strong>{{ item.label }}</strong>
          <span>{{ item.hint }}</span>
        </button>
      </div>
    </div>

    <div class="section">
      <div class="label">印象标签（可多选，迟到请打「迟到」标签）</div>
      <div class="tag-grid">
        <button
          v-for="tag in PRESET_REVIEW_TAGS"
          :key="tag"
          type="button"
          class="tag-chip"
          :class="{ 'is-active': form.tags.includes(tag) }"
          :data-review-tag="tag"
          @click="toggleTag(tag)"
        >
          {{ tag }}
        </button>
      </div>
      <div class="custom-row">
        <input v-model="form.customTag" maxlength="30" placeholder="添加自定义标签（选填）" @keyup.enter.prevent="addCustomTag" />
        <button type="button" class="add-btn" @click="addCustomTag">添加</button>
      </div>
      <div v-if="form.tags.length" class="selected-tags">已选：{{ form.tags.join(' / ') }}</div>
    </div>

    <div class="section">
      <div class="label">文字评价（选填，最多 200 字）</div>
      <textarea
        v-model="form.comment"
        rows="3"
        maxlength="200"
        class="comment-box"
        placeholder="分享本次组局的真实感受…"
        data-testid="review-comment"
      />
    </div>

    <van-button
      round
      block
      type="primary"
      :loading="submitting"
      data-testid="review-submit"
      @click="onSubmit"
    >
      提交评价
    </van-button>
  </van-popup>
</template>

<style scoped>
.modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
  font-size: 15px;
  color: #1f1f24;
}

.close-btn {
  border: none;
  background: transparent;
  color: #969799;
  font-size: 13px;
  cursor: pointer;
}

.section {
  margin-bottom: 14px;
}

.label {
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #323233;
}

.rating-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.rating-btn {
  padding: 10px 6px;
  border: 1px solid #ebedf0;
  border-radius: 10px;
  background: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  color: #323233;
}

.rating-btn span {
  font-size: 10px;
  color: #969799;
  text-align: center;
}

.rating-btn.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
}

.tag-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.tag-chip {
  padding: 5px 12px;
  border: 1px solid #ebedf0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #323233;
  cursor: pointer;
}

.tag-chip.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
  font-weight: 600;
}

.custom-row {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}

.custom-row input {
  flex: 1;
  height: 32px;
  padding: 0 10px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  font-size: 12px;
}

.add-btn {
  padding: 0 12px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  background: #fff;
  font-size: 12px;
  cursor: pointer;
}

.selected-tags {
  margin-top: 6px;
  font-size: 12px;
  color: #646566;
}

.comment-box {
  width: 100%;
  padding: 8px 10px;
  border: 1px solid #dcdee0;
  border-radius: 10px;
  font-size: 13px;
  font-family: inherit;
  resize: vertical;
}
</style>
