/**
 * @module stores/background
 * @description 主题状态管理 Store
 *
 * 提供 3 种主题模式：深色 / 浅色 / 系统跟随。
 * 通过 CSS 自定义变量实现全局主题切换，主题偏好持久化到 localStorage。
 *
 * - `dark`：深色模式（默认）
 * - `light`：浅色模式
 * - `system`：跟随操作系统外观（`prefers-color-scheme`）
 *
 * @example
 * import { useBackgroundStore } from '@/stores/background'
 * const bgStore = useBackgroundStore()
 * bgStore.setTheme('dark')
 */

import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

/**
 * 深色模式 CSS 自定义变量集
 * 三档模式中"深色"使用统一的一套深蓝基调
 * @type {Object}
 */
export const DARK_VARS = {
  '--bg-primary': '#080c20',
  '--bg-surface': 'rgba(12,18,45,0.7)',
  '--bg-surface-alt': 'rgba(12,18,45,0.4)',
  '--bg-surface-hover': 'rgba(20,30,65,0.8)',
  '--bg-header': 'rgba(8,12,32,0.85)',
  '--bg-elevated': '#0c1530',
  '--border-primary': 'rgba(80,120,255,0.1)',
  '--border-secondary': 'rgba(80,120,255,0.14)',
  '--border-hover': 'rgba(80,120,255,0.22)',
  '--text-primary': '#d0d8f8',
  '--text-secondary': '#7888b8',
  '--text-dim': '#4a5878',
  '--text-on-accent': '#d0d8f8',
  '--accent-blue': '#5b9aff',
  '--accent-purple': '#7c6ef0',
  '--accent-gradient': 'linear-gradient(135deg, #5b9aff 0%, #7c6ef0 100%)',
  '--accent-blue-rgb': '91,154,255',
  '--accent-purple-rgb': '124,110,240',
  '--tint-03': 'rgba(91,154,255,0.04)',
  '--tint-04': 'rgba(91,154,255,0.05)',
  '--tint-05': 'rgba(91,154,255,0.06)',
  '--tint-06': 'rgba(91,154,255,0.08)',
  '--tint-08': 'rgba(91,154,255,0.1)',
  '--tint-10': 'rgba(91,154,255,0.13)',
  '--tint-15': 'rgba(91,154,255,0.18)',
  '--tint-20': 'rgba(91,154,255,0.25)',
  '--scrollbar-thumb': 'rgba(91,154,255,0.2)',
  '--scrollbar-hover': 'rgba(91,154,255,0.35)',
  '--ink-rgb': '255,255,255',
  '--card-glow-line': 'linear-gradient(90deg, transparent, rgba(255,255,255,0.1) 30%, rgba(255,255,255,0.14) 50%, rgba(255,255,255,0.1) 70%, transparent)'
}

/**
 * 浅色模式 CSS 自定义变量集
 * 专业金融终端的浅色方案：浅灰蓝画布 + 纯白卡片 + 深墨文字
 * @type {Object}
 */
export const LIGHT_VARS = {
  '--bg-primary': '#f3f5f9',
  '--bg-surface': 'rgba(255,255,255,0.8)',
  '--bg-surface-alt': 'rgba(255,255,255,0.55)',
  '--bg-surface-hover': 'rgba(255,255,255,0.98)',
  '--bg-header': 'rgba(247,249,252,0.88)',
  '--bg-elevated': '#ffffff',
  '--border-primary': 'rgba(20,25,40,0.08)',
  '--border-secondary': 'rgba(20,25,40,0.12)',
  '--border-hover': 'rgba(59,130,246,0.3)',
  '--text-primary': '#1a2030',
  '--text-secondary': '#5b6478',
  '--text-dim': '#8a93a8',
  '--text-on-accent': '#ffffff',
  '--accent-blue': '#3b82f6',
  '--accent-purple': '#8b5cf6',
  '--accent-gradient': 'linear-gradient(135deg, #3b82f6 0%, #8b5cf6 100%)',
  '--accent-blue-rgb': '59,130,246',
  '--accent-purple-rgb': '139,92,246',
  '--tint-03': 'rgba(20,25,40,0.03)',
  '--tint-04': 'rgba(20,25,40,0.04)',
  '--tint-05': 'rgba(20,25,40,0.05)',
  '--tint-06': 'rgba(20,25,40,0.06)',
  '--tint-08': 'rgba(20,25,40,0.08)',
  '--tint-10': 'rgba(20,25,40,0.1)',
  '--tint-15': 'rgba(20,25,40,0.15)',
  '--tint-20': 'rgba(20,25,40,0.2)',
  '--scrollbar-thumb': 'rgba(20,25,40,0.18)',
  '--scrollbar-hover': 'rgba(20,25,40,0.32)',
  '--ink-rgb': '15,20,35',
  '--card-glow-line': 'linear-gradient(90deg, transparent, rgba(255,255,255,0.9) 30%, rgba(255,255,255,1) 50%, rgba(255,255,255,0.9) 70%, transparent)',
  '--shadow-card': '0 4px 24px rgba(20, 25, 40, 0.08), 0 0 0 1px rgba(20, 25, 40, 0.04)',
  '--shadow-card-hover': '0 10px 36px rgba(20, 25, 40, 0.14), 0 0 0 1px rgba(59, 130, 246, 0.12)'
}

/**
 * 主题模式列表（深色 / 浅色 / 系统）
 * @type {Array<{id: string, name: string, desc: string, icon: string}>}
 */
export const THEME_MODES = [
  { id: 'dark', name: '深色', desc: '深邃蓝调，专注沉浸', icon: 'Moon' },
  { id: 'light', name: '浅色', desc: '明亮清爽，日间从容', icon: 'Sunny' },
  { id: 'system', name: '跟随系统', desc: '自动匹配系统外观', icon: 'Monitor' }
]

// 旧版 8 套主题 id 统一映射为深色（兼容旧 localStorage 数据）
const LEGACY_THEME_MAP = {
  'pure-black': 'dark',
  'deep-blue': 'dark',
  aurora: 'dark',
  midnight: 'dark',
  'dark-green': 'dark',
  'warm-dark': 'dark',
  ocean: 'dark',
  rose: 'dark'
}

export const useBackgroundStore = defineStore('background', () => {
  // 当前主题模式（dark / light / system）
  const currentTheme = ref(readStoredMode())
  // 系统是否为深色外观
  const systemDark = ref(false)

  // 当前实际渲染的深色态（system 模式下跟随系统）
  const isDark = computed(() => {
    if (currentTheme.value === 'system') return systemDark.value
    return currentTheme.value === 'dark'
  })

  function readStoredMode() {
    const stored = localStorage.getItem('bg-theme')
    if (!stored) return 'dark'
    if (stored === 'dark' || stored === 'light' || stored === 'system') return stored
    return LEGACY_THEME_MAP[stored] || 'dark'
  }

  /**
   * 应用当前主题
   * 根据 mode 选择变量集，设置元素背景与全部 CSS 自定义变量，并标注 data-theme。
   */
  function applyTheme() {
    const vars = isDark.value ? DARK_VARS : LIGHT_VARS
    document.body.style.background = vars['--bg-primary']
    document.body.style.backgroundAttachment = 'fixed'
    document.documentElement.style.background = vars['--bg-primary']

    const root = document.documentElement
    root.setAttribute('data-theme', isDark.value ? 'dark' : 'light')
    for (const [key, value] of Object.entries(vars)) {
      root.style.setProperty(key, value)
    }

    // 通知图表等 Canvas 组件按新主题重绘
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent('themechange', { detail: { dark: isDark.value } }))
    }
  }

  /**
   * 切换主题模式
   * @param {string} mode - 'dark' | 'light' | 'system'
   */
  function setTheme(mode) {
    if (!THEME_MODES.some(m => m.id === mode)) return
    currentTheme.value = mode
    localStorage.setItem('bg-theme', mode)
    applyTheme()
  }

  /**
   * 初始化主题
   * 在应用启动时调用，应用持久化偏好并开启系统外观监听。
   */
  function init() {
    applyTheme()
    if (typeof window !== 'undefined' && window.matchMedia) {
      const mql = window.matchMedia('(prefers-color-scheme: dark)')
      systemDark.value = mql.matches
      // 兼容旧浏览器 addListener 方案
      if (mql.addEventListener) {
        mql.addEventListener('change', e => {
          systemDark.value = e.matches
          if (currentTheme.value === 'system') applyTheme()
        })
      } else if (mql.addListener) {
        mql.addListener(e => {
          systemDark.value = e.matches
          if (currentTheme.value === 'system') applyTheme()
        })
      }
    } else {
      systemDark.value = true
    }
  }

  return { currentTheme, isDark, systemDark, setTheme, init }
})