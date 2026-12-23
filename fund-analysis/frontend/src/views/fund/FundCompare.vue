<!--
  FundCompare - 多基金对比分析页面

  主要功能：
  - 多基金基本信息对比（代码、名称、类型、规模、费率等）
  - 多期收益对比柱状图（近1周/1月/3月/1年）
  - 收益走势叠加图（支持1周/1月/3月/6月/1年切换，归一化收益率）
  - 风险收益散点图（X轴波动率，Y轴收益率）
  - 风险指标雷达图（波动率、最大回撤、Sharpe、Alpha、Beta）

  路由：/fund/compare?codes=000001,000002,000003
  参数：codes - 逗号分隔的基金代码列表
-->
<template>
  <div class="page-container fund-compare-page">
    <div class="card dark-card">
      <div class="card-header">
        <h3>基金对比</h3>
        <el-button link @click="router.back()">
          <el-icon><ArrowLeft /></el-icon> 返回
        </el-button>
      </div>

      <div v-loading="loading" class="compare-content">
        <!-- 基金信息对比 -->
        <el-table :data="compareData" stripe border size="small" class="compare-table">
          <el-table-column prop="fundCode" label="代码" width="100" fixed />
          <el-table-column prop="fundName" label="名称" min-width="150" fixed />
          <el-table-column label="类型" width="80">
            <template #default="{ row }">
              <span class="type-badge" :class="'type-' + row.fundType">{{ row.fundTypeName }}</span>
            </template>
          </el-table-column>
          <el-table-column label="规模(亿)" width="90" align="right">
            <template #default="{ row }">
              {{ row.netAsset ? Number(row.netAsset).toFixed(2) : '-' }}
            </template>
          </el-table-column>
          <el-table-column label="近1周" width="90" align="right">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1w)">{{ formatReturn(row.return1w) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近1月" width="90" align="right">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1m)">{{ formatReturn(row.return1m) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近3月" width="90" align="right">
            <template #default="{ row }">
              <span :class="getColorClass(row.return3m)">{{ formatReturn(row.return3m) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近1年" width="90" align="right">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1y)">{{ formatReturn(row.return1y) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="波动率" width="90" align="right">
            <template #default="{ row }">
              {{ row.volatility ? Number(row.volatility).toFixed(2) + '%' : '-' }}
            </template>
          </el-table-column>
          <el-table-column label="最大回撤" width="90" align="right">
            <template #default="{ row }">
              <span class="text-fall">{{ row.maxDrawdown ? Number(row.maxDrawdown).toFixed(2) + '%' : '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="Sharpe" width="80" align="right">
            <template #default="{ row }">
              {{ row.sharpeRatio ? Number(row.sharpeRatio).toFixed(2) : '-' }}
            </template>
          </el-table-column>
          <el-table-column label="费率" width="80" align="right">
            <template #default="{ row }">
              {{ row.manageFeeRate ? (Number(row.manageFeeRate) * 100).toFixed(2) + '%' : '-' }}
            </template>
          </el-table-column>
        </el-table>

        <!-- 收益走势叠加图 -->
        <div class="chart-section">
          <h4>收益走势叠加</h4>
          <div class="period-tabs">
            <span v-for="p in periods" :key="p.value" :class="['period-tab', { active: overlayPeriod === p.value }]" @click="overlayPeriod = p.value; fetchOverlayData()">
              {{ p.label }}
            </span>
          </div>
          <div ref="overlayChartRef" class="chart-container"></div>
        </div>

        <!-- 收益柱状对比图 -->
        <div class="chart-section">
          <h4>各期收益对比</h4>
          <div ref="returnChartRef" class="chart-container"></div>
        </div>

        <!-- 风险收益散点图 -->
        <div class="chart-section">
          <h4>风险收益分布</h4>
          <div ref="scatterChartRef" class="chart-container"></div>
        </div>

        <!-- 风险指标雷达图 -->
        <div class="chart-section">
          <h4>风险指标对比</h4>
          <div ref="riskChartRef" class="chart-container"></div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, watch, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getFundDetail, getPerformance, getRiskMetrics, getFundNav } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ArrowLeft } from '@element-plus/icons-vue'
import { getFundTypeName as sharedGetFundTypeName, loadFundTypes } from '@/utils/fundTypes'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const compareData = ref([])
const returnChartRef = ref(null)
const riskChartRef = ref(null)
const overlayChartRef = ref(null)
const scatterChartRef = ref(null)
let returnChart = null
let riskChart = null
let overlayChart = null
let scatterChart = null

const overlayPeriod = ref('1m')
const periods = [
  { value: '1w', label: '近1周' },
  { value: '1m', label: '近1月' },
  { value: '3m', label: '近3月' },
  { value: '6m', label: '近6月' },
  { value: '1y', label: '近1年' }
]

const COLORS = ['#4f8eff', '#f5484d', '#00c978', '#faad14', '#a855f7', '#ec4899', '#14b8a6']

let codes = route.query.codes?.split(',') || []

// Re-fetch when route query changes (e.g. navigating between different compare sets)
watch(() => route.query.codes, (newCodes) => {
  if (newCodes) {
    codes = newCodes.split(',')
    fetchCompareData()
  }
})

async function fetchCompareData() {
  if (codes.length < 2) return
  loading.value = true
  try {
    const results = await Promise.all(codes.map(async code => {
      const [detail, perf, risk] = await Promise.all([
        getFundDetail(code).catch(() => null),
        getPerformance(code).catch(() => null),
        getRiskMetrics(code).catch(() => null)
      ])
      return {
        fundCode: code,
        fundName: detail?.fundName || code,
        fundType: detail?.fundType || 0,
        fundTypeName: getFundTypeName(detail?.fundType),
        netAsset: detail?.netAsset,
        manageFeeRate: detail?.manageFeeRate,
        ...perf,
        ...risk
      }
    }))
    compareData.value = results
    renderCharts()
  } catch (e) { console.error(e) }
  finally { loading.value = false }
}

function getFundTypeName(type) {
  return sharedGetFundTypeName(type) || '-'
}

function renderCharts() {
  renderReturnChart()
  renderRiskChart()
  renderScatterChart()
  fetchOverlayData()
}

function renderReturnChart() {
  if (!returnChartRef.value || compareData.value.length === 0) return
  if (returnChart) returnChart.dispose()
  returnChart = echarts.init(returnChartRef.value)

  const labels = ['近1周', '近1月', '近3月', '近1年']
  const series = compareData.value.map(fund => ({
    name: fund.fundName,
    type: 'bar',
    data: [
      Number(fund.return1w) || 0,
      Number(fund.return1m) || 0,
      Number(fund.return3m) || 0,
      Number(fund.return1y) || 0
    ]
  }))

  returnChart.setOption({
    tooltip: { trigger: 'axis', backgroundColor: 'rgba(20,20,30,0.95)', textStyle: { color: '#e8e8f0' } },
    legend: { data: compareData.value.map(f => f.fundName), textStyle: { color: '#8b8b9e' }, top: 0 },
    grid: { left: 50, right: 20, top: 40, bottom: 30 },
    xAxis: { type: 'category', data: labels, axisLabel: { color: '#8b8b9e' } },
    yAxis: { type: 'value', axisLabel: { color: '#8b8b9e', formatter: '{value}%' }, splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } } },
    series
  })
}

function renderRiskChart() {
  if (!riskChartRef.value || compareData.value.length === 0) return
  if (riskChart) riskChart.dispose()
  riskChart = echarts.init(riskChartRef.value)

  const indicators = [
    { name: '波动率', max: 50 },
    { name: '最大回撤', max: 50 },
    { name: 'Sharpe', max: 3 },
    { name: 'Alpha', max: 20 },
    { name: 'Beta', max: 2 }
  ]

  const seriesData = compareData.value.map(fund => ({
    name: fund.fundName,
    value: [
      Math.abs(Number(fund.volatility) || 0),
      Math.abs(Number(fund.maxDrawdown) || 0),
      Number(fund.sharpeRatio) || 0,
      Number(fund.alpha) || 0,
      Number(fund.beta) || 0
    ]
  }))

  riskChart.setOption({
    tooltip: { backgroundColor: 'rgba(20,20,30,0.95)', textStyle: { color: '#e8e8f0' } },
    legend: { data: compareData.value.map(f => f.fundName), textStyle: { color: '#8b8b9e' }, top: 0 },
    radar: {
      indicator: indicators,
      shape: 'polygon',
      axisName: { color: '#8b8b9e' },
      splitArea: { areaStyle: { color: ['rgba(255,255,255,0.02)', 'rgba(255,255,255,0.04)'] } },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
    },
    series: [{
      type: 'radar',
      data: seriesData
    }]
  })
}

/**
 * 获取多基金净值数据，用于绘制收益走势叠加图
 * 按选定周期获取各基金净值，归一化为收益率后叠加展示
 */
async function fetchOverlayData() {
  if (codes.length < 2) return
  try {
    const days = { '1w': 7, '1m': 30, '3m': 90, '6m': 180, '1y': 365 }[overlayPeriod.value] || 30
    const results = await Promise.all(codes.map(async (code, idx) => {
      const navData = await getFundNav(code, { size: days }).catch(() => null)
      const records = navData?.records || navData || []
      return { code, records, color: COLORS[idx % COLORS.length] }
    }))
    renderOverlayChart(results)
  } catch (e) { console.error(e) }
}

/**
 * 渲染收益走势叠加图（多条曲线同一图表）
 * @param {Array} fundsData - 各基金净值数据数组
 */
function renderOverlayChart(fundsData) {
  if (!overlayChartRef.value || fundsData.length === 0) return
  if (overlayChart) overlayChart.dispose()
  overlayChart = echarts.init(overlayChartRef.value)

  // 以第一只基金的日期为基准
  const dates = fundsData[0]?.records?.map(r => r.navDate) || []

  // 归一化为收益率（起始点=0）
  const series = fundsData.map((fund, idx) => {
    const values = fund.records.map(r => Number(r.unitNav) || 0)
    const baseValue = values[0] || 1
    const returns = values.map(v => ((v - baseValue) / baseValue * 100).toFixed(2))
    return {
      name: codes[idx],
      type: 'line',
      data: returns,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: fund.color, width: 2 },
      itemStyle: { color: fund.color }
    }
  })

  overlayChart.setOption({
    tooltip: { trigger: 'axis', backgroundColor: 'rgba(20,20,30,0.95)', textStyle: { color: '#e8e8f0' }, formatter: params => {
      let html = params[0].axisValue + '<br/>'
      params.forEach(p => { html += `<span style="color:${p.color}">${p.seriesName}: ${p.value}%</span><br/>` })
      return html
    }},
    legend: { data: codes, textStyle: { color: '#8b8b9e' }, top: 0 },
    grid: { left: 50, right: 20, top: 40, bottom: 30 },
    xAxis: { type: 'category', data: dates, axisLabel: { color: '#8b8b9e', fontSize: 11 }, axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } } },
    yAxis: { type: 'value', axisLabel: { color: '#8b8b9e', formatter: '{value}%' }, splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } } },
    series
  })
}

/**
 * 渲染风险收益散点图（X轴波动率，Y轴收益）
 */
function renderScatterChart() {
  if (!scatterChartRef.value || compareData.value.length === 0) return
  if (scatterChart) scatterChart.dispose()
  scatterChart = echarts.init(scatterChartRef.value)

  const data = compareData.value.map((fund, idx) => ({
    name: fund.fundName,
    value: [Math.abs(Number(fund.volatility) || 0), Number(fund.return1y) || 0],
    itemStyle: { color: COLORS[idx % COLORS.length] }
  }))

  scatterChart.setOption({
    tooltip: {
      trigger: 'item',
      backgroundColor: 'rgba(20,20,30,0.95)',
      textStyle: { color: '#e8e8f0' },
      formatter: p => `${p.name}<br/>波动率: ${p.value[0]}%<br/>近1年收益: ${p.value[1]}%`
    },
    grid: { left: 60, right: 30, top: 30, bottom: 40 },
    xAxis: { type: 'value', name: '波动率(%)', nameTextStyle: { color: '#8b8b9e' }, axisLabel: { color: '#8b8b9e' }, splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } } },
    yAxis: { type: 'value', name: '近1年收益(%)', nameTextStyle: { color: '#8b8b9e' }, axisLabel: { color: '#8b8b9e' }, splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } } },
    series: [{
      type: 'scatter',
      data,
      symbolSize: 20,
      label: { show: true, formatter: '{b}', position: 'top', color: '#8b8b9e', fontSize: 11 }
    }]
  })
}

function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

const handleResize = () => {
  returnChart?.resize()
  riskChart?.resize()
  overlayChart?.resize()
  scatterChart?.resize()
}

onMounted(() => {
  loadFundTypes()
  fetchCompareData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  returnChart?.dispose()
  riskChart?.dispose()
  overlayChart?.dispose()
  scatterChart?.dispose()
})
</script>

<style scoped>
.fund-compare-page {
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
}

.compare-content {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.compare-table {
  --el-table-border-color: rgba(255, 255, 255, 0.06);
}

.chart-section h4 {
  font-size: 14px;
  color: var(--text-primary);
  margin-bottom: 12px;
}

.chart-container {
  height: 350px;
}

.period-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
}

.period-tab {
  padding: 6px 12px;
  font-size: 12px;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.03);
  border-radius: 6px;
  cursor: pointer;
  transition: all 0.2s;
}

.period-tab:hover {
  background: rgba(255, 255, 255, 0.06);
}

.period-tab.active {
  color: #4f8eff;
  background: rgba(79, 142, 255, 0.15);
}

.type-badge {
  font-size: 11px;
  padding: 2px 6px;
  border-radius: 4px;
}

.type-1 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.type-3 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.type-4 { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }
.type-7 { background: rgba(20, 184, 166, 0.1); color: #14b8a6; }
</style>