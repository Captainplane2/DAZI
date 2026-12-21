<script setup>
import { computed, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import 'vant/es/toast/style'
import { DEFAULT_TAG_CATALOG, getTagCatalog } from '@/api/tags'

const props = defineProps({
  presetTags: { type: Array, default: () => [] },
  customTags: { type: Array, default: () => [] },
  preferredCategory: { type: String, default: '' },
  title: { type: String, default: '兴趣与习惯标签' }
})

const emit = defineEmits(['update:presetTags', 'update:customTags'])

const catalog = ref(DEFAULT_TAG_CATALOG)
const activeGroup = ref('')
const customInput = ref('')

const maxPreset = computed(() => catalog.value?.maxPreset ?? 7)
const maxCustom = computed(() => catalog.value?.maxCustom ?? 2)
const maxCustomLength = computed(() => catalog.value?.maxCustomLength ?? 12)

const CANONICAL_CATEGORIES = ['约饭', '自习', '运动', '桌游', '出游', '其他']

const interestCategories = computed(() => {
  const rawKeys = Object.keys(catalog.value?.interests || {})
  const ordered = [
    ...CANONICAL_CATEGORIES.filter((k) => rawKeys.includes(k)),
    ...rawKeys.filter((k) => !CANONICAL_CATEGORIES.includes(k))
  ]
  if (props.preferredCategory && ordered.includes(props.preferredCategory)) {
    return [props.preferredCategory, ...ordered.filter((k) => k !== props.preferredCategory)]
  }
  return ordered
})

const currentInterestTags = computed(() => {
  const key = activeGroup.value || props.preferredCategory || interestCategories.value[0] || ''
  return catalog.value?.interests?.[key] || []
})

const currentGroupKey = computed(() => activeGroup.value || props.preferredCategory || interestCategories.value[0] || '')

function togglePreset(tag) {
  const list = [...(props.presetTags || [])]
  const idx = list.indexOf(tag)
  if (idx >= 0) {
    list.splice(idx, 1)
    emit('update:presetTags', list)
    return
  }
  if (list.length >= maxPreset.value) {
    showToast(`最多选择 ${maxPreset.value} 个预设标签`)
    return
  }
  list.push(tag)
  emit('update:presetTags', list)
}

function addCustom() {
  const clean = customInput.value.trim()
  if (!clean) return
  if ([...clean].length > maxCustomLength.value) {
    showToast(`自定义标签最多 ${maxCustomLength.value} 个字`)
    return
  }
  const list = [...(props.customTags || [])]
  if (list.includes(clean)) {
    customInput.value = ''
    return
  }
  if (list.length >= maxCustom.value) {
    showToast(`最多添加 ${maxCustom.value} 个自定义标签`)
    return
  }
  list.push(clean)
  emit('update:customTags', list)
  customInput.value = ''
}

function removeCustom(tag) {
  emit(
    'update:customTags',
    (props.customTags || []).filter((t) => t !== tag)
  )
}

onMounted(async () => {
  try {
    const data = await getTagCatalog({ silent: true })
    if (data?.interests) catalog.value = data
  } catch {
    // 保留兜底词库
  }
})
</script>

<template>
  <section class="tag-selector" data-testid="tag-selector">
    <div class="ts-head">
      <strong>{{ title }}</strong>
      <span class="ts-count">预设 {{ presetTags.length }}/{{ maxPreset }} · 自定义 {{ customTags.length }}/{{ maxCustom }}</span>
    </div>

    <div class="ts-sub">兴趣主题（用于推荐同频组局与搭子）</div>
    <div class="group-tabs">
      <button
        v-for="cat in interestCategories"
        :key="cat"
        type="button"
        class="group-tab"
        :class="{ 'is-active': currentGroupKey === cat }"
        @click="activeGroup = cat"
      >
        {{ cat }}
      </button>
    </div>
    <div class="chip-wrap">
      <button
        v-for="tag in currentInterestTags"
        :key="tag"
        type="button"
        class="tag-chip"
        :class="{ 'is-active': presetTags.includes(tag) }"
        :data-preset-tag="tag"
        @click="togglePreset(tag)"
      >
        {{ tag }}
      </button>
    </div>

    <div class="ts-sub">习惯与氛围</div>
    <div class="chip-wrap">
      <button
        v-for="tag in catalog.habits || []"
        :key="tag"
        type="button"
        class="tag-chip"
        :class="{ 'is-active': presetTags.includes(tag) }"
        :data-preset-tag="tag"
        @click="togglePreset(tag)"
      >
        {{ tag }}
      </button>
    </div>

    <div class="ts-sub">自定义短标签（选填，最多 {{ maxCustom }} 个，每项 ≤ {{ maxCustomLength }} 字）</div>
    <div class="custom-row">
      <input
        v-model="customInput"
        type="text"
        :maxlength="maxCustomLength"
        placeholder="如：不吃香菜、摄影新手"
        data-testid="custom-tag-input"
        @keyup.enter.prevent="addCustom"
      />
      <button type="button" class="add-btn" data-testid="custom-tag-add" @click="addCustom">添加</button>
    </div>

    <div v-if="presetTags.length || customTags.length" class="picked-wrap" data-testid="selected-tags-summary">
      <span v-for="t in presetTags" :key="`p-${t}`" class="picked-chip" @click="togglePreset(t)">{{ t }} ×</span>
      <span v-for="t in customTags" :key="`c-${t}`" class="picked-chip is-custom" @click="removeCustom(t)">#{{ t }} ×</span>
    </div>
  </section>
</template>

<style scoped>
.tag-selector {
  padding: 12px;
  border-radius: 12px;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.ts-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  color: #1f1f24;
}

.ts-count {
  font-size: 11px;
  color: #969799;
}

.ts-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #646566;
}

.group-tabs {
  display: flex;
  gap: 6px;
  overflow-x: auto;
  scrollbar-width: none;
}

.group-tabs::-webkit-scrollbar {
  display: none;
}

.group-tab {
  flex: 0 0 auto;
  padding: 3px 10px;
  border: 1px solid #ebedf0;
  border-radius: 999px;
  background: #f7f8fa;
  font-size: 12px;
  color: #646566;
  cursor: pointer;
}

.group-tab.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
  font-weight: 600;
}

.chip-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.tag-chip {
  padding: 4px 10px;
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
}

.custom-row input {
  flex: 1;
  min-width: 0;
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
  color: #323233;
  cursor: pointer;
}

.picked-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding-top: 4px;
  border-top: 1px solid #f2f3f5;
}

.picked-chip {
  padding: 2px 8px;
  border-radius: 999px;
  background: #fff4ef;
  color: var(--dz-primary);
  font-size: 11px;
  cursor: pointer;
}

.picked-chip.is-custom {
  background: #edf5ff;
  color: #1664d8;
}
</style>
