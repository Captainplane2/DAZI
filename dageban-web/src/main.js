import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import { createAppRouter } from './router'
import { useAuthStore } from './stores/auth'
import { setApiErrorHandler, setTokenProvider } from './api/http'
import { createApiErrorHandler } from './api/errorHandler'
import { initNativeApp } from './platform/native'
import './styles/global.css'

async function bootstrap() {
  const app = createApp(App)
  const pinia = createPinia()
  app.use(pinia)

  const auth = useAuthStore(pinia)
  await auth.restore()
  setTokenProvider(() => auth.token)

  const router = createAppRouter(undefined, { auth })
  setApiErrorHandler(createApiErrorHandler({ auth, router }))
  app.use(router)

  // 等待首次路由解析完成再挂载，避免 /admin 首屏闪现移动端布局
  await router.isReady()
  initNativeApp({ router })
  app.mount('#app')
}

bootstrap()
