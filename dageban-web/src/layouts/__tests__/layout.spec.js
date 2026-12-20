import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { describe, expect, it, vi } from 'vitest'
import App from '@/App.vue'
import { createAppRouter, resolveLayout } from '@/router'
import { mockViewport } from '@/test/setup'

vi.mock('@/api/health', () => ({ fetchHealth: vi.fn().mockResolvedValue({ service: 'dageban-server' }) }))
vi.mock('@/api/gathering', () => ({ listPreviewGatherings: vi.fn().mockRejectedValue(new Error('offline')) }))
vi.mock('qrcode', () => ({ default: { toDataURL: vi.fn().mockResolvedValue('data:image/png;base64,qr') } }))

async function mountAt(path, { desktop }) {
  mockViewport({ desktop })
  const router = createAppRouter(createMemoryHistory())
  router.push(path)
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [createPinia(), router] }, attachTo: document.body })
  await flushPromises()
  return { wrapper, router }
}

describe('布局路由壳', () => {
  it('路径划分：/admin/** 为后台布局，其余为移动端布局', () => {
    const router = createAppRouter(createMemoryHistory())
    expect(resolveLayout(router.resolve('/'))).toBe('mobile')
    expect(resolveLayout(router.resolve('/me'))).toBe('mobile')
    expect(resolveLayout(router.resolve('/not-exist'))).toBe('mobile')
    expect(resolveLayout(router.resolve('/admin'))).toBe('admin')
    expect(resolveLayout(router.resolve('/admin/users'))).toBe('admin')
    expect(resolveLayout(router.resolve('/admin/unknown'))).toBe('admin')
  })

  it('桌面浏览器访问首页：420px 纯展示手机引流模型 + APK 下载二维码，无底部 Tab/后台入口/健康检查', async () => {
    const { wrapper, router } = await mountAt('/', { desktop: true })
    const stage = wrapper.find('[data-layout="mobile"]')
    expect(stage.classes()).toContain('is-desktop')
    expect(wrapper.find('[data-testid="mobile-frame"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="desktop-phone-showcase"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="desktop-aside"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="apk-qr"]').attributes('src')).toBe('data:image/png;base64,qr')
    expect(wrapper.find('[data-layout="admin"]').exists()).toBe(false)
    // 引流页不应暴露可点底部 Tab、登录按钮、管理员入口及后端健康检查卡片
    expect(wrapper.find('.van-tabbar').exists()).toBe(false)
    expect(wrapper.find('.admin-entry').exists()).toBe(false)
    expect(wrapper.find('[data-testid="health-card"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="guest-prompt"]').exists()).toBe(false)
    // 后端未启动时静默降级展示内置示例卡片，点击不跳登录
    expect(wrapper.findAll('[data-testid="showcase-card"]').length).toBeGreaterThan(0)
    await wrapper.find('[data-testid="showcase-card"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/')
    wrapper.unmount()
  })

  it('手机访问普通路径：全屏移动端应用，无预览框侧栏且不显示后端健康检查', async () => {
    const { wrapper } = await mountAt('/', { desktop: false })
    expect(wrapper.find('[data-layout="mobile"]').classes()).not.toContain('is-desktop')
    expect(wrapper.find('[data-testid="desktop-aside"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="desktop-phone-showcase"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="health-card"]').exists()).toBe(false)
    expect(wrapper.find('.van-tabbar').exists()).toBe(true)
    wrapper.unmount()
  })

  it('访问 /admin：切换为桌面宽屏后台框架并保留服务健康检查', async () => {
    const { wrapper } = await mountAt('/admin', { desktop: true })
    expect(wrapper.find('[data-layout="admin"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="mobile-frame"]').exists()).toBe(false)
    expect(wrapper.findAll('.admin-menu-item')).toHaveLength(6)
    expect(wrapper.find('.admin-title').text()).toBe('运行概览')
    expect(wrapper.find('[data-testid="health-card"]').text()).toContain('dageban-server')
    wrapper.unmount()
  })
})
