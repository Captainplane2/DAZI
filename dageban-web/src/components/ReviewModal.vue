<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import { createReview } from '@/api/review'
import { ErrorCode } from '@/api/errorCodes'
import { NEGATIVE_REVIEW_TAGS, PRESET_REVIEW_TAGS, REVIEW_RATINGS, reviewRatingMeta } from '@/constants/credit'

const props = defineProps({
  show: { type: Boolean, default: false },
  gatheringId: { type: [Number, String], required: true },
  targetMember: { type: Object, default: null },
  participantCount: { type: Number, default: 2 }
})

const emit = defineEmits(['update:show', 'submitted'])

const form = reactive({
  rating: 5,
  tags: [],
  customTag: '',
  comment: '',
  absent: false
})
const submitting = ref(false)

const activeMeta = computed(() => reviewRatingMeta(form.rating))

watch(
  () => props.show,
  (open) => {
    if (open) {
      form.rating = 5
      form.tags = []
      form.customTag = ''
      form.comment = ''
      form.absent = false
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
        comment: form.comment,
        absent: form.absent
      },
      { silent: true }
    )
    showSuccessToast('匿名评价已提交（24h 结算后公开）')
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
    :style="{ padding: '16px', maxHeight: '88vh', overflowY: 'auto' }"
    @update:show="(v) => emit('update:show', v)"
  >
    <div class="modal-head">
      <strong>匿名评价同伴：{{ targetMember?.nickname }}</strong>
      <button type="button" class="close-btn" @click="emit('update:show', false)">关闭</button>
    </div>

    <p class="blind-tip">成员互评全程匿名且采用 24 小时盲评机制，活动结束满 24 小时统一清算后公开，防报复性互评。</p>

    <div class="section">
      <div class="label">5 星评分</div>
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
          <span class="stars">{{ item.value }}★</span>
          <strong>{{ item.label }}</strong>
        </button>
      </div>
      <div class="rating-hint">{{ activeMeta.hint }}</div>
    </div>

    <div class="section">
      <div class="label">印象标签（含正向与客观行为标签，迟到请打「迟到」）</div>
      <div class="tag-grid">
        <button
          v-for="tag in PRESET_REVIEW_TAGS"
          :key="tag"
          type="button"
          class="tag-chip"
          :class="{ 'is-active': form.tags.includes(tag), 'is-negative': NEGATIVE_REVIEW_TAGS.includes(tag) }"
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
      <label class="absent-row">
        <input v-model="form.absent" type="checkbox" data-testid="review-absent" />
        <span>TA 本次未到场（爽约兜底反馈）</span>
      </label>
      <p class="absent-tip">
        {{
          participantCount >= 3
            ? '3～8 人局中若超过半数同伴（且 ≥ 2 人）勾选未到场，将在 24h 清算时按爽约记账（已被标爽约者绝不重复扣减）。'
            : '2 人局单票不触发自动爽约扣减，如对方确系爽约请提交举报由管理员结合聊天记录裁决。'
        }}
      </p>
    </div>

    <div class="section">
      <div class="label">文字评价（选填，最多 200 字）</div>
      <textarea
        v-model="form.comment"
        rows="3"
        maxlength="200"
        class="comment-box"
        placeholder="客观分享与该同伴的相处体验…"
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
      提交匿名评价
    </van-button>
  </van-popup>
</template>

<style scoped>
.modal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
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
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #323233;
}

.rating-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 6px;
}

.rating-btn {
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

.rating-btn .stars {
  color: #ff976a;
  font-weight: 700;
}

.rating-btn.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
}

.rating-hint {
  margin-top: 6px;
  font-size: 11px;
  color: #646566;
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

.tag-chip.is-negative {
  border-style: dashed;
  color: #646566;
}

.tag-chip.is-active {
  border-color: var(--dz-primary);
  border-style: solid;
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

.absent-row {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #cf1322;
  cursor: pointer;
}

.absent-tip {
  margin: 4px 0 0;
  font-size: 11px;
  line-height: 1.5;
  color: #969799;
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
