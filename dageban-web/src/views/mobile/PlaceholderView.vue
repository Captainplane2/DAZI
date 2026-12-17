<script setup>
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <van-empty
    v-if="route.meta.notFound"
    image="error"
    description="页面不存在"
  >
    <van-button round type="primary" size="small" to="/">返回广场</van-button>
  </van-empty>
  <van-empty v-else :description="`「${route.meta.title}」将在 ${route.meta.issue} 切片实现`" />
</template>
