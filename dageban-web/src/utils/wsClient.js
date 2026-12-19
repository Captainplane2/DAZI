/**
 * 通用 WebSocket 托管客户端（Issue #1 §8 双通道帧协议）：
 *  - 自动拼接同域或 VITE_API_BASE 对应的 ws(s):// 地址并附带 ?token=<jwt>
 *  - 每 25 秒发送 { type: "PING" } 保活
 *  - 断线后指数退避自动重连：1s → 2s → 4s → 8s → 上限 15s，并在重连后触发 onReconnect 补拉遗漏数据
 *  - 主动关闭或收到服务端策略终止码（1008）时停止重连
 */
export const HEARTBEAT_MS = 25_000
export const BACKOFF_DELAYS_MS = Object.freeze([1000, 2000, 4000, 8000, 15_000])

export function buildWsUrl(path, token, { apiBase = import.meta.env.VITE_API_BASE || '', location = globalThis.window?.location } = {}) {
  const cleanPath = path.startsWith('/') ? path : `/${path}`
  let origin
  if (apiBase) {
    const parsed = new URL(apiBase)
    const wsProto = parsed.protocol === 'https:' ? 'wss:' : 'ws:'
    origin = `${wsProto}//${parsed.host}`
  } else if (location) {
    const wsProto = location.protocol === 'https:' ? 'wss:' : 'ws:'
    origin = `${wsProto}//${location.host}`
  } else {
    origin = 'ws://localhost:5173'
  }
  const url = new URL(cleanPath, origin)
  if (token) url.searchParams.set('token', token)
  return url.toString()
}

export function nextBackoffDelay(attempt) {
  const idx = Math.min(Math.max(0, attempt), BACKOFF_DELAYS_MS.length - 1)
  return BACKOFF_DELAYS_MS[idx]
}

export function createWsClient({
  path,
  getToken,
  onMessage,
  onOpen,
  onClose,
  onReconnect,
  WebSocketImpl = globalThis.WebSocket,
  heartbeatMs = HEARTBEAT_MS
}) {
  let ws = null
  let closed = false
  let hasConnectedOnce = false
  let attempt = 0
  let heartbeatTimer = null
  let reconnectTimer = null

  function clearTimers() {
    if (heartbeatTimer) clearInterval(heartbeatTimer)
    if (reconnectTimer) clearTimeout(reconnectTimer)
    heartbeatTimer = null
    reconnectTimer = null
  }

  function startHeartbeat() {
    if (heartbeatTimer) clearInterval(heartbeatTimer)
    heartbeatTimer = setInterval(() => {
      if (ws && ws.readyState === 1) {
        try {
          ws.send(JSON.stringify({ type: 'PING' }))
        } catch {
          // 交由 onclose 重连
        }
      }
    }, heartbeatMs)
  }

  function scheduleReconnect() {
    if (closed) return
    const delay = nextBackoffDelay(attempt)
    attempt += 1
    reconnectTimer = setTimeout(() => {
      if (!closed) connect()
    }, delay)
  }

  function connect() {
    const token = typeof getToken === 'function' ? getToken() : ''
    if (closed || !token || typeof WebSocketImpl !== 'function') return
    clearTimers()
    const url = buildWsUrl(path, token)
    const socket = new WebSocketImpl(url)
    ws = socket

    socket.onopen = () => {
      if (ws !== socket) return
      const reconnecting = hasConnectedOnce
      hasConnectedOnce = true
      attempt = 0
      startHeartbeat()
      onOpen?.()
      if (reconnecting) onReconnect?.()
    }

    socket.onmessage = (event) => {
      if (ws !== socket) return
      let frame
      try {
        frame = JSON.parse(event.data)
      } catch {
        return
      }
      if (frame?.type === 'PONG') return
      onMessage?.(frame)
    }

    socket.onerror = () => {
      // onclose 会紧随触发
    }

    socket.onclose = (event) => {
      if (ws !== socket) return
      clearTimers()
      ws = null
      onClose?.(event)
      // 1008（POLICY_VIOLATION，如 KICKED / ROOM_LOCKED）或主动停止时不再重连
      if (!closed && event?.code !== 1008) {
        scheduleReconnect()
      }
    }
  }

  function send(payload) {
    if (!ws || ws.readyState !== 1) return false
    ws.send(JSON.stringify(payload))
    return true
  }

  function stop() {
    closed = true
    clearTimers()
    if (ws) {
      const current = ws
      ws = null
      try {
        current.close(1000, 'client_close')
      } catch {
        // 忽略已关闭状态
      }
    }
  }

  return {
    connect,
    send,
    stop,
    isOpen: () => Boolean(ws && ws.readyState === 1)
  }
}
