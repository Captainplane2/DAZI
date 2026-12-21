import { createApp, watch } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { createAppRouter } from './router'
import { useAuthStore } from './stores/auth'
import { setApiErrorHandler, setTokenProvider } from './api/http'
import { createApiErrorHandler } from './api/errorHandler'
import { initNativeApp } from './platform/native'
import { hasConsent, initConsent } from './platform/consent'
import './styles/global.css'

async function bootstrap() {
  const app = createApp(App)
  const pinia = createPinia()
  app.use(pinia)

  await initConsent()

  const auth = useAuthStore(pinia)
  await auth.restore()
  setTokenProvider(() => auth.token)

  const router = createAppRouter(undefined, { auth })
  setApiErrorHandler(createApiErrorHandler({ auth, router }))
  app.use(router)

  // 等待首次路由解析完成再挂载，避免 /admin 首屏闪现移动端布局
  await router.isReady()

  // 严格合规：仅在用户同意《用户协议》与《隐私政策》后初始化原生通知等权限能力
  let nativeStarted = false
  const startNative = () => {
    if (nativeStarted) return
    nativeStarted = true
    initNativeApp({ router })
  }
  if (hasConsent.value) {
    startNative()
  } else {
    const stop = watch(hasConsent, (agreed) => {
      if (agreed) {
        startNative()
        stop()
      }
    })
  }

  app.mount('#app')
}

bootstrap()
