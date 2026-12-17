<script setup>
import { computed } from 'vue'
import { GENDER_LABEL, getSchool } from '@/constants/schools'

const props = defineProps({
  verifyLevel: { type: Number, default: 1 },
  schoolCode: { type: String, default: '' },
  gender: { type: Number, default: 0 }
})

// Lv2 展示「学籍已核验 · 校名与性别」（Issue #1 用户故事 13），Lv1 仅展示校园邮箱已验证
const text = computed(() => {
  if (props.verifyLevel >= 2) {
    const parts = [getSchool(props.schoolCode)?.shortName, GENDER_LABEL[props.gender]].filter(Boolean)
    return `学籍已核验${parts.length ? ' · ' + parts.join(' ') : ''}`
  }
  return 'Lv1 · 校园邮箱已验证'
})
</script>

<template>
  <van-tag :type="verifyLevel >= 2 ? 'success' : 'primary'" plain round>{{ text }}</van-tag>
</template>
