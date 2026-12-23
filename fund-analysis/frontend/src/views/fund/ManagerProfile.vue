<!--
  ManagerProfile - 基金经理个人资料与业绩展示页面

  主要功能：
  - 基金经理基本信息（姓名、任职年限、管理规模、从业经历）
  - 管理基金列表（旗下所有基金及其业绩表现）
  - 历史业绩走势图（累计收益 vs 基准）
  - 风险收益指标（年化收益、波动率、最大回撤、夏普比率）
  - 投资风格分析

  路由：/manager/:id
-->
<template>
  <div class="page-container manager-profile-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <el-button link @click="router.back()">
            <el-icon><ArrowLeft /></el-icon> 返回
          </el-button>
          <h3>{{ managerInfo?.managerName || '基金经理' }} - 详细档案</h3>
        </div>
      </div>

      <div v-loading="loading" class="profile-content">
        <!-- Manager Info Card -->
        <div class="card dark-card info-card" v-if="managerInfo">
          <div class="info-grid">
            <div class="info-main">
              <div class="info-highlight-row">
                <div class="info-highlight-item">
                  <span class="highlight-label">姓名</span>
                  <span class="highlight-value">{{ managerInfo.managerName || '-' }}</span>
                </div>
                <div class="info-highlight-item">
                  <span class="highlight-label">所属公司</span>
                  <span class="highlight-value">{{ managerInfo.company || '-' }}</span>
                </div>
                <div class="info-highlight-item">
                  <span class="highlight-label">任职年限</span>
                  <span class="highlight-value tenure">{{ formatTenure(managerInfo.tenureDays) }}</span>
                </div>
                <div class="info-highlight-item">
                  <span class="highlight-label">学历</span>
                  <span class="highlight-value">{{ managerInfo.education || '-' }}</span>
                </div>
              </div>

              <div class="info-divider"></div>

              <div class="info-detail-grid">
                <div class="info-detail-item">
                  <div class="detail-icon-wrapper icon-scale">
                    <el-icon><Coin /></el-icon>
                  </div>
                  <div class="detail-content">
                    <span class="detail-label">管理总规模</span>
                    <span class="detail-value">{{ formatScale(managerInfo.totalScale) }}</span>
                  </div>
                </div>
                <div class="info-detail-item">
                  <div class="detail-icon-wrapper icon-count">
                    <el-icon><FolderOpened /></el-icon>
                  </div>
                  <div class="detail-content">
                    <span class="detail-label">管理基金数</span>
                    <span class="detail-value">{{ managerInfo.fundCount || '-' }} 只</span>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- Key Metrics -->
        <div class="metrics-row" v-if="performanceData">
          <div class="card dark-card metric-card">
            <div class="metric-icon return-icon">
              <el-icon :size="20"><TrendCharts /></el-icon>
            </div>
            <div class="metric-info">
              <span class="metric-label">年化收益率</span>
              <span :class="['metric-value', getColorClass(performanceData.annualizedReturn)]">
                {{ formatReturn(performanceData.annualizedReturn) }}
              </span>
            </div>
          </div>
          <div class="card dark-card metric-card">
            <div class="metric-icon excess-icon">
              <el-icon :size="20"><Top /></el-icon>
            </div>
            <div class="metric-info">
              <span class="metric-label">超额收益</span>
              <span :class="['metric-value', getColorClass(performanceData.excessReturn)]">
                {{ formatReturn(performanceData.excessReturn) }}
              </span>
            </div>
          </div>
        </div>

        <!-- Performance Curve Chart -->
        <div class="card dark-card chart-card" v-if="performanceData">
          <div class="card-header">
            <h3>业绩曲线</h3>
          </div>
          <div ref="perfChartRef" class="chart-container"></div>
        </div>

        <!-- Managed Funds Table -->
        <div class="card dark-card">
          <div class="card-header">
            <h3>管理基金列表</h3>
            <span class="fund-count">{{ managerFunds.length }} 只</span>
          </div>
          <el-table :data="managerFunds" stripe style="width: 100%" class="funds-table" max-height="500"
                    @row-click="goFundDetail">
            <el-table-column label="基金代码" width="100" align="center">
              <template #default="{ row }">
                <span class="code-cell">{{ row.fundCode }}</span>
              </template>
            </el-table-column>
            <el-table-column label="基金名称" min-width="180">
              <template #default="{ row }">
                <span class="name-cell">{{ row.fundName }}</span>
              </template>
            </el-table-column>
            <el-table-column label="类型" width="80" align="center">
              <template #default="{ row }">
                <span class="type-badge" :class="'type-' + row.fundType">{{ row.fundTypeName }}</span>
              </template>
            </el-table-column>
            <el-table-column label="规模(亿)" width="90" align="right">
              <template #default="{ row }">
                <span class="num-cell">{{ row.netAsset ? Number(row.netAsset).toFixed(2) : '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近1周" width="80" align="right">
              <template #default="{ row }">
                <span :class="['return-cell', getColorClass(row.return1w)]">{{ formatReturn(row.return1w) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近1月" width="80" align="right">
              <template #default="{ row }">
                <span :class="['return-cell', getColorClass(row.return1m)]">{{ formatReturn(row.return1m) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近1年" width="80" align="right">
              <template #default="{ row }">
                <span :class="['return-cell', getColorClass(row.return1y)]">{{ formatReturn(row.return1y) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近3年" width="80" align="right">
              <template #default="{ row }">
                <span :class="['return-cell', getColorClass(row.return3y)]">{{ formatReturn(row.return3y) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="!loading && managerFunds.length === 0" description="暂无基金数据" />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getManagerProfile, getManagerPerformance } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ArrowLeft, Coin, FolderOpened, TrendCharts, Top } from '@element-plus/icons-vue'

/**
 * 基金经理档案页面
 * 展示基金经理的基本信息、关键业绩指标、业绩曲线图及所管理的基金列表
 */
const route = useRoute()
const router = useRouter()
const managerId = route.params.id

const loading = ref(false)
const managerInfo = ref(null)
const performanceData = ref(null)
const managerFunds = ref([])

const perfChartRef = ref(null)
let perfChart = null

/**
 * 将任职天数格式化为年或月的可读文本
 * @param {number} days - 任职天数
 * @returns {string} 格式化后的任职年限文本
 */
function formatTenure(days) {
  if (days == null) return '-'
  const d = Number(days)
  if (d < 365) return Math.floor(d / 30) + ' 个月'
  const years = (d / 365).toFixed(1)
  return years + ' 年'
}

/**
 * 将管理规模格式化为带"亿"单位的文本
 * @param {number} val - 管理规模数值（亿元）
 * @returns {string} 格式化后的规模文本
 */
function formatScale(val) {
  if (val == null) return '-'
  return Number(val).toFixed(2) + ' 亿'
}

/**
 * 将收益率格式化为带正负号和百分号的文本
 * @param {number} val - 收益率数值
 * @returns {string} 格式化后的收益率文本
 */
function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

/**
 * 根据数值正负返回涨跌颜色样式类名
 * @param {number} val - 数值
 * @returns {string} 涨跌样式类名
 */
function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

/**
 * 跳转到基金详情页面
 * @param {Object} row - 基金行数据
 */
function goFundDetail(row) {
  router.push(`/funds/${row.fundCode}`)
}

/**
 * 获取基金经理档案和业绩数据，加载完成后渲染业绩曲线图
 */
async function fetchData() {
  loading.value = true
  try {
    const [profileRes, perfRes] = await Promise.all([
      getManagerProfile(managerId),
      getManagerPerformance(managerId)
    ])
    managerInfo.value = profileRes
    managerFunds.value = profileRes.funds || []
    performanceData.value = perfRes
    await nextTick()
    renderPerfChart()
  } catch (e) {
    console.error(e)
  } finally {
    loading.value = false
  }
}

/**
 * 渲染基金经理业绩曲线图，对比基准（沪深300）
 */
function renderPerfChart() {
  if (!perfChartRef.value || !performanceData.value) return
  if (perfChart) perfChart.dispose()
  perfChart = echarts.init(perfChartRef.value)

  const perf = performanceData.value
  const dates = perf.dates || []
  const managerNav = perf.managerNav || []
  const benchmarkNav = perf.benchmarkNav || []

  if (dates.length === 0) return

  perfChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.1)',
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      borderWidth: 1,
      borderRadius: 4,
      padding: [8, 12]
    },
    legend: {
      data: ['业绩曲线', '基准(沪深300)'],
      textStyle: { color: '#8b8b9e', fontSize: 11 },
      top: 0,
      right: 0
    },
    grid: { left: 50, right: 20, top: 30, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'value',
      scale: true,
      axisLabel: { fontSize: 11, color: '#8b8b9e', formatter: '{value}%' },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    series: [
      {
        name: '业绩曲线',
        type: 'line',
        data: managerNav,
        smooth: true,
        symbol: 'none',
        lineStyle: { color: '#4f8eff', width: 2 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(79, 142, 255, 0.15)' },
            { offset: 1, color: 'rgba(79, 142, 255, 0.01)' }
          ])
        }
      },
      {
        name: '基准(沪深300)',
        type: 'line',
        data: benchmarkNav,
        smooth: true,
        symbol: 'none',
        lineStyle: { color: '#faad14', width: 1.5, type: 'dashed' }
      }
    ]
  })
}

/**
 * 窗口大小变化时重新调整图表尺寸
 */
function handleResize() {
  perfChart?.resize()
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (perfChart) {
    perfChart.dispose()
    perfChart = null
  }
})
</script>

<style scoped>
.manager-profile-page {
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

.profile-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* Info Card */
.info-card {
  padding: 24px;
}

.info-grid {
  display: flex;
  gap: 24px;
}

.info-main {
  flex: 1;
}

.info-highlight-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.info-highlight-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 12px 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.04);
}

.highlight-label {
  font-size: 11px;
  color: var(--text-secondary);
  font-weight: 500;
  text-transform: uppercase;
  letter-spacing: 0.5px;
}

.highlight-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.highlight-value.tenure {
  color: #4f8eff;
}

.info-divider {
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.08), transparent);
  margin: 20px 0;
}

.info-detail-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.info-detail-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  background: rgba(255, 255, 255, 0.01);
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.03);
}

.detail-icon-wrapper {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.icon-scale {
  background: rgba(79, 142, 255, 0.12);
  color: #4f8eff;
}

.icon-count {
  background: rgba(168, 85, 247, 0.12);
  color: #a855f7;
}

.detail-content {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.detail-label {
  font-size: 11px;
  color: var(--text-secondary);
  font-weight: 500;
}

.detail-value {
  font-size: 13px;
  color: var(--text-primary);
  font-weight: 600;
}

/* Metrics Row */
.metrics-row {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.metric-card {
  padding: 20px;
  display: flex;
  align-items: center;
  gap: 16px;
}

.metric-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.return-icon {
  background: rgba(79, 142, 255, 0.12);
  color: #4f8eff;
}

.excess-icon {
  background: rgba(168, 85, 247, 0.12);
  color: #a855f7;
}

.metric-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.metric-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.metric-value {
  font-size: 22px;
  font-weight: 700;
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

/* Chart */
.chart-card {
  padding: 16px;
}

.chart-container {
  height: 300px;
}

/* Funds Table */
.funds-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.funds-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.funds-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 6px 0;
}

.funds-table :deep(.el-table__row) {
  cursor: pointer;
}

.funds-table :deep(.el-table__row:hover) {
  background: rgba(79, 142, 255, 0.06) !important;
}

.code-cell {
  font-size: 12px;
  color: #4f8eff;
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.name-cell {
  font-size: 13px;
  color: var(--text-primary);
}

.num-cell {
  font-size: 12px;
  color: var(--text-primary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.return-cell {
  font-size: 12px;
  font-weight: 600;
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.fund-count {
  font-size: 12px;
  color: var(--text-secondary);
}

.type-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 3px;
  font-size: 11px;
  font-weight: 500;
}

.type-1 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.type-3 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.type-4 { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }
.type-5 { background: rgba(168, 85, 247, 0.1); color: #a855f7; }
.type-6 { background: rgba(236, 72, 153, 0.1); color: #ec4899; }
.type-7 { background: rgba(20, 184, 166, 0.1); color: #14b8a6; }

@media (max-width: 1200px) {
  .info-highlight-row {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .info-highlight-row {
    grid-template-columns: 1fr;
  }

  .info-detail-grid {
    grid-template-columns: 1fr;
  }

  .metrics-row {
    grid-template-columns: 1fr;
  }
}
</style>