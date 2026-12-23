/**
 * ECharts 图表工具模块
 *
 * <p>提供通用图表配置、主题和辅助函数。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>统一的暗色主题配置</li>
 *   <li>通用图表选项生成器</li>
 *   <li>颜色方案管理</li>
 *   <li>图表工具函数</li>
 * </ul>
 */

// 涨跌颜色
export const COLORS = {
  rise: '#f5484d',
  fall: '#00c978',
  neutral: '#8b8b9e',
  blue: '#4f8eff',
  purple: '#a855f7',
  yellow: '#faad14',
  cyan: '#14b8a6',
  pink: '#ec4899'
}

// 调色板
export const PALETTE = [
  '#f5484d', '#faad14', '#00c978', '#4f8eff', '#a855f7',
  '#ec4899', '#14b8a6', '#f97316', '#06b6d4', '#8b5cf6'
]

/**
 * 读取当前主题下 ECharts 所需的配色
 * 通过 document.documentElement 的 CSS 变量实时获取，跟随深色/浅色主题自动变化。
 * @returns {Object} 图表配色对象
 */
export function chartThemeOf() {
  const cs = document.documentElement ? getComputedStyle(document.documentElement) : null
  const val = (name, fallback) => (cs && cs.getPropertyValue(name).trim()) || fallback
  const isLight = document.documentElement && document.documentElement.getAttribute('data-theme') === 'light'
  const ink = val('--ink-rgb', '255,255,255')
  return {
    // 是否浅色模式
    dark: !isLight,
    // 主文字 / 次文字 / 弱文字
    textPrimary: val('--text-primary', '#e8e8f0'),
    textSecondary: val('--text-secondary', '#8b8b9e'),
    textDim: val('--text-dim', '#4a5878'),
    // 轴 / 分隔线（基于 --ink-rgb，浅色下自动变深）
    axisLine: `rgba(${ink}, ${isLight ? '0.14' : '0.06'})`,
    gridLine: `rgba(${ink}, ${isLight ? '0.07' : '0.04'})`,
    gridDegrade: `rgba(${ink}, ${isLight ? '0.025' : '0.015'})`,
    ink08: `rgba(${ink}, ${isLight ? '0.1' : '0.08'})`,
    ink10: `rgba(${ink}, ${isLight ? '0.12' : '0.1'})`,
    ink15: `rgba(${ink}, ${isLight ? '0.16' : '0.15'})`,
    ink20: `rgba(${ink}, ${isLight ? '0.18' : '0.2'})`,
    ink30: `rgba(${ink}, ${isLight ? '0.24' : '0.3'})`,
    // 提示框
    tooltipBg: isLight ? 'rgba(255,255,255,0.97)' : 'rgba(20,20,30,0.95)',
    tooltipBorder: isLight ? `rgba(${ink}, 0.12)` : 'rgba(255,255,255,0.1)',
    tooltipColor: isLight ? '#1a2030' : '#e8e8f0'
  }
}

// 暗色主题配置（兼容既有用法；欲跟随明暗请使用 chartThemeOf()）
export const DARK_THEME = {
  // 背景色
  backgroundColor: 'transparent',

  // 文字颜色
  textStyle: {
    color: '#8b8b9e'
  },

  // 标题
  title: {
    textStyle: {
      color: '#e8e8f0'
    }
  },

  // 图例
  legend: {
    textStyle: {
      color: '#8b8b9e'
    }
  },

  // 提示框
  tooltip: {
    backgroundColor: 'rgba(20, 20, 30, 0.95)',
    borderColor: 'rgba(255, 255, 255, 0.1)',
    borderWidth: 1,
    textStyle: {
      color: '#e8e8f0',
      fontSize: 12
    },
    extraCssText: 'border-radius: 8px; padding: 12px;'
  },

  // 坐标轴
  axis: {
    axisLine: {
      lineStyle: {
        color: 'rgba(255, 255, 255, 0.06)'
      }
    },
    axisTick: {
      show: false
    },
    axisLabel: {
      color: '#8b8b9e',
      fontSize: 11
    },
    splitLine: {
      lineStyle: {
        color: 'rgba(255, 255, 255, 0.04)'
      }
    }
  }
}

/**
 * 生成折线图配置
 * @param {Object} options - 配置选项
 * @returns {Object} ECharts 配置
 */
export function createLineChart(options) {
  const {
    dates = [],
    series = [],
    showArea = true,
    showSymbol = false,
    smooth = true
  } = options
  const t = chartThemeOf()

  return {
    backgroundColor: 'transparent',
    textStyle: { color: t.textSecondary },
    title: { textStyle: { color: t.textPrimary } },
    legend: { textStyle: { color: t.textSecondary } },
    tooltip: {
      trigger: 'axis',
      backgroundColor: t.tooltipBg,
      borderColor: t.tooltipBorder,
      borderWidth: 1,
      textStyle: { color: t.tooltipColor, fontSize: 12 },
      extraCssText: 'border-radius: 8px; padding: 12px;'
    },
    grid: {
      left: 50,
      right: 20,
      top: 30,
      bottom: 30
    },
    xAxis: {
      type: 'category',
      data: dates,
      axisLine: { lineStyle: { color: t.axisLine } },
      axisTick: { show: false },
      axisLabel: { color: t.textSecondary, fontSize: 11 },
      splitLine: { show: false }
    },
    yAxis: {
      type: 'value',
      scale: true,
      axisLine: { lineStyle: { color: t.axisLine } },
      axisTick: { show: false },
      axisLabel: { color: t.textSecondary, fontSize: 11 },
      splitLine: { lineStyle: { color: t.gridLine } }
    },
    series: series.map((s, i) => ({
      name: s.name,
      type: 'line',
      data: s.data,
      smooth,
      symbol: showSymbol ? 'circle' : 'none',
      symbolSize: 4,
      lineStyle: {
        color: s.color || PALETTE[i],
        width: 2
      },
      itemStyle: {
        color: s.color || PALETTE[i]
      },
      areaStyle: showArea ? {
        color: {
          type: 'linear',
          x: 0, y: 0, x2: 0, y2: 1,
          colorStops: [
            { offset: 0, color: `${s.color || PALETTE[i]}33` },
            { offset: 1, color: `${s.color || PALETTE[i]}05` }
          ]
        }
      } : undefined
    }))
  }
}

/**
 * 生成柱状图配置
 * @param {Object} options - 配置选项
 * @returns {Object} ECharts 配置
 */
export function createBarChart(options) {
  const {
    categories = [],
    data = [],
    color = COLORS.blue,
    horizontal = false
  } = options
  const t = chartThemeOf()

  const axisConfig = {
    type: 'category',
    data: categories,
    axisLine: { lineStyle: { color: t.axisLine } },
    axisTick: { show: false },
    axisLabel: { color: t.textSecondary, fontSize: 11 },
    splitLine: { show: false }
  }

  return {
    backgroundColor: 'transparent',
    textStyle: { color: t.textSecondary },
    title: { textStyle: { color: t.textPrimary } },
    legend: { textStyle: { color: t.textSecondary } },
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      backgroundColor: t.tooltipBg,
      borderColor: t.tooltipBorder,
      borderWidth: 1,
      textStyle: { color: t.tooltipColor, fontSize: 12 },
      extraCssText: 'border-radius: 8px; padding: 12px;'
    },
    grid: {
      left: 50,
      right: 20,
      top: 20,
      bottom: 30
    },
    xAxis: horizontal ? { type: 'value', axisLine: { lineStyle: { color: t.axisLine } }, axisTick: { show: false }, axisLabel: { color: t.textSecondary, fontSize: 11 }, splitLine: { show: false } } : axisConfig,
    yAxis: horizontal ? axisConfig : { type: 'value', axisLine: { lineStyle: { color: t.axisLine } }, axisTick: { show: false }, axisLabel: { color: t.textSecondary, fontSize: 11 }, splitLine: { lineStyle: { color: t.gridLine } } },
    series: [{
      type: 'bar',
      data,
      barWidth: '60%',
      itemStyle: {
        color: {
          type: 'linear',
          x: 0, y: 0, x2: horizontal ? 1 : 0, y2: horizontal ? 0 : 1,
          colorStops: [
            { offset: 0, color },
            { offset: 1, color: `${color}80` }
          ]
        },
        borderRadius: horizontal ? [0, 4, 4, 0] : [4, 4, 0, 0]
      }
    }]
  }
}

/**
 * 生成饼图配置
 * @param {Object} options - 配置选项
 * @returns {Object} ECharts 配置
 */
export function createPieChart(options) {
  const {
    data = [],
    radius = ['40%', '70%'],
    center = ['50%', '50%'],
    showLabel = false
  } = options
  const t = chartThemeOf()

  return {
    backgroundColor: 'transparent',
    textStyle: { color: t.textSecondary },
    title: { textStyle: { color: t.textPrimary } },
    legend: { textStyle: { color: t.textSecondary } },
    tooltip: {
      trigger: 'item',
      formatter: '{b}: {d}%',
      backgroundColor: t.tooltipBg,
      borderColor: t.tooltipBorder,
      borderWidth: 1,
      textStyle: { color: t.tooltipColor, fontSize: 12 },
      extraCssText: 'border-radius: 8px; padding: 12px;'
    },
    series: [{
      type: 'pie',
      radius,
      center,
      data: data.map((d, i) => ({
        ...d,
        itemStyle: { color: d.color || PALETTE[i % PALETTE.length] }
      })),
      label: {
        show: showLabel,
        color: t.textSecondary,
        fontSize: 11
      },
      emphasis: {
        label: {
          show: true,
          fontSize: 14,
          fontWeight: 'bold',
          color: t.textPrimary
        },
        itemStyle: {
          shadowBlur: 10,
          shadowColor: 'rgba(0, 0, 0, 0.5)'
        }
      }
    }]
  }
}

/**
 * 生成雷达图配置
 * @param {Object} options - 配置选项
 * @returns {Object} ECharts 配置
 */
export function createRadarChart(options) {
  const {
    indicators = [],
    data = [],
    colors = PALETTE
  } = options
  const t = chartThemeOf()

  return {
    backgroundColor: 'transparent',
    textStyle: { color: t.textSecondary },
    title: { textStyle: { color: t.textPrimary } },
    legend: { textStyle: { color: t.textSecondary } },
    tooltip: {
      trigger: 'item',
      backgroundColor: t.tooltipBg,
      borderColor: t.tooltipBorder,
      borderWidth: 1,
      textStyle: { color: t.tooltipColor, fontSize: 12 },
      extraCssText: 'border-radius: 8px; padding: 12px;'
    },
    radar: {
      indicator: indicators,
      shape: 'polygon',
      radius: '60%',
      center: ['50%', '55%'],
      axisName: {
        color: t.textSecondary,
        fontSize: 11
      },
      splitLine: {
        lineStyle: {
          color: t.gridLine,
          type: 'dashed'
        }
      },
      splitArea: {
        areaStyle: {
          color: [t.gridDegrade, 'rgba(0,0,0,0)']
        }
      },
      axisLine: {
        lineStyle: { color: t.axisLine }
      }
    },
    series: [{
      type: 'radar',
      data: data.map((d, i) => ({
        name: d.name,
        value: d.value,
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: { color: colors[i], width: 2 },
        itemStyle: { color: colors[i] },
        areaStyle: { color: `${colors[i]}20` }
      }))
    }]
  }
}

/**
 * 格式化数值显示
 * @param {number} value - 数值
 * @param {number} decimals - 小数位数
 * @returns {string} 格式化后的字符串
 */
export function formatValue(value, decimals = 2) {
  if (value == null || isNaN(value)) return '-'
  const num = Number(value)
  if (Math.abs(num) >= 100000000) {
    return (num / 100000000).toFixed(decimals) + '亿'
  }
  if (Math.abs(num) >= 10000) {
    return (num / 10000).toFixed(decimals) + '万'
  }
  return num.toFixed(decimals)
}

/**
 * 格式化百分比
 * @param {number} value - 数值
 * @param {number} decimals - 小数位数
 * @returns {string} 格式化后的字符串
 */
export function formatPercent(value, decimals = 2) {
  if (value == null || isNaN(value)) return '-'
  const num = Number(value)
  return (num >= 0 ? '+' : '') + num.toFixed(decimals) + '%'
}

/**
 * 获取涨跌颜色
 * @param {number} value - 数值
 * @returns {string} 颜色值
 */
export function getChangeColor(value) {
  if (value == null || isNaN(value)) return COLORS.neutral
  return Number(value) >= 0 ? COLORS.rise : COLORS.fall
}

/**
 * 创建渐变色
 * @param {string} color - 基础颜色
 * @param {string} direction - 方向 'vertical' | 'horizontal'
 * @returns {Object} 渐变配置
 */
export function createGradient(color, direction = 'vertical') {
  return {
    type: 'linear',
    x: 0,
    y: 0,
    x2: direction === 'horizontal' ? 1 : 0,
    y2: direction === 'vertical' ? 1 : 0,
    colorStops: [
      { offset: 0, color: `${color}33` },
      { offset: 1, color: `${color}05` }
    ]
  }
}

export default {
  COLORS,
  PALETTE,
  DARK_THEME,
  chartThemeOf,
  createLineChart,
  createBarChart,
  createPieChart,
  createRadarChart,
  formatValue,
  formatPercent,
  getChangeColor,
  createGradient
}