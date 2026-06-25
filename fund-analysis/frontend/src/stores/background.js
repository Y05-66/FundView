/**
 * @module stores/background
 * @description 背景主题状态管理 Store
 *
 * 提供 8 种深色主题（纯黑、深蓝、极光、午夜紫、暗绿、暖黑、深海、玫瑰），
 * 通过 CSS 自定义变量实现全局主题切换，主题偏好持久化到 localStorage。
 *
 * @example
 * import { useBackgroundStore } from '@/stores/background'
 * const bgStore = useBackgroundStore()
 * bgStore.setTheme('aurora')
 */

import { defineStore } from 'pinia'
import { ref } from 'vue'

/**
 * 可用背景主题列表
 * 每个主题包含 id、名称、描述、背景样式及完整的 CSS 自定义变量集合。
 * @type {Array<{id: string, name: string, desc: string, bg: string, style: Object, cssVars: Object}>}
 */
export const BACKGROUND_THEMES = [
  {
    id: 'pure-black',
    name: '纯黑',
    desc: '极致暗黑，省电护眼',
    bg: '#000',
    style: { background: '#000' },
    cssVars: {
      '--bg-primary': '#000',
      '--bg-surface': 'rgba(13,13,13,0.7)',
      '--bg-surface-alt': 'rgba(13,13,13,0.4)',
      '--bg-surface-hover': 'rgba(26,26,26,0.8)',
      '--bg-header': 'rgba(8,8,8,0.85)',
      '--bg-elevated': '#141414',
      '--border-primary': 'rgba(200,200,220,0.06)',
      '--border-secondary': 'rgba(200,200,220,0.08)',
      '--border-hover': 'rgba(200,200,220,0.12)',
      '--text-primary': '#e8e8f0',
      '--text-secondary': '#8b8b9e',
      '--text-dim': '#555',
      '--text-on-accent': '#e8e8f0',
      '--accent-blue': '#4f8eff',
      '--accent-purple': '#a855f7',
      '--accent-gradient': 'linear-gradient(135deg, #4f8eff 0%, #a855f7 100%)',
      '--accent-blue-rgb': '79,142,255',
      '--accent-purple-rgb': '168,85,247',
      '--tint-03': 'rgba(200,200,220,0.03)',
      '--tint-04': 'rgba(200,200,220,0.04)',
      '--tint-05': 'rgba(200,200,220,0.05)',
      '--tint-06': 'rgba(200,200,220,0.06)',
      '--tint-08': 'rgba(200,200,220,0.08)',
      '--tint-10': 'rgba(200,200,220,0.1)',
      '--tint-15': 'rgba(200,200,220,0.15)',
      '--tint-20': 'rgba(200,200,220,0.2)',
      '--scrollbar-thumb': 'rgba(200,200,220,0.15)',
      '--scrollbar-hover': 'rgba(200,200,220,0.3)'
    }
  },
  {
    id: 'deep-blue',
    name: '深蓝',
    desc: '沉稳深邃，专业金融',
    bg: 'linear-gradient(135deg, #080c20 0%, #0e1a3a 50%, #0a1628 100%)',
    style: { background: 'linear-gradient(135deg, #080c20 0%, #0e1a3a 50%, #0a1628 100%)' },
    cssVars: {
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
      '--scrollbar-hover': 'rgba(91,154,255,0.35)'
    }
  },
  {
    id: 'aurora',
    name: '极光',
    desc: '梦幻紫蓝，科技感十足',
    bg: 'linear-gradient(135deg, #0a0a1a 0%, #15082a 35%, #0c1a38 65%, #081420 100%)',
    style: { background: 'linear-gradient(135deg, #0a0a1a 0%, #15082a 35%, #0c1a38 65%, #081420 100%)' },
    cssVars: {
      '--bg-primary': '#0a0a1a',
      '--bg-surface': 'rgba(16,12,38,0.7)',
      '--bg-surface-alt': 'rgba(16,12,38,0.4)',
      '--bg-surface-hover': 'rgba(26,20,55,0.8)',
      '--bg-header': 'rgba(10,10,26,0.85)',
      '--bg-elevated': '#100e28',
      '--border-primary': 'rgba(155,126,248,0.08)',
      '--border-secondary': 'rgba(155,126,248,0.12)',
      '--border-hover': 'rgba(155,126,248,0.2)',
      '--text-primary': '#d8d0f0',
      '--text-secondary': '#8880a8',
      '--text-dim': '#554870',
      '--text-on-accent': '#d8d0f0',
      '--accent-blue': '#9b7ef8',
      '--accent-purple': '#d06af0',
      '--accent-gradient': 'linear-gradient(135deg, #9b7ef8 0%, #d06af0 100%)',
      '--accent-blue-rgb': '155,126,248',
      '--accent-purple-rgb': '208,106,240',
      '--tint-03': 'rgba(155,126,248,0.04)',
      '--tint-04': 'rgba(155,126,248,0.05)',
      '--tint-05': 'rgba(155,126,248,0.06)',
      '--tint-06': 'rgba(155,126,248,0.08)',
      '--tint-08': 'rgba(155,126,248,0.1)',
      '--tint-10': 'rgba(155,126,248,0.13)',
      '--tint-15': 'rgba(155,126,248,0.18)',
      '--tint-20': 'rgba(155,126,248,0.25)',
      '--scrollbar-thumb': 'rgba(155,126,248,0.2)',
      '--scrollbar-hover': 'rgba(155,126,248,0.35)'
    }
  },
  {
    id: 'midnight',
    name: '午夜紫',
    desc: '优雅神秘，深夜模式',
    bg: 'linear-gradient(135deg, #0d0012 0%, #180028 50%, #0b0018 100%)',
    style: { background: 'linear-gradient(135deg, #0d0012 0%, #180028 50%, #0b0018 100%)' },
    cssVars: {
      '--bg-primary': '#0d0012',
      '--bg-surface': 'rgba(20,6,32,0.7)',
      '--bg-surface-alt': 'rgba(20,6,32,0.4)',
      '--bg-surface-hover': 'rgba(30,14,48,0.8)',
      '--bg-header': 'rgba(13,0,18,0.85)',
      '--bg-elevated': '#140822',
      '--border-primary': 'rgba(176,122,247,0.1)',
      '--border-secondary': 'rgba(176,122,247,0.14)',
      '--border-hover': 'rgba(176,122,247,0.22)',
      '--text-primary': '#e0d0f5',
      '--text-secondary': '#9080b0',
      '--text-dim': '#5a4875',
      '--text-on-accent': '#e0d0f5',
      '--accent-blue': '#b07af7',
      '--accent-purple': '#e060d0',
      '--accent-gradient': 'linear-gradient(135deg, #b07af7 0%, #e060d0 100%)',
      '--accent-blue-rgb': '176,122,247',
      '--accent-purple-rgb': '224,96,208',
      '--tint-03': 'rgba(176,122,247,0.04)',
      '--tint-04': 'rgba(176,122,247,0.05)',
      '--tint-05': 'rgba(176,122,247,0.06)',
      '--tint-06': 'rgba(176,122,247,0.08)',
      '--tint-08': 'rgba(176,122,247,0.1)',
      '--tint-10': 'rgba(176,122,247,0.13)',
      '--tint-15': 'rgba(176,122,247,0.18)',
      '--tint-20': 'rgba(176,122,247,0.25)',
      '--scrollbar-thumb': 'rgba(176,122,247,0.2)',
      '--scrollbar-hover': 'rgba(176,122,247,0.35)'
    }
  },
  {
    id: 'dark-green',
    name: '暗绿',
    desc: '自然清新，护眼舒适',
    bg: 'linear-gradient(135deg, #000d08 0%, #081c12 50%, #041210 100%)',
    style: { background: 'linear-gradient(135deg, #000d08 0%, #081c12 50%, #041210 100%)' },
    cssVars: {
      '--bg-primary': '#000d08',
      '--bg-surface': 'rgba(6,22,16,0.7)',
      '--bg-surface-alt': 'rgba(6,22,16,0.4)',
      '--bg-surface-hover': 'rgba(12,32,24,0.8)',
      '--bg-header': 'rgba(0,13,8,0.85)',
      '--bg-elevated': '#081a12',
      '--border-primary': 'rgba(34,197,94,0.08)',
      '--border-secondary': 'rgba(34,197,94,0.12)',
      '--border-hover': 'rgba(34,197,94,0.2)',
      '--text-primary': '#d0f0e0',
      '--text-secondary': '#70a888',
      '--text-dim': '#406850',
      '--text-on-accent': '#d0f0e0',
      '--accent-blue': '#3ddc84',
      '--accent-purple': '#2dd4a0',
      '--accent-gradient': 'linear-gradient(135deg, #3ddc84 0%, #2dd4a0 100%)',
      '--accent-blue-rgb': '61,220,132',
      '--accent-purple-rgb': '45,212,160',
      '--tint-03': 'rgba(61,220,132,0.04)',
      '--tint-04': 'rgba(61,220,132,0.05)',
      '--tint-05': 'rgba(61,220,132,0.06)',
      '--tint-06': 'rgba(61,220,132,0.08)',
      '--tint-08': 'rgba(61,220,132,0.1)',
      '--tint-10': 'rgba(61,220,132,0.13)',
      '--tint-15': 'rgba(61,220,132,0.18)',
      '--tint-20': 'rgba(61,220,132,0.25)',
      '--scrollbar-thumb': 'rgba(61,220,132,0.2)',
      '--scrollbar-hover': 'rgba(61,220,132,0.35)'
    }
  },
  {
    id: 'warm-dark',
    name: '暖黑',
    desc: '温暖柔和，减少蓝光',
    bg: 'linear-gradient(135deg, #100e0c 0%, #181410 50%, #0e0c0a 100%)',
    style: { background: 'linear-gradient(135deg, #100e0c 0%, #181410 50%, #0e0c0a 100%)' },
    cssVars: {
      '--bg-primary': '#100e0c',
      '--bg-surface': 'rgba(22,18,14,0.7)',
      '--bg-surface-alt': 'rgba(22,18,14,0.4)',
      '--bg-surface-hover': 'rgba(32,26,20,0.8)',
      '--bg-header': 'rgba(16,14,12,0.85)',
      '--bg-elevated': '#181410',
      '--border-primary': 'rgba(220,180,120,0.08)',
      '--border-secondary': 'rgba(220,180,120,0.12)',
      '--border-hover': 'rgba(220,180,120,0.2)',
      '--text-primary': '#f0e8d8',
      '--text-secondary': '#a89880',
      '--text-dim': '#686050',
      '--text-on-accent': '#f0e8d8',
      '--accent-blue': '#f0a050',
      '--accent-purple': '#e87850',
      '--accent-gradient': 'linear-gradient(135deg, #f0a050 0%, #e87850 100%)',
      '--accent-blue-rgb': '240,160,80',
      '--accent-purple-rgb': '232,120,80',
      '--tint-03': 'rgba(220,180,120,0.04)',
      '--tint-04': 'rgba(220,180,120,0.05)',
      '--tint-05': 'rgba(220,180,120,0.06)',
      '--tint-06': 'rgba(220,180,120,0.08)',
      '--tint-08': 'rgba(220,180,120,0.1)',
      '--tint-10': 'rgba(220,180,120,0.13)',
      '--tint-15': 'rgba(220,180,120,0.18)',
      '--tint-20': 'rgba(220,180,120,0.25)',
      '--scrollbar-thumb': 'rgba(220,180,120,0.2)',
      '--scrollbar-hover': 'rgba(220,180,120,0.35)'
    }
  },
  {
    id: 'ocean',
    name: '深海',
    desc: '深邃海洋，沉静专注',
    bg: 'linear-gradient(135deg, #040810 0%, #0a1828 50%, #061018 100%)',
    style: { background: 'linear-gradient(135deg, #040810 0%, #0a1828 50%, #061018 100%)' },
    cssVars: {
      '--bg-primary': '#040810',
      '--bg-surface': 'rgba(8,18,35,0.7)',
      '--bg-surface-alt': 'rgba(8,18,35,0.4)',
      '--bg-surface-hover': 'rgba(14,28,50,0.8)',
      '--bg-header': 'rgba(4,8,16,0.85)',
      '--bg-elevated': '#0a1625',
      '--border-primary': 'rgba(56,189,248,0.08)',
      '--border-secondary': 'rgba(56,189,248,0.12)',
      '--border-hover': 'rgba(56,189,248,0.2)',
      '--text-primary': '#d0e8f8',
      '--text-secondary': '#6898b8',
      '--text-dim': '#3a5870',
      '--text-on-accent': '#d0e8f8',
      '--accent-blue': '#38bdf8',
      '--accent-purple': '#06b6d4',
      '--accent-gradient': 'linear-gradient(135deg, #38bdf8 0%, #06b6d4 100%)',
      '--accent-blue-rgb': '56,189,248',
      '--accent-purple-rgb': '6,182,212',
      '--tint-03': 'rgba(56,189,248,0.04)',
      '--tint-04': 'rgba(56,189,248,0.05)',
      '--tint-05': 'rgba(56,189,248,0.06)',
      '--tint-06': 'rgba(56,189,248,0.08)',
      '--tint-08': 'rgba(56,189,248,0.1)',
      '--tint-10': 'rgba(56,189,248,0.13)',
      '--tint-15': 'rgba(56,189,248,0.18)',
      '--tint-20': 'rgba(56,189,248,0.25)',
      '--scrollbar-thumb': 'rgba(56,189,248,0.2)',
      '--scrollbar-hover': 'rgba(56,189,248,0.35)'
    }
  },
  {
    id: 'rose',
    name: '玫瑰',
    desc: '优雅浪漫，温柔色调',
    bg: 'linear-gradient(135deg, #12080c 0%, #1e0a14 50%, #140810 100%)',
    style: { background: 'linear-gradient(135deg, #12080c 0%, #1e0a14 50%, #140810 100%)' },
    cssVars: {
      '--bg-primary': '#12080c',
      '--bg-surface': 'rgba(28,12,20,0.7)',
      '--bg-surface-alt': 'rgba(28,12,20,0.4)',
      '--bg-surface-hover': 'rgba(40,18,30,0.8)',
      '--bg-header': 'rgba(18,8,12,0.85)',
      '--bg-elevated': '#1c0e16',
      '--border-primary': 'rgba(244,114,182,0.08)',
      '--border-secondary': 'rgba(244,114,182,0.12)',
      '--border-hover': 'rgba(244,114,182,0.2)',
      '--text-primary': '#f5d0e0',
      '--text-secondary': '#b87898',
      '--text-dim': '#704858',
      '--text-on-accent': '#f5d0e0',
      '--accent-blue': '#f472b6',
      '--accent-purple': '#e85d90',
      '--accent-gradient': 'linear-gradient(135deg, #f472b6 0%, #e85d90 100%)',
      '--accent-blue-rgb': '244,114,182',
      '--accent-purple-rgb': '232,93,144',
      '--tint-03': 'rgba(244,114,182,0.04)',
      '--tint-04': 'rgba(244,114,182,0.05)',
      '--tint-05': 'rgba(244,114,182,0.06)',
      '--tint-06': 'rgba(244,114,182,0.08)',
      '--tint-08': 'rgba(244,114,182,0.1)',
      '--tint-10': 'rgba(244,114,182,0.13)',
      '--tint-15': 'rgba(244,114,182,0.18)',
      '--tint-20': 'rgba(244,114,182,0.25)',
      '--scrollbar-thumb': 'rgba(244,114,182,0.2)',
      '--scrollbar-hover': 'rgba(244,114,182,0.35)'
    }
  }
]

export const useBackgroundStore = defineStore('background', () => {
  const currentTheme = ref(localStorage.getItem('bg-theme') || 'deep-blue')

  /**
   * 切换主题
   * 更新当前主题 ID，持久化到 localStorage，并立即应用新主题样式。
   * @param {string} themeId - 主题 ID（如 'pure-black'、'deep-blue'、'aurora' 等）
   */
  function setTheme(themeId) {
    currentTheme.value = themeId
    localStorage.setItem('bg-theme', themeId)
    applyTheme()
  }

  /**
   * 应用当前主题
   * 根据 currentTheme 查找主题配置，将背景样式和所有 CSS 自定义变量设置到 document.documentElement。
   */
  function applyTheme() {
    const theme = BACKGROUND_THEMES.find(t => t.id === currentTheme.value)
    if (theme) {
      document.body.style.background = theme.bg
      document.documentElement.style.background = theme.bg
      document.body.style.backgroundAttachment = 'fixed'

      // Apply CSS variables
      const root = document.documentElement
      for (const [key, value] of Object.entries(theme.cssVars)) {
        root.style.setProperty(key, value)
      }
    }
  }

  /**
   * 初始化主题
   * 在应用启动时调用，将持久化的主题设置应用到页面。
   */
  function init() {
    applyTheme()
  }

  return { currentTheme, setTheme, init }
})
