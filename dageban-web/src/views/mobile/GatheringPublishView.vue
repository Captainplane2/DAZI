<script setup>
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog, showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import 'vant/es/dialog/style'
import { publishGathering } from '@/api/gathering'
import { ErrorCode } from '@/api/errorCodes'
import {
  CATEGORIES,
  COST_TYPES,
  defaultAttendanceWindow,
  GENDER_LIMITS,
  SCHOOL_SCOPES,
  toDateTimeLocalValue,
  toLocalIsoDateTime
} from '@/constants/gatherings'
import { isInYueluBounds } from '@/utils/geo'
import { useAuthStore } from '@/stores/auth'
import LocationPicker from '@/components/LocationPicker.vue'
import TagSelector from '@/components/TagSelector.vue'

const router = useRouter()
const auth = useAuthStore()

// 默认开场时间为 2 小时后、持续 2 小时
const defaultStart = new Date(Date.now() + 2 * 3600 * 1000)
const defaultEnd = new Date(Date.now() + 4 * 3600 * 1000)

const form = reactive({
  category: '约饭',
  title: '',
  description: '',
  startTime: toDateTimeLocalValue(defaultStart),
  endTime: toDateTimeLocalValue(defaultEnd),
  minPeople: 2,
  maxPeople: 4,
  freeCancelMinutes: 120,
  attendanceWindowMinutes: defaultAttendanceWindow('约饭'),
  genderLimit: 0,
  schoolScope: 2,
  costType: 1,
  budgetPerPerson: '',
  presetTags: [],
  customTags: [],
  location: {
    poiId: '',
    locationName: '',
    address: '',
    lat: null,
    lng: null
  }
})

const submitting = ref(false)
const isLv2 = computed(() => (auth.profile?.verifyLevel ?? 1) >= 2)
const userGender = computed(() => auth.profile?.gender ?? 0)

function onCategorySelect(value) {
  form.category = value
  // 切换活动类型自动带出默认出勤录入时限（仍可手动修改）
  form.attendanceWindowMinutes = defaultAttendanceWindow(value)
}

function genderDisabled(value) {
  if (value === 0) return false
  if (!isLv2.value) return true
  return userGender.value !== value
}

async function onSubmit() {
  const title = form.title.trim()
  if (!title || title.length > 30) {
    showToast('请填写 1～30 字的组局标题')
    return
  }
  const startIso = toLocalIsoDateTime(form.startTime)
  const endIso = toLocalIsoDateTime(form.endTime)
  if (!startIso || !endIso || new Date(form.startTime) <= new Date() || new Date(form.endTime) <= new Date(form.startTime)) {
    showToast('开场须晚于当前时间，且结束须晚于开场')
    return
  }
  if (Number(form.minPeople) < 2 || Number(form.maxPeople) > 8 || Number(form.minPeople) > Number(form.maxPeople)) {
    showToast('人数范围须在 2～8 人之间，且最少人数不超过最多人数')
    return
  }
  if (Number(form.attendanceWindowMinutes) < 15 || Number(form.attendanceWindowMinutes) > 180) {
    showToast('出勤录入时限须在 15～180 分钟之间')
    return
  }
  const locName = (form.location.locationName || '').trim()
  if (!locName || form.location.lat == null || form.location.lng == null) {
    showToast('请先开启定位并在高德地图上选择具体集合地点')
    return
  }
  if (!isInYueluBounds(form.location.lat, form.location.lng)) {
    showToast('集合地点须位于岳麓山大学城范围内')
    return
  }

  const payload = {
    category: form.category,
    title,
    description: form.description.trim() || null,
    startTime: startIso,
    endTime: endIso,
    freeCancelMinutes: Number(form.freeCancelMinutes),
    attendanceWindowMinutes: Number(form.attendanceWindowMinutes),
    minPeople: Number(form.minPeople),
    maxPeople: Number(form.maxPeople),
    genderLimit: Number(form.genderLimit),
    schoolScope: Number(form.schoolScope),
    costType: Number(form.costType),
    budgetPerPerson: form.budgetPerPerson === '' ? null : Number(form.budgetPerPerson),
    presetTags: [...form.presetTags],
    customTags: [...form.customTags],
    poiId: form.location.poiId || null,
    locationName: locName,
    address: (form.location.address || '').trim() || null,
    lat: form.location.lat,
    lng: form.location.lng
  }

  submitting.value = true
  try {
    const created = await publishGathering(payload, { silent: true })
    showSuccessToast('组局发布成功')
    await router.replace({ name: 'gathering-detail', params: { id: created.id } })
  } catch (err) {
    if (err.code === ErrorCode.LEVEL_REQUIRED) {
      showConfirmDialog({ title: '需要 Lv2 学籍核验', message: '限性别组局需先完成学信网学籍核验，是否立即前往？' })
        .then(() => router.push({ name: 'verify' }))
        .catch(() => {})
    } else if (err.code !== ErrorCode.UNAUTHORIZED && err.code !== ErrorCode.BANNED) {
      showToast(err.message)
    }
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <form class="publish-form" @submit.prevent="onSubmit">
    <section class="block">
      <div class="block-title">活动类型</div>
      <div class="chip-grid">
        <button
          v-for="cat in CATEGORIES"
          :key="cat.value"
          type="button"
          class="chip"
          :class="{ 'is-active': form.category === cat.value }"
          :data-publish-category="cat.value"
          @click="onCategorySelect(cat.value)"
        >
          {{ cat.icon }} {{ cat.label }}
        </button>
      </div>
    </section>

    <van-cell-group inset class="group">
      <van-field
        v-model="form.title"
        name="title"
        label="组局标题"
        maxlength="30"
        show-word-limit
        placeholder="例如：周五晚南门小火锅 4 人拼桌"
        data-testid="publish-title"
      />
      <van-field
        v-model="form.description"
        name="description"
        label="活动说明"
        type="textarea"
        rows="2"
        maxlength="200"
        show-word-limit
        placeholder="选填：集合细节、注意事项等"
      />
    </van-cell-group>

    <section class="block">
      <div class="block-title">时间与时间窗</div>
      <div class="field-row">
        <label>开始时间</label>
        <input v-model="form.startTime" type="datetime-local" class="native-input" data-testid="publish-start" />
      </div>
      <div class="field-row">
        <label>结束时间</label>
        <input v-model="form.endTime" type="datetime-local" class="native-input" data-testid="publish-end" />
      </div>
      <div class="two-col">
        <label class="num-field">
          <span>无责退出线（开场前/分）</span>
          <input v-model.number="form.freeCancelMinutes" type="number" min="0" max="1440" />
        </label>
        <label class="num-field">
          <span>对称出勤单侧时限（开场前后各 15–180 分）</span>
          <input
            v-model.number="form.attendanceWindowMinutes"
            type="number"
            min="15"
            max="180"
            data-testid="publish-attendance-window"
          />
        </label>
      </div>
    </section>

    <section class="block">
      <div class="block-title">人数、范围与费用</div>
      <div class="two-col">
        <label class="num-field">
          <span>最少成局人数（2–8）</span>
          <input v-model.number="form.minPeople" type="number" min="2" max="8" data-testid="publish-min" />
        </label>
        <label class="num-field">
          <span>最多人数（2–8）</span>
          <input v-model.number="form.maxPeople" type="number" min="2" max="8" data-testid="publish-max" />
        </label>
      </div>

      <div class="option-row">
        <span class="option-label">学校范围</span>
        <div class="chip-row">
          <button
            v-for="item in SCHOOL_SCOPES"
            :key="item.value"
            type="button"
            class="chip"
            :class="{ 'is-active': form.schoolScope === item.value }"
            @click="form.schoolScope = item.value"
          >
            {{ item.label }}
          </button>
        </div>
      </div>

      <div class="option-row">
        <span class="option-label">性别限制</span>
        <div class="chip-row">
          <button
            v-for="item in GENDER_LIMITS"
            :key="item.value"
            type="button"
            class="chip"
            :class="{ 'is-active': form.genderLimit === item.value, 'is-disabled': genderDisabled(item.value) }"
            :disabled="genderDisabled(item.value)"
            :data-gender-limit="item.value"
            @click="form.genderLimit = item.value"
          >
            {{ item.label }}
          </button>
        </div>
        <p v-if="!isLv2" class="small-tip">
          Lv1 仅可发起性别不限组局；<router-link :to="{ name: 'verify' }">升级 Lv2</router-link> 后可发起同性局。
        </p>
      </div>

      <div class="option-row">
        <span class="option-label">费用方式</span>
        <div class="chip-row">
          <button
            v-for="item in COST_TYPES"
            :key="item.value"
            type="button"
            class="chip"
            :class="{ 'is-active': form.costType === item.value }"
            @click="form.costType = item.value"
          >
            {{ item.label }}
          </button>
        </div>
      </div>

      <label v-if="form.costType !== 4" class="num-field">
        <span>人均参考预算（元，选填）</span>
        <input v-model="form.budgetPerPerson" type="number" min="0" step="1" placeholder="例如 40" />
      </label>
    </section>

    <TagSelector
      v-model:preset-tags="form.presetTags"
      v-model:custom-tags="form.customTags"
      :preferred-category="form.category"
      title="活动标签（选填，助你匹配同频搭子）"
    />

    <LocationPicker v-model="form.location" :school-code="auth.profile?.schoolCode || 'HNU'" />

    <p class="immutability-tip">提示：组局发布后系统将自动把你加入为首位成员（当前人数=1）并开放咨询聊天室；时间、地点、人数与性别限制发布后不可修改。</p>

    <van-button
      round
      block
      type="primary"
      native-type="submit"
      :loading="submitting"
      loading-text="发布中…"
      data-testid="publish-submit"
    >
      确认发起组局
    </van-button>
  </form>
</template>

<style scoped>
.publish-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-bottom: 20px;
}

.block {
  padding: 12px;
  border-radius: 12px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.block-title {
  font-size: 14px;
  font-weight: 600;
  color: #1f1f24;
}

.group {
  margin: 0;
}

.chip-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.chip {
  padding: 6px 10px;
  border: 1px solid #ebedf0;
  border-radius: 8px;
  background: #fff;
  font-size: 12px;
  color: #323233;
  cursor: pointer;
}

.chip.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
  font-weight: 600;
}

.chip.is-disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.field-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
  color: #646566;
}

.native-input {
  flex: 1;
  max-width: 220px;
  height: 34px;
  padding: 0 8px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  font-size: 13px;
}

.two-col {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.num-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: #646566;
}

.num-field input {
  height: 34px;
  padding: 0 8px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  font-size: 13px;
  width: 100%;
}

.option-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.option-label {
  font-size: 12px;
  color: #646566;
}

.small-tip {
  margin: 0;
  font-size: 11px;
  color: #969799;
}

.small-tip a {
  color: var(--dz-primary);
}

.immutability-tip {
  margin: 0 4px;
  font-size: 12px;
  line-height: 1.6;
  color: #969799;
}
</style>
