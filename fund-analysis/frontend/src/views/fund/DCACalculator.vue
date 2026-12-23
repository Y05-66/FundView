<!--
  DCACalculator - 基金定投计算器/回测页面

  主要功能：
  - 定投参数设置（定投金额、定投周期、定投日期、回测时间范围）
  - 定投回测计算（基于历史净值模拟定投收益）
  - 收益曲线图（定投成本 vs 市值走势）
  - 定投收益统计（总投入、当前市值、总收益、年化收益率）
  - 定投明细记录（每次买入的份额、净值、累计份额）

  路由：/funds/:code/dca
-->
<template>
  <div class="page-container dca-page">
    <div class="card dark-card">
      <div class="card-header">
        <h3>定投计算器</h3>
        <el-button link @click="router.back()">
          <el-icon><ArrowLeft /></el-icon> 返回
        </el-button>
      </div>

      <el-tabs v-model="activeTab" class="dca-tabs">
        <!-- 普通定投 -->
        <el-tab-pane label="普通定投" name="normal">
          <div class="dca-content">
            <!-- 输入参数 -->
            <div class="dca-params">
              <div class="param-item">
                <span class="param-label">基金代码</span>
                <el-input v-model="fundCode" placeholder="输入基金代码" clearable @blur="fetchFundInfo" />
              </div>
              <div class="param-item">
                <span class="param-label">基金名称</span>
                <span class="param-value">{{ fundName || '-' }}</span>
              </div>
              <div class="param-item">
                <span class="param-label">定投金额（元/期）</span>
                <el-input-number v-model="amount" :min="100" :step="100" />
              </div>
              <div class="param-item">
                <span class="param-label">定投周期</span>
                <el-select v-model="frequency">
                  <el-option label="每周" value="weekly" />
                  <el-option label="每两周" value="biweekly" />
                  <el-option label="每月" value="monthly" />
                </el-select>
              </div>
              <div class="param-item">
                <span class="param-label">定投时长</span>
                <el-select v-model="duration">
                  <el-option label="1年" :value="1" />
                  <el-option label="2年" :value="2" />
                  <el-option label="3年" :value="3" />
                  <el-option label="5年" :value="5" />
                </el-select>
              </div>
              <el-button type="primary" @click="calculate" :loading="calculating">
                开始计算
              </el-button>
            </div>

            <!-- 计算结果 -->
            <div v-if="result" class="dca-result">
              <div class="result-summary">
                <div class="summary-item">
                  <span class="summary-label">投入总金额</span>
                  <span class="summary-value">¥{{ result.totalInvestment.toLocaleString() }}</span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">期末市值</span>
                  <span class="summary-value" :class="result.finalValue >= result.totalInvestment ? 'text-rise' : 'text-fall'">
                    ¥{{ result.finalValue.toLocaleString() }}
                  </span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">累计收益</span>
                  <span :class="['summary-value', 'summary-profit', result.profit >= 0 ? 'text-rise' : 'text-fall']">
                    {{ result.profit >= 0 ? '+' : '' }}¥{{ result.profit.toLocaleString() }}
                  </span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">累计收益率</span>
                  <span :class="['summary-value', result.profitRate >= 0 ? 'text-rise' : 'text-fall']">
                    {{ result.profitRate >= 0 ? '+' : '' }}{{ result.profitRate.toFixed(2) }}%
                  </span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">年化收益率</span>
                  <span :class="['summary-value', result.annualizedRate >= 0 ? 'text-rise' : 'text-fall']">
                    {{ result.annualizedRate >= 0 ? '+' : '' }}{{ result.annualizedRate.toFixed(2) }}%
                  </span>
                </div>
              </div>

              <!-- 收益走势图 -->
              <div ref="chartRef" class="dca-chart"></div>

              <!-- 定投明细 -->
              <div class="dca-detail">
                <h4>定投明细</h4>
                <el-table :data="result.details" stripe size="small" max-height="300">
                  <el-table-column label="期数" width="60" align="center">
                    <template #default="{ $index }">{{ $index + 1 }}</template>
                  </el-table-column>
                  <el-table-column prop="date" label="日期" width="100" />
                  <el-table-column prop="nav" label="净值" width="80" align="right">
                    <template #default="{ row }">{{ Number(row.nav).toFixed(4) }}</template>
                  </el-table-column>
                  <el-table-column prop="shares" label="买入份额" width="100" align="right">
                    <template #default="{ row }">{{ Number(row.shares).toFixed(2) }}</template>
                  </el-table-column>
                  <el-table-column prop="totalShares" label="累计份额" width="100" align="right">
                    <template #default="{ row }">{{ Number(row.totalShares).toFixed(2) }}</template>
                  </el-table-column>
                  <el-table-column prop="value" label="市值" width="100" align="right">
                    <template #default="{ row }">¥{{ Number(row.value).toFixed(2) }}</template>
                  </el-table-column>
                </el-table>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- 智能定投 -->
        <el-tab-pane label="智能定投" name="smart">
          <div class="dca-content">
            <!-- Fund Input -->
            <div class="smart-fund-input">
              <div class="param-item">
                <span class="param-label">基金代码</span>
                <el-input v-model="smartCode" placeholder="输入基金代码" clearable @blur="fetchSmartFundInfo" />
              </div>
              <div class="param-item">
                <span class="param-label">基金名称</span>
                <span class="param-value">{{ smartFundName || '-' }}</span>
              </div>
            </div>

            <!-- Strategy Cards -->
            <div class="strategy-section">
              <span class="section-label">选择策略</span>
              <div class="strategy-grid">
                <div
                  v-for="s in strategies"
                  :key="s.key"
                  class="strategy-card"
                  :class="{ active: smartStrategy === s.key }"
                  @click="smartStrategy = s.key"
                >
                  <span class="strategy-icon">{{ s.icon }}</span>
                  <div class="strategy-info">
                    <span class="strategy-name">{{ s.name }}</span>
                    <span class="strategy-desc">{{ s.description }}</span>
                  </div>
                </div>
              </div>
            </div>

            <!-- Parameters -->
            <div class="smart-params">
              <div class="param-item" v-if="smartStrategy === 'valuation'">
                <span class="param-label">低估阈值（PE百分位）</span>
                <el-input-number v-model="smartParams.pe_low" :min="10" :max="50" :step="5" />
              </div>
              <div class="param-item" v-if="smartStrategy === 'valuation'">
                <span class="param-label">高估阈值（PE百分位）</span>
                <el-input-number v-model="smartParams.pe_high" :min="50" :max="90" :step="5" />
              </div>
              <div class="param-item" v-if="smartStrategy === 'ma'">
                <span class="param-label">均线天数</span>
                <el-input-number v-model="smartParams.ma_days" :min="60" :max="500" :step="10" />
              </div>
              <div class="param-item" v-if="smartStrategy === 'target'">
                <span class="param-label">目标收益率（%）</span>
                <el-input-number v-model="smartParams.target_return" :min="5" :max="50" :step="1" />
              </div>
              <div class="param-item" v-if="smartStrategy === 'drawdown'">
                <span class="param-label">回撤触发阈值（%）</span>
                <el-input-number v-model="smartParams.drawdown_pct" :min="5" :max="30" :step="1" />
              </div>
              <div class="param-item">
                <span class="param-label">基础金额（元/期）</span>
                <el-input-number v-model="smartParams.base_amount" :min="100" :step="100" />
              </div>
              <el-button type="primary" @click="runSmartBacktest" :loading="smartLoading">
                回测分析
              </el-button>
            </div>

            <!-- Smart Results -->
            <div v-if="smartResult" class="dca-result">
              <div class="result-summary">
                <div class="summary-item">
                  <span class="summary-label">投入总金额</span>
                  <span class="summary-value">¥{{ smartResult.totalInvestment.toLocaleString() }}</span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">期末市值</span>
                  <span class="summary-value" :class="smartResult.finalValue >= smartResult.totalInvestment ? 'text-rise' : 'text-fall'">
                    ¥{{ smartResult.finalValue.toLocaleString() }}
                  </span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">累计收益</span>
                  <span :class="['summary-value', smartResult.profit >= 0 ? 'text-rise' : 'text-fall']">
                    {{ smartResult.profit >= 0 ? '+' : '' }}¥{{ smartResult.profit.toLocaleString() }}
                  </span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">年化收益率</span>
                  <span :class="['summary-value', smartResult.annualizedRate >= 0 ? 'text-rise' : 'text-fall']">
                    {{ smartResult.annualizedRate >= 0 ? '+' : '' }}{{ smartResult.annualizedRate.toFixed(2) }}%
                  </span>
                </div>
                <div class="summary-item">
                  <span class="summary-label">最大回撤</span>
                  <span class="summary-value text-fall">
                    -{{ smartResult.maxDrawdown.toFixed(2) }}%
                  </span>
                </div>
              </div>

              <!-- Comparison Chart -->
              <div ref="smartChartRef" class="dca-chart"></div>

              <!-- Operations Detail -->
              <div class="dca-detail">
                <h4>操作明细</h4>
                <el-table :data="smartResult.details" stripe size="small" max-height="300">
                  <el-table-column label="期数" width="60" align="center">
                    <template #default="{ $index }">{{ $index + 1 }}</template>
                  </el-table-column>
                  <el-table-column prop="date" label="日期" width="100" />
                  <el-table-column prop="nav" label="净值" width="80" align="right">
                    <template #default="{ row }">{{ Number(row.nav).toFixed(4) }}</template>
                  </el-table-column>
                  <el-table-column prop="amount" label="投入金额" width="100" align="right">
                    <template #default="{ row }">¥{{ Number(row.amount).toFixed(0) }}</template>
                  </el-table-column>
                  <el-table-column prop="shares" label="买入份额" width="100" align="right">
                    <template #default="{ row }">{{ Number(row.shares).toFixed(2) }}</template>
                  </el-table-column>
                  <el-table-column prop="totalShares" label="累计份额" width="100" align="right">
                    <template #default="{ row }">{{ Number(row.totalShares).toFixed(2) }}</template>
                  </el-table-column>
                  <el-table-column prop="value" label="市值" width="100" align="right">
                    <template #default="{ row }">¥{{ Number(row.value).toFixed(2) }}</template>
                  </el-table-column>
                  <el-table-column prop="signal" label="信号" width="100" align="center">
                    <template #default="{ row }">
                      <el-tag
                        v-if="row.signal"
                        :type="row.signal === '加仓' ? 'danger' : row.signal === '减仓' ? 'success' : 'info'"
                        size="small"
                        effect="dark"
                      >{{ row.signal }}</el-tag>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getFundDetail, getFundNav, smartDcaBacktest } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ArrowLeft } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()

// ========== Tab State ==========
const activeTab = ref('normal')

// ========== Normal DCA ==========
const fundCode = ref(route.params.code || '')
const fundName = ref('')
const amount = ref(1000)
const frequency = ref('monthly')
const duration = ref(3)
const calculating = ref(false)
const result = ref(null)
const chartRef = ref(null)
let chart = null

/**
 * 获取基金基本信息，填充基金名称（普通定投模式）
 * 失焦基金代码输入框时触发
 */
async function fetchFundInfo() {
  if (!fundCode.value) return
  try {
    const info = await getFundDetail(fundCode.value)
    fundName.value = info?.fundName || ''
  } catch (e) {
    fundName.value = ''
  }
}

/**
 * 执行普通定投回测计算
 * 根据历史净值数据模拟按固定周期定投，计算总投入、期末市值、收益率、年化收益率等指标
 * 年化收益率公式：(期末市值 / 总投入) ^ (1 / 年数) - 1
 */
async function calculate() {
  if (!fundCode.value) return
  calculating.value = true
  try {
    // 获取历史净值数据
    const days = duration.value * 365
    const navRes = await getFundNav(fundCode.value, { size: days, page: 1 })
    const navList = (navRes.records || []).reverse()

    if (navList.length < 30) {
      alert('净值数据不足，无法计算')
      return
    }

    // 确定定投日期
    const intervalDays = {
      weekly: 7,
      biweekly: 14,
      monthly: 30
    }[frequency.value]

    const details = []
    let totalShares = 0
    let totalInvestment = 0
    let investCount = 0

    // 模拟定投
    for (let i = 0; i < navList.length; i += intervalDays) {
      const nav = navList[i]
      if (!nav || !nav.unitNav) continue

      const navValue = Number(nav.unitNav)
      if (navValue <= 0) continue

      const shares = amount.value / navValue
      totalShares += shares
      totalInvestment += amount.value
      investCount++

      details.push({
        date: nav.navDate,
        nav: navValue,
        shares,
        totalShares,
        value: totalShares * navValue
      })
    }

    if (details.length === 0) {
      alert('无法计算，请检查基金代码')
      return
    }

    // 计算最终收益
    const lastNav = Number(navList[navList.length - 1].unitNav)
    const finalValue = totalShares * lastNav
    const profit = finalValue - totalInvestment
    const profitRate = (profit / totalInvestment) * 100
    const years = details.length * intervalDays / 365
    const annualizedRate = (Math.pow(finalValue / totalInvestment, 1 / years) - 1) * 100

    result.value = {
      totalInvestment,
      finalValue,
      profit,
      profitRate,
      annualizedRate,
      details
    }

    await nextTick()
    renderChart()
  } catch (e) {
    console.error(e)
  } finally {
    calculating.value = false
  }
}

/**
 * 渲染普通定投收益走势图
 * 对比累计市值与累计投入两条曲线，展示定投收益变化过程
 */
function renderChart() {
  if (!chartRef.value || !result.value) return
  if (chart) chart.dispose()
  chart = echarts.init(chartRef.value)

  const dates = result.value.details.map(d => d.date)
  const values = result.value.details.map(d => Number(d.value.toFixed(2)))
  const investments = result.value.details.map((d, i) => (i + 1) * amount.value)

  chart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20,20,30,0.95)',
      textStyle: { color: '#e8e8f0' }
    },
    legend: {
      data: ['累计市值', '累计投入'],
      textStyle: { color: '#8b8b9e' },
      top: 0
    },
    grid: { left: 60, right: 20, top: 40, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: '#8b8b9e', formatter: '¥{value}' },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
    },
    series: [
      {
        name: '累计市值',
        type: 'line',
        data: values,
        smooth: true,
        symbol: 'none',
        lineStyle: { color: '#f5484d', width: 2 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(245,72,77,0.2)' },
            { offset: 1, color: 'rgba(245,72,77,0.01)' }
          ])
        }
      },
      {
        name: '累计投入',
        type: 'line',
        data: investments,
        smooth: true,
        symbol: 'none',
        lineStyle: { color: '#4f8eff', width: 2, type: 'dashed' }
      }
    ]
  })
}

// ========== Smart DCA ==========
const smartCode = ref(route.params.code || '')
const smartFundName = ref('')
const smartStrategy = ref('valuation')
const smartLoading = ref(false)
const smartResult = ref(null)
const smartChartRef = ref(null)
let smartChart = null

const strategies = [
  { key: 'valuation', name: '估值定投', icon: '📊', description: '根据估值水平调整投入金额' },
  { key: 'ma', name: '均线定投', icon: '📈', description: '根据均线偏离度调整投入' },
  { key: 'target', name: '目标止盈', icon: '🎯', description: '达到目标收益自动止盈' },
  { key: 'drawdown', name: '回撤补仓', icon: '📉', description: '大幅回撤时加仓' }
]

const smartParams = reactive({
  pe_low: 30,
  pe_high: 70,
  ma_days: 250,
  target_return: 15,
  drawdown_pct: 10,
  base_amount: 1000
})

/**
 * 获取基金基本信息，填充基金名称（智能定投模式）
 */
async function fetchSmartFundInfo() {
  if (!smartCode.value) return
  try {
    const info = await getFundDetail(smartCode.value)
    smartFundName.value = info?.fundName || ''
  } catch (e) {
    smartFundName.value = ''
  }
}

/**
 * 执行智能定投回测分析
 * 根据所选策略（估值/均线/目标止盈/回撤补仓）组装参数并调用后端回测接口
 * 支持策略：
 * - valuation: 估值定投（根据 PE 百分位调整投入金额）
 * - ma: 均线定投（根据均线偏离度调整投入）
 * - target: 目标止盈（达到目标收益自动止盈）
 * - drawdown: 回撤补仓（大幅回撤时加仓）
 */
async function runSmartBacktest() {
  if (!smartCode.value) return
  smartLoading.value = true
  try {
    const params = {}
    switch (smartStrategy.value) {
      case 'valuation':
        params.pe_low = smartParams.pe_low
        params.pe_high = smartParams.pe_high
        params.base_amount = smartParams.base_amount
        break
      case 'ma':
        params.ma_days = smartParams.ma_days
        params.base_amount = smartParams.base_amount
        break
      case 'target':
        params.target_return = smartParams.target_return
        params.base_amount = smartParams.base_amount
        break
      case 'drawdown':
        params.drawdown_pct = smartParams.drawdown_pct
        params.base_amount = smartParams.base_amount
        break
    }

    const res = await smartDcaBacktest(smartCode.value, smartStrategy.value, params)
    smartResult.value = res

    await nextTick()
    renderSmartChart()
  } catch (e) {
    console.error('Smart DCA backtest failed:', e)
    alert('回测失败，请检查基金代码或稍后重试')
  } finally {
    smartLoading.value = false
  }
}

/**
 * 渲染智能定投对比走势图
 * 展示智能定投市值、累计投入曲线，若存在普通定投数据则叠加对比
 */
function renderSmartChart() {
  if (!smartChartRef.value || !smartResult.value) return
  if (smartChart) smartChart.dispose()
  smartChart = echarts.init(smartChartRef.value)

  const details = smartResult.value.details || []
  const dates = details.map(d => d.date)
  const smartValues = details.map(d => Number(d.value).toFixed(2))
  const investments = details.map(d => Number(d.cumulativeAmount).toFixed(2))

  // Use normal DCA comparison if available
  const normalValues = smartResult.value.normalDetails
    ? smartResult.value.normalDetails.map(d => Number(d.value).toFixed(2))
    : null

  const series = [
    {
      name: '智能定投市值',
      type: 'line',
      data: smartValues,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: '#f5484d', width: 2 },
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(245,72,77,0.2)' },
          { offset: 1, color: 'rgba(245,72,77,0.01)' }
        ])
      }
    },
    {
      name: '累计投入',
      type: 'line',
      data: investments,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: '#4f8eff', width: 2, type: 'dashed' }
    }
  ]

  const legendData = ['智能定投市值', '累计投入']

  if (normalValues) {
    series.push({
      name: '普通定投市值',
      type: 'line',
      data: normalValues,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: '#a855f7', width: 2, type: 'dotted' }
    })
    legendData.push('普通定投市值')
  }

  smartChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20,20,30,0.95)',
      textStyle: { color: '#e8e8f0' }
    },
    legend: {
      data: legendData,
      textStyle: { color: '#8b8b9e' },
      top: 0
    },
    grid: { left: 60, right: 20, top: 40, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
    },
    yAxis: {
      type: 'value',
      axisLabel: { color: '#8b8b9e', formatter: '¥{value}' },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
    },
    series
  })
}

// ========== Lifecycle ==========

/** 窗口大小变化时重绘所有图表 */
function handleResize() {
  chart?.resize()
  smartChart?.resize()
}

onMounted(() => {
  if (fundCode.value) fetchFundInfo()
  if (smartCode.value) fetchSmartFundInfo()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  chart?.dispose()
  smartChart?.dispose()
  window.removeEventListener('resize', handleResize)
})
</script>

<style scoped>
.dca-page {
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --rise-color: var(--up-color, #f5484d);
  --fall-color: var(--down-color, #00c978);
  --border-color: rgba(255, 255, 255, 0.06);
}

.dca-content {
  display: flex;
  flex-direction: column;
  gap: 24px;
  padding: 20px 0;
}

/* Tabs */
.dca-tabs :deep(.el-tabs__header) {
  margin: 0;
  padding: 0 20px;
}

.dca-tabs :deep(.el-tabs__nav-wrap::after) {
  background: var(--border-color);
}

.dca-tabs :deep(.el-tabs__item) {
  color: var(--text-secondary);
  font-size: 14px;
}

.dca-tabs :deep(.el-tabs__item.is-active) {
  color: #4f8eff;
}

.dca-tabs :deep(.el-tabs__active-bar) {
  background: #4f8eff;
}

.dca-params,
.smart-params {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  align-items: flex-end;
}

.param-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.param-label {
  font-size: 13px;
  color: var(--text-secondary);
}

.param-value {
  font-size: 14px;
  color: var(--text-primary);
  font-weight: 500;
}

.dca-result {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.result-summary {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 16px;
}

.summary-item {
  text-align: center;
  padding: 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
}

.summary-label {
  display: block;
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 8px;
}

.summary-value {
  font-size: 18px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.dca-chart {
  height: 300px;
}

.dca-detail h4 {
  font-size: 14px;
  color: var(--text-primary);
  margin-bottom: 12px;
}

/* Smart DCA Styles */
.smart-fund-input {
  display: flex;
  gap: 16px;
  align-items: flex-end;
}

.strategy-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.section-label {
  font-size: 13px;
  color: var(--text-secondary);
  font-weight: 500;
}

.strategy-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
}

.strategy-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px;
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid var(--border-color);
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.strategy-card:hover {
  background: rgba(255, 255, 255, 0.04);
  border-color: rgba(255, 255, 255, 0.1);
}

.strategy-card.active {
  background: rgba(79, 142, 255, 0.08);
  border-color: rgba(79, 142, 255, 0.4);
  box-shadow: 0 0 0 1px rgba(79, 142, 255, 0.2);
}

.strategy-icon {
  font-size: 28px;
  flex-shrink: 0;
}

.strategy-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.strategy-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.strategy-desc {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.text-rise { color: var(--up-color, #f5484d); }
.text-fall { color: var(--down-color, #00c978); }

/* 响应式 */
@media (max-width: 768px) {
  .result-summary {
    grid-template-columns: repeat(2, 1fr);
  }

  .strategy-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .smart-fund-input {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>