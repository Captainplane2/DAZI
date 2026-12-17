import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { VantResolver } from '@vant/auto-import-resolver'
import { fileURLToPath, URL } from 'node:url'

// 本地联调：/api 与 /ws 统一代理到后端（默认 http://127.0.0.1:8080），与生产 Nginx 反代路径保持一致
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080'

  return {
    plugins: [
      vue(),
      // Vant 4 组件按需自动引入（含样式），减少移动端首屏体积
      Components({ resolvers: [VantResolver()], dts: false })
    ],
    resolve: {
      alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
    },
    server: {
      port: 5173,
      strictPort: true,
      proxy: {
        '/api': { target: proxyTarget, changeOrigin: true },
        '/ws': { target: proxyTarget, changeOrigin: true, ws: true }
      }
    },
    build: {
      outDir: 'dist',
      sourcemap: false,
      chunkSizeWarningLimit: 800
    },
    test: {
      environment: 'jsdom',
      include: ['src/**/*.spec.js'],
      setupFiles: ['src/test/setup.js'],
      // Vant 的 ES 产物内含 CSS 引用，需交由 Vite 处理
      server: { deps: { inline: ['vant'] } }
    }
  }
})
