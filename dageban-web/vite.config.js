import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { VantResolver } from '@vant/auto-import-resolver'
import { fileURLToPath, URL } from 'node:url'

/**
 * 本地开发代理：拦截 /_AMapService/ 并自动附加安全密钥 jscode，镜像生产 deploy/nginx-site.conf 规则。
 * 安全密钥仅从无 VITE_ 前缀的环境变量 AMAP_SECURITY_JS_CODE 读取，不进入前端产物，不向浏览器暴露。
 */
function createAmapProxyPlugin(securityJsCode) {
  return {
    name: 'amap-service-proxy',
    configureServer(server) {
      server.middlewares.use('/_AMapService', async (req, res) => {
        if (!securityJsCode) {
          res.statusCode = 503
          res.setHeader('Content-Type', 'application/json; charset=utf-8')
          res.end(JSON.stringify({ status: '0', info: 'AMAP_SECURITY_JS_CODE_NOT_CONFIGURED' }))
          return
        }
        const parsed = new URL(req.url || '/', 'http://localhost')
        if (parsed.searchParams.has('jscode')) {
          res.statusCode = 400
          res.setHeader('Content-Type', 'application/json; charset=utf-8')
          res.end(JSON.stringify({ status: '0', info: 'JSCODE_NOT_ALLOWED_FROM_CLIENT' }))
          return
        }
        const isStyle = parsed.pathname.startsWith('/v4/map/styles')
        const upstreamBase = isStyle ? 'https://webapi.amap.com' : 'https://restapi.amap.com'
        const upstream = new URL(parsed.pathname + parsed.search, upstreamBase)
        upstream.searchParams.set('jscode', securityJsCode)

        try {
          const upstreamRes = await fetch(upstream.toString(), {
            method: req.method || 'GET',
            headers: { Accept: req.headers.accept || '*/*' }
          })
          res.statusCode = upstreamRes.status
          const contentType = upstreamRes.headers.get('content-type')
          if (contentType) res.setHeader('Content-Type', contentType)
          const body = Buffer.from(await upstreamRes.arrayBuffer())
          res.end(body)
        } catch {
          res.statusCode = 502
          res.setHeader('Content-Type', 'application/json; charset=utf-8')
          res.end(JSON.stringify({ status: '0', info: 'AMAP_UPSTREAM_UNAVAILABLE' }))
        }
      })
    }
  }
}

// 本地联调：/api 与 /ws 统一代理到后端（默认 http://127.0.0.1:8080），/_AMapService 代理高德安全密钥
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://127.0.0.1:8080'
  const amapSecurityJsCode = env.AMAP_SECURITY_JS_CODE || ''

  return {
    plugins: [
      vue(),
      createAmapProxyPlugin(amapSecurityJsCode),
      // Vant 4 组件按需自动引入（含样式），减少移动端首屏体积
      Components({ resolvers: [VantResolver()], dts: false })
    ],
    resolve: {
      alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) }
    },
    server: {
      port: 5173,
      strictPort: true,
      // 保留原始 Host（镜像生产 Nginx proxy_set_header Host $host），避免 Spring Boot #15 CORS 校验将同源 Vite 代理请求误判为跨域 403
      proxy: {
        '/api': { target: proxyTarget, changeOrigin: false },
        '/uploads': { target: proxyTarget, changeOrigin: false },
        '/ws': { target: proxyTarget, changeOrigin: false, ws: true }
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
