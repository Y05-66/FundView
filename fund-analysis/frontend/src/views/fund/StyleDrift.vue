<!--
  StyleDrift - 基金风格漂移检测页面

  主要功能：
  - 晨星风格箱（3x3 网格：大盘/中盘/小盘 x 价值/混合/成长）
  - 漂移指数仪表盘（ECharts gauge，0-1 区间，绿/黄/红三色指示）
  - 漂移趋势折线图（按时间正序展示漂移指数变化，含稳定/显著阈值线）
  - 漂移历史记录表格（日期、漂移指数、风格变化、漂移方向、说明）
  - 分析结论（根据漂移程度给出文字分析和投资建议）
  - 手动触发风格漂移检测

  路由：/funds/:code/style-drift
-->
<template>
  <div class="page-container style-drift-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <el-button link @click="router.back()">
            <el-icon><ArrowLeft /></el-icon> 返回
          </el-button>
          <h3>{{ fundInfo?.fundName || '' }} - 风格漂移分析</h3>
        </div>
        <el-button type="primary" size="small" @click="runDetection" :loading="detecting">
          <el-icon><Refresh /></el-icon> 检测漂移
        </el-button>
      </div>

      <div v-loading="loading" class="drift-content">
        <!-- Style Box + Gauge -->
        <div class="top-row">
          <!-- Style Box (3x3 Morningstar) -->
          <div class="card dark-card style-box-card">
            <div class="card-header">
              <h3>风格箱</h3>
              <span class="style-label" v-if="currentStyle">{{ currentStyle }}</span>
            </div>
            <div class="style-box">
              <div class="style-box-header">
                <span></span>
                <span>价值</span>
                <span>混合</span>
                <span>成长</span>
              </div>
              <div class="style-box-grid">
                <div class="style-row-label">大盘</div>
                <div v-for="(cell, idx) in styleCells.slice(0, 3)" :key="'lg-' + idx"
                     :class="['style-cell', cell.active ? 'active' : '', cell.type]"
                     :style="{ background: cell.bg }">
                  <span v-if="cell.active" class="active-dot"></span>
                </div>
                <div class="style-row-label">中盘</div>
                <div v-for="(cell, idx) in styleCells.slice(3, 6)" :key="'md-' + idx"
                     :class="['style-cell', cell.active ? 'active' : '', cell.type]"
                     :style="{ background: cell.bg }">
                  <span v-if="cell.active" class="active-dot"></span>
                </div>
                <div class="style-row-label">小盘</div>
                <div v-for="(cell, idx) in styleCells.slice(6, 9)" :key="'sm-' + idx"
                     :class="['style-cell', cell.active ? 'active' : '', cell.type]"
                     :style="{ background: cell.bg }">
                  <span v-if="cell.active" class="active-dot"></span>
                </div>
              </div>
            </div>
          </div>

          <!-- Drift Gauge -->
          <div class="card dark-card gauge-card">
            <div class="card-header">
              <h3>漂移指数</h3>
            </div>
            <div ref="gaugeChartRef" class="gauge-chart"></div>
            <div class="gauge-legend">
              <span class="legend-item"><span class="dot green"></span> 稳定 (&lt;0.3)</span>
              <span class="legend-item"><span class="dot yellow"></span> 轻度 (0.3-0.6)</span>
              <span class="legend-item"><span class="dot red"></span> 显著 (&gt;0.6)</span>
            </div>
          </div>
        </div>

        <!-- Drift Trend Chart -->
        <div class="card dark-card chart-card">
          <div class="card-header">
            <h3>漂移趋势</h3>
          </div>
          <div ref="trendChartRef" class="chart-container"></div>
          <el-empty v-if="!loading && driftHistory.length === 0" description="暂无漂移历史数据" />
        </div>

        <!-- Drift History Table -->
        <div class="card dark-card">
          <div class="card-header">
            <h3>漂移历史记录</h3>
          </div>
          <el-table :data="driftHistory" stripe style="width: 100%" class="drift-table" max-height="400">
            <el-table-column label="日期" width="120" align="center">
              <template #default="{ row }">
                <span class="date-cell">{{ row.detectDate }}</span>
              </template>
            </el-table-column>
            <el-table-column label="漂移指数" width="120" align="center">
              <template #default="{ row }">
                <span :class="['drift-value', getDriftLevelClass(row.driftIndex)]">
                  {{ Number(row.driftIndex).toFixed(4) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="漂移前风格" width="120" align="center">
              <template #default="{ row }">
                <span class="style-text">{{ row.styleBefore || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="漂移后风格" width="120" align="center">
              <template #default="{ row }">
                <span class="style-text">{{ row.styleAfter || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="漂移方向" width="120" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="getDirectionTagType(row.driftDirection)">
                  {{ row.driftDirection || '-' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="说明" min-width="200">
              <template #default="{ row }">
                <span class="desc-text">{{ row.description || '-' }}</span>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!loading && driftHistory.length === 0" description="暂无漂移历史数据" />
        </div>

        <!-- Analysis Text -->
        <div class="card dark-card" v-if="latestDrift">
          <div class="card-header">
            <h3>分析结论</h3>
          </div>
          <div class="analysis-content">
            <div class="analysis-item">
              <span class="analysis-label">当前风格</span>
              <span class="analysis-value">{{ latestDrift.styleAfter || latestDrift.styleBefore || '-' }}</span>
            </div>
            <div class="analysis-item">
              <span class="analysis-label">漂移程度</span>
              <span :class="['analysis-value', getDriftLevelClass(latestDrift.driftIndex)]">
                {{ getDriftLevelText(latestDrift.driftIndex) }}
              </span>
            </div>
            <div class="analysis-item">
              <span class="analysis-label">最近漂移方向</span>
              <span class="analysis-value">{{ latestDrift.driftDirection || '无' }}</span>
            </div>
            <div class="analysis-summary">
              <p v-if="latestDrift.driftIndex < 0.3">
                该基金风格较为稳定，持仓风格未发生显著变化，投资策略执行一致性较好。
              </p>
              <p v-else-if="latestDrift.driftIndex < 0.6">
                该基金存在一定风格漂移，可能受市场环境变化影响，建议关注后续持仓变动。
              </p>
              <p v-else>
                该基金风格漂移较为显著，投资策略可能发生较大调整，建议重新评估是否符合自身投资偏好。
              </p>
            </div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getStyleDriftHistory, detectStyleDrift, getFundDetail } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ElMessage } from 'element-plus'
import { ArrowLeft, Refresh } from '@element-plus/icons-vue'

/**
 * 风格漂移分析页面
 * 展示基金的风格箱、漂移指数仪表盘、漂移趋势图及历史记录，支持手动触发风格漂移检测
 */
const route = useRoute()
const router = useRouter()
const code = route.params.code

const loading = ref(false)
const detecting = ref(false)
const fundInfo = ref(null)
const driftHistory = ref([])

// Gauge chart
const gaugeChartRef = ref(null)
let gaugeChart = null

// Trend chart
const trendChartRef = ref(null)
let trendChart = null

// Current style from latest drift record
const currentStyle = computed(() => {
  if (driftHistory.value.length === 0) return null
  const latest = driftHistory.value[0]
  return latest.styleAfter || latest.styleBefore || null
})

const latestDrift = computed(() => {
  return driftHistory.value.length > 0 ? driftHistory.value[0] : null
})

// Style box cell definitions (3x3 grid: Large/Mid/Small x Value/Blend/Growth)
const styleCells = computed(() => {
  const current = currentStyle.value
  const cells = []
  const capLabels = ['大盘', '中盘', '小盘']
  const typeLabels = ['价值', '混合', '成长']
  const types = ['value', 'blend', 'growth']

  // Color mapping: green for value, yellow for blend, red for growth; intensity by cap size
  const colorMap = {
    value: ['rgba(0,201,120,0.25)', 'rgba(0,201,120,0.18)', 'rgba(0,201,120,0.10)'],
    blend: ['rgba(250, 173, 20, 0.25)', 'rgba(250, 173, 20, 0.18)', 'rgba(250, 173, 20, 0.10)'],
    growth: ['rgba(245,72,77,0.25)', 'rgba(245,72,77,0.18)', 'rgba(245,72,77,0.10)']
  }

  for (let cap = 0; cap < 3; cap++) {
    for (let type = 0; type < 3; type++) {
      const label = capLabels[cap] + typeLabels[type]
      const isActive = current && current.includes(capLabels[cap]) && current.includes(typeLabels[type])
      cells.push({
        label,
        type: types[type],
        bg: colorMap[types[type]][cap],
        active: isActive
      })
    }
  }
  return cells
})

/**
 * 根据漂移指数值返回对应的样式类名
 * @param {number} val - 漂移指数值
 * @returns {string} 样式类名（green/yellow/red）
 */
function getDriftLevelClass(val) {
  if (val == null) return ''
  const v = Number(val)
  if (v < 0.3) return 'level-green'
  if (v < 0.6) return 'level-yellow'
  return 'level-red'
}

/**
 * 根据漂移指数值返回对应的中文描述文本
 * @param {number} val - 漂移指数值
 * @returns {string} 漂移程度描述
 */
function getDriftLevelText(val) {
  if (val == null) return '-'
  const v = Number(val)
  if (v < 0.3) return '稳定'
  if (v < 0.6) return '轻度漂移'
  return '显著漂移'
}

/**
 * 根据漂移方向返回 Element Plus 标签的类型
 * @param {string} direction - 漂移方向描述
 * @returns {string} Element Plus 标签类型
 */
function getDirectionTagType(direction) {
  if (!direction) return 'info'
  if (direction.includes('价值')) return 'success'
  if (direction.includes('成长')) return 'danger'
  if (direction.includes('大盘')) return ''
  if (direction.includes('小盘')) return 'warning'
  return 'info'
}

/**
 * 获取风格漂移历史数据和基金详情，渲染仪表盘和趋势图
 */
async function fetchData() {
  loading.value = true
  try {
    const [driftRes, detailRes] = await Promise.all([
      getStyleDriftHistory(code, 50),
      getFundDetail(code)
    ])
    driftHistory.value = driftRes || []
    fundInfo.value = detailRes
    await nextTick()
    renderGauge()
    renderTrend()
  } catch (e) {
    console.error(e)
  } finally {
    loading.value = false
  }
}

/**
 * 手动触发风格漂移检测，完成后刷新数据和图表
 */
async function runDetection() {
  detecting.value = true
  try {
    await detectStyleDrift(code)
    ElMessage.success('风格漂移检测完成')
    // Refresh data
    const driftRes = await getStyleDriftHistory(code, 50)
    driftHistory.value = driftRes || []
    await nextTick()
    renderGauge()
    renderTrend()
  } catch (e) {
    ElMessage.error('检测失败')
    console.error(e)
  } finally {
    detecting.value = false
  }
}

/**
 * 渲染漂移指数仪表盘图表（ECharts gauge）
 */
function renderGauge() {
  if (!gaugeChartRef.value) return
  if (gaugeChart) gaugeChart.dispose()
  gaugeChart = echarts.init(gaugeChartRef.value)

  const driftVal = latestDrift.value ? Number(latestDrift.value.driftIndex) : 0

  gaugeChart.setOption({
    series: [{
      type: 'gauge',
      startAngle: 210,
      endAngle: -30,
      min: 0,
      max: 1,
      splitNumber: 10,
      radius: '90%',
      axisLine: {
        lineStyle: {
          width: 20,
          color: [
            [0.3, '#00c978'],
            [0.6, '#faad14'],
            [1, '#f5484d']
          ]
        }
      },
      pointer: {
        icon: 'path://M12.8,0.7l12,40.1H0.7L12.8,0.7z',
        length: '60%',
        width: 8,
        offsetCenter: [0, '-20%'],
        itemStyle: {
          color: '#e8e8f0'
        }
      },
      axisTick: {
        distance: -20,
        length: 6,
        lineStyle: {
          color: 'rgba(255,255,255,0.2)',
          width: 1
        }
      },
      splitLine: {
        distance: -24,
        length: 12,
        lineStyle: {
          color: 'rgba(255,255,255,0.3)',
          width: 2
        }
      },
      axisLabel: {
        color: '#8b8b9e',
        fontSize: 11,
        distance: 28,
        formatter: function (value) {
          if (value === 0) return '0'
          if (value === 0.3) return '0.3'
          if (value === 0.6) return '0.6'
          if (value === 1) return '1'
          return ''
        }
      },
      detail: {
        valueAnimation: true,
        formatter: function (value) {
          return value.toFixed(4)
        },
        color: '#e8e8f0',
        fontSize: 28,
        fontWeight: 'bold',
        fontFamily: "'JetBrains Mono', 'SF Mono', monospace",
        offsetCenter: [0, '30%']
      },
      title: {
        offsetCenter: [0, '55%'],
        fontSize: 13,
        color: '#8b8b9e'
      },
      data: [{
        value: driftVal,
        name: '漂移指数'
      }]
    }]
  })
}

/**
 * 渲染漂移趋势折线图，按时间正序展示漂移指数变化
 */
function renderTrend() {
  if (!trendChartRef.value || driftHistory.value.length === 0) return
  if (trendChart) trendChart.dispose()
  trendChart = echarts.init(trendChartRef.value)

  // Reverse to show chronological order
  const sorted = [...driftHistory.value].reverse()
  const dates = sorted.map(d => d.detectDate)
  const values = sorted.map(d => Number(d.driftIndex))

  trendChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.1)',
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      borderWidth: 1,
      borderRadius: 4,
      padding: [8, 12],
      formatter: function (params) {
        const p = params[0]
        return p.axisValue + '<br/>漂移指数: ' + Number(p.value).toFixed(4)
      }
    },
    grid: { left: 50, right: 20, top: 20, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 1,
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    visualMap: {
      show: false,
      pieces: [
        { lte: 0.3, color: '#00c978' },
        { gt: 0.3, lte: 0.6, color: '#faad14' },
        { gt: 0.6, color: '#f5484d' }
      ]
    },
    series: [{
      type: 'line',
      data: values,
      smooth: true,
      symbol: 'circle',
      symbolSize: 6,
      lineStyle: { width: 2 },
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(79, 142, 255, 0.2)' },
          { offset: 1, color: 'rgba(79, 142, 255, 0.01)' }
        ])
      },
      markLine: {
        silent: true,
        lineStyle: { type: 'dashed' },
        data: [
          { yAxis: 0.3, lineStyle: { color: '#00c978' }, label: { formatter: '稳定', color: '#00c978', fontSize: 10 } },
          { yAxis: 0.6, lineStyle: { color: '#f5484d' }, label: { formatter: '显著', color: '#f5484d', fontSize: 10 } }
        ]
      }
    }]
  })
}

/**
 * 窗口大小变化时重新调整图表尺寸
 */
function handleResize() {
  gaugeChart?.resize()
  trendChart?.resize()
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (gaugeChart) {
    gaugeChart.dispose()
    gaugeChart = null
  }
  if (trendChart) {
    trendChart.dispose()
    trendChart = null
  }
})
</script>

<style scoped>
.style-drift-page {
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.card-header h3 {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.header-left h3 {
  font-size: 16px;
}

.drift-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* Top row: Style Box + Gauge */
.top-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.style-box-card,
.gauge-card {
  padding: 20px;
}

/* Style Box */
.style-label {
  font-size: 13px;
  color: #4f8eff;
  font-weight: 600;
  padding: 2px 8px;
  background: rgba(79, 142, 255, 0.1);
  border-radius: 4px;
}

.style-box {
  max-width: 320px;
  margin: 0 auto;
}

.style-box-header {
  display: grid;
  grid-template-columns: 60px repeat(3, 1fr);
  gap: 4px;
  margin-bottom: 4px;
}

.style-box-header span {
  text-align: center;
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
  padding: 4px 0;
}

.style-box-grid {
  display: grid;
  grid-template-columns: 60px repeat(3, 1fr);
  gap: 4px;
}

.style-row-label {
  display: flex;
  align-items: center;
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
  padding-right: 8px;
}

.style-cell {
  height: 64px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  border: 1px solid transparent;
}

.style-cell.active {
  border-color: #4f8eff;
  box-shadow: 0 0 12px rgba(79, 142, 255, 0.3);
  transform: scale(1.02);
}

.active-dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #4f8eff;
  box-shadow: 0 0 8px rgba(79, 142, 255, 0.6);
}

/* Gauge */
.gauge-chart {
  height: 260px;
}

.gauge-legend {
  display: flex;
  justify-content: center;
  gap: 20px;
  margin-top: 8px;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.dot.green { background: var(--down-color, #00c978); }
.dot.yellow { background: #faad14; }
.dot.red { background: var(--up-color, #f5484d); }

/* Trend Chart */
.chart-card {
  padding: 16px;
}

.chart-container {
  height: 300px;
}

/* Table */
.drift-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.drift-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.drift-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 6px 0;
}

.date-cell {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.drift-value {
  font-size: 13px;
  font-weight: 600;
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.level-green { color: var(--down-color, #00c978); }
.level-yellow { color: #faad14; }
.level-red { color: var(--up-color, #f5484d); }

.style-text {
  font-size: 12px;
  color: var(--text-primary);
}

.desc-text {
  font-size: 12px;
  color: var(--text-secondary);
}

/* Analysis */
.analysis-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.analysis-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
  border: 1px solid rgba(255, 255, 255, 0.04);
}

.analysis-label {
  font-size: 13px;
  color: var(--text-secondary);
}

.analysis-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.analysis-summary {
  padding: 16px;
  background: rgba(79, 142, 255, 0.04);
  border-radius: 8px;
  border: 1px solid rgba(79, 142, 255, 0.1);
}

.analysis-summary p {
  margin: 0;
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.6;
}

@media (max-width: 768px) {
  .top-row {
    grid-template-columns: 1fr;
  }
}
</style>