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

export default echarts
