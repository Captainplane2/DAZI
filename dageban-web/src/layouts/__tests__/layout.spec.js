import { flushPromises, mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory } from 'vue-router'
import { describe, expect, it, vi } from 'vitest'
import App from '@/App.vue'
import { createAppRouter, resolveLayout } from '@/router'
import { mockViewport } from '@/test/setup'

vi.mock('@/api/health', () => ({ fetchHealth: vi.fn().mockResolvedValue({ service: 'dageban-server' }) }))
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

  it('桌面浏览器访问普通路径：420px 居中预览框 + APK 下载二维码', async () => {
    const { wrapper } = await mountAt('/', { desktop: true })
    const stage = wrapper.find('[data-layout="mobile"]')
    expect(stage.classes()).toContain('is-desktop')
    expect(wrapper.find('[data-testid="mobile-frame"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="desktop-aside"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="apk-qr"]').attributes('src')).toBe('data:image/png;base64,qr')
    expect(wrapper.find('[data-layout="admin"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="health-card"]').text()).toContain('dageban-server')
    wrapper.unmount()
  })

  it('手机访问普通路径：全屏移动端视图，无预览框侧栏', async () => {
    const { wrapper } = await mountAt('/', { desktop: false })
    expect(wrapper.find('[data-layout="mobile"]').classes()).not.toContain('is-desktop')
    expect(wrapper.find('[data-testid="desktop-aside"]').exists()).toBe(false)
    expect(wrapper.find('.van-tabbar').exists()).toBe(true)
    wrapper.unmount()
  })

  it('访问 /admin：切换为桌面宽屏后台框架', async () => {
    const { wrapper } = await mountAt('/admin', { desktop: true })
    expect(wrapper.find('[data-layout="admin"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="mobile-frame"]').exists()).toBe(false)
    expect(wrapper.findAll('.admin-menu-item')).toHaveLength(5)
    expect(wrapper.find('.admin-title').text()).toBe('运行概览')
    wrapper.unmount()
  })
})
