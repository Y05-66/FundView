<!--
  Attribution - 基金业绩归因分析页面

  主要功能：
  - 资产配置归因（大类资产配置对收益的贡献）
  - 行业配置归因（各行业板块对收益的贡献度）
  - 个股选择归因（个股选择带来的超额收益）
  - 交互效应分析（配置与选择的交叉影响）
  - 归因结果可视化（堆叠柱状图、饼图等）

  路由：/funds/:code/attribution
-->
<template>
  <div class="page-container attribution-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <el-button link @click="router.back()">
            <el-icon><ArrowLeft /></el-icon> 返回
          </el-button>
          <h3>{{ fundInfo?.fundName || '' }} - 业绩归因分析</h3>
        </div>
        <div class="header-controls">
          <el-radio-group v-model="period" @change="fetchData" size="small">
            <el-radio-button label="1y">近1年</el-radio-button>
            <el-radio-button label="3y">近3年</el-radio-button>
            <el-radio-button label="5y">近5年</el-radio-button>
          </el-radio-group>
        </div>
      </div>

      <div v-loading="loading" class="attribution-content">
        <!-- Excess Return Summary -->
        <div class="card dark-card excess-return-card" v-if="attributionData">
          <div class="excess-return-row">
            <div class="excess-item">
              <span class="excess-label">总超额收益</span>
              <span class="excess-value" :class="Number(attributionData.totalExcessReturn) >= 0 ? 'text-rise' : 'text-fall'">
                {{ formatPercent(attributionData.totalExcessReturn) }}
              </span>
            </div>
            <div class="excess-divider"></div>
            <div class="excess-item">
              <span class="excess-label">基准收益</span>
              <span class="excess-value text-secondary">{{ formatPercent(attributionData.benchmarkReturn) }}</span>
            </div>
            <div class="excess-divider"></div>
            <div class="excess-item">
              <span class="excess-label">基金收益</span>
              <span class="excess-value" :class="Number(attributionData.fundReturn) >= 0 ? 'text-rise' : 'text-fall'">
                {{ formatPercent(attributionData.fundReturn) }}
              </span>
            </div>
          </div>
        </div>

        <!-- Three-Factor Decomposition -->
        <div class="factors-section" v-if="attributionData">
          <div class="card dark-card factor-card">
            <div class="factor-icon factor-allocation">
              <el-icon :size="20"><PieChart /></el-icon>
            </div>
            <div class="factor-info">
              <span class="factor-name">资产配置效应</span>
              <span class="factor-value" :class="Number(attributionData.allocationEffect) >= 0 ? 'text-rise' : 'text-fall'">
                {{ formatPercent(attributionData.allocationEffect) }}
              </span>
              <span class="factor-desc">不同行业权重偏离带来的超额收益</span>
            </div>
          </div>
          <div class="card dark-card factor-card">
            <div class="factor-icon factor-selection">
              <el-icon :size="20"><TrendCharts /></el-icon>
            </div>
            <div class="factor-info">
              <span class="factor-name">选股效应</span>
              <span class="factor-value" :class="Number(attributionData.selectionEffect) >= 0 ? 'text-rise' : 'text-fall'">
                {{ formatPercent(attributionData.selectionEffect) }}
              </span>
              <span class="factor-desc">行业内选股能力带来的超额收益</span>
            </div>
          </div>
          <div class="card dark-card factor-card">
            <div class="factor-icon factor-interaction">
              <el-icon :size="20"><Connection /></el-icon>
            </div>
            <div class="factor-info">
              <span class="factor-name">交互效应</span>
              <span class="factor-value" :class="Number(attributionData.interactionEffect) >= 0 ? 'text-rise' : 'text-fall'">
                {{ formatPercent(attributionData.interactionEffect) }}
              </span>
              <span class="factor-desc">配置与选股的交叉贡献</span>
            </div>
          </div>
        </div>

        <!-- Stacked Bar Chart -->
        <div class="card dark-card chart-card" v-if="attributionData && attributionData.sectorContributions && attributionData.sectorContributions.length">
          <div class="card-header">
            <h3>三因素分解</h3>
          </div>
          <div ref="stackedBarRef" class="chart-container"></div>
        </div>

        <!-- Sector Contribution Chart -->
        <div class="card dark-card chart-card" v-if="attributionData && attributionData.sectorContributions && attributionData.sectorContributions.length">
          <div class="card-header">
            <h3>行业贡献分布</h3>
          </div>
          <div ref="sectorChartRef" class="chart-container-lg"></div>
        </div>

        <!-- Sector Contribution Table -->
        <div class="card dark-card" v-if="attributionData && attributionData.sectorContributions && attributionData.sectorContributions.length">
          <div class="card-header">
            <h3>行业贡献明细</h3>
            <span class="count-text">{{ attributionData.sectorContributions.length }} 个行业</span>
          </div>
          <el-table :data="attributionData.sectorContributions" stripe style="width: 100%" class="attr-table" max-height="500">
            <el-table-column prop="sectorName" label="行业" width="140">
              <template #default="{ row }">
                <span class="sector-name">{{ row.sectorName }}</span>
              </template>
            </el-table-column>
            <el-table-column label="配置效应" width="120" align="right">
              <template #default="{ row }">
                <span :class="Number(row.allocationEffect) >= 0 ? 'text-rise' : 'text-fall'">
                  {{ formatPercent(row.allocationEffect) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="选股效应" width="120" align="right">
              <template #default="{ row }">
                <span :class="Number(row.selectionEffect) >= 0 ? 'text-rise' : 'text-fall'">
                  {{ formatPercent(row.selectionEffect) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="交互效应" width="120" align="right">
              <template #default="{ row }">
                <span :class="Number(row.interactionEffect) >= 0 ? 'text-rise' : 'text-fall'">
                  {{ formatPercent(row.interactionEffect) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="总贡献" width="120" align="right">
              <template #default="{ row }">
                <span :class="Number(row.totalContribution) >= 0 ? 'text-rise text-bold' : 'text-fall text-bold'">
                  {{ formatPercent(row.totalContribution) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- Empty State -->
        <el-empty v-if="!loading && !attributionData" description="暂无归因数据" />
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getAttribution, getFundDetail } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ArrowLeft, PieChart, TrendCharts, Connection } from '@element-plus/icons-vue'

/**
 * 业绩归因分析页面
 * 将基金超额收益分解为资产配置效应、选股效应和交互效应，支持按行业维度查看贡献明细
 */
const route = useRoute()
const router = useRouter()
const code = route.params.code

const loading = ref(false)
const fundInfo = ref(null)
const attributionData = ref(null)
const period = ref('1y')

// Chart refs
const stackedBarRef = ref(null)
const sectorChartRef = ref(null)
let stackedBarChart = null
let sectorChart = null

/**
 * 将百分比数值格式化为带正负号和百分号的文本
 * @param {number} val - 百分比数值
 * @returns {string} 格式化后的百分比文本
 */
function formatPercent(val) {
  if (val == null) return '-'
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

/**
 * 获取指定周期的归因分析数据和基金详情，加载完成后渲染堆叠条形图和行业贡献图
 */
async function fetchData() {
  loading.value = true
  try {
    const [attrRes, detailRes] = await Promise.all([
      getAttribution(code, period.value),
      getFundDetail(code)
    ])
    attributionData.value = attrRes
    fundInfo.value = detailRes
    await nextTick()
    renderStackedBar()
    renderSectorChart()
  } catch (e) {
    console.error('获取归因数据失败:', e)
  } finally {
    loading.value = false
  }
}

/**
 * 渲染三因素分解堆叠条形图，按行业展示配置效应、选股效应和交互效应
 */
function renderStackedBar() {
  if (!stackedBarRef.value || !attributionData.value?.sectorContributions?.length) return
  if (stackedBarChart) stackedBarChart.dispose()
  stackedBarChart = echarts.init(stackedBarRef.value)

  const sectors = attributionData.value.sectorContributions

  stackedBarChart.setOption({
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.08)',
      borderWidth: 1,
      borderRadius: 8,
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      formatter: function (params) {
        let html = `<div style="font-weight:600;margin-bottom:8px;">${params[0].name}</div>`
        params.forEach(p => {
          const val = Number(p.value).toFixed(2)
          const sign = Number(p.value) >= 0 ? '+' : ''
          html += `<div style="display:flex;justify-content:space-between;gap:16px;margin:4px 0;">
            <span>${p.marker} ${p.seriesName}</span>
            <span style="font-weight:600;">${sign}${val}%</span>
          </div>`
        })
        return html
      }
    },
    legend: {
      data: ['配置效应', '选股效应', '交互效应'],
      top: 0,
      textStyle: { color: '#8b8b9e', fontSize: 12 },
      itemWidth: 12,
      itemHeight: 8
    },
    grid: { left: 60, right: 20, top: 40, bottom: 30 },
    xAxis: {
      type: 'value',
      axisLabel: {
        fontSize: 11,
        color: '#8b8b9e',
        formatter: '{value}%'
      },
      splitLine: { lineStyle: { color: 'rgba(255, 255, 255, 0.04)' } },
      axisLine: { lineStyle: { color: 'rgba(255, 255, 255, 0.06)' } },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'category',
      data: sectors.map(s => s.sectorName),
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255, 255, 255, 0.06)' } },
      axisTick: { show: false }
    },
    series: [
      {
        name: '配置效应',
        type: 'bar',
        stack: 'total',
        data: sectors.map(s => Number(s.allocationEffect || 0).toFixed(2)),
        itemStyle: { color: '#4f8eff' },
        barWidth: 16
      },
      {
        name: '选股效应',
        type: 'bar',
        stack: 'total',
        data: sectors.map(s => Number(s.selectionEffect || 0).toFixed(2)),
        itemStyle: { color: '#a855f7' }
      },
      {
        name: '交互效应',
        type: 'bar',
        stack: 'total',
        data: sectors.map(s => Number(s.interactionEffect || 0).toFixed(2)),
        itemStyle: { color: '#ec4899' }
      }
    ]
  })
}

/**
 * 渲染行业贡献分布水平条形图，按总贡献绝对值排序展示前15个行业
 */
function renderSectorChart() {
  if (!sectorChartRef.value || !attributionData.value?.sectorContributions?.length) return
  if (sectorChart) sectorChart.dispose()
  sectorChart = echarts.init(sectorChartRef.value)

  const sectors = [...attributionData.value.sectorContributions]
    .sort((a, b) => Math.abs(Number(b.totalContribution)) - Math.abs(Number(a.totalContribution)))
    .slice(0, 15)

  sectorChart.setOption({
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.08)',
      borderWidth: 1,
      borderRadius: 8,
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      formatter: function (params) {
        const p = params[0]
        const val = Number(p.value).toFixed(2)
        const sign = Number(p.value) >= 0 ? '+' : ''
        return `${p.name}<br/>总贡献: ${sign}${val}%`
      }
    },
    grid: { left: 100, right: 40, top: 10, bottom: 30 },
    xAxis: {
      type: 'value',
      axisLabel: {
        fontSize: 11,
        color: '#8b8b9e',
        formatter: '{value}%'
      },
      splitLine: { lineStyle: { color: 'rgba(255, 255, 255, 0.04)' } },
      axisLine: { lineStyle: { color: 'rgba(255, 255, 255, 0.06)' } },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'category',
      data: sectors.map(s => s.sectorName).reverse(),
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255, 255, 255, 0.06)' } },
      axisTick: { show: false }
    },
    series: [{
      type: 'bar',
      data: sectors.map(s => Number(s.totalContribution || 0).toFixed(2)).reverse(),
      itemStyle: {
        color: function (params) {
          return Number(params.value) >= 0 ? '#f5484d' : '#00c978'
        },
        borderRadius: [0, 4, 4, 0]
      },
      barWidth: 14,
      label: {
        show: true,
        position: 'right',
        fontSize: 11,
        color: '#8b8b9e',
        formatter: function (params) {
          const val = Number(params.value)
          const sign = val >= 0 ? '+' : ''
          return sign + val.toFixed(2) + '%'
        }
      }
    }]
  })
}

/**
 * 窗口大小变化时重新调整所有图表尺寸
 */
function handleResize() {
  stackedBarChart?.resize()
  sectorChart?.resize()
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (stackedBarChart) {
    stackedBarChart.dispose()
    stackedBarChart = null
  }
  if (sectorChart) {
    sectorChart.dispose()
    sectorChart = null
  }
})
</script>

<style scoped>
.attribution-page {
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

.header-controls {
  display: flex;
  align-items: center;
  gap: 12px;
}

.count-text {
  font-size: 13px;
  color: var(--text-secondary);
}

.attribution-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* Excess Return Summary */
.excess-return-card {
  padding: 20px;
}

.excess-return-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 32px;
}

.excess-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.excess-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.excess-value {
  font-size: 24px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.text-secondary {
  color: var(--text-primary);
}

.excess-divider {
  width: 1px;
  height: 40px;
  background: rgba(255, 255, 255, 0.06);
}

/* Factor Cards */
.factors-section {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

.factor-card {
  padding: 20px;
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.factor-icon {
  width: 44px;
  height: 44px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.factor-allocation {
  background: rgba(79, 142, 255, 0.15);
  color: #4f8eff;
}

.factor-selection {
  background: rgba(168, 85, 247, 0.15);
  color: #a855f7;
}

.factor-interaction {
  background: rgba(236, 72, 153, 0.15);
  color: #ec4899;
}

.factor-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.factor-name {
  font-size: 13px;
  color: var(--text-secondary);
  font-weight: 500;
}

.factor-value {
  font-size: 22px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.factor-desc {
  font-size: 11px;
  color: var(--text-secondary);
  opacity: 0.7;
  line-height: 1.4;
}

/* Charts */
.chart-card {
  padding: 16px;
}

.chart-container {
  height: 360px;
}

.chart-container-lg {
  height: 480px;
}

/* Table */
.attr-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.attr-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.attr-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 6px 0;
}

.sector-name {
  font-size: 13px;
  color: var(--text-primary);
  font-weight: 500;
}

.text-bold {
  font-weight: 600;
}

.text-rise {
  color: var(--up-color, #f5484d);
}

.text-fall {
  color: var(--down-color, #00c978);
}

/* Responsive */
@media (max-width: 1200px) {
  .factors-section {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .excess-return-row {
    flex-direction: column;
    gap: 16px;
  }

  .excess-divider {
    width: 40px;
    height: 1px;
  }
}
</style>