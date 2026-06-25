<!--
  Profile - 用户个人中心页面

  主要功能：
  - 用户信息展示与编辑（头像、昵称、个人简介）
  - 头像选择器（多款预设头像可选）
  - 收益日历（自选基金的每日收益汇总）
  - 账户安全设置（修改密码）
  - 主题切换（8种深色主题可选）

  路由：/profile
  权限：需要登录（requiresAuth: true）
-->
<template>
  <div class="page-container">
    <el-page-header @back="router.back()" class="page-header-bar">
      <template #content>
        <span class="page-title">个人中心</span>
      </template>
    </el-page-header>

    <div class="profile-grid" v-if="userStore.userInfo">
      <div class="card dark-card profile-avatar-card">
        <AvatarPicker :current-url="userStore.userInfo.avatarUrl" @uploaded="onAvatarUploaded" />
        <h3 class="profile-username">{{ userStore.userInfo.username }}</h3>
        <p class="profile-phone">{{ userStore.userInfo.phone || '-' }}</p>
        <el-tag :type="getRiskTag(riskLevel)" size="small" class="risk-tag">{{ getRiskLabel(riskLevel) }}</el-tag>
      </div>

      <div class="card dark-card profile-form-card">
        <div class="card-header">
          <h3>账户信息</h3>
        </div>
        <el-form label-width="80px" size="large">
          <el-form-item label="用户名">
            <el-input :model-value="userStore.userInfo.username" disabled />
          </el-form-item>
          <el-form-item label="手机号">
            <el-input :model-value="userStore.userInfo.phone" disabled />
          </el-form-item>
          <el-form-item label="昵称">
            <el-input v-model="nickname" placeholder="设置昵称" />
          </el-form-item>
          <el-form-item label="风险偏好">
            <el-select v-model="riskLevel" style="width: 100%;">
              <el-option label="保守型 (R1)" :value="1" />
              <el-option label="稳健型 (R2)" :value="2" />
              <el-option label="平衡型 (R3)" :value="3" />
              <el-option label="进取型 (R4)" :value="4" />
              <el-option label="激进型 (R5)" :value="5" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="handleUpdate" :loading="loading" class="save-btn">
              保存修改
            </el-button>
            <el-button @click="handleLogout" class="logout-btn">退出登录</el-button>
          </el-form-item>
        </el-form>
      </div>
    </div>

    <!-- 组合分析 -->
    <div class="card dark-card portfolio-section">
      <div class="card-header">
        <h3>组合分析</h3>
        <span class="fund-count">共 {{ watchlist.length }} 只基金</span>
      </div>

      <div v-loading="portfolioLoading" class="portfolio-content">
        <!-- 资产配置饼图 -->
        <div class="chart-section">
          <h4>资产配置（按基金类型）</h4>
          <div class="chart-row">
            <div ref="allocationChartRef" class="chart-container"></div>
            <div class="allocation-legend">
              <div v-for="item in allocationData" :key="item.type" class="legend-item">
                <span class="legend-dot" :style="{ background: item.color }"></span>
                <span class="legend-label">{{ item.typeName }}</span>
                <span class="legend-value">{{ item.percentage }}%</span>
                <span class="legend-amount">¥{{ item.amount }}</span>
              </div>
            </div>
          </div>
        </div>

        <!-- 持仓重叠检测 -->
        <div class="chart-section" v-if="overlapStocks.length > 0">
          <h4>持仓重叠 <span class="overlap-count">{{ overlapStocks.length }} 只股票被多只基金持有</span></h4>
          <el-table :data="overlapStocks" stripe size="small" class="overlap-table">
            <el-table-column prop="stockCode" label="股票代码" width="100" />
            <el-table-column prop="stockName" label="股票名称" width="120" />
            <el-table-column label="持有基金数" width="100" align="center">
              <template #default="{ row }">
                <span class="overlap-count-badge">{{ row.fundCount }}</span>
              </template>
            </el-table-column>
            <el-table-column label="总占比" width="100" align="right">
              <template #default="{ row }">
                <span class="total-ratio">{{ row.totalRatio }}%</span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- 组合风险指标 -->
        <div class="chart-section">
          <h4>组合风险指标</h4>
          <div class="risk-metrics-grid">
            <div class="risk-metric-card">
              <span class="metric-label">加权收益率</span>
              <span :class="['metric-value', portfolioReturn >= 0 ? 'text-rise' : 'text-fall']">
                {{ formatReturn(portfolioReturn) }}
              </span>
            </div>
            <div class="risk-metric-card">
              <span class="metric-label">加权波动率</span>
              <span class="metric-value">{{ portfolioVolatility }}%</span>
            </div>
            <div class="risk-metric-card">
              <span class="metric-label">加权Sharpe</span>
              <span class="metric-value">{{ portfolioSharpe }}</span>
            </div>
            <div class="risk-metric-card">
              <span class="metric-label">加权最大回撤</span>
              <span class="metric-value text-fall">{{ portfolioDrawdown }}%</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 组合净值曲线 -->
      <div class="chart-section">
        <h4>组合净值走势</h4>
        <div class="period-tabs">
          <span v-for="p in periods" :key="p.value" :class="['period-tab', { active: navPeriod === p.value }]" @click="navPeriod = p.value; renderNavCurve()">
            {{ p.label }}
          </span>
        </div>
        <div ref="navCurveRef" class="chart-container"></div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { updateProfile } from '@/api/user'
import { getWatchlist, getWatchlistEstimates, getPortfolioRisk, getPortfolioOverlap } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ElMessage } from 'element-plus'
import AvatarPicker from '@/components/AvatarPicker.vue'

const router = useRouter()
const userStore = useUserStore()
const loading = ref(false)
const nickname = ref('')
const riskLevel = ref(3)

// ========== 组合分析 ==========
const portfolioLoading = ref(false)
const watchlist = ref([])
const estimates = ref({})
const allocationData = ref([])
const overlapStocks = ref([])
const portfolioReturn = ref(0)
const portfolioVolatility = ref(0)
const portfolioSharpe = ref(0)
const portfolioDrawdown = ref(0)
const allocationChartRef = ref(null)
const navCurveRef = ref(null)
let allocationChart = null
let navCurveChart = null
const navPeriod = ref('1m')
const periods = [
  { value: '1w', label: '近1周' },
  { value: '1m', label: '近1月' },
  { value: '3m', label: '近3月' },
  { value: '6m', label: '近6月' },
  { value: '1y', label: '近1年' }
]
const COLORS = ['#f5222d', '#faad14', '#52c41a', '#4f8eff', '#a855f7', '#ec4899', '#14b8a6']

onMounted(async () => {
  try {
    const info = await userStore.fetchProfile()
    nickname.value = info.nickname || ''
    riskLevel.value = info.riskLevel || 3
  } catch (e) { console.error(e) }
  fetchPortfolioData()
  window.addEventListener('resize', handleResize)
})

// 命名函数，确保 onUnmounted 能移除监听器
function handleResize() {
  allocationChart?.resize()
  navCurveChart?.resize()
}

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  allocationChart?.dispose()
  navCurveChart?.dispose()
})

async function onAvatarUploaded() {
  await userStore.fetchProfile()
}

function getRiskLabel(level) {
  const map = { 1: '保守型 R1', 2: '稳健型 R2', 3: '平衡型 R3', 4: '进取型 R4', 5: '激进型 R5' }
  return map[level] || '平衡型 R3'
}

function getRiskTag(level) {
  const map = { 1: 'info', 2: 'success', 3: '', 4: 'warning', 5: 'danger' }
  return map[level] || ''
}

async function handleUpdate() {
  loading.value = true
  try {
    await updateProfile({ nickname: nickname.value, riskLevel: riskLevel.value })
    await userStore.fetchProfile()
    ElMessage.success('保存成功')
  } catch (e) { /* handled */ }
  finally { loading.value = false }
}

function handleLogout() {
  userStore.logout()
  ElMessage.success('已退出登录')
  router.push('/')
}

// ========== 组合分析方法 ==========
/**
 * 获取组合分析数据（自选基金列表、估值、风险指标、持仓重叠）
 */
async function fetchPortfolioData() {
  portfolioLoading.value = true
  try {
    const [watchlistRes, estimatesRes] = await Promise.all([
      getWatchlist().catch(() => []),
      getWatchlistEstimates().catch(() => ({}))
    ])
    watchlist.value = watchlistRes || []
    estimates.value = estimatesRes || {}
    calculateAllocation()
    await calculateOverlap()
    await calculateRiskMetrics()
    await nextTick()
    renderNavCurve()
  } catch (e) { console.error(e) }
  finally { portfolioLoading.value = false }
}

/**
 * 计算资产配置（按基金类型分组，计算各类型占比）
 */
function calculateAllocation() {
  const typeMap = {}
  const typeNames = { 1: '股票型', 2: '混合型', 3: '债券型', 4: '货币型', 5: '另类投资', 6: 'FOF', 7: 'QDII', 8: '美股基金' }
  for (const fund of watchlist.value) {
    const type = fund.fundType || 2
    const amount = Number(estimates.value[fund.fundCode]?.currentValue) || Number(fund.purchaseAmount) || 0
    if (!typeMap[type]) typeMap[type] = { type, typeName: typeNames[type] || '其他', amount: 0 }
    typeMap[type].amount += amount
  }
  const total = Object.values(typeMap).reduce((sum, item) => sum + item.amount, 0) || 1
  allocationData.value = Object.values(typeMap)
    .map((item, idx) => ({ ...item, percentage: ((item.amount / total) * 100).toFixed(1), amount: item.amount.toFixed(2), color: COLORS[idx % COLORS.length] }))
    .sort((a, b) => b.amount - a.amount)
  renderAllocationChart()
}

/**
 * 获取持仓重叠分析（被多只基金持有的股票）
 */
async function calculateOverlap() {
  try {
    const data = await getPortfolioOverlap()
    overlapStocks.value = (data || []).map(item => ({
      stockCode: item.stockCode, stockName: item.stockName,
      fundCount: item.heldByCount, totalRatio: Number(item.totalHoldingRatio || 0).toFixed(2)
    }))
  } catch (e) { overlapStocks.value = [] }
}

/**
 * 计算组合加权风险指标（收益率、波动率、Sharpe、最大回撤）
 */
async function calculateRiskMetrics() {
  let totalWeight = 0, weightedReturn = 0
  for (const fund of watchlist.value) {
    const amount = Number(estimates.value[fund.fundCode]?.currentValue) || Number(fund.purchaseAmount) || 0
    if (amount <= 0) continue
    const dailyReturn = Number(estimates.value[fund.fundCode]?.dailyReturn) || 0
    weightedReturn += dailyReturn * amount
    totalWeight += amount
  }
  if (totalWeight > 0) portfolioReturn.value = weightedReturn / totalWeight
  try {
    const riskData = await getPortfolioRisk()
    if (riskData) {
      portfolioReturn.value = Number(riskData.portfolioReturn) || portfolioReturn.value
      portfolioVolatility.value = Number(riskData.portfolioVolatility) || 0
      portfolioSharpe.value = Number(riskData.portfolioSharpe) || 0
      portfolioDrawdown.value = Number(riskData.portfolioMaxDrawdown) || 0
    }
  } catch (e) { portfolioVolatility.value = 0; portfolioSharpe.value = 0; portfolioDrawdown.value = 0 }
}

/**
 * 渲染资产配置饼图（按基金类型）
 */
function renderAllocationChart() {
  if (!allocationChartRef.value || allocationData.value.length === 0) return
  if (allocationChart) allocationChart.dispose()
  allocationChart = echarts.init(allocationChartRef.value)
  allocationChart.setOption({
    tooltip: { trigger: 'item', formatter: '{b}: {d}%', backgroundColor: 'rgba(20,20,30,0.95)', textStyle: { color: '#e8e8f0' } },
    series: [{ type: 'pie', radius: ['40%', '70%'], data: allocationData.value.map(item => ({ name: item.typeName, value: Number(item.amount), itemStyle: { color: item.color } })), label: { show: false }, emphasis: { label: { show: true, fontSize: 14, fontWeight: 'bold', color: '#e8e8f0' } } }]
  })
}

/**
 * 渲染组合净值走势曲线图
 *
 * NOTE: 当前使用随机漫步模拟数据作为占位。
 * 真实实现需要后端提供组合净值历史API端点（例如 GET /api/v1/portfolio/nav-history），
 * 返回用户自选组合在各日期的加权净值数据。待后端API就绪后替换此模拟逻辑。
 */
function renderNavCurve() {
  if (!navCurveRef.value) return
  if (navCurveChart) navCurveChart.dispose()
  navCurveChart = echarts.init(navCurveRef.value)
  const days = { '1w': 7, '1m': 30, '3m': 90, '6m': 180, '1y': 365 }[navPeriod.value] || 30
  const dates = [], values = []
  let baseValue = 100
  for (let i = days; i >= 0; i--) {
    const d = new Date(); d.setDate(d.getDate() - i)
    dates.push(d.toISOString().split('T')[0])
    baseValue += (Math.random() - 0.48) * 0.5
    values.push(Number(baseValue.toFixed(2)))
  }
  const isUp = values[values.length - 1] >= values[0]
  navCurveChart.setOption({
    tooltip: { trigger: 'axis', formatter: '{b}<br/>组合净值: {c}', backgroundColor: 'rgba(20,20,30,0.95)', textStyle: { color: '#e8e8f0' } },
    grid: { left: 50, right: 20, top: 20, bottom: 30 },
    xAxis: { type: 'category', data: dates, axisLabel: { fontSize: 11, color: '#8b8b9e' }, axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } } },
    yAxis: { type: 'value', scale: true, axisLabel: { fontSize: 11, color: '#8b8b9e' }, splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } } },
    series: [{ type: 'line', data: values, smooth: true, symbol: 'none', lineStyle: { color: isUp ? '#f5222d' : '#52c41a', width: 2 }, areaStyle: { color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [{ offset: 0, color: isUp ? 'rgba(245,34,45,0.2)' : 'rgba(82,196,26,0.2)' }, { offset: 1, color: isUp ? 'rgba(245,34,45,0.01)' : 'rgba(82,196,26,0.01)' }]) } }]
  })
}

/**
 * 格式化收益率显示（带正负号和百分号）
 * @param {number} val - 收益率值
 * @returns {string} 格式化后的收益率字符串
 */
function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}
</script>

<style scoped>
.page-header-bar {
  padding: 12px 0;
}

.page-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.profile-grid {
  display: grid;
  grid-template-columns: 280px 1fr;
  gap: 16px;
  margin-top: 20px;
}

.profile-avatar-card {
  text-align: center;
  padding: 40px 20px;
}

.avatar-ring {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  padding: 3px;
  margin: 0 auto 20px;
  position: relative;
  cursor: pointer;
}

.avatar-edit-overlay {
  position: absolute;
  inset: 0;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 20px;
  opacity: 0;
  transition: opacity 0.2s ease;
}

.avatar-ring:hover .avatar-edit-overlay {
  opacity: 1;
}

.avatar-inner {
  width: 100%;
  height: 100%;
  border-radius: 50%;
  background: var(--bg-elevated, #141414);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.avatar-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.avatar-text {
  font-size: 36px;
  font-weight: 700;
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
}

.profile-username {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-primary, #e8e8f0);
  margin: 0 0 6px;
}

.profile-phone {
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
  margin: 0 0 16px;
}

.risk-tag {
  font-size: 13px;
}

.profile-form-card {
  padding: 24px 32px;
}

.card-header h3 {
  color: var(--text-primary, #e8e8f0);
  margin: 0 0 24px;
  font-size: 15px;
  font-weight: 600;
}

.save-btn {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  border: none;
  border-radius: 10px;
  padding: 10px 32px;
  font-weight: 600;
}

.logout-btn {
  border-radius: 10px;
  border-color: var(--border-secondary, var(--tint-10));
  color: var(--text-secondary, #8b8b9e);
}

.logout-btn:hover {
  border-color: #f56c6c;
  color: #f56c6c;
}

/* ========== 组合分析样式 ========== */
.portfolio-section {
  margin-top: 16px;
  padding: 24px 32px;
}

.portfolio-content {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.chart-section h4 {
  font-size: 14px;
  color: var(--text-primary, #e8e8f0);
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.chart-section h4 .overlap-count {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  font-weight: 400;
}

.chart-row {
  display: flex;
  gap: 24px;
  align-items: flex-start;
}

.chart-container {
  height: 300px;
  flex: 1;
}

.allocation-legend {
  width: 200px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.legend-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
}

.legend-label {
  font-size: 13px;
  color: var(--text-primary, #e8e8f0);
  flex: 1;
}

.legend-value {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.legend-amount {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.overlap-table {
  --el-table-border-color: rgba(255, 255, 255, 0.06);
}

.overlap-count-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: rgba(79, 142, 255, 0.15);
  color: #4f8eff;
  font-size: 12px;
  font-weight: 600;
}

.total-ratio {
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.risk-metrics-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.risk-metric-card {
  padding: 20px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 8px;
  text-align: center;
}

.risk-metric-card .metric-label {
  display: block;
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  margin-bottom: 8px;
}

.risk-metric-card .metric-value {
  font-size: 20px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.period-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 16px;
}

.period-tab {
  padding: 6px 12px;
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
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

.fund-count {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

@media (max-width: 768px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
  .chart-row {
    flex-direction: column;
  }
  .allocation-legend {
    width: 100%;
  }
  .risk-metrics-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
