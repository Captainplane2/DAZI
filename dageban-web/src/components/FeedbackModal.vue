<script setup>
import { reactive, ref, watch } from 'vue'
import { showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import { submitGatheringFeedback } from '@/api/review'
import { ErrorCode } from '@/api/errorCodes'
import { PRESET_FEEDBACK_TAGS, REVIEW_RATINGS } from '@/constants/credit'

const props = defineProps({
  show: { type: Boolean, default: false },
  gatheringId: { type: [Number, String], required: true },
  gatheringTitle: { type: String, default: '' }
})

const emit = defineEmits(['update:show', 'submitted'])

const form = reactive({
  overallScore: 5,
  tags: [],
  tagMatch: 1,
  wantAgain: 1,
  comment: ''
})
const submitting = ref(false)

watch(
  () => props.show,
  (open) => {
    if (open) {
      form.overallScore = 5
      form.tags = []
      form.tagMatch = 1
      form.wantAgain = 1
      form.comment = ''
    }
  }
)

function toggleTag(tag) {
  const idx = form.tags.indexOf(tag)
  if (idx >= 0) form.tags.splice(idx, 1)
  else if (form.tags.length < 5) form.tags.push(tag)
  else showToast('最多选择 5 个活动氛围标签')
}

async function onSubmit() {
  if (form.comment.trim().length > 200) {
    showToast('活动评语最多 200 字')
    return
  }
  submitting.value = true
  try {
    await submitGatheringFeedback(
      props.gatheringId,
      {
        overallScore: form.overallScore,
        tags: [...form.tags],
        tagMatch: form.tagMatch,
        wantAgain: form.wantAgain,
        comment: form.comment
      },
      { silent: true }
    )
    showSuccessToast('活动评价已提交（完局 24h 后匿名公开）')
    emit('submitted')
    emit('update:show', false)
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
      if (err.code === ErrorCode.DUPLICATE) {
        emit('submitted')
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
    :style="{ padding: '16px', maxHeight: '88vh', overflowY: 'auto' }"
    @update:show="(v) => emit('update:show', v)"
  >
    <div class="modal-head">
      <strong>活动整体评价（匿名）</strong>
      <button type="button" class="close-btn" @click="emit('update:show', false)">关闭</button>
    </div>

    <p v-if="gatheringTitle" class="sub-line">活动：{{ gatheringTitle }}</p>
    <p class="blind-tip">活动评价完全匿名、不联动信誉分，将于活动结束满 24 小时结算后统一公开并生成活动评级徽章。</p>

    <div class="section">
      <div class="label">活动星级评分</div>
      <div class="star-grid">
        <button
          v-for="item in REVIEW_RATINGS"
          :key="item.value"
          type="button"
          class="star-btn"
          :class="{ 'is-active': form.overallScore === item.value }"
          :data-feedback-score="item.value"
          @click="form.overallScore = item.value"
        >
          <span class="stars">{{ item.value }}★</span>
          <strong>{{ item.label }}</strong>
        </button>
      </div>
    </div>

    <div class="section">
      <div class="label">活动氛围标签（选填，最多 5 个）</div>
      <div class="tag-grid">
        <button
          v-for="tag in PRESET_FEEDBACK_TAGS"
          :key="tag"
          type="button"
          class="tag-chip"
          :class="{ 'is-active': form.tags.includes(tag) }"
          :data-feedback-tag="tag"
          @click="toggleTag(tag)"
        >
          {{ tag }}
        </button>
      </div>
    </div>

    <div class="section two-col">
      <div>
        <div class="label">实际体验与标签相符度</div>
        <div class="opt-row">
          <button type="button" class="opt-btn" :class="{ 'is-active': form.tagMatch === 1 }" @click="form.tagMatch = 1">很符合</button>
          <button type="button" class="opt-btn" :class="{ 'is-active': form.tagMatch === 0 }" @click="form.tagMatch = 0">一般</button>
          <button type="button" class="opt-btn" :class="{ 'is-active': form.tagMatch === -1 }" @click="form.tagMatch = -1">不符</button>
        </div>
      </div>
      <div>
        <div class="label">下次还想参加同类局吗</div>
        <div class="opt-row">
          <button type="button" class="opt-btn" :class="{ 'is-active': form.wantAgain === 1 }" @click="form.wantAgain = 1">愿意</button>
          <button type="button" class="opt-btn" :class="{ 'is-active': form.wantAgain === 0 }" @click="form.wantAgain = 0">暂不</button>
        </div>
      </div>
    </div>

    <div class="section">
      <div class="label">活动评语（选填，最多 200 字）</div>
      <textarea
        v-model="form.comment"
        rows="3"
        maxlength="200"
        class="comment-box"
        placeholder="聊聊本次活动的组织、氛围和整体体验…"
        data-testid="feedback-comment"
      />
    </div>

    <van-button
      round
      block
      type="primary"
      :loading="submitting"
      data-testid="feedback-submit"
      @click="onSubmit"
    >
      匿名提交活动评价
    </van-button>
  </van-popup>
</template>

<style scoped>
.modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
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

.sub-line {
  margin: 0 0 6px;
  font-size: 13px;
  color: #323233;
  font-weight: 500;
}

.blind-tip {
  margin: 0 0 12px;
  padding: 8px 10px;
  border-radius: 8px;
  background: #f7f8fa;
  font-size: 12px;
  line-height: 1.5;
  color: #646566;
}

.section {
  margin-bottom: 14px;
}

.label {
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
  color: #323233;
}

.star-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 6px;
}

.star-btn {
  padding: 8px 4px;
  border: 1px solid #ebedf0;
  border-radius: 10px;
  background: #fff;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  cursor: pointer;
  color: #323233;
  font-size: 11px;
}

.star-btn .stars {
  color: #ff976a;
  font-weight: 700;
}

.star-btn.is-active {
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
  padding: 5px 11px;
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

.two-col {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.opt-row {
  display: flex;
  gap: 6px;
}

.opt-btn {
  padding: 4px 10px;
  border: 1px solid #ebedf0;
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: #323233;
  cursor: pointer;
}

.opt-btn.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
  font-weight: 600;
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
