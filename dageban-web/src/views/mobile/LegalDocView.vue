<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { PRIVACY_POLICY_DOC, USER_AGREEMENT_DOC } from '@/constants/legalDocs'

const route = useRoute()
const router = useRouter()

const doc = computed(() => (route.meta.docType === 'privacy' ? PRIVACY_POLICY_DOC : USER_AGREEMENT_DOC))

function goBack() {
  if (window.history.length > 1) router.back()
  else router.replace('/')
}
</script>

<template>
  <article class="legal-page" data-testid="legal-doc-page">
    <header class="legal-head">
      <h2>{{ doc.title }}</h2>
      <p class="legal-meta">版本 {{ doc.version }} · 生效日期：{{ doc.effectiveDate }}</p>
      <p class="legal-intro">{{ doc.intro }}</p>
    </header>

    <section v-for="sec in doc.sections" :key="sec.heading" class="legal-sec">
      <h3>{{ sec.heading }}</h3>
      <ul>
        <li v-for="(item, idx) in sec.items" :key="idx">{{ item }}</li>
      </ul>
    </section>

    <div class="legal-foot">
      <van-button round block type="primary" @click="goBack">我已知晓，返回</van-button>
    </div>
  </article>
</template>

<style scoped>
.legal-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-bottom: 20px;
}

.legal-head,
.legal-sec {
  padding: 14px 16px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(31, 31, 36, 0.04);
}

.legal-head h2 {
  margin: 0 0 4px;
  font-size: 18px;
  color: #1f1f24;
}

.legal-meta {
  margin: 0 0 10px;
  font-size: 12px;
  color: #969799;
}

.legal-intro {
  margin: 0;
  font-size: 13px;
  line-height: 1.65;
  color: #323233;
}

.legal-sec h3 {
  margin: 0 0 8px;
  font-size: 14px;
  color: #1f1f24;
}

.legal-sec ul {
  margin: 0;
  padding-left: 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
  line-height: 1.65;
  color: #4b4c52;
}

.legal-foot {
  padding: 4px 0;
}
</style>
