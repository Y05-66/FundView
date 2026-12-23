<!--
  PositionPenetration - 基金持仓穿透分析页面

  主要功能：
  - 持仓层级穿透（从基金穿透到底层资产/行业/个股）
  - 行业分布分析（饼图展示各行业占比）
  - 重仓股明细（前十大持仓股票及其权重、涨跌幅）
  - 持仓集中度分析（前 N 大持仓占比）
  - 跨基金持仓重叠检测（用于组合管理）

  路由：/funds/:code/penetration
-->
<template>
  <div class="page-container penetration-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <el-button link @click="router.back()">
            <el-icon><ArrowLeft /></el-icon> 返回
          </el-button>
          <h3>{{ pageTitle }}</h3>
        </div>
        <div class="header-controls">
          <el-radio-group v-model="mode" @change="onModeChange" size="small">
            <el-radio-button value="single">单基金</el-radio-button>
            <el-radio-button value="portfolio">组合穿透</el-radio-button>
          </el-radio-group>
        </div>
      </div>

      <div v-loading="loading" class="penetration-content">
        <!-- Top Holdings Table -->
        <div class="card dark-card">
          <div class="card-header">
            <h3>重仓股列表</h3>
            <span class="count-text">{{ holdings.length }} 只股票</span>
          </div>
          <el-table :data="holdings" stripe style="width: 100%" class="pen-table" max-height="500"
            :row-class-name="tableRowClassName">
            <el-table-column prop="stockCode" label="股票代码" width="100">
              <template #default="{ row }">
                <span class="stock-code">{{ row.stockCode }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="stockName" label="股票名称" min-width="140">
              <template #default="{ row }">
                <span class="stock-name">{{ row.stockName }}</span>
              </template>
            </el-table-column>
            <el-table-column label="持有基金数" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="row.heldByCount >= 3 ? 'warning' : 'info'" size="small" effect="dark">
                  {{ row.heldByCount }} 只
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="合计持仓比例" width="120" align="right">
              <template #default="{ row }">
                <span class="ratio-value">{{ formatRatio(row.totalHoldingRatio) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="sector" label="所属行业" width="120">
              <template #default="{ row }">
                <span class="sector-text">{{ row.sector || '-' }}</span>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!loading && holdings.length === 0" description="暂无持仓穿透数据" />
        </div>

        <!-- Charts Row -->
        <div class="charts-row" v-if="holdings.length > 0">
          <!-- Sector Pie Chart -->
          <div class="card dark-card chart-card">
            <div class="card-header">
              <h3>行业集中度</h3>
            </div>
            <div ref="pieChartRef" class="chart-container"></div>
          </div>

          <!-- Treemap Chart -->
          <div class="card dark-card chart-card">
            <div class="card-header">
              <h3>持仓权重分布</h3>
            </div>
            <div ref="treemapRef" class="chart-container"></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getHoldingsPenetration, getPortfolioPenetration, getTopHoldings, getFundDetail } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ElMessage } from 'element-plus'
import { ArrowLeft } from '@element-plus/icons-vue'

/**
 * 持仓穿透分析页面
 * 支持单基金和组合两种模式，展示重仓股列表、行业集中度饼图和持仓权重矩形树图
 */
const route = useRoute()
const router = useRouter()
const code = route.params.code

const loading = ref(false)
const fundInfo = ref(null)
const holdings = ref([])
const mode = ref(code ? 'single' : 'portfolio')

// Chart refs
const pieChartRef = ref(null)
const treemapRef = ref(null)
let pieChart = null
let treemapChart = null

const pageTitle = computed(() => {
  if (mode.value === 'portfolio') return '组合持仓穿透'
  return fundInfo.value?.fundName ? `${fundInfo.value.fundName} - 持仓穿透` : '持仓穿透'
})

/**
 * 将持仓比例格式化为带百分号的文本
 * @param {number} val - 持仓比例数值
 * @returns {string} 格式化后的比例文本
 */
function formatRatio(val) {
  if (val == null) return '-'
  return Number(val).toFixed(2) + '%'
}

/**
 * 根据持有基金数量返回表格行的样式类名，持有3只及以上标记为警告行
 * @param {Object} param - 表格行参数
 * @returns {string} 行样式类名
 */
function tableRowClassName({ row }) {
  if (row.heldByCount >= 3) return 'warning-row'
  return ''
}

/**
 * 根据当前模式获取持仓穿透数据，单基金模式请求指定基金数据，组合模式请求自选组合数据
 */
async function fetchData() {
  loading.value = true
  try {
    if (mode.value === 'single' && code) {
      const [penRes, detailRes] = await Promise.all([
        getHoldingsPenetration(code),
        getFundDetail(code)
      ])
      holdings.value = penRes?.holdings || penRes || []
      fundInfo.value = detailRes
    } else {
      // 组合穿透模式：依赖自选组合数据，游客未登录时终止
      if (!localStorage.getItem('token')) {
        ElMessage.info('请先登录后查看组合穿透')
        router.push({ path: '/login', query: { redirect: route.fullPath } })
        return
      }
      const penRes = await getPortfolioPenetration()
      holdings.value = penRes?.holdings || penRes || []
    }
    await nextTick()
    renderPieChart()
    renderTreemap()
  } catch (e) {
    console.error('获取持仓穿透数据失败:', e)
  } finally {
    loading.value = false
  }
}

/**
 * 切换单基金/组合模式时重新加载数据
 */
function onModeChange() {
  // 游客模式：组合穿透依赖自选组合（个人化数据），需登录后使用
  if (mode.value === 'portfolio' && !localStorage.getItem('token')) {
    ElMessage.info('请先登录后查看组合穿透')
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  fetchData()
}

/**
 * 渲染行业集中度饼图，按行业聚合持仓比例并按占比排序
 */
function renderPieChart() {
  if (!pieChartRef.value || holdings.value.length === 0) return
  if (pieChart) pieChart.dispose()
  pieChart = echarts.init(pieChartRef.value)

  // Aggregate by sector
  const sectorMap = {}
  holdings.value.forEach(h => {
    const sector = h.sector || '未知'
    if (!sectorMap[sector]) sectorMap[sector] = 0
    sectorMap[sector] += Number(h.totalHoldingRatio || 0)
  })

  const pieData = Object.entries(sectorMap)
    .map(([name, value]) => ({ name, value: Number(value.toFixed(2)) }))
    .sort((a, b) => b.value - a.value)

  pieChart.setOption({
    tooltip: {
      trigger: 'item',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.08)',
      borderWidth: 1,
      borderRadius: 8,
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      formatter: function (params) {
        return `${params.name}<br/>占比: ${params.value}%<br/>比例: ${params.percent}%`
      }
    },
    legend: {
      type: 'scroll',
      orient: 'vertical',
      right: 10,
      top: 'middle',
      textStyle: { color: '#8b8b9e', fontSize: 11 },
      pageTextStyle: { color: '#8b8b9e' },
      pageIconColor: '#8b8b9e',
      pageIconInactiveColor: 'rgba(255,255,255,0.2)',
      itemWidth: 10,
      itemHeight: 8,
      itemGap: 8
    },
    series: [{
      type: 'pie',
      radius: ['40%', '70%'],
      center: ['35%', '50%'],
      avoidLabelOverlap: true,
      label: { show: false },
      emphasis: {
        label: {
          show: true,
          fontSize: 13,
          fontWeight: 'bold',
          color: '#e8e8f0'
        },
        itemStyle: {
          shadowBlur: 10,
          shadowOffsetX: 0,
          shadowColor: 'rgba(0, 0, 0, 0.5)'
        }
      },
      labelLine: { show: false },
      itemStyle: {
        borderRadius: 4,
        borderColor: 'rgba(10, 10, 20, 0.8)',
        borderWidth: 2
      },
      data: pieData
    }],
    color: [
      '#4f8eff', '#a855f7', '#ec4899', '#f5484d', '#faad14',
      '#00c978', '#13c2c2', '#722ed1', '#eb2f96', '#fa8c16',
      '#2f54eb', '#1890ff', '#597ef7', '#9254de', '#f759ab'
    ]
  })
}

/**
 * 渲染持仓权重矩形树图，展示前50只重仓股的持仓比例分布
 */
function renderTreemap() {
  if (!treemapRef.value || holdings.value.length === 0) return
  if (treemapChart) treemapChart.dispose()
  treemapChart = echarts.init(treemapRef.value)

  const treemapData = holdings.value
    .filter(h => Number(h.totalHoldingRatio) > 0)
    .map(h => ({
      name: h.stockName || h.stockCode,
      value: Number(h.totalHoldingRatio),
      stockCode: h.stockCode,
      heldByCount: h.heldByCount,
      sector: h.sector
    }))
    .sort((a, b) => b.value - a.value)
    .slice(0, 50)

  treemapChart.setOption({
    tooltip: {
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.08)',
      borderWidth: 1,
      borderRadius: 8,
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      formatter: function (params) {
        const d = params.data
        return `<div style="font-weight:600;margin-bottom:4px;color:var(--text-primary);">${d.name} (${d.stockCode})</div>
          <div style="color:var(--text-secondary);">持仓比例: ${d.value.toFixed(2)}%</div>
          <div style="color:var(--text-secondary);">持有基金: ${d.heldByCount} 只</div>
          <div style="color:var(--text-secondary);">行业: ${d.sector || '-'}</div>`
      }
    },
    series: [{
      type: 'treemap',
      data: treemapData,
      roam: false,
      nodeClick: false,
      width: '100%',
      height: '100%',
      breadcrumb: { show: false },
      label: {
        show: true,
        formatter: function (params) {
          if (params.data.value < 1) return ''
          return `{name|${params.data.name}}\n{value|${params.data.value.toFixed(1)}%}`
        },
        rich: {
          name: {
            fontSize: 12,
            color: '#e8e8f0',
            fontWeight: 600,
            lineHeight: 18
          },
          value: {
            fontSize: 11,
            color: 'rgba(232, 232, 240, 0.7)',
            lineHeight: 16
          }
        },
        padding: 4
      },
      itemStyle: {
        borderColor: 'rgba(10, 10, 20, 0.8)',
        borderWidth: 1,
        gapWidth: 1
      },
      levels: [{
        itemStyle: {
          borderColor: 'rgba(10, 10, 20, 0.9)',
          borderWidth: 2,
          gapWidth: 2
        }
      }],
      colorMappingBy: 'value',
      visualMin: 0,
      visualMax: treemapData.length > 0 ? treemapData[0].value : 100,
      color: ['#4f8eff', '#5a9fff', '#6aafff', '#7abfff', '#a855f7', '#b870fa', '#c890fc', '#ec4899']
    }]
  })
}

/**
 * 窗口大小变化时重新调整所有图表尺寸
 */
function handleResize() {
  pieChart?.resize()
  treemapChart?.resize()
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (pieChart) {
    pieChart.dispose()
    pieChart = null
  }
  if (treemapChart) {
    treemapChart.dispose()
    treemapChart = null
  }
})
</script>

<style scoped>
.penetration-page {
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

.penetration-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* Table */
.pen-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.pen-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.pen-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 6px 0;
}

.pen-table :deep(.warning-row) {
  background: rgba(250, 173, 20, 0.04) !important;
}

.pen-table :deep(.warning-row:hover td) {
  background: rgba(250, 173, 20, 0.08) !important;
}

.stock-code {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.stock-name {
  font-size: 13px;
  color: var(--text-primary);
  font-weight: 500;
}

.ratio-value {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.sector-text {
  font-size: 12px;
  color: var(--text-secondary);
}

/* Charts */
.charts-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.chart-card {
  padding: 16px;
}

.chart-container {
  height: 400px;
}

/* Responsive */
@media (max-width: 1200px) {
  .charts-row {
    grid-template-columns: 1fr;
  }
}
</style>