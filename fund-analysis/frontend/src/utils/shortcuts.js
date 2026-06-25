/**
 * 全局快捷键管理工具
 *
 * <p>提供全局快捷键注册和管理功能，提升用户操作效率。</p>
 *
 * 默认快捷键：
 * - Ctrl/Cmd + K: 打开搜索
 * - Ctrl/Cmd + B: 打开自选
 * - Ctrl/Cmd + R: 刷新数据
 * - Escape: 关闭弹窗/返回
 * - /: 聚焦搜索框
 */

import { ref } from 'vue'

// 快捷键注册表
const shortcuts = new Map()
const isEnabled = ref(true)

// 按键修饰符匹配
function matchModifiers(event, modifiers) {
  const checks = {
    ctrl: event.ctrlKey || event.metaKey,
    shift: event.shiftKey,
    alt: event.altKey
  }
  return modifiers.every(mod => checks[mod])
}

// 解析快捷键字符串
function parseShortcut(shortcut) {
  const parts = shortcut.toLowerCase().split('+')
  const key = parts.pop()
  const modifiers = parts
  return { key, modifiers }
}

// 按键事件处理
function handleKeyDown(event) {
  if (!isEnabled.value) return

  // 忽略输入框内的按键
  const target = event.target
  const tagName = target.tagName.toLowerCase()
  const isEditable = target.isContentEditable
  const isInput = tagName === 'input' || tagName === 'textarea' || tagName === 'select' || isEditable

  // 特殊处理：Escape在输入框内也生效
  if (event.key === 'Escape') {
    const handler = shortcuts.get('escape')
    if (handler) {
      event.preventDefault()
      handler(event)
      return
    }
  }

  // 其他快捷键在输入框内不生效
  if (isInput) return

  for (const [shortcut, handler] of shortcuts.entries()) {
    if (shortcut === 'escape') continue

    const { key, modifiers } = parseShortcut(shortcut)

    if (event.key.toLowerCase() === key && matchModifiers(event, modifiers)) {
      event.preventDefault()
      handler(event)
      return
    }
  }
}

/**
 * 注册快捷键
 * @param {string} shortcut - 快捷键字符串，如 'ctrl+k', 'shift+/'
 * @param {Function} handler - 处理函数
 * @returns {Function} 取消注册函数
 */
export function registerShortcut(shortcut, handler) {
  const key = shortcut.toLowerCase()
  shortcuts.set(key, handler)

  return () => {
    shortcuts.delete(key)
  }
}

/**
 * 批量注册快捷键
 * @param {Object} shortcutsMap - 快捷键映射 { 'ctrl+k': handler, ... }
 * @returns {Function} 取消注册函数
 */
export function registerShortcuts(shortcutsMap) {
  const unregisters = Object.entries(shortcutsMap).map(([key, handler]) => {
    return registerShortcut(key, handler)
  })

  return () => {
    unregisters.forEach(fn => fn())
  }
}

/**
 * 启用快捷键
 */
export function enableShortcuts() {
  isEnabled.value = true
}

/**
 * 禁用快捷键
 */
export function disableShortcuts() {
  isEnabled.value = false
}

/**
 * 初始化快捷键系统
 * @param {Object} options - 配置选项
 * @param {Function} options.onSearch - 搜索回调
 * @param {Function} options.onWatchlist - 自选回调
 * @param {Function} options.onRefresh - 刷新回调
 * @param {Function} options.onBack - 返回回调
 */
export function initShortcuts(options = {}) {
  const { onSearch, onWatchlist, onRefresh, onBack } = options

  const defaultShortcuts = {}

  if (onSearch) {
    defaultShortcuts['ctrl+k'] = onSearch
    defaultShortcuts['/'] = onSearch
  }

  if (onWatchlist) {
    defaultShortcuts['ctrl+b'] = onWatchlist
  }

  if (onRefresh) {
    defaultShortcuts['ctrl+r'] = onRefresh
  }

  if (onBack) {
    defaultShortcuts['escape'] = onBack
  }

  const unregister = registerShortcuts(defaultShortcuts)

  // 添加全局事件监听
  document.addEventListener('keydown', handleKeyDown)

  return () => {
    unregister()
    document.removeEventListener('keydown', handleKeyDown)
  }
}

/**
 * 获取快捷键提示文本
 * @param {string} shortcut - 快捷键字符串
 * @returns {string} 格式化后的提示文本
 */
export function getShortcutHint(shortcut) {
  const isMac = navigator.platform.toUpperCase().indexOf('MAC') >= 0
  return shortcut
    .replace('ctrl', isMac ? '⌘' : 'Ctrl')
    .replace('shift', isMac ? '⇧' : 'Shift')
    .replace('alt', isMac ? '⌥' : 'Alt')
    .replaceAll('+', ' ')
    .toUpperCase()
}

/**
 * 快捷键帮助信息
 */
export const SHORTCUT_HELP = [
  { shortcut: 'ctrl+k', description: '打开搜索' },
  { shortcut: '/', description: '打开搜索' },
  { shortcut: 'ctrl+b', description: '打开自选' },
  { shortcut: 'ctrl+r', description: '刷新数据' },
  { shortcut: 'escape', description: '关闭/返回' }
]
