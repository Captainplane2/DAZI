<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showSuccessToast } from 'vant'
import 'vant/es/toast/style'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/router/guards'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const form = reactive({ email: typeof route.query.email === 'string' ? route.query.email : '', password: '' })
const submitting = ref(false)

async function onSubmit() {
  submitting.value = true
  try {
    const profile = await auth.login(form.email, form.password)
    showSuccessToast(`欢迎回来，${profile.nickname}`)
    router.replace(safeRedirect(route.query.redirect, '/me'))
  } catch {
    // 错误码由全局处理器提示（40101 邮箱或密码错误 / 40301 封禁）
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <div class="auth-hero">
      <h2>欢迎回到搭个伴</h2>
      <p>使用校园邮箱和密码登录</p>
    </div>
    <van-form class="auth-form" @submit="onSubmit">
      <van-cell-group inset>
        <van-field
          v-model="form.email"
          name="email"
          label="邮箱"
          type="email"
          autocomplete="username"
          placeholder="校园邮箱"
          :rules="[{ required: true, message: '请输入邮箱' }]"
        />
        <van-field
          v-model="form.password"
          name="password"
          label="密码"
          type="password"
          autocomplete="current-password"
          placeholder="请输入密码"
          :rules="[{ required: true, message: '请输入密码' }]"
        />
      </van-cell-group>
      <div class="auth-actions">
        <van-button round block type="primary" native-type="submit" :loading="submitting" loading-text="登录中…">登录</van-button>
        <router-link class="auth-link" :to="{ name: 'register', query: route.query.redirect ? { redirect: route.query.redirect } : {} }">
          还没有账号？校园邮箱注册
        </router-link>
      </div>
    </van-form>
  </div>
</template>

<style scoped>
.auth-hero {
  padding: 20px 8px 16px;
}

.auth-hero h2 {
  margin: 0 0 6px;
  font-size: 22px;
  color: #1f1f24;
}

.auth-hero p {
  margin: 0;
  font-size: 13px;
  color: #969799;
}

.auth-form :deep(.van-cell-group--inset) {
  margin: 0;
}

.auth-actions {
  margin-top: 24px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
}

.auth-link {
  font-size: 13px;
  color: var(--dz-primary);
  text-decoration: none;
}
</style>
