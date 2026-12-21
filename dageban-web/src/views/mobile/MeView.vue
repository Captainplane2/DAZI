<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { showConfirmDialog } from 'vant'
import 'vant/es/dialog/style'
import { useAuthStore } from '@/stores/auth'
import { creditLevelMeta } from '@/constants/credit'
import { schoolName } from '@/constants/schools'
import UserAvatar from '@/components/UserAvatar.vue'
import VerifyBadge from '@/components/VerifyBadge.vue'
import CreditLevelBadge from '@/components/CreditLevelBadge.vue'

const router = useRouter()
const auth = useAuthStore()

const levelMeta = computed(() =>
  creditLevelMeta(auth.profile?.creditLevel, auth.profile?.creditScore)
)
const presetTags = computed(() => auth.profile?.presetTags || [])
const customTags = computed(() => auth.profile?.customTags || [])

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
        <div v-if="presetTags.length || customTags.length" class="me-tags" data-testid="me-tags">
          <span v-for="t in presetTags" :key="`p-${t}`" class="tag-pill">{{ t }}</span>
          <span v-for="t in customTags" :key="`c-${t}`" class="tag-pill is-custom">#{{ t }}</span>
        </div>
      </div>
    </section>

    <section class="me-stats">
      <div class="stat">
        <div data-testid="me-credit">
          <CreditLevelBadge :level="auth.profile.creditLevel" :fallback-score="auth.profile.creditScore" />
        </div>
        <span>信誉等级</span>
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

    <div v-if="levelMeta.warning" class="credit-warn" :class="`tone-${levelMeta.tone}`" data-testid="me-credit-warn">
      {{ levelMeta.warning }}
    </div>

    <div v-if="auth.profile.reputationDormant" class="dormant-tip" data-testid="me-dormant-tip">
      近 60 天未参与线下组局，当前暂柔和展示为「信誉良好」（底分未扣减），完成 1 次正常履约即可恢复原高信誉等级。
    </div>

    <van-cell-group inset class="me-menu">
      <van-cell title="我的组局" icon="friends-o" is-link :to="{ name: 'my-gatherings' }" />
      <van-cell v-if="!auth.isAdmin" title="同频搭子推荐" icon="fire-o" is-link :to="{ name: 'recommended-users' }" />
      <van-cell v-if="!auth.isAdmin" title="搭子好友" icon="contact-o" is-link :to="{ name: 'friends' }" />
      <van-cell title="编辑资料与兴趣标签" icon="edit" is-link :to="{ name: 'profile-edit' }" />
      <van-cell title="我的公开名片" icon="idcard" is-link :to="{ name: 'user-card', params: { id: auth.profile.id } }" />
      <van-cell
        title="学信网学籍核验"
        icon="certificate"
        is-link
        :value="auth.profile.verifyLevel >= 2 ? '已核验' : '升级 Lv2'"
        :to="{ name: 'verify' }"
      />
      <van-cell title="信誉记录" icon="balance-list-o" is-link :to="{ name: 'credit-logs' }" />
      <van-cell title="用户服务协议" icon="description-o" is-link :to="{ name: 'agreement' }" />
      <van-cell title="隐私政策" icon="shield-o" is-link :to="{ name: 'privacy' }" />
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

.me-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 4px;
}

.tag-pill {
  padding: 1px 7px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid #f2dfd7;
  color: #4b4c52;
  font-size: 11px;
}

.tag-pill.is-custom {
  background: #edf5ff;
  border-color: #d6e4ff;
  color: #1664d8;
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
  justify-content: center;
  gap: 6px;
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

.credit-warn.tone-amber {
  background: #fffbe6;
  color: #ad6800;
}

.credit-warn.tone-orange {
  background: #fff2e8;
  color: #d4380d;
}

.dormant-tip {
  padding: 10px 12px;
  border-radius: 10px;
  background: #edf5ff;
  color: #1664d8;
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
