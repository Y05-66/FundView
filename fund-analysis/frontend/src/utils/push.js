/**
 * 浏览器推送通知工具模块
 *
 * <p>提供浏览器原生推送通知功能。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>请求通知权限</li>
 *   <li>发送本地通知</li>
 *   <li>检查通知支持状态</li>
 * </ul>
 */

// 通知权限状态
const PERMISSION = {
  GRANTED: 'granted',
  DENIED: 'denied',
  DEFAULT: 'default'
}

/**
 * 检查浏览器是否支持通知
 * @returns {boolean}
 */
export function isNotificationSupported() {
  return 'Notification' in window
}

/**
 * 获取当前通知权限状态
 * @returns {string} 'granted' | 'denied' | 'default'
 */
export function getPermissionStatus() {
  if (!isNotificationSupported()) return 'unsupported'
  return Notification.permission
}

/**
 * 请求通知权限
 * @returns {Promise<string>} 权限状态
 */
export async function requestPermission() {
  if (!isNotificationSupported()) {
    console.warn('[Push] 浏览器不支持通知')
    return 'unsupported'
  }

  if (Notification.permission === PERMISSION.GRANTED) {
    return PERMISSION.GRANTED
  }

  if (Notification.permission === PERMISSION.DENIED) {
    console.warn('[Push] 通知权限已被拒绝')
    return PERMISSION.DENIED
  }

  try {
    const permission = await Notification.requestPermission()
    return permission
  } catch (error) {
    console.error('[Push] 请求通知权限失败:', error)
    return 'error'
  }
}

/**
 * 发送本地通知
 * @param {Object} options - 通知选项
 * @param {string} options.title - 通知标题
 * @param {string} options.body - 通知内容
 * @param {string} options.icon - 图标URL
 * @param {string} options.tag - 通知标签（用于去重）
 * @param {Function} options.onClick - 点击回调
 * @returns {Notification|null} 通知实例
 */
export function sendNotification(options) {
  const {
    title,
    body,
    icon = '/icons/icon-192x192.png',
    tag,
    onClick
  } = options

  if (!isNotificationSupported()) {
    console.warn('[Push] 浏览器不支持通知')
    return null
  }

  if (Notification.permission !== PERMISSION.GRANTED) {
    console.warn('[Push] 通知权限未授予')
    return null
  }

  try {
    const notification = new Notification(title, {
      body,
      icon,
      tag,
      silent: false
    })

    if (onClick) {
      notification.onclick = () => {
        window.focus()
        onClick(notification)
        notification.close()
      }
    }

    // 自动关闭（5秒后）
    setTimeout(() => {
      notification.close()
    }, 5000)

    return notification
  } catch (error) {
    console.error('[Push] 发送通知失败:', error)
    return null
  }
}

/**
 * 发送基金涨跌通知
 * @param {Object} fund - 基金信息
 * @param {number} change - 涨跌幅
 */
export function sendFundNotification(fund, change) {
  const isRise = change >= 0
  const title = isRise ? '📈 基金上涨提醒' : '📉 基金下跌提醒'
  const body = `${fund.fundName}(${fund.fundCode}) ${isRise ? '上涨' : '下跌'} ${Math.abs(change).toFixed(2)}%`

  return sendNotification({
    title,
    body,
    tag: `fund-${fund.fundCode}`,
    onClick: () => {
      // 跳转到基金详情页
      window.location.hash = `#/funds/${fund.fundCode}`
    }
  })
}

/**
 * 发送数据更新通知
 * @param {string} message - 更新消息
 */
export function sendDataUpdateNotification(message) {
  return sendNotification({
    title: '📊 数据更新',
    body: message,
    tag: 'data-update'
  })
}

/**
 * 初始化推送通知
 * @returns {Promise<boolean>} 是否成功初始化
 */
export async function initPushNotifications() {
  if (!isNotificationSupported()) {
    console.log('[Push] 浏览器不支持通知')
    return false
  }

  // 如果权限是默认状态，请求权限
  if (Notification.permission === PERMISSION.DEFAULT) {
    const permission = await requestPermission()
    return permission === PERMISSION.GRANTED
  }

  return Notification.permission === PERMISSION.GRANTED
}

export default {
  isNotificationSupported,
  getPermissionStatus,
  requestPermission,
  sendNotification,
  sendFundNotification,
  sendDataUpdateNotification,
  initPushNotifications
}
