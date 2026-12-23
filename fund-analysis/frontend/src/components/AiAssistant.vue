<!--
  AI 基金助手悬浮组件

  功能：
  - 可拖动的悬浮小精灵按钮，左右贴边吸附，未读消息角标 + 脉冲提醒
  - 可拖动、八方向缩放的聊天窗口，附着在按钮一侧
  - 会话管理：新建/切换/删除对话，本地持久化会话列表与命名
  - 流式对话：基于 SSE（EventSource）接收 AI 增量回复
  - 模型管理：查看可用模型、实时切换、重置失败计数
  - 轻量 Markdown 渲染（先转义 HTML 防止 XSS）
  - 关闭窗口时收到新回复自动累积未读角标

  使用方式：
  <AiAssistant />  全局挂载于布局中
-->
<template>
  <div class="ai-assistant">
    <!-- 小精灵按钮（可拖动，只能在左右两边） -->
    <div
      class="ai-float-btn"
      :class="{ dragging: isBtnDragging, 'on-left': btnSide === 'left' }"
      :style="btnStyle"
      @mousedown.stop="startBtnDrag"
      @click="handleBtnClick"
    >
      <span class="ai-icon">🚀</span>
      <span v-if="unreadCount > 0" class="badge">{{ unreadCount }}</span>
      <span v-if="hasNewMessage" class="pulse-ring"></span>
    </div>

    <!-- 聊天窗口（可拖动、可缩放） -->
    <transition name="slide">
      <div
        v-if="isExpanded"
        class="ai-chat-window"
        :style="windowStyle"
        @click.stop
      >
        <!-- 头部（可拖动） -->
        <div class="chat-header" @mousedown.stop="startWindowDrag">
          <div class="header-left">
            <span class="header-rocket">🚀</span>
            <span class="header-title">{{ currentSessionName }}</span>
            <span class="model-tag" @click.stop="showModelPanel = !showModelPanel" :title="'当前模型: ' + currentModel">
              <span class="model-dot" :class="{ unavailable: !isCurrentModelAvailable }"></span>
              {{ currentModel }}
            </span>
          </div>
          <div class="header-right">
            <el-icon class="header-btn" @click.stop="clearCurrentChat" title="清空对话"><Delete /></el-icon>
            <el-icon class="header-btn" @click.stop="toggleExpand"><Close /></el-icon>
          </div>
        </div>

        <!-- 主体：侧边栏 + 聊天 -->
        <div class="chat-body">
          <!-- 左侧边栏 -->
          <div class="chat-sidebar">
            <div class="sidebar-header">
              <span class="sidebar-title">对话列表</span>
              <el-icon class="sidebar-btn" @click.stop="newSession" title="新建对话"><Plus /></el-icon>
            </div>
            <div class="session-list">
              <div
                v-for="s in sessions"
                :key="s.id"
                :class="['session-item', s.id === currentSessionId ? 'active' : '']"
                @click.stop="switchSession(s.id)"
              >
                <div class="session-info">
                  <span class="session-name">{{ s.name }}</span>
                  <span class="session-time">{{ formatSessionTime(s.lastTime) }}</span>
                </div>
                <el-icon class="session-delete" @click.stop="deleteSession(s.id)"><Close /></el-icon>
              </div>
            </div>
          </div>

          <!-- 右侧聊天区域 -->
          <div class="chat-main">
            <!-- 模型选择面板 -->
            <div v-if="showModelPanel" class="model-panel">
              <div class="model-panel-header">
                <span>AI 模型选择</span>
                <el-icon class="header-btn" @click.stop="showModelPanel = false"><Close /></el-icon>
              </div>
              <div class="model-list">
                <div
                  v-for="m in modelList"
                  :key="m.name"
                  :class="['model-item', m.name === currentModel ? 'active' : '', !m.available ? 'unavailable' : '']"
                  @click.stop="handleSwitchModel(m.name)"
                >
                  <div class="model-info">
                    <span class="model-name">{{ m.name }}</span>
                    <span class="model-status-text">
                      {{ m.name === currentModel ? '当前使用' : m.available ? '可用' : '不可用' }}
                    </span>
                  </div>
                  <span class="model-status-dot" :class="{ available: m.available, active: m.name === currentModel }"></span>
                </div>
              </div>
              <div class="model-panel-footer">
                <span class="model-reset" @click.stop="handleResetModels">重置所有模型</span>
              </div>
            </div>

            <!-- 消息列表 -->
            <div class="chat-messages" ref="messagesRef">
              <div v-if="messages.length === 0" class="welcome-msg">
                <div class="welcome-rocket">🚀</div>
                <p>你好！我是 AI 基金助手</p>
                <p>有什么基金问题可以问我～</p>
                <div class="quick-questions">
                  <span v-for="q in quickQuestions" :key="q" class="quick-q" @click.stop="sendMessage(q)">{{ q }}</span>
                </div>
              </div>

              <div
                v-for="(msg, index) in messages"
                :key="index"
                :class="['msg', msg.role === 'user' ? 'msg-user' : 'msg-ai']"
              >
                <div class="msg-bubble">
                  <div v-if="msg.role === 'assistant'" class="markdown-body" v-html="renderMarkdown(msg.content)"></div>
                  <div v-else>{{ msg.content }}</div>
                  <span v-if="msg.streaming" class="cursor">|</span>
                </div>
              </div>

              <div v-if="loading && !streamingMsg" class="msg msg-ai">
                <div class="msg-bubble loading">
                  <span class="dot"></span>
                  <span class="dot"></span>
                  <span class="dot"></span>
                </div>
              </div>
            </div>

            <!-- 输入框 -->
            <div class="chat-input">
              <input
                v-model="inputText"
                placeholder="输入问题..."
                @keydown.enter.exact.prevent="handleSend"
                :disabled="loading"
              />
              <button @click.stop="handleSend" :disabled="!inputText.trim() || loading">
                <el-icon><Promotion /></el-icon>
              </button>
            </div>
          </div>
        </div>

        <!-- 缩放手柄 -->
        <div class="resize-handle resize-handle-br" @mousedown.stop="e => startResize(e, 'br')"></div>
        <div class="resize-handle resize-handle-bl" @mousedown.stop="e => startResize(e, 'bl')"></div>
        <div class="resize-handle resize-handle-tl" @mousedown.stop="e => startResize(e, 'tl')"></div>
        <div class="resize-handle resize-handle-tr" @mousedown.stop="e => startResize(e, 'tr')"></div>
        <div class="resize-handle resize-handle-l" @mousedown.stop="e => startResize(e, 'l')"></div>
        <div class="resize-handle resize-handle-r" @mousedown.stop="e => startResize(e, 'r')"></div>
        <div class="resize-handle resize-handle-t" @mousedown.stop="e => startResize(e, 't')"></div>
        <div class="resize-handle resize-handle-b" @mousedown.stop="e => startResize(e, 'b')"></div>
      </div>
    </transition>
  </div>
</template>

<script setup>
import { ref, nextTick, onMounted, onUnmounted, watch, computed } from 'vue'
import { Delete, Close, Promotion, Plus } from '@element-plus/icons-vue'
import { chatStream, getChatHistory, clearChatHistory, getModelStatus, switchModel, resetModels } from '@/api/ai'

// ========== 基础状态 ==========
const isExpanded = ref(false)
const messagesRef = ref(null)
const inputText = ref('')
const messages = ref([])
const loading = ref(false)
const streamingMsg = ref(null)
const unreadCount = ref(0)
const hasNewMessage = ref(false)
let eventSource = null

// 模型管理
const currentModel = ref('')
const modelList = ref([])
const showModelPanel = ref(false)

const isCurrentModelAvailable = computed(() => {
  const m = modelList.value.find(m => m.name === currentModel.value)
  return m ? m.available : true
})

// 会话管理
const currentSessionId = ref('default')
const sessions = ref([
  { id: 'default', name: '默认对话', lastTime: new Date() }
])

const currentSessionName = computed(() => {
  const s = sessions.value.find(s => s.id === currentSessionId.value)
  return s ? s.name : 'AI 基金助手'
})

const quickQuestions = [
  '基金定投是什么？',
  '如何选择基金？',
  '今天市场怎么样？'
]

// ========== 浮动按钮定位 ==========
const btnSide = ref('right')
const btnY = ref(0)
const btnX = ref(0) // 实时 X 坐标（用于拖动和动画）
const isBtnDragging = ref(false)
const btnSnapping = ref(false) // 是否正在执行吸附动画
let btnDragStartY = 0
let btnDragStartBtnY = 0
let btnDragMoved = false

const btnStyle = computed(() => {
  return {
    top: btnY.value + 'px',
    left: btnX.value + 'px',
  }
})

function initBtnY() {
  // 初始位置：右侧底部，X 半隐藏贴边（-16px 露出提示箭头）
  btnY.value = window.innerHeight - 80
  btnX.value = window.innerWidth - 36 // 右侧：屏幕宽度 - 按钮宽度 + 20px 半隐藏
}

// 拖动开始：记录起始鼠标位置与按钮位置
function startBtnDrag(e) {
  isBtnDragging.value = true
  btnSnapping.value = false
  btnDragMoved = false
  btnDragStartY = e.clientY
  btnDragStartBtnY = btnY.value
  document.body.style.userSelect = 'none'
}

// 拖动过程：垂直跟随鼠标（限界内），水平跟随鼠标，实时切换左右侧
function onBtnDrag(e) {
  if (!isBtnDragging.value) return
  const dy = e.clientY - btnDragStartY
  // 位移超过阈值判定为拖动（用于区分点击）
  if (Math.abs(dy) > 3) btnDragMoved = true

  // 垂直跟随
  const newY = btnDragStartBtnY + dy
  btnY.value = Math.max(0, Math.min(window.innerHeight - 56, newY))

  // 水平跟随鼠标
  btnX.value = e.clientX - 28 // 28 = 按钮半径

  // 判断当前在哪边
  btnSide.value = e.clientX < window.innerWidth / 2 ? 'left' : 'right'
}

function stopBtnDrag() {
  if (!isBtnDragging.value) return
  isBtnDragging.value = false
  document.body.style.userSelect = ''

  // 吸附到边缘（带动画）
  btnSnapping.value = true
  if (btnSide.value === 'left') {
    btnX.value = -20
  } else {
    btnX.value = window.innerWidth - 36
  }
  // 动画结束后关闭 snapping 状态
  setTimeout(() => { btnSnapping.value = false }, 400)
}

// 按钮点击：如果拖动过则忽略，否则展开/收起聊天窗口
function handleBtnClick() {
  if (btnDragMoved) return
  toggleExpand()
}

// ========== 窗口拖动 ==========
const winPos = ref(null) // { x, y } 或 null（使用默认位置）
const winW = ref(720)
const winH = ref(580)
const isWindowDragging = ref(false)
const isResizing = ref(false)
let dragOffsetX = 0
let dragOffsetY = 0
let resizeDir = ''
let resizeStartX = 0
let resizeStartY = 0
let resizeStartW = 0
let resizeStartH = 0
let resizeStartPosX = 0
let resizeStartPosY = 0

const MIN_W = 480
const MIN_H = 400

// 获取窗口默认位置：水平跟随按钮所在侧，垂直在按钮上方
function getDefaultWindowPos() {
  const gap = 16 // 窗口与按钮的间距
  let x, y
  if (btnSide.value === 'right') {
    x = window.innerWidth - winW.value - 24
  } else {
    x = 24
  }
  y = Math.max(0, btnY.value - winH.value - gap)
  return { x, y }
}

const windowStyle = computed(() => {
  const pos = winPos.value || getDefaultWindowPos()
  return {
    left: pos.x + 'px',
    top: pos.y + 'px',
    width: winW.value + 'px',
    height: winH.value + 'px'
  }
})

// 窗口拖动开始：排除按钮和标签的点击，记录鼠标偏移量
function startWindowDrag(e) {
  if (e.target.closest('.header-btn') || e.target.closest('.model-tag')) return
  isWindowDragging.value = true
  const pos = winPos.value || getDefaultWindowPos()
  winPos.value = { ...pos }
  dragOffsetX = e.clientX - pos.x // 鼠标与窗口左上角的水平偏移
  dragOffsetY = e.clientY - pos.y // 鼠标与窗口左上角的垂直偏移
  document.body.style.userSelect = 'none'
}

// 窗口拖动过程：按鼠标偏移量实时更新左上角位置
function onWindowDrag(e) {
  if (!isWindowDragging.value) return
  winPos.value = {
    x: e.clientX - dragOffsetX,
    y: e.clientY - dragOffsetY
  }
}

function stopWindowDrag() {
  if (isWindowDragging.value) {
    isWindowDragging.value = false
    document.body.style.userSelect = ''
  }
}

// ========== 窗口缩放 ==========
// dir: 'br'=右下, 'bl'=左下, 'tl'=左上, 'tr'=右上, 'l'=左, 'r'=右, 't'=上, 'b'=下
function startResize(e, dir) {
  isResizing.value = true
  resizeDir = dir
  resizeStartX = e.clientX
  resizeStartY = e.clientY
  resizeStartW = winW.value
  resizeStartH = winH.value
  const pos = winPos.value || getDefaultWindowPos()
  resizeStartPosX = pos.x
  resizeStartPosY = pos.y
  winPos.value = { x: pos.x, y: pos.y }
  document.body.style.userSelect = 'none'
}

// 缩放过程：按鼠标移动量计算新尺寸与位置，含最小尺寸约束
function onResize(e) {
  if (!isResizing.value) return
  const dx = e.clientX - resizeStartX
  const dy = e.clientY - resizeStartY

  let newW = winW.value
  let newH = winH.value
  let newX = resizeStartPosX
  let newY = resizeStartPosY

  // 水平方向
  if (resizeDir.includes('r')) {
    newW = Math.max(MIN_W, resizeStartW + dx)
  }
  // 左侧缩放时同步右移 X，保证右边框固定
  if (resizeDir.includes('l')) {
    newW = Math.max(MIN_W, resizeStartW - dx)
    newX = resizeStartPosX + (resizeStartW - newW)
  }

  // 垂直方向
  if (resizeDir.includes('b')) {
    newH = Math.max(MIN_H, resizeStartH + dy)
  }
  // 上侧缩放时同步下移 Y，保证下边框固定
  if (resizeDir.includes('t')) {
    newH = Math.max(MIN_H, resizeStartH - dy)
    newY = resizeStartPosY + (resizeStartH - newH)
  }

  winW.value = newW
  winH.value = newH
  winPos.value = { x: newX, y: newY }
}

function stopResize() {
  if (isResizing.value) {
    isResizing.value = false
    resizeDir = ''
    document.body.style.userSelect = ''
  }
}

// ========== 全局鼠标事件 ==========
function onMouseMove(e) {
  onWindowDrag(e)
  onResize(e)
  onBtnDrag(e)
}

function onMouseUp() {
  stopWindowDrag()
  stopResize()
  stopBtnDrag()
}

// ========== 生命周期 ==========
onMounted(async () => {
  // 初始化按钮位置
  initBtnY()
  // 恢复会话列表
  loadSessions()
  // 加载当前会话历史消息
  await loadHistory()
  // 加载模型可用状态
  loadModelStatus()
  // 注册全局鼠标事件（拖动/缩放共用）
  document.addEventListener('mousemove', onMouseMove)
  document.addEventListener('mouseup', onMouseUp)
})

onUnmounted(() => {
  // 关闭未完成的 SSE 流式连接，避免泄漏
  if (eventSource) eventSource.close()
  // 移除全局鼠标事件监听
  document.removeEventListener('mousemove', onMouseMove)
  document.removeEventListener('mouseup', onMouseUp)
})

watch(isExpanded, (val) => {
  if (val) {
    // 打开窗口时清零未读角标与新消息标记
    unreadCount.value = 0
    hasNewMessage.value = false
    // 打开时重置窗口位置到按钮旁边
    winPos.value = null
    scrollToBottom()
  }
})

// ========== 会话管理 ==========
// 从 localStorage 恢复会话列表
function loadSessions() {
  const saved = localStorage.getItem('ai_sessions')
  if (saved) {
    try {
      sessions.value = JSON.parse(saved)
    } catch (e) { /* 忽略 */ }
  }
}

// 将会话列表持久化到 localStorage
function saveSessions() {
  localStorage.setItem('ai_sessions', JSON.stringify(sessions.value))
}

// 新建会话：生成唯一 id，命名「对话 N」，选中新会话
function newSession() {
  const id = 'session_' + Date.now()
  const name = '对话 ' + (sessions.value.length)
  sessions.value.push({ id, name, lastTime: new Date() })
  saveSessions()
  switchSession(id)
}

// 切换会话：保存当前会话（时间/首条用户消息命中），再加载目标会话历史
async function switchSession(id) {
  if (currentSessionId.value === id) return
  saveCurrentSession()
  currentSessionId.value = id
  messages.value = []
  await loadHistory()
}

// 删除会话：调用后端清理历史，默认对话删除后自动重建
async function deleteSession(id) {
  try {
    await clearChatHistory(id)
  } catch (e) { /* 忽略 */ }
  sessions.value = sessions.value.filter(s => s.id !== id)
  if (id === 'default') {
    sessions.value.unshift({ id: 'default', name: '默认对话', lastTime: new Date() })
  }
  saveSessions()
  if (currentSessionId.value === id) {
    messages.value = []
    switchSession('default')
  }
}

// 保存当前会话：更新最后时间，若为自动命名对话则用首条用户消息重命名
function saveCurrentSession() {
  const idx = sessions.value.findIndex(s => s.id === currentSessionId.value)
  if (idx !== -1) {
    sessions.value[idx].lastTime = new Date()
    if (messages.value.length > 0) {
      const firstUserMsg = messages.value.find(m => m.role === 'user')
      if (firstUserMsg && sessions.value[idx].name.startsWith('对话')) {
        sessions.value[idx].name = firstUserMsg.content.substring(0, 20) + (firstUserMsg.content.length > 20 ? '...' : '')
      }
    }
    saveSessions()
  }
}

// 会话列表时间格式化：刚刚 / N分钟前 / N小时前 / 月-日
function formatSessionTime(time) {
  if (!time) return ''
  const d = new Date(time)
  const now = new Date()
  const diff = now - d
  if (diff < 60000) return '刚刚'
  if (diff < 3600000) return Math.floor(diff / 60000) + '分钟前'
  if (diff < 86400000) return Math.floor(diff / 3600000) + '小时前'
  return d.getMonth() + 1 + '/' + d.getDate()
}

function toggleExpand() {
  isExpanded.value = !isExpanded.value
}

// ========== 聊天功能 ==========
// 加载当前会话的历史消息（最近50条）
async function loadHistory() {
  try {
    const history = await getChatHistory(currentSessionId.value, 50)
    if (history && history.length > 0) {
      messages.value = history.map(h => ({ role: h.role, content: h.content }))
    }
  } catch (e) { /* 静默失败 */ }
}

// 发送入口：输入校验与防重复提交
function handleSend() {
  const text = inputText.value.trim()
  if (!text || loading.value) return
  sendMessage(text)
}

// 发送消息：追加用户消息与流式 AI 消息，建立 SSE 连接接收增量 token
function sendMessage(text) {
  if (loading.value) return
  messages.value.push({ role: 'user', content: text })
  inputText.value = ''
  loading.value = true

  const aiMsg = { role: 'assistant', content: '', streaming: true }
  messages.value.push(aiMsg)
  streamingMsg.value = aiMsg
  scrollToBottom()

  // 关闭之前的 EventSource 连接，避免泄漏
  if (eventSource) {
    eventSource.close()
    eventSource = null
  }

  eventSource = chatStream(
    text, currentSessionId.value,
    (token) => {
      aiMsg.content += token
      scrollToBottom()
    },
    () => {
      aiMsg.streaming = false
      streamingMsg.value = null
      loading.value = false
      saveCurrentSession()
      loadModelStatus()
      if (!isExpanded.value) {
        unreadCount.value++
        hasNewMessage.value = true
        setTimeout(() => hasNewMessage.value = false, 2000)
      }
      scrollToBottom()
    },
    (error) => {
      if (!aiMsg.content) aiMsg.content = '抱歉，暂时无法回答'
      aiMsg.streaming = false
      streamingMsg.value = null
      loading.value = false
      scrollToBottom()
    }
  )
}

// 清空当前会话的聊天内容（前后端同步清理）
async function clearCurrentChat() {
  try {
    await clearChatHistory(currentSessionId.value)
    messages.value = []
  } catch (e) { /* 静默 */ }
}

// 加载模型状态：当前模型与所有可选模型的可用性
async function loadModelStatus() {
  try {
    const status = await getModelStatus()
    currentModel.value = status.currentModel || ''
    modelList.value = (status.allModels || []).map(name => {
      const detail = status.modelDetails?.[name] || {}
      return {
        name,
        available: detail.available !== false,
        consecutiveFails: detail.consecutiveFails || 0
      }
    })
  } catch (e) { /* 静默 */ }
}

// 切换 AI 模型：调用后端切换接口后刷新模型状态
async function handleSwitchModel(modelName) {
  if (modelName === currentModel.value) {
    showModelPanel.value = false
    return
  }
  try {
    await switchModel(modelName)
    currentModel.value = modelName
    showModelPanel.value = false
    await loadModelStatus()
  } catch (e) { /* 静默 */ }
}

// 重置所有模型状态（清除连续失败计数等），完成后刷新列表
async function handleResetModels() {
  try {
    await resetModels()
    await loadModelStatus()
  } catch (e) { /* 静默 */ }
}

// 轻量 Markdown 渲染：先转义 HTML 防 XSS，再执行正则转换
function renderMarkdown(text) {
  if (!text) return ''
  // 先转义HTML实体防止XSS，再应用markdown转换
  const escaped = text
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#039;')
  return escaped
    .replace(/```(\w*)\n([\s\S]*?)```/g, '<pre><code>$2</code></pre>')
    .replace(/`([^`]+)`/g, '<code>$1</code>')
    .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
    .replace(/\*(.+?)\*/g, '<em>$1</em>')
    .replace(/^### (.+)$/gm, '<h4>$1</h4>')
    .replace(/^- (.+)$/gm, '<li>$1</li>')
    .replace(/\n/g, '<br>')
}

// 滚动消息列表到底部（nextTick 后执行，确保内容渲染完成）
function scrollToBottom() {
  nextTick(() => {
    if (messagesRef.value) {
      messagesRef.value.scrollTop = messagesRef.value.scrollHeight
    }
  })
}
</script>

<style lang="scss" scoped>
// 容器铺满全屏，方便按钮定位到左边或右边
.ai-assistant {
  position: fixed;
  top: 0;
  left: 0;
  width: 100vw;
  height: 100vh;
  pointer-events: none;
  z-index: 9999;
}

// ========== 浮动按钮 ==========
.ai-float-btn {
  position: fixed;
  width: 56px;
  height: 56px;
  border-radius: 50%;
  background: linear-gradient(135deg, var(--primary-color), #a855f7);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: grab;
  pointer-events: auto;
  // 吸附动画：只在 snapping 时启用 transition，拖动时无 transition
  transition: left 0.35s cubic-bezier(0.25, 0.46, 0.45, 0.94),
              top 0.35s cubic-bezier(0.25, 0.46, 0.45, 0.94),
              box-shadow 0.3s, transform 0.3s;
  z-index: 10001;
  box-shadow: -4px 0 20px rgba(79, 142, 255, 0.3);

  &::before {
    content: '◀';
    position: absolute;
    left: -16px;
    color: var(--primary-color);
    font-size: 10px;
    opacity: 0.8;
    animation: arrowBounce 1.5s infinite;
    pointer-events: none;
  }

  // 左侧时箭头朝右
  &.on-left {
    box-shadow: 4px 0 20px rgba(79, 142, 255, 0.3);

    &::before {
      content: '▶';
      left: auto;
      right: -16px;
    }
  }

  // 拖动中：禁用所有 transition，实时跟随鼠标
  &.dragging {
    cursor: grabbing;
    transform: scale(1.15);
    box-shadow: 0 8px 30px rgba(79, 142, 255, 0.6);
    transition: none !important;

    &::before { display: none; }
  }

  &:hover {
    box-shadow: 0 4px 25px rgba(79, 142, 255, 0.5);
    transform: scale(1.1);

    &::before { display: none; }
  }

  .ai-icon {
    font-size: 28px;
    pointer-events: none;
  }

  .badge {
    position: absolute;
    top: -4px;
    right: -4px;
    background: var(--up-color, #f5484d);
    color: #fff;
    font-size: 12px;
    min-width: 20px;
    height: 20px;
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 0 4px;
    pointer-events: none;
  }

  .pulse-ring {
    position: absolute;
    width: 100%;
    height: 100%;
    border-radius: 50%;
    border: 3px solid var(--primary-color);
    animation: pulseRing 1.5s infinite;
    pointer-events: none;
  }
}

// ========== 聊天窗口 ==========
.ai-chat-window {
  position: fixed;
  min-width: 480px;
  min-height: 400px;
  background: var(--card-bg);
  border: 1px solid var(--border-color);
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  box-shadow: 0 10px 40px rgba(0, 0, 0, 0.5);
  pointer-events: auto;
  z-index: 10000;
}

// ========== 头部（可拖动） ==========
.chat-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 16px;
  background: rgba(20, 20, 20, 0.95);
  border-bottom: 1px solid var(--border-color);
  cursor: move;
  flex-shrink: 0;

  .header-left {
    display: flex;
    align-items: center;
    gap: 10px;
    pointer-events: none;

    .header-rocket {
      font-size: 20px;
      animation: rocketFloat 2s ease-in-out infinite;
    }

    .header-title {
      font-size: 15px;
      font-weight: 600;
      color: var(--text-primary);
      max-width: 180px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    .model-tag {
      display: inline-flex;
      align-items: center;
      gap: 4px;
      padding: 2px 8px;
      background: rgba(79, 142, 255, 0.12);
      border: 1px solid rgba(79, 142, 255, 0.25);
      border-radius: 10px;
      font-size: 11px;
      color: var(--primary-color);
      cursor: pointer;
      transition: all 0.2s;
      white-space: nowrap;
      pointer-events: auto;

      &:hover {
        background: rgba(79, 142, 255, 0.2);
        border-color: rgba(79, 142, 255, 0.4);
      }

      .model-dot {
        width: 6px;
        height: 6px;
        border-radius: 50%;
        background: var(--down-color, #00c978);
        transition: background 0.2s;

        &.unavailable { background: var(--up-color, #f5484d); }
      }
    }
  }

  .header-right {
    display: flex;
    gap: 8px;
    pointer-events: auto;
  }

  .header-btn {
    color: var(--text-secondary);
    cursor: pointer;
    font-size: 16px;
    padding: 4px;
    border-radius: 6px;
    transition: all 0.2s;

    &:hover {
      color: var(--text-primary);
      background: rgba(255, 255, 255, 0.06);
    }
  }
}

// ========== 主体 ==========
.chat-body {
  flex: 1;
  display: flex;
  overflow: hidden;
  min-height: 0;
}

// ========== 左侧边栏 ==========
.chat-sidebar {
  width: 200px;
  min-width: 200px;
  background: rgba(12, 12, 12, 0.98);
  border-right: 1px solid var(--border-color);
  display: flex;
  flex-direction: column;

  .sidebar-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 10px 14px;
    border-bottom: 1px solid var(--card-bg);
    flex-shrink: 0;

    .sidebar-title {
      font-size: 13px;
      font-weight: 600;
      color: var(--text-secondary);
    }

    .sidebar-btn {
      color: var(--text-secondary);
      cursor: pointer;
      font-size: 18px;
      padding: 4px;
      border-radius: 6px;
      transition: all 0.2s;

      &:hover {
        color: var(--primary-color);
        background: rgba(79, 142, 255, 0.1);
      }
    }
  }

  .session-list {
    flex: 1;
    overflow-y: auto;
    padding: 4px 0;

    .session-item {
      display: flex;
      align-items: center;
      padding: 8px 14px;
      cursor: pointer;
      transition: background 0.2s;
      gap: 6px;
      border-left: 3px solid transparent;

      &:hover {
        background: rgba(255, 255, 255, 0.04);
        .session-delete { opacity: 1; }
      }

      &.active {
        background: rgba(79, 142, 255, 0.1);
        border-left-color: var(--primary-color);
      }

      .session-info {
        flex: 1;
        min-width: 0;
        display: flex;
        flex-direction: column;
        gap: 1px;

        .session-name {
          font-size: 13px;
          color: var(--text-primary);
          overflow: hidden;
          text-overflow: ellipsis;
          white-space: nowrap;
        }

        .session-time {
          font-size: 11px;
          color: var(--text-tertiary);
        }
      }

      .session-delete {
        color: var(--text-tertiary);
        font-size: 14px;
        padding: 2px;
        border-radius: 4px;
        opacity: 0;
        transition: all 0.2s;
        flex-shrink: 0;

        &:hover { color: var(--up-color, #f5484d); background: rgba(var(--up-rgb, 245,72,77), 0.1); }
      }
    }
  }
}

// ========== 右侧聊天区域 ==========
.chat-main {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.model-panel {
  background: rgba(15, 15, 15, 0.98);
  border-bottom: 1px solid var(--border-color);
  max-height: 220px;
  overflow-y: auto;

  .model-panel-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 8px 16px;
    font-size: 13px;
    color: var(--text-secondary);
    border-bottom: 1px solid var(--card-bg);
  }

  .model-list { padding: 4px 0; }

  .model-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 8px 16px;
    cursor: pointer;
    transition: background 0.2s;

    &:hover { background: rgba(255, 255, 255, 0.04); }

    &.active {
      background: rgba(79, 142, 255, 0.1);
      border-left: 3px solid var(--primary-color);
    }

    &.unavailable { opacity: 0.5; }

    .model-info {
      display: flex;
      flex-direction: column;
      gap: 2px;

      .model-name { font-size: 14px; color: var(--text-primary); }
      .model-status-text { font-size: 11px; color: var(--text-tertiary); }
    }

    .model-status-dot {
      width: 8px;
      height: 8px;
      border-radius: 50%;
      background: var(--text-tertiary);

      &.available { background: var(--down-color, #00c978); }
      &.active { background: var(--primary-color); box-shadow: 0 0 6px rgba(79, 142, 255, 0.5); }
    }
  }

  .model-panel-footer {
    padding: 6px 16px;
    border-top: 1px solid var(--card-bg);
    text-align: center;

    .model-reset {
      font-size: 12px;
      color: var(--text-tertiary);
      cursor: pointer;
      transition: color 0.2s;
      &:hover { color: var(--primary-color); }
    }
  }
}

.chat-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
}

.welcome-msg {
  text-align: center;
  padding: 40px 20px;
  color: var(--text-secondary);
  font-size: 14px;

  .welcome-rocket {
    font-size: 48px;
    margin-bottom: 16px;
    animation: rocketFloat 2s ease-in-out infinite;
  }

  p { margin: 8px 0; }

  .quick-questions {
    display: flex;
    flex-wrap: wrap;
    gap: 8px;
    justify-content: center;
    margin-top: 16px;

    .quick-q {
      padding: 8px 14px;
      background: rgba(79, 142, 255, 0.1);
      border: 1px solid rgba(79, 142, 255, 0.2);
      border-radius: 16px;
      font-size: 13px;
      color: var(--primary-color);
      cursor: pointer;
      &:hover { background: rgba(79, 142, 255, 0.2); }
    }
  }
}

.msg {
  margin-bottom: 12px;
  max-width: 85%;

  &.msg-user {
    margin-left: auto;
    .msg-bubble {
      background: var(--primary-color);
      color: #fff;
      border-radius: 14px 4px 14px 14px;
    }
  }

  &.msg-ai {
    margin-right: auto;
    .msg-bubble {
      background: rgba(255, 255, 255, 0.06);
      border: 1px solid var(--border-color);
      color: var(--text-primary);
      border-radius: 4px 14px 14px 14px;
    }
  }
}

.msg-bubble {
  padding: 10px 14px;
  font-size: 14px;
  line-height: 1.6;
  word-break: break-word;

  &.loading {
    display: flex;
    gap: 6px;
    padding: 14px;

    .dot {
      width: 8px;
      height: 8px;
      background: var(--primary-color);
      border-radius: 50%;
      animation: bounce 1.4s infinite ease-in-out both;
      &:nth-child(1) { animation-delay: -0.32s; }
      &:nth-child(2) { animation-delay: -0.16s; }
    }
  }

  .cursor {
    color: var(--primary-color);
    font-weight: bold;
    animation: blink 0.8s infinite;
  }

  .markdown-body {
    :deep(pre) {
      background: rgba(0, 0, 0, 0.3);
      border-radius: 6px;
      padding: 10px;
      overflow-x: auto;
      margin: 6px 0;
    }
    :deep(code) {
      background: rgba(0, 0, 0, 0.2);
      padding: 2px 5px;
      border-radius: 4px;
      font-size: 13px;
    }
    :deep(strong) { color: var(--primary-color); }
    :deep(h4) { margin: 8px 0 4px; font-size: 14px; }
    :deep(li) { margin: 3px 0; padding-left: 6px; }
  }
}

.chat-input {
  display: flex;
  gap: 8px;
  padding: 10px 12px;
  border-top: 1px solid var(--border-color);
  background: rgba(20, 20, 20, 0.9);
  flex-shrink: 0;

  input {
    flex: 1;
    height: 38px;
    background: rgba(255, 255, 255, 0.06);
    border: 1px solid var(--border-color);
    border-radius: 20px;
    padding: 0 16px;
    color: var(--text-primary);
    font-size: 14px;
    outline: none;
    &:focus { border-color: var(--primary-color); }
    &::placeholder { color: var(--text-tertiary); }
  }

  button {
    width: 38px;
    height: 38px;
    background: var(--primary-color);
    border: none;
    border-radius: 50%;
    color: #fff;
    cursor: pointer;
    display: flex;
    align-items: center;
    justify-content: center;
    &:hover { background: #3a7bef; }
    &:disabled { background: var(--border-color); color: #666; }
  }
}

// ========== 缩放手柄 ==========
.resize-handle {
  position: absolute;
  z-index: 10;
}

// 四个角
.resize-handle-br { right: 0; bottom: 0; width: 14px; height: 14px; cursor: nwse-resize; }
.resize-handle-bl { left: 0; bottom: 0; width: 14px; height: 14px; cursor: nesw-resize; }
.resize-handle-tl { left: 0; top: 0; width: 14px; height: 14px; cursor: nwse-resize; }
.resize-handle-tr { right: 0; top: 0; width: 14px; height: 14px; cursor: nesw-resize; }

// 四条边
.resize-handle-l { left: 0; top: 14px; bottom: 14px; width: 6px; cursor: ew-resize; }
.resize-handle-r { right: 0; top: 14px; bottom: 14px; width: 6px; cursor: ew-resize; }
.resize-handle-t { top: 0; left: 14px; right: 14px; height: 6px; cursor: ns-resize; }
.resize-handle-b { bottom: 0; left: 14px; right: 14px; height: 6px; cursor: ns-resize; }

// 右下角拖拽三角装饰
.resize-handle-br::after {
  content: '';
  position: absolute;
  right: 3px;
  bottom: 3px;
  width: 8px;
  height: 8px;
  border-right: 2px solid var(--text-tertiary);
  border-bottom: 2px solid var(--text-tertiary);
}

// ========== 动画 ==========
.slide-enter-active, .slide-leave-active {
  transition: all 0.3s ease;
}
.slide-enter-from, .slide-leave-to {
  opacity: 0;
  transform: translateY(20px) scale(0.95);
}

@keyframes pulseRing {
  0% { transform: scale(1); opacity: 1; }
  100% { transform: scale(1.5); opacity: 0; }
}
@keyframes arrowBounce {
  0%, 100% { transform: translateX(0); }
  50% { transform: translateX(-4px); }
}
@keyframes rocketFloat {
  0%, 100% { transform: translateY(0) rotate(-10deg); }
  50% { transform: translateY(-6px) rotate(10deg); }
}
@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0; }
}
@keyframes bounce {
  0%, 80%, 100% { transform: scale(0); }
  40% { transform: scale(1); }
}

// 隐藏滚动条
.chat-messages::-webkit-scrollbar,
.chat-sidebar .session-list::-webkit-scrollbar {
  width: 4px;
}
.chat-messages::-webkit-scrollbar-track,
.chat-sidebar .session-list::-webkit-scrollbar-track {
  background: transparent;
}
.chat-messages::-webkit-scrollbar-thumb,
.chat-sidebar .session-list::-webkit-scrollbar-thumb {
  background: var(--border-color);
  border-radius: 2px;
}

// ========== 移动端适配 ==========
@media (max-width: 768px) {
  .ai-chat-window {
    min-width: 100vw !important;
    min-height: 100vh !important;
    width: 100vw !important;
    height: 100vh !important;
    top: 0 !important;
    left: 0 !important;
    right: 0 !important;
    bottom: 0 !important;
    border-radius: 0;
    border: none;
  }

  .ai-float-btn {
    width: 48px !important;
    height: 48px !important;
    font-size: 22px !important;
  }

  .chat-sidebar {
    width: 80vw !important;
    max-width: 300px;
  }
}
</style>