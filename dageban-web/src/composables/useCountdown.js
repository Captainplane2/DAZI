import { computed, getCurrentInstance, onBeforeUnmount, ref } from 'vue'

/** 秒级倒计时（验证码重发冷却） */
export function useCountdown(seconds) {
  const remaining = ref(0)
  const running = computed(() => remaining.value > 0)
  let timer = null

  function stop() {
    if (timer) clearInterval(timer)
    timer = null
    remaining.value = 0
  }

  function start(from = seconds) {
    stop()
    remaining.value = from
    timer = setInterval(() => {
      remaining.value -= 1
      if (remaining.value <= 0) stop()
    }, 1000)
  }

  if (getCurrentInstance()) onBeforeUnmount(stop)

  return { remaining, running, start, stop }
}
