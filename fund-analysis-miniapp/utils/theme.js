/**
 * 主题管理工具模块
 *
 * 提供微信小程序全局主题管理功能，支持 8 种深色主题和 1 种浅色主题。
 * 主题配置存储在 localStorage 中，通过 globalData 在页面间共享。
 *
 * 主要功能：
 * - 主题的读取、设置和切换
 * - 主题颜色方案定义和获取
 * - ECharts 图表样式适配
 * - 深色/浅色模式判断
 */

/**
 * 主题配置对象
 *
 * 每个主题包含以下属性：
 * - label: 主题中文名称
 * - desc: 主题描述
 * - icon: 主题图标
 * - pageBg: 页面背景色
 * - cardBg: 卡片背景色（支持 rgba 透明度）
 * - elevatedBg: 高层级元素背景色（弹窗、输入框等）
 * - textPrimary: 主要文字颜色
 * - textSecondary: 次要文字颜色
 * - textDim: 弱化文字颜色
 * - border: 边框颜色
 * - inputBg: 输入框背景色
 * - navBg: 导航栏背景色
 * - navText: 导航栏文字颜色
 * - shadow: 阴影颜色
 * - accent: 主题强调色
 *
 * @type {Object.<string, {label: string, desc: string, icon: string, pageBg: string, cardBg: string, elevatedBg: string, textPrimary: string, textSecondary: string, textDim: string, border: string, inputBg: string, navBg: string, navText: string, shadow: string, accent: string}>}
 */
const THEMES = {
  'deep-blue': {
    label: '深蓝',
    desc: '沉稳深邃，专业金融',
    icon: '🌊',
    pageBg: '#080c20',
    cardBg: 'rgba(12,18,45,0.7)',
    elevatedBg: '#0c1530',
    textPrimary: '#d0d8f8',
    textSecondary: '#7888b8',
    textDim: '#4a5878',
    border: 'rgba(91,154,255,0.1)',
    inputBg: '#0c1530',
    navBg: '#080c20',
    navText: '#d0d8f8',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#5b9aff'
  },
  'aurora': {
    label: '极光',
    desc: '梦幻紫蓝，科技感十足',
    icon: '🌌',
    pageBg: '#0a0a1a',
    cardBg: 'rgba(16,12,38,0.7)',
    elevatedBg: '#100e28',
    textPrimary: '#d8d0f0',
    textSecondary: '#8880a8',
    textDim: '#554870',
    border: 'rgba(155,126,248,0.1)',
    inputBg: '#100e28',
    navBg: '#0a0a1a',
    navText: '#d8d0f0',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#9b7ef8'
  },
  'midnight': {
    label: '午夜紫',
    desc: '优雅神秘，深夜模式',
    icon: '🌙',
    pageBg: '#0d0012',
    cardBg: 'rgba(20,6,32,0.7)',
    elevatedBg: '#140822',
    textPrimary: '#e0d0f5',
    textSecondary: '#9080b0',
    textDim: '#5a4875',
    border: 'rgba(176,122,247,0.1)',
    inputBg: '#140822',
    navBg: '#0d0012',
    navText: '#e0d0f5',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#b07af7'
  },
  'dark-green': {
    label: '暗绿',
    desc: '自然清新，护眼舒适',
    icon: '🌿',
    pageBg: '#000d08',
    cardBg: 'rgba(6,22,16,0.7)',
    elevatedBg: '#081a12',
    textPrimary: '#d0f0e0',
    textSecondary: '#70a888',
    textDim: '#406850',
    border: 'rgba(61,220,132,0.1)',
    inputBg: '#081a12',
    navBg: '#000d08',
    navText: '#d0f0e0',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#3ddc84'
  },
  'warm-dark': {
    label: '暖黑',
    desc: '温暖柔和，减少蓝光',
    icon: '🔥',
    pageBg: '#100e0c',
    cardBg: 'rgba(22,18,14,0.7)',
    elevatedBg: '#181410',
    textPrimary: '#f0e8d8',
    textSecondary: '#a89880',
    textDim: '#686050',
    border: 'rgba(220,180,120,0.1)',
    inputBg: '#181410',
    navBg: '#100e0c',
    navText: '#f0e8d8',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#f0a050'
  },
  'ocean': {
    label: '深海',
    desc: '深邃海洋，沉静专注',
    icon: '🐬',
    pageBg: '#040810',
    cardBg: 'rgba(8,18,35,0.7)',
    elevatedBg: '#0a1625',
    textPrimary: '#d0e8f8',
    textSecondary: '#6898b8',
    textDim: '#3a5870',
    border: 'rgba(56,189,248,0.1)',
    inputBg: '#0a1625',
    navBg: '#040810',
    navText: '#d0e8f8',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#38bdf8'
  },
  'rose': {
    label: '玫瑰',
    desc: '优雅浪漫，温柔色调',
    icon: '🌹',
    pageBg: '#12080c',
    cardBg: 'rgba(28,12,20,0.7)',
    elevatedBg: '#1c0e16',
    textPrimary: '#f5d0e0',
    textSecondary: '#b87898',
    textDim: '#704858',
    border: 'rgba(244,114,182,0.1)',
    inputBg: '#1c0e16',
    navBg: '#12080c',
    navText: '#f5d0e0',
    shadow: 'rgba(0,0,0,0.3)',
    accent: '#f472b6'
  },
  'pure-black': {
    label: '纯黑',
    desc: '极致暗黑，省电护眼',
    icon: '⬛',
    pageBg: '#000000',
    cardBg: 'rgba(13,13,13,0.7)',
    elevatedBg: '#141414',
    textPrimary: '#e8e8f0',
    textSecondary: '#8b8b9e',
    textDim: '#555555',
    border: 'rgba(200,200,220,0.06)',
    inputBg: '#141414',
    navBg: '#0a0a0a',
    navText: '#e8e8f0',
    shadow: 'rgba(0,0,0,0.05)',
    accent: '#4f8eff'
  },
  'light': {
    label: '浅色',
    desc: '明亮清爽，日间使用',
    icon: '☀️',
    pageBg: '#f5f6fa',
    cardBg: '#ffffff',
    elevatedBg: '#ffffff',
    textPrimary: '#1a1a2e',
    textSecondary: '#666666',
    textDim: '#999999',
    border: 'rgba(0,0,0,0.08)',
    inputBg: '#f0f2f5',
    navBg: '#ffffff',
    navText: '#1a1a2e',
    shadow: 'rgba(0,0,0,0.08)',
    accent: '#4f8eff'
  }
}

// 主题顺序（用于切换）
const THEME_ORDER = [
  'deep-blue', 'aurora', 'midnight', 'dark-green',
  'warm-dark', 'ocean', 'rose', 'pure-black', 'light'
]

// 涨跌颜色（通用）
const RISE_COLOR = '#f5222d'
const FALL_COLOR = '#52c41a'
const FLAT_COLOR = '#8b8b9e'
const ACCENT_BLUE = '#4f8eff'
const ACCENT_PURPLE = '#a855f7'

/**
 * 获取当前主题标识
 *
 * 从 localStorage 读取已保存的主题，兼容旧版 dark/light 值。
 * 未设置时默认返回 'deep-blue'。
 *
 * @returns {string} 当前主题标识符（如 'deep-blue', 'aurora', 'light' 等）
 */
function getTheme() {
  const saved = wx.getStorageSync('theme')
  // 兼容旧版 dark/light 值
  if (saved === 'dark') return 'deep-blue'
  return saved || 'deep-blue'
}

/**
 * 设置主题
 *
 * 将主题标识保存到 localStorage 并同步更新 globalData。
 *
 * @param {string} theme - 主题标识符
 */
function setTheme(theme) {
  wx.setStorageSync('theme', theme)
  applyTheme(theme)
}

/**
 * 应用主题到全局数据
 *
 * 将主题标识和对应的颜色方案写入 app.globalData，
 * 使所有页面通过 globalData 读取最新主题配置。
 *
 * @param {string} theme - 主题标识符
 */
function applyTheme(theme) {
  const app = getApp()
  if (app) {
    app.globalData.theme = theme
    app.globalData.themeColors = THEMES[theme]
  }
}

/**
 * 获取当前主题的颜色方案
 *
 * 根据当前主题标识返回完整的颜色配置对象。
 *
 * @returns {Object} 主题颜色配置对象，包含 pageBg、cardBg、textPrimary 等属性
 */
function getThemeColors() {
  return THEMES[getTheme()]
}

/**
 * 判断当前是否为深色主题
 *
 * @returns {boolean} true 表示深色主题，false 表示浅色主题
 */
function isDark() {
  return getTheme() !== 'light'
}

/**
 * 获取下一个主题标识
 *
 * 按 THEME_ORDER 顺序循环切换到下一个主题。
 *
 * @returns {string} 下一个主题的标识符
 */
function getNextTheme() {
  const current = getTheme()
  const idx = THEME_ORDER.indexOf(current)
  return THEME_ORDER[(idx + 1) % THEME_ORDER.length]
}

/**
 * 获取 ECharts tooltip 样式配置
 *
 * 根据当前深色/浅色主题返回适配的 tooltip 背景色、边框色和文字样式。
 *
 * @returns {Object} ECharts tooltip 样式配置对象
 */
function chartTooltipStyle() {
  const c = getThemeColors()
  return {
    backgroundColor: isDark() ? 'rgba(20, 20, 30, 0.95)' : 'rgba(255, 255, 255, 0.95)',
    borderColor: c.border,
    textStyle: { color: c.textPrimary, fontSize: 12 }
  }
}

/**
 * 获取 ECharts 坐标轴样式配置
 *
 * 根据当前主题返回适配的坐标轴线、标签和分割线样式。
 *
 * @returns {Object} ECharts 坐标轴样式配置对象，包含 axisLine、axisLabel、splitLine
 */
function chartAxisStyle() {
  const c = getThemeColors()
  return {
    axisLine: { lineStyle: { color: c.border } },
    axisLabel: { color: c.textSecondary, fontSize: 10 },
    splitLine: { lineStyle: { color: c.border } }
  }
}

module.exports = {
  THEMES, THEME_ORDER, getTheme, setTheme, applyTheme, getThemeColors, isDark, getNextTheme,
  RISE_COLOR, FALL_COLOR, FLAT_COLOR, ACCENT_BLUE, ACCENT_PURPLE,
  chartTooltipStyle, chartAxisStyle
}
