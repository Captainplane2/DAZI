<script setup>
import { useRouter } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import 'vant/es/dialog/style'
import 'vant/es/toast/style'
import { useAuthStore } from '@/stores/auth'
import { schoolName } from '@/constants/schools'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'

const router = useRouter()
const auth = useAuthStore()

function comingSoon(issue) {
  showToast(`该功能将在 ${issue} 切片上线`)
}

async function onLogout() {
  try {
    await showConfirmDialog({ title: '退出登录', message: '确定要退出当前账号吗？' })
  } catch {
    return
  }
  auth.clear()
  router.replace({ name: 'login' })
}
</script>

<template>
  <div v-if="auth.profile" class="me">
    <section class="me-card">
      <UserAvatar :src="auth.profile.avatar" :name="auth.profile.nickname" :size="64" />
      <div class="me-info">
        <div class="me-name" data-testid="me-nickname">{{ auth.profile.nickname }}</div>
        <div class="me-school">{{ schoolName(auth.profile.schoolCode) }} · {{ auth.profile.email }}</div>
        <VerifyBadge :verify-level="auth.profile.verifyLevel" :school-code="auth.profile.schoolCode" :gender="auth.profile.gender" />
      </div>
    </section>

    <section class="me-stats">
      <div class="stat">
        <strong data-testid="me-credit">{{ auth.profile.creditScore }}</strong>
        <span>信用分</span>
      </div>
      <div class="stat">
        <strong>Lv{{ auth.profile.verifyLevel }}</strong>
        <span>认证等级</span>
      </div>
      <div class="stat">
        <strong>{{ auth.profile.role === 1 ? '管理员' : '学生' }}</strong>
        <span>身份</span>
      </div>
    </section>

    <div v-if="auth.profile.creditScore < 60" class="credit-warn" data-testid="me-credit-warn">
      当前信用分低于 60，暂不可发起新组局且最多同时参与 1 个未结束组局。
    </div>

    <van-cell-group inset class="me-menu">
      <van-cell title="我的组局" icon="friends-o" is-link :to="{ name: 'my-gatherings' }" />
      <van-cell title="编辑资料" icon="edit" is-link :to="{ name: 'profile-edit' }" />
      <van-cell title="我的公开名片" icon="idcard" is-link :to="{ name: 'user-card', params: { id: auth.profile.id } }" />
      <van-cell
        title="学信网学籍核验"
        icon="certificate"
        is-link
        :value="auth.profile.verifyLevel >= 2 ? '已核验' : '升级 Lv2'"
        :to="{ name: 'verify' }"
      />
      <van-cell title="信用分流水" icon="balance-list-o" is-link :to="{ name: 'credit-logs' }" />
      <van-cell v-if="auth.isAdmin" title="进入管理后台" icon="setting-o" is-link to="/admin" />
    </van-cell-group>

    <div class="me-logout">
      <van-button round block plain type="danger" data-testid="logout" @click="onLogout">退出登录</van-button>
    </div>
  </div>
  <div v-else class="me-loading"><van-loading>加载中…</van-loading></div>
</template>

<style scoped>
.me {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.me-card {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px 16px;
  border-radius: 16px;
  background: linear-gradient(135deg, #fff4ef, #fff);
  box-shadow: 0 4px 14px rgba(31, 31, 36, 0.06);
}

.me-info {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  min-width: 0;
}

.me-name {
  font-size: 18px;
  font-weight: 600;
  color: #1f1f24;
}

.me-school {
  font-size: 12px;
  color: #969799;
  word-break: break-all;
}

.me-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  padding: 14px 0;
  border-radius: 14px;
  background: #fff;
}

.stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.stat strong {
  font-size: 18px;
  color: #1f1f24;
}

.stat span {
  font-size: 12px;
  color: #969799;
}

.me-menu {
  margin: 0;
}

.credit-warn {
  padding: 10px 12px;
  border-radius: 10px;
  background: #fff1f0;
  color: #cf1322;
  font-size: 12px;
  line-height: 1.5;
}

.me-logout {
  margin-top: 8px;
}

.me-loading {
  display: grid;
  place-items: center;
  padding: 80px 0;
}
</style>
