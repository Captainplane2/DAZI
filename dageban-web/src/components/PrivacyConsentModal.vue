<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  acceptConsent,
  consentDeclined,
  consentReady,
  declineConsent,
  hasConsent,
  reopenConsentPrompt
} from '@/platform/consent'
import { resolveLayout } from '@/router/layout'

const route = useRoute()
const router = useRouter()

const bypassRoutes = new Set(['agreement', 'privacy'])

const shouldBlock = computed(() => {
  if (!consentReady.value || hasConsent.value) return false
  if (resolveLayout(route) === 'admin') return false
  if (bypassRoutes.has(route.name)) return false
  return true
})

function openDoc(name) {
  router.push({ name })
}
</script>

<template>
  <div v-if="shouldBlock" class="consent-mask" role="dialog" aria-modal="true" data-testid="privacy-consent-modal">
    <div v-if="!consentDeclined" class="consent-card">
      <div class="consent-badge">首次启动合规提示</div>
      <h3 class="consent-title">欢迎使用「搭个伴」</h3>
      <p class="consent-lead">
        为保护岳麓山三校同学的合法权益与个人隐私，请在开始使用前阅读
        <button type="button" class="doc-link" data-testid="consent-open-agreement" @click="openDoc('agreement')">《用户服务协议》</button>
        和
        <button type="button" class="doc-link" data-testid="consent-open-privacy" @click="openDoc('privacy')">《隐私政策》</button>
        ：
      </p>
      <ul class="consent-list">
        <li><strong>同意前零采集</strong>：点击同意前，我们不会提前调用定位、高德地图或系统通知权限。</li>
        <li><strong>最小隐私红线</strong>：学信网核验仅校验学校、在籍、有效期与性别 4 项，绝不存储姓名、学号、照片或身份证号。</li>
        <li><strong>定位权限说明</strong>：距离测算、地图选点与发位置需授予定位权限；拒绝定位将停用位置与地图服务，不使用学校中心坐标估算。</li>
        <li><strong>安全取证说明</strong>：聊天软撤回后学生端隐藏原文，仅在举报仲裁时供管理员核验原始记录。</li>
      </ul>
      <div class="consent-actions">
        <van-button round block type="primary" data-testid="consent-accept" @click="acceptConsent">
          同意并继续
        </van-button>
        <button type="button" class="decline-btn" data-testid="consent-decline" @click="declineConsent">
          不同意并退出
        </button>
      </div>
    </div>

    <div v-else class="consent-card" data-testid="consent-declined-screen">
      <h3 class="consent-title">需要您的同意方可继续</h3>
      <p class="consent-lead">
        您暂未同意《用户服务协议》与《隐私政策》，本平台未采集您的任何定位或个人隐私信息。如需使用岳麓山三校线下组局服务，请重新阅读并同意后进入。
      </p>
      <div class="consent-actions">
        <van-button round block type="primary" data-testid="consent-reopen" @click="reopenConsentPrompt">
          重新阅读协议
        </van-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.consent-mask {
  position: fixed;
  inset: 0;
  z-index: 2000;
  background: rgba(17, 19, 24, 0.62);
  backdrop-filter: blur(4px);
  display: grid;
  place-items: center;
  padding: 20px;
}

.consent-card {
  width: 100%;
  max-width: 356px;
  padding: 20px 18px 18px;
  border-radius: 18px;
  background: #fff;
  box-shadow: 0 20px 48px rgba(0, 0, 0, 0.25);
}

.consent-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 999px;
  background: #fff4ef;
  color: var(--dz-primary);
  font-size: 11px;
  font-weight: 600;
}

.consent-title {
  margin: 8px 0 8px;
  font-size: 18px;
  color: #1f1f24;
}

.consent-lead {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.6;
  color: #4b4c52;
}

.doc-link {
  padding: 0;
  border: none;
  background: transparent;
  color: var(--dz-primary);
  font-weight: 600;
  font-size: 13px;
  cursor: pointer;
}

.consent-list {
  margin: 0 0 16px;
  padding-left: 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
  line-height: 1.55;
  color: #646566;
}

.consent-list strong {
  color: #1f1f24;
}

.consent-actions {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.decline-btn {
  border: none;
  background: transparent;
  color: #969799;
  font-size: 13px;
  cursor: pointer;
  padding: 4px 10px;
}
</style>
