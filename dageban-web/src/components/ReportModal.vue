<script setup>
import { reactive, ref, watch } from 'vue'
import { showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import { createReport } from '@/api/report'
import { uploadChatImage } from '@/api/chat'
import { ErrorCode } from '@/api/errorCodes'
import { REPORT_QUICK_REASONS, REPORT_TARGET_TYPES } from '@/constants/credit'
import { compressImageFile } from '@/utils/imageCompress'
import { resolveAssetUrl } from '@/platform/native'

const props = defineProps({
  show: { type: Boolean, default: false },
  targetType: { type: Number, default: 2 },
  targetId: { type: [Number, String], default: null },
  targetLabel: { type: String, default: '' },
  gatheringId: { type: [Number, String], default: null },
  appealHint: { type: Boolean, default: false }
})

const emit = defineEmits(['update:show', 'submitted'])

const form = reactive({
  reason: '',
  evidenceImgs: []
})
const uploading = ref(false)
const submitting = ref(false)
const fileEl = ref(null)

watch(
  () => props.show,
  (open) => {
    if (open) {
      form.reason = ''
      form.evidenceImgs = []
    }
  }
)

async function onPickFile(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file) return
  if (form.evidenceImgs.length >= 9) {
    showToast('最多上传 9 张证据图片')
    return
  }
  uploading.value = true
  try {
    const compressed = await compressImageFile(file)
    const uploaded = await uploadChatImage(compressed)
    if (uploaded?.url) form.evidenceImgs.push(uploaded.url)
  } catch (err) {
    if (err?.code !== ErrorCode.UNAUTHORIZED && err?.code !== ErrorCode.BANNED) {
      showToast(err?.message || '证据图上传失败')
    }
  } finally {
    uploading.value = false
  }
}

function applyQuickReason(tag) {
  const prefix = `【${tag}】`
  if (!form.reason.trim()) {
    form.reason = prefix
  } else if (!form.reason.includes(prefix)) {
    form.reason = `${prefix}${form.reason}`.slice(0, 300)
  }
}

function removeImg(idx) {
  form.evidenceImgs.splice(idx, 1)
}

async function onSubmit() {
  const reason = form.reason.trim()
  if (!reason || reason.length > 300) {
    showToast('请填写 1～300 字的举报或申诉理由')
    return
  }
  if (!props.targetId) return
  submitting.value = true
  try {
    const res = await createReport(
      {
        targetType: props.targetType,
        targetId: props.targetId,
        gatheringId: props.gatheringId,
        reason,
        evidenceImgs: [...form.evidenceImgs]
      },
      { silent: true }
    )
    showSuccessToast(`工单 #${res.id} 已提交，等待管理员裁决`)
    emit('submitted', res.id)
    emit('update:show', false)
  } catch (err) {
    if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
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
      <strong>提交举报 / 申诉（{{ REPORT_TARGET_TYPES[targetType] }}）</strong>
      <button type="button" class="close-btn" @click="emit('update:show', false)">关闭</button>
    </div>

    <p v-if="targetLabel" class="target-line">对象：{{ targetLabel }}</p>
    <p v-if="appealHint" class="appeal-tip">
      若你实际已到场但被发起人误标爽约，请在下方说明到场情况；管理员将调阅本局聊天与位置记录（含已撤回原文），核实成立后恢复到场并退还被扣信誉。
    </p>

    <div class="section">
      <div class="label">快捷理由（点选自动填入）</div>
      <div class="quick-reasons" data-testid="report-quick-reasons">
        <button
          v-for="tag in REPORT_QUICK_REASONS"
          :key="tag"
          type="button"
          class="quick-chip"
          :data-report-quick="tag"
          @click="applyQuickReason(tag)"
        >
          {{ tag }}
        </button>
      </div>
    </div>

    <div class="section">
      <div class="label">举报 / 申诉理由（必填，1～300 字）</div>
      <textarea
        v-model="form.reason"
        rows="4"
        maxlength="300"
        class="reason-box"
        placeholder="请客观描述事实经过（管理员可同步核对本局完整聊天与位置记录）"
        data-testid="report-reason"
      />
    </div>

    <div class="section">
      <div class="label">证据截图（选填，最多 9 张，自动压缩上传）</div>
      <input ref="fileEl" type="file" accept="image/jpeg,image/png,image/*" class="hidden-file" @change="onPickFile" />
      <div class="img-grid">
        <div v-for="(url, idx) in form.evidenceImgs" :key="url" class="img-item">
          <img :src="resolveAssetUrl(url)" alt="证据图" />
          <button type="button" class="img-del" @click="removeImg(idx)">×</button>
        </div>
        <button
          v-if="form.evidenceImgs.length < 9"
          type="button"
          class="img-add"
          :disabled="uploading"
          data-testid="report-upload-btn"
          @click="fileEl?.click()"
        >
          {{ uploading ? '上传中' : '+ 传图' }}
        </button>
      </div>
    </div>

    <van-button
      round
      block
      type="danger"
      :loading="submitting"
      data-testid="report-submit"
      @click="onSubmit"
    >
      提交工单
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

.target-line {
  margin: 0 0 8px;
  font-size: 13px;
  color: #646566;
}

.appeal-tip {
  margin: 0 0 12px;
  padding: 10px;
  border-radius: 10px;
  background: #fff7e6;
  color: #ad6800;
  font-size: 12px;
  line-height: 1.5;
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

.reason-box {
  width: 100%;
  padding: 8px 10px;
  border: 1px solid #dcdee0;
  border-radius: 10px;
  font-size: 13px;
  font-family: inherit;
  resize: vertical;
}

.quick-reasons {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.quick-chip {
  padding: 4px 10px;
  border: 1px solid #ebedf0;
  border-radius: 999px;
  background: #f7f8fa;
  font-size: 12px;
  color: #323233;
  cursor: pointer;
}

.quick-chip:hover {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
}

.hidden-file {
  display: none;
}

.img-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.img-item {
  position: relative;
  width: 64px;
  height: 64px;
}

.img-item img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  border-radius: 8px;
}

.img-del {
  position: absolute;
  top: -6px;
  right: -6px;
  width: 18px;
  height: 18px;
  border: none;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.7);
  color: #fff;
  font-size: 12px;
  line-height: 18px;
  cursor: pointer;
}

.img-add {
  width: 64px;
  height: 64px;
  border: 1.5px dashed #dcdee0;
  border-radius: 8px;
  background: #fafafa;
  color: #646566;
  font-size: 12px;
  cursor: pointer;
}
</style>
