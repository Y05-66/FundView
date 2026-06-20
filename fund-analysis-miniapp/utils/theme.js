/**
 * 主题管理工具
 * 支持 dark（黑色）和 light（白色）两种主题
 */

const THEMES = {
  dark: {
    label: '深色模式',
    icon: '🌙',
    pageBg: '#000000',
    cardBg: 'rgba(13, 13, 13, 0.7)',
    elevatedBg: '#141414',
    textPrimary: '#e8e8f0',
    textSecondary: '#8b8b9e',
    textDim: '#555555',
    border: 'rgba(200, 200, 220, 0.06)',
    inputBg: '#141414',
    navBg: '#0a0a0a',
    navText: 'white',
    shadow: 'rgba(0, 0, 0, 0.05)'
  },
  light: {
    label: '浅色模式',
    icon: '☀️',
    pageBg: '#f5f6fa',
    cardBg: '#ffffff',
    elevatedBg: '#ffffff',
    textPrimary: '#1a1a2e',
    textSecondary: '#666666',
    textDim: '#999999',
    border: 'rgba(0, 0, 0, 0.08)',
    inputBg: '#f0f2f5',
    navBg: '#ffffff',
    navText: 'black',
    shadow: 'rgba(0, 0, 0, 0.08)'
  }
}

// 涨跌颜色（两个主题通用）
const RISE_COLOR = '#f5222d'
const FALL_COLOR = '#52c41a'
const FLAT_COLOR = '#8b8b9e'
const ACCENT_BLUE = '#4f8eff'
const ACCENT_PURPLE = '#a855f7'

function getTheme() {
  return wx.getStorageSync('theme') || 'dark'
}

function setTheme(theme) {
  wx.setStorageSync('theme', theme)
  applyTheme(theme)
}

function applyTheme(theme) {
  const app = getApp()
  if (app) {
    app.globalData.theme = theme
    app.globalData.themeColors = THEMES[theme]
  }
}

function getThemeColors() {
  return THEMES[getTheme()]
}

function isDark() {
  return getTheme() === 'dark'
}

// ECharts 样式（根据主题动态返回）
function chartTooltipStyle() {
  const c = getThemeColors()
  return {
    backgroundColor: isDark() ? 'rgba(20, 20, 30, 0.95)' : 'rgba(255, 255, 255, 0.95)',
    borderColor: c.border,
    textStyle: { color: c.textPrimary, fontSize: 12 }
  }
}

function chartAxisStyle() {
  const c = getThemeColors()
  return {
    axisLine: { lineStyle: { color: c.border } },
    axisLabel: { color: c.textSecondary, fontSize: 10 },
    splitLine: { lineStyle: { color: c.border } }
  }
}

module.exports = {
  THEMES, getTheme, setTheme, applyTheme, getThemeColors, isDark,
  RISE_COLOR, FALL_COLOR, FLAT_COLOR, ACCENT_BLUE, ACCENT_PURPLE,
  chartTooltipStyle, chartAxisStyle
}
