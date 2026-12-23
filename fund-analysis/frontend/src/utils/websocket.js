/**
 * WebSocket工具类 - 用于接收后端数据更新通知
 *
 * 优化特性：
 * - 指数退避重连策略
 * - 心跳检测保持连接
 * - 自动清理无效监听器
 */

import { API_BASE } from './server'

class DataUpdateWebSocket {
  constructor() {
    this.ws = null
    this.reconnectTimer = null
    this.heartbeatTimer = null
    this.listeners = new Map()
    this.isConnected = false
    this.reconnectAttempts = 0
    this.maxReconnectAttempts = 10
    this.baseDelay = 1000 // 基础重连延迟1秒
    this.heartbeatInterval = 30000 // 心跳间隔30秒
    this.visibilityBonded = false

    // 页面重新可见时，即使已达到最大重连次数也自动恢复连接
    if (typeof document !== 'undefined' && !this.visibilityBonded) {
      document.addEventListener('visibilitychange', this.handleVisibilityChange)
      this.visibilityBonded = true
    }
  }

  /**
   * 页面可见性变化处理：从后台切回前台时恢复连接
   */
  handleVisibilityChange = () => {
    if (document.visibilityState === 'visible' && !this.isConnected) {
      if (this.ws && (this.ws.readyState === WebSocket.CONNECTING || this.ws.readyState === WebSocket.OPEN)) {
        return
      }
      // 重置重连次数，让页面重新可见时能重新连接
      this.reconnectAttempts = 0
      console.log('[WebSocket] 页面重新可见，尝试恢复连接')
      this.connect()
    }
  }

  /**
   * 连接WebSocket
   */
  connect() {
    if (this.ws && (this.ws.readyState === WebSocket.CONNECTING || this.ws.readyState === WebSocket.OPEN)) {
      return
    }

    // APK 模式：使用注入的后端地址；Web 模式：使用当前页面所在主机
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
    let wsUrl
    if (API_BASE) {
      const wsProtocol = API_BASE.startsWith('https') ? 'wss:' : 'ws:'
      wsUrl = `${wsProtocol}//${API_BASE.replace(/^https?:\/\//, '')}/ws/data-update`
    } else {
      wsUrl = `${protocol}//${window.location.host}/ws/data-update`
    }
    const token = localStorage.getItem('token')
    if (token) {
      wsUrl += `?token=${encodeURIComponent(token)}`
    }

    try {
      this.ws = new WebSocket(wsUrl)

      this.ws.onopen = () => {
        console.log('[WebSocket] 数据更新连接已建立')
        this.isConnected = true
        this.reconnectAttempts = 0
        this.startHeartbeat()
      }

      this.ws.onmessage = (event) => {
        try {
          const data = JSON.parse(event.data)
          this.handleMessage(data)
        } catch (e) {
          console.error('[WebSocket] 解析消息失败:', e)
        }
      }

      this.ws.onclose = (event) => {
        console.log('[WebSocket] 连接已关闭:', event.code, event.reason)
        this.isConnected = false
        this.stopHeartbeat()
        this.attemptReconnect()
      }

      this.ws.onerror = (error) => {
        console.error('[WebSocket] 连接错误:', error)
        this.isConnected = false
      }
    } catch (e) {
      console.error('[WebSocket] 创建连接失败:', e)
      this.attemptReconnect()
    }
  }

  /**
   * 处理接收到的消息
   */
  handleMessage(data) {
    if (data.type === 'data_update') {
      const { updateType } = data
      console.log(`[WebSocket] 收到数据更新: ${updateType}`, data)

      // 触发对应的监听器
      const listeners = this.listeners.get(updateType) || []
      listeners.forEach(callback => {
        try {
          callback(data)
        } catch (e) {
          console.error('[WebSocket] 监听器执行错误:', e)
        }
      })

      // 触发通用监听器
      const allListeners = this.listeners.get('*') || []
      allListeners.forEach(callback => {
        try {
          callback(data)
        } catch (e) {
          console.error('[WebSocket] 通用监听器执行错误:', e)
        }
      })
    }
  }

  /**
   * 尝试重连（指数退避策略）
   */
  attemptReconnect() {
    if (this.reconnectAttempts >= this.maxReconnectAttempts) {
      console.log('[WebSocket] 达到最大重连次数，停止重连')
      return
    }

    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer)
    }

    this.reconnectAttempts++
    // 指数退避：1s, 2s, 4s, 8s, 16s, 30s(max)
    const delay = Math.min(this.baseDelay * Math.pow(2, this.reconnectAttempts - 1), 30000)
    console.log(`[WebSocket] ${delay / 1000}秒后尝试重连 (${this.reconnectAttempts}/${this.maxReconnectAttempts})`)

    this.reconnectTimer = setTimeout(() => {
      this.connect()
    }, delay)
  }

  /**
   * 启动心跳检测
   */
  startHeartbeat() {
    this.stopHeartbeat()
    this.heartbeatTimer = setInterval(() => {
      if (this.ws && this.ws.readyState === WebSocket.OPEN) {
        this.ws.send(JSON.stringify({ type: 'ping' }))
      }
    }, this.heartbeatInterval)
  }

  /**
   * 停止心跳检测
   */
  stopHeartbeat() {
    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer)
      this.heartbeatTimer = null
    }
  }

  /**
   * 添加数据更新监听器
   * @param {string} updateType - 更新类型: 'fund_list', 'sector', 'market_index', 'fund_detail', '*' (所有)
   * @param {Function} callback - 回调函数
   */
  on(updateType, callback) {
    if (!this.listeners.has(updateType)) {
      this.listeners.set(updateType, [])
    }
    this.listeners.get(updateType).push(callback)

    // 返回取消监听的函数
    return () => {
      const listeners = this.listeners.get(updateType) || []
      const index = listeners.indexOf(callback)
      if (index > -1) {
        listeners.splice(index, 1)
      }
    }
  }

  /**
   * 移除数据更新监听器
   */
  off(updateType, callback) {
    if (!callback) {
      this.listeners.delete(updateType)
    } else {
      const listeners = this.listeners.get(updateType) || []
      const index = listeners.indexOf(callback)
      if (index > -1) {
        listeners.splice(index, 1)
      }
    }
  }

  /**
   * 断开连接
   */
  disconnect() {
    this.stopHeartbeat()

    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer)
      this.reconnectTimer = null
    }

    if (this.ws) {
      this.ws.close()
      this.ws = null
    }

    this.isConnected = false
    this.reconnectAttempts = 0
  }

  /**
   * 获取连接状态
   */
  getStatus() {
    return {
      isConnected: this.isConnected,
      reconnectAttempts: this.reconnectAttempts,
      listenerCount: Array.from(this.listeners.values()).reduce((sum, arr) => sum + arr.length, 0)
    }
  }
}

// 创建单例
const dataUpdateWs = new DataUpdateWebSocket()

export default dataUpdateWs