<!--
  消息通知中心组件

  功能：
  - 顶栏铃铛入口，点击弹出通知面板
  - 未读数徽标（badge）展示
  - 普通通知：监听 WebSocket 全局数据更新事件生成
  - 预警通知：登录后加载后端预警触发日志（最多20条）
  - 单条标记已读 / 全部已读 / 清空消息
  - 消息类型图标映射（涨跌/预警/信息/成功）

  使用方式：
  <NotificationCenter />
-->
<template>
  <div class="notification-center">
    <el-popover placement="bottom-end" :width="360" trigger="click">
      <template #reference>
        <el-badge :value="unreadCount" :hidden="unreadCount === 0" class="notification-badge">
          <el-button size="small" circle class="notification-btn">
            <el-icon><Bell /></el-icon>
          </el-button>
        </el-badge>
      </template>

      <div class="notification-panel">
        <div class="notification-header">
          <span class="notification-title">消息通知</span>
          <el-button v-if="unreadCount > 0" link size="small" @click="markAllRead">
            全部已读
          </el-button>
        </div>

        <div class="notification-list" v-if="notifications.length > 0">
          <div
            v-for="notification in notifications"
            :key="notification.id"
            class="notification-item"
            :class="{ unread: !notification.read }"
            @click="handleNotification(notification)"
          >
            <div class="notification-icon" :class="'type-' + notification.type">
              <el-icon>
                <component :is="getIcon(notification.type)" />
              </el-icon>
            </div>
            <div class="notification-content">
              <div class="notification-msg">{{ notification.message }}</div>
              <div class="notification-time">{{ formatTime(notification.time) }}</div>
            </div>
            <div v-if="!notification.read" class="notification-dot"></div>
          </div>
        </div>

        <div v-else class="notification-empty">
          <el-icon :size="32"><Bell /></el-icon>
          <p>暂无新消息</p>
        </div>

        <div class="notification-footer">
          <el-button link size="small" @click="clearAll">清空消息</el-button>
        </div>
      </div>
    </el-popover>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { Bell, TrendCharts, Warning, InfoFilled, SuccessFilled } from '@element-plus/icons-vue'
import { getAlertLogs } from '@/api/fund'

// ========== 状态 ==========
// 通知列表（新消息插入头部，最多保留50条）
const notifications = ref([])
// WebSocket 取消订阅函数引用，卸载时清理
let unsubscribeWs = null
// 组件挂载标记，防止异步回调在卸载后仍更新状态
let isMounted = true

// 未读通知数量（驱动顶栏 badge 显示）
const unreadCount = computed(() => {
  return notifications.value.filter(n => !n.read).length
})

// 根据通知类型返回对应的图标组件（未知类型回退到铃铛）
function getIcon(type) {
  const iconMap = {
    rise: TrendCharts,
    fall: TrendCharts,
    warning: Warning,
    info: InfoFilled,
    success: SuccessFilled
  }
  return iconMap[type] || Bell
}

// 相对时间格式化：刚刚 / N分钟前 / N小时前 / 月-日 时:分
function formatTime(time) {
  if (!time) return ''
  const date = new Date(time)
  const now = new Date()
  const diff = now - date

  if (diff < 60000) return '刚刚'
  if (diff < 3600000) return `${Math.floor(diff / 60000)}分钟前`
  if (diff < 86400000) return `${Math.floor(diff / 3600000)}小时前`
  return `${date.getMonth() + 1}/${date.getDate()} ${date.getHours()}:${String(date.getMinutes()).padStart(2, '0')}`
}

// 点击单条通知：标记为已读（可扩展为按类型跳转对应页面）
function handleNotification(notification) {
  notification.read = true
}

// 全部标记为已读
function markAllRead() {
  notifications.value.forEach(n => { n.read = true })
}

// 清空全部通知
function clearAll() {
  notifications.value = []
}

// 添加通知：插入列表头部，超过50条时截断最旧的通知
function addNotification(notification) {
  notifications.value.unshift({
    id: Date.now(),
    read: false,
    time: new Date().toISOString(),
    ...notification
  })

  if (notifications.value.length > 50) {
    notifications.value = notifications.value.slice(0, 50)
  }
}

// 监听WebSocket数据更新，将各类更新事件转为通知消息
function setupWebSocketListener() {
  // 动态导入避免循环依赖
  import('@/utils/websocket').then(({ default: ws }) => {
    if (!isMounted) return
    unsubscribeWs = ws.on('*', (data) => {
      const { updateType } = data
      let message = ''
      let type = 'info'

      // 按更新类型映射为中文提示文案
      switch (updateType) {
        case 'fund_list':
          message = '基金列表数据已更新'
          break
        case 'sector':
          message = '板块数据已更新'
          break
        case 'market_index':
          message = '大盘指数数据已更新'
          type = 'info'
          break
        case 'fund_detail':
          message = `基金 ${data.fundCode || ''} 数据已更新`
          break
        default:
          message = '数据已更新'
      }

      addNotification({ message, type })
    })
  })
}

/**
 * 加载预警触发记录，添加到通知列表
 */
async function loadAlertLogs() {
  try {
    const token = localStorage.getItem('token')
    if (!token) return // 游客模式不加载
    const res = await getAlertLogs({ page: 1, size: 20 })
    const logs = res?.records || res || []
    for (const log of logs) {
      addNotification({
        id: `alert-${log.id}`,
        message: log.message || `预警触发: ${log.fundCode}`,
        type: 'warning',
        time: log.createdAt,
        read: log.isRead === 1
      })
    }
  } catch (e) {
    // 游客模式或接口异常时静默忽略
  }
}

onMounted(() => {
  // 注册 WebSocket 数据更新监听
  setupWebSocketListener()
  // 登录用户加载历史预警记录
  loadAlertLogs()
})

onUnmounted(() => {
  // 卸载标记置位，避免异步回调更新已销毁的组件状态
  isMounted = false
  // 取消 WebSocket 订阅，防止内存泄漏
  if (unsubscribeWs) {
    unsubscribeWs()
  }
})

// 暴露方法供外部组件（如 Alerts 页）主动推送消息
defineExpose({
  addNotification
})
</script>

<style scoped>
.notification-center {
  display: inline-block;
}

.notification-btn {
  background: rgba(255, 255, 255, 0.04) !important;
  border: 1px solid rgba(255, 255, 255, 0.08) !important;
  color: var(--text-secondary, #8b8b9e) !important;
}

.notification-btn:hover {
  color: var(--accent-blue, #4f8eff) !important;
  border-color: rgba(79, 142, 255, 0.3) !important;
}

.notification-panel {
  display: flex;
  flex-direction: column;
  max-height: 400px;
}

.notification-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}

.notification-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.notification-list {
  overflow-y: auto;
  max-height: 300px;
}

.notification-item {
  display: flex;
  gap: 12px;
  padding: 12px 16px;
  cursor: pointer;
  transition: background 0.2s;
  position: relative;
}

.notification-item:hover {
  background: rgba(255, 255, 255, 0.03);
}

.notification-item.unread {
  background: rgba(79, 142, 255, 0.05);
}

.notification-icon {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.notification-icon.type-rise {
  background: rgba(var(--up-rgb, 245,72,77), 0.1);
  color: var(--up-color, #f5484d);
}

.notification-icon.type-fall {
  background: rgba(var(--down-rgb, 0,201,120), 0.1);
  color: var(--down-color, #00c978);
}

.notification-icon.type-warning {
  background: rgba(250, 173, 20, 0.1);
  color: #faad14;
}

.notification-icon.type-info {
  background: rgba(79, 142, 255, 0.1);
  color: #4f8eff;
}

.notification-icon.type-success {
  background: rgba(var(--down-rgb, 0,201,120), 0.1);
  color: var(--down-color, #00c978);
}

.notification-content {
  flex: 1;
  min-width: 0;
}

.notification-msg {
  font-size: 13px;
  color: var(--text-primary, #e8e8f0);
  line-height: 1.4;
}

.notification-time {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  margin-top: 4px;
}

.notification-dot {
  position: absolute;
  top: 16px;
  right: 16px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #4f8eff;
}

.notification-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px;
  color: var(--text-secondary, #8b8b9e);
}

.notification-empty p {
  margin: 8px 0 0;
  font-size: 13px;
}

.notification-footer {
  padding: 8px 16px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
  text-align: center;
}
</style>