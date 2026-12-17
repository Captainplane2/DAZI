import { onBeforeUnmount, onMounted, ref } from 'vue'

/** 桌面浏览器判定：视口宽度 ≥ 768px 时将移动端页面放入 420px 居中预览框 */
export const DESKTOP_QUERY = '(min-width: 768px)'

export function useDesktop(query = DESKTOP_QUERY) {
  const mql = typeof window !== 'undefined' && typeof window.matchMedia === 'function' ? window.matchMedia(query) : null
  const isDesktop = ref(Boolean(mql?.matches))
  const update = (event) => {
    isDesktop.value = event.matches
  }

  onMounted(() => mql?.addEventListener?.('change', update))
  onBeforeUnmount(() => mql?.removeEventListener?.('change', update))

  return { isDesktop }
}
