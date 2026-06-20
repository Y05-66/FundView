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
  rise: '#f5222d',
  fall: '#52c41a',
  neutral: '#8b8b9e',
  blue: '#4f8eff',
  purple: '#a855f7',
  yellow: '#faad14',
  cyan: '#14b8a6',
  pink: '#ec4899'
}

// 调色板
export const PALETTE = [
  '#f5222d', '#faad14', '#52c41a', '#4f8eff', '#a855f7',
  '#ec4899', '#14b8a6', '#f97316', '#06b6d4', '#8b5cf6'
]

// 暗色主题配置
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

  return {
    ...DARK_THEME,
    tooltip: {
      ...DARK_THEME.tooltip,
      trigger: 'axis'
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
      ...DARK_THEME.axis
    },
    yAxis: {
      type: 'value',
      scale: true,
      ...DARK_THEME.axis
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

  const axisConfig = {
    ...DARK_THEME.axis,
    type: 'category',
    data: categories
  }

  return {
    ...DARK_THEME,
    tooltip: {
      ...DARK_THEME.tooltip,
      trigger: 'axis',
      axisPointer: { type: 'shadow' }
    },
    grid: {
      left: 50,
      right: 20,
      top: 20,
      bottom: 30
    },
    xAxis: horizontal ? { type: 'value', ...DARK_THEME.axis } : axisConfig,
    yAxis: horizontal ? axisConfig : { type: 'value', ...DARK_THEME.axis },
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

  return {
    ...DARK_THEME,
    tooltip: {
      ...DARK_THEME.tooltip,
      trigger: 'item',
      formatter: '{b}: {d}%'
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
        color: '#8b8b9e',
        fontSize: 11
      },
      emphasis: {
        label: {
          show: true,
          fontSize: 14,
          fontWeight: 'bold',
          color: '#e8e8f0'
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

  return {
    ...DARK_THEME,
    tooltip: {
      ...DARK_THEME.tooltip,
      trigger: 'item'
    },
    radar: {
      indicator: indicators,
      shape: 'polygon',
      radius: '60%',
      center: ['50%', '55%'],
      axisName: {
        color: '#8b8b9e',
        fontSize: 11
      },
      splitLine: {
        lineStyle: {
          color: 'rgba(255, 255, 255, 0.04)',
          type: 'dashed'
        }
      },
      splitArea: {
        areaStyle: {
          color: ['rgba(255, 255, 255, 0.01)', 'rgba(255, 255, 255, 0.02)']
        }
      },
      axisLine: {
        lineStyle: { color: 'rgba(255, 255, 255, 0.06)' }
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
  createLineChart,
  createBarChart,
  createPieChart,
  createRadarChart,
  formatValue,
  formatPercent,
  getChangeColor,
  createGradient
}
