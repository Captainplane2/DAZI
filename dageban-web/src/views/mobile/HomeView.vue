<script setup>
import HealthCard from '@/components/HealthCard.vue'

const categories = [
  { icon: '🍜', label: '约饭' },
  { icon: '🏀', label: '运动' },
  { icon: '📚', label: '自习' },
  { icon: '🎲', label: '桌游' },
  { icon: '🏞️', label: '出游' },
  { icon: '✨', label: '其他' }
]
</script>

<template>
  <div class="home">
    <section class="hero">
      <h2>一个人太无聊？来搭个伴 🎈</h2>
      <p>湖大 · 中南 · 湖师大，随手开一个 2～8 人小局</p>
    </section>

    <van-grid :column-num="3" :border="false" class="categories">
      <van-grid-item v-for="item in categories" :key="item.label" :text="item.label">
        <template #icon>
          <span class="category-icon">{{ item.icon }}</span>
        </template>
      </van-grid-item>
    </van-grid>

    <HealthCard />

    <van-empty image="search" description="组局广场列表将在 #5 切片上线" />
  </div>
</template>

<style scoped>
.home {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hero {
  padding: 18px 16px;
  border-radius: 16px;
  color: #fff;
  background: linear-gradient(135deg, #ff6b3d, #ffb347);
}

.hero h2 {
  margin: 0 0 6px;
  font-size: 18px;
}

.hero p {
  margin: 0;
  font-size: 13px;
  opacity: 0.9;
}

.categories {
  border-radius: 14px;
  overflow: hidden;
}

.category-icon {
  font-size: 24px;
}
</style>
