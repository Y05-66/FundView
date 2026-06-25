/**
 * AI 聊天工具 - WebSocket 流式通信
 */

const app = getApp()

let socketTask = null
let onTokenCallback = null
let onCompleteCallback = null
let onErrorCallback = null
let reconnectTimer = null
let isConnecting = false
let isSending = false
let isConnected = false

/**
 * 建立 WebSocket 连接
 */
let connectPromise = null

function connect() {
  if (socketTask && !isConnecting && isConnected) return Promise.resolve()
  if (connectPromise) return connectPromise

  connectPromise = new Promise((resolve, reject) => {
    const token = wx.getStorageSync('token') || ''
    const baseUrl = app.globalData.baseUrl || ''
    const wsUrl = baseUrl.replace('http', 'ws').replace('/api/v1', '') + '/ws/ai/chat?token=' + token

    isConnecting = true

    socketTask = wx.connectSocket({
      url: wsUrl,
      success: () => {
        console.log('[AI] WebSocket 连接中...')
      },
      fail: (err) => {
        console.error('[AI] WebSocket 连接失败:', err)
        isConnecting = false
        reject(err)
      }
    })

    socketTask.onOpen(() => {
      console.log('[AI] WebSocket 已连接')
      isConnecting = false
      isConnected = true
      resolve()
    })

    socketTask.onMessage((res) => {
      try {
        const data = JSON.parse(res.data)
        handleMessage(data)
      } catch (e) {
        console.error('[AI] 解析消息失败:', e)
      }
    })

    socketTask.onError((err) => {
      console.error('[AI] WebSocket 错误:', err)
      isConnecting = false
      isConnected = false
      isSending = false
      if (onErrorCallback) {
        onErrorCallback('连接失败，请检查网络')
      }
      reject(err)
    })

    socketTask.onClose(() => {
      console.log('[AI] WebSocket 已关闭')
      socketTask = null
      isConnecting = false
      isConnected = false
      connectPromise = null
      if (isSending && onErrorCallback) {
        onErrorCallback({ errMsg: '连接已断开' })
      }
      isSending = false
    })
  })
  connectPromise.catch(() => { connectPromise = null })
  return connectPromise
}

/**
 * 处理服务端消息
 */
function handleMessage(data) {
  switch (data.type) {
    case 'token':
      if (onTokenCallback) {
        onTokenCallback(data.content)
      }
      break
    case 'done':
      isSending = false
      if (onCompleteCallback) {
        onCompleteCallback()
      }
      break
    case 'error':
      isSending = false
      if (onErrorCallback) {
        onErrorCallback(data.content || 'AI 服务暂时不可用')
      }
      break
    case 'pong':
      // 心跳响应
      break
  }
}

/**
 * 发送聊天消息
 * @param {string} message - 用户消息
 * @param {object} callbacks - { onToken, onComplete, onError }
 * @param {string} sessionId - 会话ID
 */
/**
 * 发送聊天消息
 * @param {string} message - 用户消息
 * @param {object} callbacks - { onToken, onComplete, onError }
 * @param {string} sessionId - 会话ID
 * @description isSending 标志防止并发发送导致回调被覆盖，close() 中会重置
 */
async function sendChatMessage(message, callbacks = {}, sessionId = 'default') {
  // 防止并发发送导致回调被覆盖
  if (isSending) {
    if (callbacks.onError) callbacks.onError('请等待上一条消息完成')
    return
  }
  isSending = true
  onTokenCallback = callbacks.onToken || null
  onCompleteCallback = callbacks.onComplete || null
  onErrorCallback = callbacks.onError || null

  try {
    // 确保连接已建立
    if (!socketTask) {
      await connect()
    }

    // 发送消息
    socketTask.send({
      data: JSON.stringify({
        type: 'chat',
        message: message,
        sessionId: sessionId
      }),
      success: () => {
        console.log('[AI] 消息已发送')
      },
      fail: (err) => {
        console.error('[AI] 发送失败:', err)
        isSending = false
        if (onErrorCallback) {
          onErrorCallback('发送消息失败')
        }
      }
    })
  } catch (err) {
    console.error('[AI] 连接失败:', err)
    isSending = false
    if (onErrorCallback) {
      onErrorCallback('无法连接到 AI 服务')
    }
  }
}

/**
 * 发送心跳
 */
function sendPing() {
  if (socketTask) {
    socketTask.send({
      data: JSON.stringify({ type: 'ping' })
    })
  }
}

/**
 * 关闭连接
 */
function close() {
  if (isSending && onErrorCallback) {
    onErrorCallback({ errMsg: '连接已关闭' })
  }
  isSending = false
  if (socketTask) {
    socketTask.close()
    socketTask = null
  }
  isConnected = false
  connectPromise = null
  onTokenCallback = null
  onCompleteCallback = null
  onErrorCallback = null
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
}

/**
 * 检查连接状态
 */
function checkConnected() {
  return isConnected
}

module.exports = {
  connect,
  sendChatMessage,
  sendPing,
  close,
  isConnected: checkConnected
}
