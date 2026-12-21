<script setup>
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import 'vant/es/toast/style'
import { SCHOOLS, getSchool, isCampusEmail, passwordProblem } from '@/constants/schools'
import { register, sendEmailCode } from '@/api/auth'
import { useCountdown } from '@/composables/useCountdown'

const route = useRoute()
const router = useRouter()

const form = reactive({ schoolCode: 'HNU', email: '', code: '', password: '', confirm: '', agreed: false })
const school = computed(() => getSchool(form.schoolCode))
const emailValid = computed(() => isCampusEmail(form.email, form.schoolCode))
const { remaining, running, start } = useCountdown(60)
const sending = ref(false)
const submitting = ref(false)
const formRef = ref()

const codeButtonText = computed(() => (running.value ? `${remaining.value}s 后重发` : '发送验证码'))

const rules = {
  email: [
    { required: true, message: '请输入校园邮箱' },
    { validator: (value) => isCampusEmail(value, form.schoolCode), message: () => `请使用 ${school.value.domain} 或其二级子域邮箱` }
  ],
  code: [{ required: true, message: '请输入验证码' }, { pattern: /^\d{6}$/, message: '验证码为 6 位数字' }],
  password: [{ validator: (value) => passwordProblem(value) || true }],
  confirm: [{ validator: (value) => value === form.password, message: '两次输入的密码不一致' }]
}

function selectSchool(code) {
  form.schoolCode = code
  if (form.email) formRef.value?.validate('email').catch(() => {})
}

async function onSendCode() {
  if (running.value || sending.value) return
  if (!emailValid.value) {
    formRef.value?.validate('email').catch(() => {})
    return
  }
  sending.value = true
  try {
    await sendEmailCode({ email: form.email.trim(), schoolCode: form.schoolCode })
    start()
    showSuccessToast('验证码已发送，请查收校园邮箱')
  } catch {
    // 40904 已注册 / 42901 冷却或锁定 等由全局处理器提示
  } finally {
    sending.value = false
  }
}

async function onSubmit() {
  if (!form.agreed) {
    showToast('请先阅读并同意《用户服务协议》与《隐私政策》')
    return
  }
  submitting.value = true
  try {
    const email = form.email.trim()
    await register({ email, schoolCode: form.schoolCode, code: form.code, password: form.password })
    showSuccessToast('注册成功，请登录')
    await router.replace({ name: 'login', query: { email, ...(route.query.redirect ? { redirect: route.query.redirect } : {}) } })
  } catch {
    // 40001 验证码错误 / 42901 锁定 / 40904 已注册 等由全局处理器提示
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <div class="auth-hero">
      <h2>加入搭个伴</h2>
      <p>仅限湖大 · 中南 · 湖师大在校学生，使用校园邮箱验证</p>
    </div>

    <div class="school-picker" role="radiogroup" aria-label="选择学校">
      <button
        v-for="item in SCHOOLS"
        :key="item.code"
        type="button"
        role="radio"
        :aria-checked="form.schoolCode === item.code"
        class="school-option"
        :class="{ 'is-active': form.schoolCode === item.code }"
        :data-school="item.code"
        @click="selectSchool(item.code)"
      >
        <strong>{{ item.shortName }}</strong>
        <span>{{ item.domain }}</span>
      </button>
    </div>

    <van-form ref="formRef" class="auth-form" @submit="onSubmit">
      <van-cell-group inset>
        <van-field
          v-model="form.email"
          name="email"
          label="校园邮箱"
          type="email"
          autocomplete="username"
          :placeholder="`例如 xxx@${school.domain}`"
          :rules="rules.email"
        />
        <van-field
          v-model="form.code"
          name="code"
          label="验证码"
          type="digit"
          maxlength="6"
          autocomplete="one-time-code"
          placeholder="6 位数字"
          :rules="rules.code"
        >
          <template #button>
            <van-button
              size="small"
              type="primary"
              plain
              round
              native-type="button"
              data-testid="send-code"
              :disabled="running"
              :loading="sending"
              @click="onSendCode"
            >
              {{ codeButtonText }}
            </van-button>
          </template>
        </van-field>
        <van-field
          v-model="form.password"
          name="password"
          label="设置密码"
          type="password"
          autocomplete="new-password"
          placeholder="至少 8 位"
          :rules="rules.password"
        />
        <van-field
          v-model="form.confirm"
          name="confirm"
          label="确认密码"
          type="password"
          autocomplete="new-password"
          placeholder="再次输入密码"
          :rules="rules.confirm"
        />
      </van-cell-group>
      <p class="auth-tip">验证码 5 分钟内有效，同一邮箱 60 秒内只能发送一次；连续输错 5 次将锁定 30 分钟。</p>
      <label class="agree-row">
        <input v-model="form.agreed" type="checkbox" data-testid="register-agree" />
        <span>
          我已阅读并同意
          <router-link :to="{ name: 'agreement' }">《用户服务协议》</router-link>
          与
          <router-link :to="{ name: 'privacy' }">《隐私政策》</router-link>
        </span>
      </label>
      <div class="auth-actions">
        <van-button round block type="primary" native-type="submit" :loading="submitting" loading-text="注册中…">注册</van-button>
        <router-link class="auth-link" :to="{ name: 'login', query: route.query.redirect ? { redirect: route.query.redirect } : {} }">
          已有账号？去登录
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

.school-picker {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin-bottom: 12px;
}

.school-option {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 10px 4px;
  border: 1px solid #ebedf0;
  border-radius: 12px;
  background: #fff;
  color: #323233;
  cursor: pointer;
  font: inherit;
}

.school-option strong {
  font-size: 15px;
}

.school-option span {
  font-size: 11px;
  color: #969799;
}

.school-option.is-active {
  border-color: var(--dz-primary);
  background: #fff4ef;
  color: var(--dz-primary);
}

.auth-form :deep(.van-cell-group--inset) {
  margin: 0;
}

.auth-tip {
  margin: 10px 4px 0;
  font-size: 12px;
  line-height: 1.6;
  color: #969799;
}

.auth-actions {
  margin-top: 20px;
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

.agree-row {
  margin-top: 12px;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  font-size: 12px;
  line-height: 1.5;
  color: #646566;
  cursor: pointer;
}

.agree-row a {
  color: var(--dz-primary);
  text-decoration: none;
  font-weight: 600;
}
</style>
