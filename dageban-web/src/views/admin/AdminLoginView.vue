<script setup>
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/router/guards'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const form = reactive({ email: '', password: '' })
const submitting = ref(false)
const error = ref('')

const deniedNotice = computed(() =>
  route.query.denied && auth.isLoggedIn && !auth.isAdmin
    ? `当前登录的账号（${auth.profile?.email ?? '学生账号'}）不是管理员，请切换管理员账号。`
    : ''
)

async function onSubmit() {
  error.value = ''
  if (!form.email.trim() || !form.password) {
    error.value = '请输入管理员邮箱和密码'
    return
  }
  submitting.value = true
  try {
    const profile = await auth.login(form.email, form.password)
    if (profile.role !== 1) {
      auth.clear()
      error.value = '该账号不是管理员，无法进入管理后台'
      return
    }
    router.replace(safeRedirect(route.query.redirect, '/admin'))
  } catch (e) {
    error.value = e?.message || '登录失败'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="admin-login" data-layout="admin">
    <form class="login-card" @submit.prevent="onSubmit">
      <div class="login-brand">
        <span class="login-logo">搭</span>
        <div>
          <h1>搭个伴管理后台</h1>
          <p>仅限平台预置管理员账号登录</p>
        </div>
      </div>
      <p v-if="deniedNotice" class="login-notice" data-testid="denied-notice">{{ deniedNotice }}</p>
      <label class="login-field">
        <span>管理员邮箱</span>
        <input v-model="form.email" type="email" autocomplete="username" placeholder="admin@example.com" />
      </label>
      <label class="login-field">
        <span>密码</span>
        <input v-model="form.password" type="password" autocomplete="current-password" placeholder="请输入密码" />
      </label>
      <p v-if="error" class="login-error" data-testid="login-error">{{ error }}</p>
      <button type="submit" class="login-submit" :disabled="submitting">{{ submitting ? '登录中…' : '登录' }}</button>
      <router-link to="/" class="login-back">← 返回移动端预览</router-link>
    </form>
  </div>
</template>

<style scoped>
.admin-login {
  min-width: 1024px;
  min-height: 100vh;
  display: grid;
  place-items: center;
  background:
    radial-gradient(circle at 20% 20%, rgba(255, 107, 61, 0.16), transparent 40%),
    #1f1f24;
}

.login-card {
  width: 400px;
  padding: 36px 36px 28px;
  border-radius: 16px;
  background: #fff;
  box-shadow: 0 30px 80px rgba(0, 0, 0, 0.35);
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 8px;
}

.login-logo {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  background: var(--dz-primary);
  color: #fff;
  font-size: 22px;
  font-weight: 700;
}

.login-brand h1 {
  margin: 0;
  font-size: 20px;
  color: #1f1f24;
}

.login-brand p {
  margin: 4px 0 0;
  font-size: 12px;
  color: #969799;
}

.login-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 13px;
  color: #646566;
}

.login-field input {
  height: 40px;
  padding: 0 12px;
  border: 1px solid #dcdee0;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
}

.login-field input:focus {
  border-color: var(--dz-primary);
}

.login-notice {
  margin: 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff7e6;
  color: #ad6800;
  font-size: 13px;
}

.login-error {
  margin: 0;
  color: #ee0a24;
  font-size: 13px;
}

.login-submit {
  height: 42px;
  border: none;
  border-radius: 8px;
  background: var(--dz-primary);
  color: #fff;
  font-size: 15px;
  cursor: pointer;
}

.login-submit:disabled {
  opacity: 0.6;
  cursor: default;
}

.login-back {
  align-self: center;
  font-size: 13px;
  color: #969799;
  text-decoration: none;
}
</style>
