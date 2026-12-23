/**
 * ECharts 按需导入模块
 *
 * 只注册项目实际使用的图表类型和组件，避免全量导入 (~1MB → ~300KB)。
 * 所有 Vue 组件统一从此模块导入 echarts。
 */
import * as echarts from 'echarts/core'

// 图表类型
import { LineChart, BarChart, PieChart, RadarChart, GaugeChart, ScatterChart, HeatmapChart, TreemapChart } from 'echarts/charts'

// 组件
import {
  TooltipComponent,
  LegendComponent,
  GridComponent,
  TitleComponent,
  DataZoomComponent,
  VisualMapComponent,
  ToolboxComponent,
  MarkLineComponent,
  MarkPointComponent
} from 'echarts/components'

// 渲染器
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  LineChart, BarChart, PieChart, RadarChart, GaugeChart, ScatterChart, HeatmapChart, TreemapChart,
  TooltipComponent, LegendComponent, GridComponent, TitleComponent, DataZoomComponent,
  VisualMapComponent, ToolboxComponent, MarkLineComponent, MarkPointComponent,
  CanvasRenderer
])

import { chartThemeOf } from './charts'

/**
 * 主题感知的 ECharts 包装器
 *
 * 所有视图统一从本模块导入 echarts，因此在此兜底处理历史页面上
 * 传给 setOption 的硬编码深色字符串（#e8e8f0 / rgba(255,255,255,...) 等）。
 * 渲染时按当前主题（深色/浅色）实时映射，保证浅色模式下图表可读。
 */

// 硬编码深色值 -> chartThemeOf() 的键
const HARDCODED_COLOR_MAP = {
  '#e8e8f0': 'textPrimary',
  '#d0d8f8': 'textPrimary',
  '#8b8b9e': 'textSecondary',
  '#7888b8': 'textSecondary',
  '#4a5878': 'textDim',
  'rgba(255,255,255,0.06)': 'axisLine',
  'rgba(255, 255, 255, 0.06)': 'axisLine',
  'rgba(255,255,255,0.04)': 'gridLine',
  'rgba(255, 255, 255, 0.04)': 'gridLine',
  'rgba(255,255,255,0.01)': 'gridDegrade',
  'rgba(255, 255, 255, 0.01)': 'gridDegrade',
  'rgba(255,255,255,0.02)': 'gridDegrade',
  'rgba(255, 255, 255, 0.02)': 'gridDegrade',
  'rgba(255,255,255,0.08)': 'ink08',
  'rgba(255, 255, 255, 0.08)': 'ink08',
  'rgba(255,255,255,0.1)': 'ink10',
  'rgba(255, 255, 255, 0.1)': 'ink10',
  'rgba(255,255,255,0.15)': 'ink15',
  'rgba(255,255,255,0.2)': 'ink20',
  'rgba(255, 255, 255, 0.2)': 'ink20',
  'rgba(255,255,255,0.3)': 'ink30',
  'rgba(255, 255, 255, 0.3)': 'ink30',
  'rgba(20,20,30,0.95)': 'tooltipBg',
  'rgba(20, 20, 30, 0.95)': 'tooltipBg'
}

/**
 * 递归转换 option 中的硬编码色值，未命中时原样返回（浅拷贝剪枝，避免无谓开销）
 * 不进入函数类型（formatter 内联 HTML 由页面自身处理）。
 */
function toThemeAware(value, t) {
  if (typeof value === 'string') {
    const key = HARDCODED_COLOR_MAP[value]
    return key ? t[key] : value
  }
  if (Array.isArray(value)) {
    let changed = false
    const out = new Array(value.length)
    for (let i = 0; i < value.length; i++) {
      const nv = toThemeAware(value[i], t)
      out[i] = nv
      if (nv !== value[i]) changed = true
    }
    return changed ? out : value
  }
  if (value && typeof value === 'object') {
    let changed = false
    const out = {}
    for (const k in value) {
      const nv = toThemeAware(value[k], t)
      out[k] = nv
      if (nv !== value[k]) changed = true
    }
    return changed ? out : value
  }
  return value
}

// 存活实例集合，用于主题切换时重绘
const liveInstances = new Set()

// 注意：`import * as echarts` 得到的是只读的模块命名空间对象，直接给 echarts.init 赋值
// 会抛出 "Cannot assign to property 'init' of [object Module]"。
// 因此这里创建一个普通对象包装器，逐一拷贝 echarts 的全部导出后覆写 init，
// 后续视图均以 default 导入本模块（import echarts from '@/utils/echarts'），不受影响。
const echartsWrapper = Object.assign({}, echarts)

const originalInit = echarts.init
echartsWrapper.init = function (dom, theme, opts) {
  const instance = originalInit.call(echarts, dom, theme, opts)
  const originalSetOption = instance.setOption
  const originalDispose = instance.dispose

  instance.setOption = function (option, notMerge, lazyUpdate) {
    instance.__lastOption = option
    return originalSetOption.call(instance, toThemeAware(option, chartThemeOf()), notMerge, lazyUpdate)
  }
  instance.dispose = function () {
    liveInstances.delete(instance)
    return originalDispose.call(instance)
  }
  liveInstances.add(instance)
  return instance
}

// 主题切换后重绘所有存活图表
if (typeof window !== 'undefined') {
  window.addEventListener('themechange', () => {
    liveInstances.forEach(instance => {
      try {
        if (instance.getDom && instance.getDom().isConnected && instance.__lastOption) {
          instance.setOption(instance.__lastOption, false, true)
        }
      } catch (e) {
        /* 实例已销毁则忽略 */
      }
    })
  })
}

export default echartsWrapper