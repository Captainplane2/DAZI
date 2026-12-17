import { vi } from 'vitest'

// jsdom 未实现 matchMedia；默认按手机屏幕处理，用例可通过 mockViewport 切换
export function mockViewport({ desktop }) {
  window.matchMedia = vi.fn().mockImplementation((query) => ({
    matches: desktop,
    media: query,
    onchange: null,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    addListener: vi.fn(),
    removeListener: vi.fn(),
    dispatchEvent: vi.fn()
  }))
}

mockViewport({ desktop: false })

// jsdom 未实现 scrollTo（路由 scrollBehavior 会调用）
window.scrollTo = vi.fn()
