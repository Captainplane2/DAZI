import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { BACKOFF_DELAYS_MS, buildWsUrl, createWsClient, nextBackoffDelay } from '../wsClient'

class FakeWebSocket {
  static instances = []
  constructor(url) {
    this.url = url
    this.readyState = 0
    this.sent = []
    this.closed = false
    FakeWebSocket.instances.push(this)
  }
  open() {
    this.readyState = 1
    this.onopen?.()
  }
  emitMessage(obj) {
    this.onmessage?.({ data: JSON.stringify(obj) })
  }
  send(data) {
    this.sent.push(JSON.parse(data))
  }
  close(code = 1000) {
    this.readyState = 3
    this.closed = true
    this.onclose?.({ code })
  }
}

describe('WebSocket 托管客户端（心跳与指数退避重连）', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    FakeWebSocket.instances = []
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('正确构建同域与跨域名 ws/wss 地址', () => {
    expect(buildWsUrl('/ws/notify', 'tok', { apiBase: '', location: { protocol: 'http:', host: 'localhost:5173' } }))
      .toBe('ws://localhost:5173/ws/notify?token=tok')
    expect(buildWsUrl('/ws/chat/5', 'tok', { apiBase: 'https://dazi.example.com' }))
      .toBe('wss://dazi.example.com/ws/chat/5?token=tok')
  })

  it('退避序列为 1s → 2s → 4s → 8s → 15s 封顶', () => {
    expect(BACKOFF_DELAYS_MS).toEqual([1000, 2000, 4000, 8000, 15000])
    expect(nextBackoffDelay(0)).toBe(1000)
    expect(nextBackoffDelay(3)).toBe(8000)
    expect(nextBackoffDelay(10)).toBe(15000)
  })

  it('每 25 秒发 PING，断线按退避重连并触发 onReconnect 补拉', () => {
    const onMessage = vi.fn()
    const onReconnect = vi.fn()
    const client = createWsClient({
      path: '/ws/notify',
      getToken: () => 'jwt',
      onMessage,
      onReconnect,
      WebSocketImpl: FakeWebSocket
    })

    client.connect()
    const ws1 = FakeWebSocket.instances[0]
    ws1.open()
    expect(onReconnect).not.toHaveBeenCalled()

    vi.advanceTimersByTime(25_000)
    expect(ws1.sent).toEqual([{ type: 'PING' }])

    // PONG 被静默消费，业务帧透传
    ws1.emitMessage({ type: 'PONG', ts: 123 })
    ws1.emitMessage({ type: 'NOTIFY', data: { id: 1 } })
    expect(onMessage).toHaveBeenCalledTimes(1)

    // 异常断线（非 1008）：1 秒后重连
    ws1.close(1006)
    expect(FakeWebSocket.instances).toHaveLength(1)
    vi.advanceTimersByTime(1000)
    expect(FakeWebSocket.instances).toHaveLength(2)

    const ws2 = FakeWebSocket.instances[1]
    ws2.open()
    expect(onReconnect).toHaveBeenCalledTimes(1)

    // 1008（KICKED / ROOM_LOCKED）不再自动重连
    ws2.close(1008)
    vi.advanceTimersByTime(30_000)
    expect(FakeWebSocket.instances).toHaveLength(2)
    client.stop()
  })
})
