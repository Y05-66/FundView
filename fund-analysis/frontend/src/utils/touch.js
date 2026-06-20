/**
 * 触摸手势工具模块
 *
 * <p>提供移动端触摸手势识别和处理功能。</p>
 *
 * <p>支持的手势：</p>
 * <ul>
 *   <li>滑动（swipe）：左滑、右滑、上滑、下滑</li>
 *   <li>长按（longpress）</li>
 *   <li>双击（doubletap）</li>
 * </ul>
 */

// 手势配置
const CONFIG = {
  swipeThreshold: 50,      // 滑动阈值（像素）
  swipeTimeout: 300,       // 滑动超时（毫秒）
  longpressTimeout: 500,   // 长按超时（毫秒）
  doubletapTimeout: 300    // 双击间隔（毫秒）
}

/**
 * 创建滑动手势处理器
 * @param {Object} handlers - 处理函数
 * @param {Function} handlers.onSwipeLeft - 左滑回调
 * @param {Function} handlers.onSwipeRight - 右滑回调
 * @param {Function} handlers.onSwipeUp - 上滑回调
 * @param {Function} handlers.onSwipeDown - 下滑回调
 * @returns {Object} 事件处理器
 */
export function createSwipeHandler(handlers) {
  let startX = 0
  let startY = 0
  let startTime = 0

  function onTouchStart(e) {
    const touch = e.touches[0]
    startX = touch.clientX
    startY = touch.clientY
    startTime = Date.now()
  }

  function onTouchEnd(e) {
    const touch = e.changedTouches[0]
    const deltaX = touch.clientX - startX
    const deltaY = touch.clientY - startY
    const deltaTime = Date.now() - startTime

    // 检查是否在超时时间内
    if (deltaTime > CONFIG.swipeTimeout) return

    const absDeltaX = Math.abs(deltaX)
    const absDeltaY = Math.abs(deltaY)

    // 水平滑动
    if (absDeltaX > CONFIG.swipeThreshold && absDeltaX > absDeltaY) {
      if (deltaX > 0 && handlers.onSwipeRight) {
        handlers.onSwipeRight(e)
      } else if (deltaX < 0 && handlers.onSwipeLeft) {
        handlers.onSwipeLeft(e)
      }
    }

    // 垂直滑动
    if (absDeltaY > CONFIG.swipeThreshold && absDeltaY > absDeltaX) {
      if (deltaY > 0 && handlers.onSwipeDown) {
        handlers.onSwipeDown(e)
      } else if (deltaY < 0 && handlers.onSwipeUp) {
        handlers.onSwipeUp(e)
      }
    }
  }

  return {
    onTouchStart,
    onTouchEnd
  }
}

/**
 * 创建长按手势处理器
 * @param {Function} onLongpress - 长按回调
 * @returns {Object} 事件处理器
 */
export function createLongpressHandler(onLongpress) {
  let timer = null
  let isLongpress = false

  function onTouchStart(e) {
    isLongpress = false
    timer = setTimeout(() => {
      isLongpress = true
      onLongpress(e)
    }, CONFIG.longpressTimeout)
  }

  function onTouchMove() {
    clearTimeout(timer)
  }

  function onTouchEnd() {
    clearTimeout(timer)
  }

  return {
    onTouchStart,
    onTouchMove,
    onTouchEnd
  }
}

/**
 * 创建双击手势处理器
 * @param {Function} onDoubletap - 双击回调
 * @param {Function} onSingletap - 单击回调（可选）
 * @returns {Object} 事件处理器
 */
export function createDoubletapHandler(onDoubletap, onSingletap) {
  let lastTapTime = 0
  let timer = null

  function onTap(e) {
    const now = Date.now()
    const deltaTime = now - lastTapTime

    if (deltaTime < CONFIG.doubletapTimeout && deltaTime > 0) {
      // 双击
      clearTimeout(timer)
      onDoubletap(e)
    } else {
      // 单击（延迟执行，等待可能的双击）
      timer = setTimeout(() => {
        if (onSingletap) onSingletap(e)
      }, CONFIG.doubletapTimeout)
    }

    lastTapTime = now
  }

  return {
    onClick: onTap
  }
}

/**
 * 检测设备类型
 * @returns {Object} 设备信息
 */
export function detectDevice() {
  const ua = navigator.userAgent
  const isMobile = /Android|webOS|iPhone|iPad|iPod|BlackBerry|IEMobile|Opera Mini/i.test(ua)
  const isIOS = /iPad|iPhone|iPod/.test(ua)
  const isAndroid = /Android/.test(ua)
  const isWeChat = /MicroMessenger/i.test(ua)

  return {
    isMobile,
    isIOS,
    isAndroid,
    isWeChat,
    isDesktop: !isMobile
  }
}

/**
 * 获取安全区域信息
 * @returns {Object} 安全区域
 */
export function getSafeArea() {
  const style = getComputedStyle(document.documentElement)
  return {
    top: parseInt(style.getPropertyValue('--sat') || '0'),
    bottom: parseInt(style.getPropertyValue('--sab') || '0'),
    left: parseInt(style.getPropertyValue('--sal') || '0'),
    right: parseInt(style.getPropertyValue('--sar') || '0')
  }
}

/**
 * 禁止页面滚动（用于弹窗）
 */
export function disableScroll() {
  document.body.style.overflow = 'hidden'
  document.body.style.position = 'fixed'
  document.body.style.width = '100%'
}

/**
 * 恢复页面滚动
 */
export function enableScroll() {
  document.body.style.overflow = ''
  document.body.style.position = ''
  document.body.style.width = ''
}

export default {
  createSwipeHandler,
  createLongpressHandler,
  createDoubletapHandler,
  detectDevice,
  getSafeArea,
  disableScroll,
  enableScroll
}
