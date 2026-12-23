<!--
  模拟交易页面

  功能：
  - 虚拟账户管理（初始资金100万）
  - 基金买入/卖出（含手续费计算，T+1/T+2确认）
  - 持仓列表（实时市值、盈亏）
  - 收益曲线图（ECharts，支持1月/3月/6月/1年切换）
  - 绩效分析（胜率、最大回撤、平均持仓天数）
  - 交易历史（分页）

  路由：/simulation
  权限：需要登录（requiresAuth: true）
-->
<template>
  <div class="simulation-page">
    <!-- 账户概览 -->
    <div class="account-overview dark-card">
      <div class="overview-header">
        <h2>模拟交易</h2>
        <div class="actions">
          <el-button v-if="!account" type="primary" @click="showCreateDialog = true">
            创建模拟账户
          </el-button>
          <el-button v-else type="danger" plain @click="handleReset" size="small">
            重置账户
          </el-button>
        </div>
      </div>

      <div v-if="account" class="stats-grid">
        <div class="stat-item">
          <div class="stat-label">总资产</div>
          <div class="stat-value">{{ formatMoney(account.totalAssets) }}</div>
        </div>
        <div class="stat-item">
          <div class="stat-label">可用余额</div>
          <div class="stat-value">{{ formatMoney(account.cashBalance) }}</div>
        </div>
        <div class="stat-item">
          <div class="stat-label">持仓市值</div>
          <div class="stat-value">{{ formatMoney(totalPositionValue) }}</div>
        </div>
        <div class="stat-item">
          <div class="stat-label">总盈亏</div>
          <div class="stat-value" :class="account.totalProfit >= 0 ? 'text-rise' : 'text-fall'">
            {{ account.totalProfit >= 0 ? '+' : '' }}{{ formatMoney(account.totalProfit) }}
          </div>
        </div>
        <div class="stat-item">
          <div class="stat-label">收益率</div>
          <div class="stat-value" :class="(account.totalReturnRate ?? 0) >= 0 ? 'text-rise' : 'text-fall'">
            {{ ((account.totalReturnRate ?? 0) * 100).toFixed(2) }}%
          </div>
        </div>
        <div class="stat-item">
          <div class="stat-label">持仓数</div>
          <div class="stat-value">{{ positions.length }}</div>
        </div>
      </div>
    </div>

    <template v-if="account">
      <!-- 收益曲线 -->
      <div class="chart-section dark-card">
        <div class="section-header">
          <h3>收益曲线</h3>
          <el-radio-group v-model="curveDays" size="small" @change="fetchEquityCurve">
            <el-radio-button :value="30">1月</el-radio-button>
            <el-radio-button :value="90">3月</el-radio-button>
            <el-radio-button :value="180">6月</el-radio-button>
            <el-radio-button :value="365">1年</el-radio-button>
          </el-radio-group>
        </div>
        <div ref="equityChartRef" class="chart-container"></div>
      </div>

      <!-- 收益日历 -->
      <div class="calendar-section dark-card">
        <div class="section-header">
          <h3>收益日历</h3>
          <div class="calendar-nav">
            <el-button size="small" circle @click="onCalendarMonthChange(-1)">‹</el-button>
            <span class="calendar-title">{{ calendarYear }}年{{ calendarMonth }}月</span>
            <el-button size="small" circle @click="onCalendarMonthChange(1)">›</el-button>
          </div>
        </div>
        <div class="calendar-summary">
          <div class="summary-item">
            <span class="summary-label">月收益</span>
            <span class="summary-value" :class="calendarData.monthProfit >= 0 ? 'text-rise' : 'text-fall'">
              {{ calendarData.monthProfit >= 0 ? '+' : '' }}{{ formatMoney(calendarData.monthProfit) }}
            </span>
          </div>
          <div class="summary-item">
            <span class="summary-label">盈利天数</span>
            <span class="summary-value text-rise">{{ calendarData.profitableDays }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-label">亏损天数</span>
            <span class="summary-value text-fall">{{ calendarData.lossDays }}</span>
          </div>
        </div>
        <div class="calendar-weekdays">
          <span v-for="w in weekdays" :key="w" class="weekday">{{ w }}</span>
        </div>
        <div class="calendar-grid">
          <div v-for="(cell, idx) in calendarCells" :key="idx" class="calendar-cell" :class="{ empty: cell.empty, 'has-data': cell.hasData }">
            <span v-if="cell.day" class="cell-day">{{ cell.day }}</span>
            <span v-if="cell.hasData && cell.profit != null" class="cell-profit" :class="cell.profit >= 0 ? 'text-rise' : 'text-fall'">
              {{ cell.profit >= 0 ? '+' : '' }}{{ Number(cell.profit).toFixed(0) }}
            </span>
          </div>
        </div>
      </div>

      <!-- 持仓列表 -->
      <div class="positions-section dark-card">
        <div class="section-header">
          <h3>当前持仓</h3>
          <el-button type="primary" size="small" @click="showBuyDialog = true">
            买入基金
          </el-button>
        </div>

        <el-table :data="positions" stripe style="width: 100%"
          :header-cell-style="{ background: 'var(--bg-secondary)', color: 'var(--text-primary)' }"
          :cell-style="{ background: 'var(--bg-secondary)', color: 'var(--text-primary)' }">
          <el-table-column prop="fundCode" label="代码" width="100" />
          <el-table-column prop="fundName" label="基金名称" min-width="150" show-overflow-tooltip />
          <el-table-column label="持有份额" width="120" align="right">
            <template #default="{ row }">
              {{ (row.totalShares ?? 0).toFixed(2) }}
            </template>
          </el-table-column>
          <el-table-column label="成本净值" width="100" align="right">
            <template #default="{ row }">
              {{ (row.avgCostNav ?? 0).toFixed(4) }}
            </template>
          </el-table-column>
          <el-table-column label="最新净值" width="100" align="right">
            <template #default="{ row }">
              {{ (row.latestNav ?? 0).toFixed(4) }}
            </template>
          </el-table-column>
          <el-table-column label="市值" width="120" align="right">
            <template #default="{ row }">
              {{ formatMoney(row.marketValue) }}
            </template>
          </el-table-column>
          <el-table-column label="盈亏" width="120" align="right">
            <template #default="{ row }">
              <span :class="row.unrealizedProfit >= 0 ? 'text-rise' : 'text-fall'">
                {{ row.unrealizedProfit >= 0 ? '+' : '' }}{{ formatMoney(row.unrealizedProfit) }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="收益率" width="100" align="right">
            <template #default="{ row }">
              <span :class="(row.unrealizedReturnRate ?? 0) >= 0 ? 'text-rise' : 'text-fall'">
                {{ (row.unrealizedReturnRate ?? 0).toFixed(2) }}%
              </span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link size="small" @click="openBuyDialog(row)">加仓</el-button>
              <el-button type="danger" link size="small" @click="openSellDialog(row)">卖出</el-button>
              <el-button type="primary" link size="small" @click="goToDetail(row.fundCode)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <!-- 绩效报告 -->
      <div class="report-section dark-card">
        <div class="section-header">
          <h3>绩效分析</h3>
        </div>
        <div v-if="report" class="report-grid">
          <div class="report-item">
            <div class="report-label">总交易次数</div>
            <div class="report-value">{{ report.totalTrades }}</div>
          </div>
          <div class="report-item">
            <div class="report-label">买入/卖出</div>
            <div class="report-value">{{ report.buyTrades }} / {{ report.sellTrades }}</div>
          </div>
          <div class="report-item">
            <div class="report-label">胜率</div>
            <div class="report-value" :class="(report.winRate ?? 0) >= 50 ? 'text-rise' : 'text-fall'">
              {{ report.winRate ?? 0 }}%
            </div>
          </div>
          <div class="report-item">
            <div class="report-label">盈利/亏损笔数</div>
            <div class="report-value">
              <span class="text-rise">{{ report.winningTrades }}</span> /
              <span class="text-fall">{{ report.losingTrades }}</span>
            </div>
          </div>
          <div class="report-item">
            <div class="report-label">已实现盈亏</div>
            <div class="report-value" :class="report.totalRealizedProfit >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatMoney(report.totalRealizedProfit) }}
            </div>
          </div>
          <div class="report-item">
            <div class="report-label">平均每笔盈亏</div>
            <div class="report-value" :class="report.avgProfitPerTrade >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatMoney(report.avgProfitPerTrade) }}
            </div>
          </div>
          <div class="report-item">
            <div class="report-label">最大回撤</div>
            <div class="report-value text-fall">-{{ (report.maxDrawdown ?? 0).toFixed(2) }}%</div>
          </div>
          <div class="report-item">
            <div class="report-label">平均持仓天数</div>
            <div class="report-value">{{ report.avgHoldingDays ?? 0 }}天</div>
          </div>
          <div class="report-item">
            <div class="report-label">参与基金数</div>
            <div class="report-value">{{ report.uniqueFunds }}</div>
          </div>
        </div>
      </div>

      <!-- 交易历史 -->
      <div class="trades-section dark-card">
        <div class="section-header">
          <h3>交易历史</h3>
        </div>
        <el-table :data="trades" stripe style="width: 100%"
          :header-cell-style="{ background: 'var(--bg-secondary)', color: 'var(--text-primary)' }"
          :cell-style="{ background: 'var(--bg-secondary)', color: 'var(--text-primary)' }">
          <el-table-column label="时间" width="170">
            <template #default="{ row }">
              {{ formatTime(row.tradeTime) }}
            </template>
          </el-table-column>
          <el-table-column label="类型" width="80">
            <template #default="{ row }">
              <el-tag :type="row.tradeType === 'buy' ? 'danger' : 'success'" size="small">
                {{ row.tradeType === 'buy' ? '买入' : '卖出' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="fundCode" label="代码" width="100" />
          <el-table-column prop="fundName" label="基金名称" min-width="150" show-overflow-tooltip />
          <el-table-column label="金额" width="120" align="right">
            <template #default="{ row }">
              {{ formatMoney(row.tradeAmount) }}
            </template>
          </el-table-column>
          <el-table-column label="份额" width="120" align="right">
            <template #default="{ row }">
              {{ (row.tradeShares ?? 0).toFixed(4) }}
            </template>
          </el-table-column>
          <el-table-column label="净值" width="100" align="right">
            <template #default="{ row }">
              {{ (row.tradeNav ?? 0).toFixed(4) }}
            </template>
          </el-table-column>
          <el-table-column label="手续费" width="100" align="right">
            <template #default="{ row }">
              {{ (row.fee ?? 0).toFixed(2) }}
            </template>
          </el-table-column>
        </el-table>
        <div v-if="tradesTotal > tradesPageSize" class="pagination-wrapper">
          <el-pagination
            v-model:current-page="tradesPage"
            :page-size="tradesPageSize"
            :total="tradesTotal"
            layout="prev, pager, next"
            @current-change="fetchTrades"
          />
        </div>
      </div>
    </template>

    <!-- 买入弹窗 -->
    <el-dialog v-model="showBuyDialog" title="模拟买入" width="400px" :close-on-click-modal="false">
      <el-form label-width="80px">
        <el-form-item label="基金代码">
          <el-input v-model="buyForm.fundCode" placeholder="请输入基金代码" />
        </el-form-item>
        <el-form-item label="买入金额">
          <el-input-number v-model="buyForm.amount" :min="10" :step="1000" :precision="2" style="width: 100%" />
          <div class="form-tip">可用余额: {{ formatMoney(account?.cashBalance) }}</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showBuyDialog = false">取消</el-button>
        <el-button type="primary" @click="handleBuy" :loading="buying">确认买入</el-button>
      </template>
    </el-dialog>

    <!-- 卖出弹窗 -->
    <el-dialog v-model="showSellDialog" title="模拟卖出" width="400px" :close-on-click-modal="false">
      <el-form label-width="80px">
        <el-form-item label="基金">
          <div>{{ sellForm.fundName }} ({{ sellForm.fundCode }})</div>
        </el-form-item>
        <el-form-item label="持有份额">
          <div>{{ sellForm.maxShares?.toFixed(4) }}</div>
        </el-form-item>
        <el-form-item label="卖出份额">
          <el-input-number v-model="sellForm.shares" :min="0.0001" :max="sellForm.maxShares"
            :step="100" :precision="4" style="width: 100%" />
          <div class="form-tip">
            预计到账: {{ formatMoney(sellForm.shares * (sellForm.latestNav || 0)) }}
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showSellDialog = false">取消</el-button>
        <el-button type="primary" @click="handleSell" :loading="selling">确认卖出</el-button>
      </template>
    </el-dialog>

    <!-- 创建账户弹窗 -->
    <el-dialog v-model="showCreateDialog" title="创建模拟账户" width="400px" :close-on-click-modal="false">
      <el-form label-width="80px">
        <el-form-item label="初始资金">
          <el-input-number v-model="initialBalance" :min="1000" :max="100000000" :step="100000" :precision="2" style="width: 100%" />
          <div class="form-tip">自定义虚拟初始资金，上限1亿元</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreateDialog = false">取消</el-button>
        <el-button type="primary" @click="handleCreateAccount" :loading="creating">确认创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import echarts from '@/utils/echarts'
import {
  getSimAccount, createSimAccount, simBuy, simSell,
  getSimTrades, getSimEquityCurve, getSimReport, resetSimAccount,
  getSimProfitCalendar
} from '@/api/fund'

const router = useRouter()

// ========== 账户数据 ==========
/** 模拟账户信息 */
const account = ref(null)
/** 当前持仓列表 */
const positions = ref([])
/** 创建账户加载状态 */
const creating = ref(false)

// ========== 收益曲线 ==========
/** 收益曲线图表容器引用 */
const equityChartRef = ref(null)
/** 收益曲线时间跨度（天数） */
const curveDays = ref(180)
/** 收益曲线快照数据 */
const equityCurve = ref([])
let equityChart = null

/**
 * 计算持仓总市值
 * @returns {number} 所有持仓的市值之和
 */
const totalPositionValue = computed(() => {
  return positions.value.reduce((sum, p) => sum + (p.marketValue || 0), 0)
})

// ========== 交易历史 ==========
const trades = ref([])
const tradesPage = ref(1)
const tradesPageSize = 20
const tradesTotal = ref(0)

// ========== 绩效报告 ==========
const report = ref(null)

// ========== 收益日历 ==========
const calendarYear = ref(new Date().getFullYear())
const calendarMonth = ref(new Date().getMonth() + 1)
/** 当月收益日历数据（含每日盈亏、月收益、盈亏天数统计） */
const calendarData = ref({ days: {}, monthProfit: 0, profitableDays: 0, lossDays: 0, totalDays: 0 })
const weekdays = ['一', '二', '三', '四', '五', '六', '日']

// ========== 买入弹窗 ==========
const showBuyDialog = ref(false)
const buyForm = ref({ fundCode: '', amount: 10000 })
const buying = ref(false)

// ========== 卖出弹窗 ==========
const showSellDialog = ref(false)
const sellForm = ref({ fundCode: '', fundName: '', maxShares: 0, latestNav: 0, shares: 0 })
const selling = ref(false)

// ========== 创建账户弹窗 ==========
const showCreateDialog = ref(false)
/** 初始资金额度 */
const initialBalance = ref(1000000)

/**
 * 格式化金额为带千分位的人民币字符串
 * @param {number} val - 金额值
 * @returns {string} 格式化后的金额，如 ¥1,000,000.00
 */
const formatMoney = (val) => {
  if (val == null) return '¥0.00'
  return '¥' + Number(val).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/**
 * 格式化 ISO 时间字符串为可读格式
 * @param {string} time - ISO 时间字符串
 * @returns {string} 格式化后的时间，如 2026-06-15 14:30:00
 */
const formatTime = (time) => {
  if (!time) return ''
  return time.replace('T', ' ').substring(0, 19)
}

/**
 * 获取模拟账户及持仓数据
 * 账户不存在时静默处理（清空数据）
 */
const fetchAccount = async () => {
  try {
    const data = await getSimAccount()
    if (data) {
      account.value = data.account
      positions.value = data.positions || []
    }
  } catch (e) {
    // 账户不存在
    account.value = null
    positions.value = []
  }
}

/**
 * 创建模拟账户
 * 使用自定义初始资金创建，成功后自动刷新账户数据
 */
const handleCreateAccount = async () => {
  creating.value = true
  try {
    const data = await createSimAccount(initialBalance.value)
    account.value = data
    showCreateDialog.value = false
    ElMessage.success('模拟账户创建成功')
    fetchAccount()
  } catch (e) {
    ElMessage.error('创建失败: ' + (e.message || '未知错误'))
  } finally {
    creating.value = false
  }
}

/**
 * 获取收益曲线快照数据并渲染图表
 * 支持 30/90/180/365 天时间跨度
 */
const fetchEquityCurve = async () => {
  try {
    const data = await getSimEquityCurve(curveDays.value)
    equityCurve.value = data || []
    renderEquityChart()
  } catch (e) {
    console.error('获取收益曲线失败', e)
  }
}

/**
 * 渲染收益曲线 ECharts 图表
 * 展示账户资产随时间变化的趋势线（带渐变面积填充）
 */
const renderEquityChart = () => {
  if (!equityChartRef.value || equityCurve.value.length === 0) return

  if (!equityChart) {
    equityChart = echarts.init(equityChartRef.value)
  }

  const dates = equityCurve.value.map(s => s.snapshotDate)
  const assets = equityCurve.value.map(s => Number(s.totalAssets))

  const textColor = getComputedStyle(document.documentElement).getPropertyValue('--text-secondary').trim() || '#8b8b9e'
  const borderColor = getComputedStyle(document.documentElement).getPropertyValue('--border-color').trim() || 'rgba(200,200,220,0.06)'

  equityChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(0,0,0,0.85)',
      borderColor: borderColor,
      textStyle: { color: '#e8e8f0' },
      formatter: (params) => {
        let result = `<div style="font-size:12px">${params[0].axisValue}</div>`
        params.forEach(p => {
          result += `<div>${p.marker} ${p.seriesName}: ¥${Number(p.value).toLocaleString('zh-CN', { maximumFractionDigits: 0 })}</div>`
        })
        return result
      }
    },
    legend: {
      data: ['账户资产'],
      textStyle: { color: textColor }
    },
    grid: { left: '3%', right: '4%', bottom: '3%', containLabel: true },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { color: textColor, fontSize: 11 },
      axisLine: { lineStyle: { color: borderColor } }
    },
    yAxis: {
      type: 'value',
      axisLabel: {
        color: textColor,
        formatter: (val) => '¥' + (val / 10000).toFixed(0) + '万'
      },
      splitLine: { lineStyle: { color: borderColor } }
    },
    series: [{
      name: '账户资产',
      type: 'line',
      data: assets,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: '#4f8eff', width: 2 },
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(79,142,255,0.3)' },
          { offset: 1, color: 'rgba(79,142,255,0.05)' }
        ])
      }
    }]
  })
}

/**
 * 分页获取交易历史记录
 */
const fetchTrades = async () => {
  try {
    const data = await getSimTrades({ page: tradesPage.value, size: tradesPageSize })
    trades.value = data.records || []
    tradesTotal.value = data.total || 0
  } catch (e) {
    console.error('获取交易历史失败', e)
  }
}

/**
 * 获取绩效分析报告（胜率、最大回撤、平均持仓天数等）
 */
const fetchReport = async () => {
  try {
    report.value = await getSimReport()
  } catch (e) {
    console.error('获取绩效报告失败', e)
  }
}

/**
 * 获取指定月份的收益日历数据
 */
const fetchCalendar = async () => {
  try {
    const data = await getSimProfitCalendar(calendarYear.value, calendarMonth.value)
    calendarData.value = data || { days: {}, monthProfit: 0, profitableDays: 0, lossDays: 0, totalDays: 0 }
  } catch (e) {
    console.error('获取收益日历失败', e)
  }
}

/**
 * 计算收益日历的网格单元
 * 填充前置空白（对齐周一）并关联每日盈亏数据
 * @returns {Array<Object>} 日历单元格数组
 */
const calendarCells = computed(() => {
  const year = calendarYear.value
  const month = calendarMonth.value
  const firstDay = new Date(year, month - 1, 1)
  const lastDay = new Date(year, month, 0)
  const daysInMonth = lastDay.getDate()
  // 周一=0, 周日=6
  let startWeekday = firstDay.getDay() - 1
  if (startWeekday < 0) startWeekday = 6

  const cells = []
  // 填充前置空白
  for (let i = 0; i < startWeekday; i++) {
    cells.push({ day: 0, empty: true })
  }
  // 填充日期
  for (let d = 1; d <= daysInMonth; d++) {
    const dateStr = `${year}-${String(month).padStart(2, '0')}-${String(d).padStart(2, '0')}`
    const dayData = calendarData.value.days[dateStr]
    cells.push({
      day: d,
      date: dateStr,
      profit: dayData?.profit,
      profitRate: dayData?.profitRate,
      hasData: dayData?.hasData || false
    })
  }
  return cells
})

/**
 * 收益日历月份切换
 * @param {number} delta - 月份偏移量（-1 或 +1）
 */
const onCalendarMonthChange = (delta) => {
  let m = calendarMonth.value + delta
  let y = calendarYear.value
  if (m < 1) { m = 12; y-- }
  if (m > 12) { m = 1; y++ }
  calendarYear.value = y
  calendarMonth.value = m
  fetchCalendar()
}

/**
 * 执行模拟买入操作
 * 校验基金代码和金额后调用买入 API，成功后刷新账户、交易、绩效、曲线数据
 */
const handleBuy = async () => {
  if (!buyForm.value.fundCode) {
    ElMessage.warning('请输入基金代码')
    return
  }
  if (!buyForm.value.amount || buyForm.value.amount <= 0) {
    ElMessage.warning('请输入有效的买入金额')
    return
  }
  buying.value = true
  try {
    const result = await simBuy(buyForm.value.fundCode, buyForm.value.amount)
    ElMessage.success(`买入成功: ${result.fundName}，份额 ${result.shares}`)
    showBuyDialog.value = false
    buyForm.value = { fundCode: '', amount: 10000 }
    fetchAccount()
    fetchTrades()
    fetchReport()
    fetchEquityCurve()
  } catch (e) {
    ElMessage.error('买入失败: ' + (e.response?.data?.message || e.message || '未知错误'))
  } finally {
    buying.value = false
  }
}

/**
 * 打开买入弹窗（加仓模式），自动填入基金代码
 * @param {Object} row - 持仓行数据
 */
const openBuyDialog = (row) => {
  buyForm.value.fundCode = row.fundCode
  buyForm.value.amount = 10000
  showBuyDialog.value = true
}

/**
 * 打开卖出弹窗，回填持仓信息（默认卖出全部份额）
 * @param {Object} row - 持仓行数据
 */
const openSellDialog = (row) => {
  sellForm.value = {
    fundCode: row.fundCode,
    fundName: row.fundName,
    maxShares: Number(row.totalShares),
    latestNav: Number(row.latestNav),
    shares: Number(row.totalShares) // 默认全部卖出
  }
  showSellDialog.value = true
}

/**
 * 执行模拟卖出操作
 * 校验卖出份额后调用卖出 API，成功后刷新所有相关数据
 */
const handleSell = async () => {
  if (!sellForm.value.shares || sellForm.value.shares <= 0) {
    ElMessage.warning('请输入有效的卖出份额')
    return
  }
  selling.value = true
  try {
    const result = await simSell(sellForm.value.fundCode, sellForm.value.shares)
    ElMessage.success(`卖出成功: ${result.fundName}，到账 ¥${result.sellAmount}`)
    showSellDialog.value = false
    fetchAccount()
    fetchTrades()
    fetchReport()
    fetchEquityCurve()
  } catch (e) {
    ElMessage.error('卖出失败: ' + (e.response?.data?.message || e.message || '未知错误'))
  } finally {
    selling.value = false
  }
}

/**
 * 重置模拟账户（二次确认后清空所有交易记录和持仓）
 */
const handleReset = async () => {
  try {
    await ElMessageBox.confirm('确定要重置模拟账户吗？所有交易记录将被清空。', '确认重置', {
      confirmButtonText: '确定重置',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await resetSimAccount()
    ElMessage.success('账户已重置')
    fetchAccount()
    fetchTrades()
    fetchReport()
    fetchEquityCurve()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error('重置失败')
    }
  }
}

/**
 * 跳转到基金详情页
 * @param {string} code - 基金代码
 */
const goToDetail = (code) => {
  router.push(`/funds/${code}`)
}

/** 窗口大小变化时重绘收益曲线图表 */
const handleResize = () => {
  equityChart?.resize()
}

onMounted(() => {
  fetchAccount()
  fetchTrades()
  fetchReport()
  fetchEquityCurve()
  fetchCalendar()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  equityChart?.dispose()
})
</script>

<style scoped>
.simulation-page {
  max-width: 1400px;
  margin: 0 auto;
}

.dark-card {
  background: var(--bg-primary, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a4a);
  border-radius: 10px;
  padding: 20px;
  margin-bottom: 16px;
}

.overview-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.overview-header h2 {
  margin: 0;
  font-size: 20px;
  color: var(--text-primary, #fff);
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 20px;
}

.stat-item {
  text-align: center;
}

.stat-label {
  font-size: 12px;
  color: var(--text-secondary, #999);
  margin-bottom: 8px;
}

.stat-value {
  font-size: 20px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
  color: var(--text-primary, #fff);
}

.text-rise {
  color: var(--up-color, #f5484d) !important;
}

.text-fall {
  color: var(--down-color, #00c978) !important;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.section-header h3 {
  margin: 0;
  font-size: 15px;
  color: var(--text-primary, #fff);
}

.chart-container {
  width: 100%;
  height: 300px;
}

.report-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 16px;
}

.report-item {
  padding: 16px;
  background: var(--bg-secondary, #16162a);
  border-radius: 8px;
  text-align: center;
}

.report-label {
  font-size: 12px;
  color: var(--text-secondary, #999);
  margin-bottom: 8px;
}

.report-value {
  font-size: 18px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
  color: var(--text-primary, #fff);
}

.form-tip {
  font-size: 12px;
  color: var(--text-secondary, #999);
  margin-top: 4px;
}

.pagination-wrapper {
  display: flex;
  justify-content: center;
  margin-top: 16px;
}

/* 收益日历 */
.calendar-section {
  padding: 20px;
}

.calendar-nav {
  display: flex;
  align-items: center;
  gap: 12px;
}

.calendar-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  min-width: 100px;
  text-align: center;
}

.calendar-summary {
  display: flex;
  gap: 24px;
  margin-bottom: 16px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--border-color, rgba(255,255,255,0.06));
}

.calendar-summary .summary-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.calendar-summary .summary-label {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.calendar-summary .summary-value {
  font-size: 16px;
  font-weight: 600;
}

.calendar-weekdays {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 4px;
  margin-bottom: 8px;
}

.weekday {
  text-align: center;
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  font-weight: 500;
  padding: 4px 0;
}

.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 4px;
}

.calendar-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 48px;
  border-radius: 6px;
  padding: 4px 2px;
  background: var(--tint-03, rgba(255,255,255,0.02));
  transition: background 0.15s;
}

.calendar-cell.empty {
  background: transparent;
}

.calendar-cell.has-data:hover {
  background: var(--tint-06, rgba(255,255,255,0.05));
}

.cell-day {
  font-size: 12px;
  color: var(--text-primary, #e8e8f0);
  line-height: 1;
}

.cell-profit {
  font-size: 10px;
  font-weight: 500;
  line-height: 1;
  margin-top: 2px;
}

@media (max-width: 768px) {
  .simulation-page {
    padding: 10px;
  }

  .stats-grid {
    grid-template-columns: repeat(3, 1fr);
    gap: 12px;
  }

  .stat-value {
    font-size: 16px;
  }

  .report-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>