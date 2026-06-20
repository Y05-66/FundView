import api from './index'

/**
 * 非流式聊天
 */
export function chat(message, sessionId = 'default') {
  return api.post('/ai/chat', { message, sessionId })
}

/**
 * 获取聊天历史
 */
export function getChatHistory(sessionId = 'default', limit = 50) {
  return api.get('/ai/history', { params: { sessionId, limit } })
}

/**
 * 清空聊天历史
 */
export function clearChatHistory(sessionId = 'default') {
  return api.delete('/ai/history', { params: { sessionId } })
}

/**
 * 获取 AI 模型状态
 */
export function getModelStatus() {
  return api.get('/ai/models/status')
}

/**
 * 切换 AI 模型
 */
export function switchModel(modelName) {
  return api.post('/ai/models/switch', null, { params: { modelName } })
}

/**
 * 重置所有 AI 模型状态
 */
export function resetModels() {
  return api.post('/ai/models/reset')
}

/**
 * SSE 流式聊天
 * 返回 EventSource 实例，调用方负责关闭
 *
 * @param {string} message - 用户消息
 * @param {string} sessionId - 会话ID
 * @param {function} onToken - 每收到一个 token 片段时回调
 * @param {function} onComplete - 流结束时回调
 * @param {function} onError - 出错时回调
 * @returns {EventSource}
 */
export function chatStream(message, sessionId = 'default', onToken, onComplete, onError) {
  const token = localStorage.getItem('token')
  const params = new URLSearchParams({
    message,
    sessionId
  })
  if (token) {
    params.set('token', token)
  }

  const url = `/api/v1/ai/chat/stream?${params.toString()}`
  const eventSource = new EventSource(url)

  eventSource.onmessage = (event) => {
    if (event.data === '[DONE]') {
      eventSource.close()
      onComplete?.()
    } else {
      onToken?.(event.data)
    }
  }

  eventSource.onerror = (error) => {
    eventSource.close()
    onError?.(error)
  }

  return eventSource
}
