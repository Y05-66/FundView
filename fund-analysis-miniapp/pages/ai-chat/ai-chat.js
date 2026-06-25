/**
 * AI 智能助手聊天页面
 *
 * 基于 WebSocket 流式传输的 AI 对话页面，支持多会话管理和历史消息持久化。
 * 使用阿里云 DashScope（通义千问）大模型，通过 WebSocket 实现实时流式回复。
 *
 * 主要功能：
 * - WebSocket 流式对话（逐 token 实时展示 AI 回复）
 * - 多会话管理（新建/切换/删除对话，侧边栏面板）
 * - 服务端历史消息加载和本地会话名自动命名
 * - 快捷问题一键发送
 * - 智能滚动（用户在底部时自动跟随，上滑时保持位置）
 * - 清空当前会话历史
 */
const api = require('../../utils/api')
const ai = require('../../utils/ai')
const themeBehavior = require('../../utils/theme-behavior')

Page({
  behaviors: [themeBehavior],

  data: {
    messages: [],
    inputText: '',
    loading: false,
    streamingIndex: -1,
    scrollToId: '',
    showSidebar: false,
    currentSessionId: 'default',
    currentSessionName: '默认对话',
    sessions: [{ id: 'default', name: '默认对话', timeText: '刚刚' }],
    quickQuestions: [
      '帮我分析一下近期A股市场走势',
      '什么是基金定投？适合新手吗？',
      '如何选择一只好的基金？',
      '股票型和混合型基金有什么区别？'
    ]
  },

  onLoad() {
    this.loadSessions()
    this.loadHistory()
  },

  onHide() {
  },

  onUnload() {
    this.saveCurrentSession()
    ai.close()
  },

  // ========== 侧边栏（从左侧滑出的对话列表面板） ==========
  openSidebar() {
    this.setData({ showSidebar: true })
  },

  closeSidebar() {
    this.setData({ showSidebar: false })
  },

  // ========== 会话管理 ==========
  loadSessions() {
    const saved = wx.getStorageSync('ai_sessions')
    if (saved) {
      this.setData({ sessions: saved })
    }
  },

  saveSessions() {
    wx.setStorageSync('ai_sessions', this.data.sessions)
  },

  newSession() {
    const sessions = this.data.sessions
    const id = 'session_' + Date.now()
    const name = '对话 ' + sessions.length

    sessions.push({
      id,
      name,
      timeText: '刚刚'
    })

    this.setData({ sessions })
    this.saveSessions()
    this.switchToSession(id)
  },

  switchSession(e) {
    const id = e.currentTarget.dataset.id
    this.switchToSession(id)
  },

  // 切换到指定会话：保存当前状态 → 更新 ID/名称 → 清空消息 → 加载新历史
  switchToSession(id) {
    if (this.data.currentSessionId === id) {
      this.setData({ showSidebar: false })
      return
    }

    this.saveCurrentSession()

    const sessions = this.data.sessions
    const session = sessions.find(s => s.id === id)

    this.setData({
      currentSessionId: id,
      currentSessionName: session ? session.name : '对话',
      messages: [],
      showSidebar: false
    })

    this.loadHistory()
  },

  deleteSession(e) {
    const id = e.currentTarget.dataset.id
    if (id === 'default') return

    wx.showModal({
      title: '删除对话',
      content: '确定要删除这个对话吗？',
      success: (res) => {
        if (res.confirm) {
          api.clearAiHistory({ sessionId: id }).catch(() => {})

          let sessions = this.data.sessions.filter(s => s.id !== id)
          this.setData({ sessions })
          this.saveSessions()

          if (this.data.currentSessionId === id) {
            this.switchToSession('default')
          }
        }
      }
    })
  },

  saveCurrentSession() {
    const sessions = this.data.sessions
    const idx = sessions.findIndex(s => s.id === this.data.currentSessionId)
    if (idx !== -1) {
      sessions[idx].timeText = '刚刚'
      if (this.data.messages.length > 0 && sessions[idx].name.startsWith('对话')) {
        const firstUserMsg = this.data.messages.find(m => m.role === 'user')
        if (firstUserMsg) {
          sessions[idx].name = firstUserMsg.content.substring(0, 15) + (firstUserMsg.content.length > 15 ? '...' : '')
        }
      }
      this.setData({ sessions })
      this.saveSessions()
    }
  },

  // ========== 聊天功能 ==========
  // 从服务端加载当前会话的历史消息
  async loadHistory() {
    try {
      const history = await api.getAiHistory({
        sessionId: this.data.currentSessionId,
        limit: 50
      })
      if (history && history.length > 0) {
        const messages = history.map(h => ({
          role: h.role,
          content: h.content,
          timeStr: this.formatTime(h.createdAt)
        }))
        this.setData({ messages })
        this.scrollToBottom()
      }
    } catch (e) {
      // 静默失败
    }
  },

  onInput(e) {
    this.setData({ inputText: e.detail.value })
  },

  onSend() {
    const text = this.data.inputText.trim()
    if (!text || this.data.loading) return
    this.sendMessage(text)
  },

  onQuickQuestion(e) {
    const question = e.currentTarget.dataset.question
    if (question && !this.data.loading) {
      this.sendMessage(question)
    }
  },

  // 发送消息：添加用户消息 → 添加 AI 占位 → 通过 WebSocket 流式接收回复
  sendMessage(text) {
    const messages = this.data.messages
    const now = new Date()

    messages.push({
      role: 'user',
      content: text,
      timeStr: this.formatTime(now)
    })

    const aiIndex = messages.length
    messages.push({
      role: 'assistant',
      content: '',
      streaming: true,
      timeStr: this.formatTime(now)
    })

    this.setData({
      messages,
      inputText: '',
      loading: true,
      streamingIndex: aiIndex,
      scrollToId: 'msg-' + aiIndex
    })

    // 发送消息时强制滚到底部
    this._isAtBottom = true
    this.scrollToBottom()

    ai.sendChatMessage(text, {
      onToken: (token) => {
        const msgs = this.data.messages
        if (msgs[aiIndex]) {
          msgs[aiIndex].content += token
          const update = { messages: msgs }
          // 只有用户在底部时才自动滚动
          if (this._isAtBottom) {
            update.scrollToId = 'msg-' + aiIndex
          }
          this.setData(update)
        }
      },
      onComplete: () => {
        const msgs = this.data.messages
        if (msgs[aiIndex]) {
          msgs[aiIndex].streaming = false
        }
        this.setData({
          messages: msgs,
          loading: false,
          streamingIndex: -1
        })
        this.saveCurrentSession()
        this.scrollToBottom()
      },
      onError: (errMsg) => {
        const msgs = this.data.messages
        if (msgs[aiIndex]) {
          if (!msgs[aiIndex].content) {
            msgs[aiIndex].content = errMsg || 'AI 服务暂时不可用，请稍后再试'
          }
          msgs[aiIndex].streaming = false
        }
        this.setData({
          messages: msgs,
          loading: false,
          streamingIndex: -1
        })
        wx.showToast({ title: errMsg || '请求失败', icon: 'none' })
      }
    }, this.data.currentSessionId)
  },

  // 清空当前会话的服务端历史记录和本地消息
  async clearCurrentChat() {
    try {
      await api.clearAiHistory({ sessionId: this.data.currentSessionId })
      this.setData({ messages: [] })
    } catch (e) {
      // 静默
    }
  },

  // 用户是否在底部（自动滚动前判断）
  _isAtBottom: true,

  onScroll(e) {
    const { scrollHeight, scrollTop, scrollViewHeight } = e.detail
    // 距离底部 100rpx 以内视为"在底部"
    this._isAtBottom = (scrollHeight - scrollTop - scrollViewHeight) < 100
  },

  // 延迟滚动到底部（等 DOM 渲染完成，仅用户在底部时自动滚动）
  scrollToBottom() {
    if (!this._isAtBottom) return
    setTimeout(() => {
      const messages = this.data.messages
      if (messages.length > 0) {
        this.setData({
          scrollToId: 'msg-' + (messages.length - 1)
        })
      }
    }, 100)
  },

  // 格式化时间为 HH:mm
  formatTime(date) {
    if (!date) return ''
    const d = new Date(date)
    const hours = d.getHours().toString().padStart(2, '0')
    const minutes = d.getMinutes().toString().padStart(2, '0')
    return hours + ':' + minutes
  }
})
