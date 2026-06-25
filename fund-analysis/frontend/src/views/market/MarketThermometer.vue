<!--
  MarketThermometer - 市场温度计页面，综合评估市场冷热程度

  主要功能：
  - PE百分位估值（沪深300等宽基指数历史分位）
  - 股债利差（风险溢价）指标，市场情绪综合评分
  - 温度值可视化（冷/适中/热），投资建议参考
  - 数据来源：GET /api/v1/market/thermometer
-->
<template>
  <div class="page-container thermometer-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <span class="page-title">市场温度计</span>
          <span class="subtitle">综合衡量市场估值与情绪</span>
        </div>
        <el-button :icon="Refresh" size="small" circle @click="fetchData" :loading="loading" class="refresh-btn" />
      </div>

      <div v-loading="loading" class="thermometer-content">
        <!-- Gauge + Summary -->
        <div class="top-row">
          <div class="gauge-section">
            <div ref="gaugeRef" class="gauge-chart"></div>
            <div class="gauge-sentiment">
              <span class="sentiment-label" :class="sentimentClass">{{ sentiment }}</span>
            </div>
          </div>
          <div class="summary-section">
            <div class="summary-card">
              <div class="summary-header">
                <el-icon :size="16"><InfoFilled /></el-icon>
                <span>市场概况</span>
              </div>
              <p class="summary-desc">{{ description || '暂无数据' }}</p>
              <div v-if="takeaways.length" class="takeaway-list">
                <div v-for="(item, i) in takeaways" :key="i" class="takeaway-item">
                  <span class="takeaway-dot"></span>
                  <span>{{ item }}</span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- Indicator Cards -->
        <div class="indicators-grid">
          <div class="indicator-card">
            <div class="indicator-header">
              <div class="indicator-icon icon-pe">
                <el-icon :size="16"><DataLine /></el-icon>
              </div>
              <span class="indicator-name">PE百分位</span>
            </div>
            <div class="indicator-value">{{ pePercentile }}%</div>
            <div class="indicator-progress-track">
              <div class="indicator-progress-fill progress-pe" :style="{ width: pePercentile + '%' }"></div>
            </div>
            <span class="indicator-hint">{{ getPeHint(pePercentile) }}</span>
          </div>

          <div class="indicator-card">
            <div class="indicator-header">
              <div class="indicator-icon icon-spread">
                <el-icon :size="16"><TrendCharts /></el-icon>
              </div>
              <span class="indicator-name">股债利差</span>
            </div>
            <div class="indicator-value">{{ stockBondSpread.toFixed(2) }}%</div>
            <span class="indicator-hint">{{ getSpreadHint(stockBondSpread) }}</span>
          </div>

          <div class="indicator-card">
            <div class="indicator-header">
              <div class="indicator-icon icon-sentiment">
                <el-icon :size="16"><Opportunity /></el-icon>
              </div>
              <span class="indicator-name">市场情绪</span>
            </div>
            <div class="indicator-value">
              <span class="sentiment-badge" :class="sentimentBadgeClass">{{ sentiment }}</span>
            </div>
            <span class="indicator-hint">{{ getSentimentHint(temperature) }}</span>
          </div>

          <div class="indicator-card">
            <div class="indicator-header">
              <div class="indicator-icon icon-position">
                <el-icon :size="16"><PieChart /></el-icon>
              </div>
              <span class="indicator-name">建议仓位</span>
            </div>
            <div class="indicator-value position-value">{{ suggestedPosition }}</div>
            <span class="indicator-hint">{{ getPositionHint(suggestedPosition) }}</span>
          </div>
        </div>

        <!-- Historical Temperature Chart -->
        <div class="history-section">
          <div class="section-header">
            <h3>历史温度走势</h3>
            <span class="section-subtitle">近30日市场温度变化</span>
          </div>
          <div ref="historyRef" class="history-chart"></div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick } from 'vue'
import echarts from '@/utils/echarts'
import { Refresh, InfoFilled, DataLine, TrendCharts, Opportunity, PieChart } from '@element-plus/icons-vue'
import api from '@/api/index'

/**
 * 市场温度计页面
 * 通过PE百分位、股债利差、市场情绪等多维度指标综合评估市场温度（0-100）
 */

const loading = ref(false)
const gaugeRef = ref(null)
const historyRef = ref(null)
let gaugeChart = null
let historyChart = null

// 数据状态
const temperature = ref(50)
const sentiment = ref('中性')
const pePercentile = ref(0)
const stockBondSpread = ref(0)
const suggestedPosition = ref('50-60%')
const description = ref('')
const takeaways = ref([])
const historyData = ref([])

/**
 * 情绪文本样式类（根据温度值返回对应的CSS类名）
 */
const sentimentClass = computed(() => {
  const t = temperature.value
  if (t <= 20) return 's-extreme-fear'
  if (t <= 40) return 's-fear'
  if (t <= 60) return 's-neutral'
  if (t <= 80) return 's-greed'
  return 's-extreme-greed'
})

/**
 * 情绪徽章样式类（用于徽章背景色）
 */
const sentimentBadgeClass = computed(() => {
  const t = temperature.value
  if (t <= 20) return 'badge-green'
  if (t <= 40) return 'badge-light-green'
  if (t <= 60) return 'badge-yellow'
  if (t <= 80) return 'badge-orange'
  return 'badge-red'
})

/** PE百分位提示 */
function getPeHint(val) {
  if (val <= 20) return '估值处于历史低位，具备投资价值'
  if (val <= 40) return '估值偏低，可适当关注'
  if (val <= 60) return '估值处于中等水平'
  if (val <= 80) return '估值偏高，注意风险'
  return '估值处于历史高位，谨慎投资'
}

/** 股债利差提示 */
function getSpreadHint(val) {
  if (val >= 6) return '股票性价比极高，吸引力强'
  if (val >= 4) return '股票性价比偏高，值得关注'
  if (val >= 2) return '股债性价均衡'
  if (val >= 0) return '债券性价比偏高'
  return '债券性价比高，股票吸引力弱'
}

/** 情绪提示 */
function getSentimentHint(t) {
  if (t <= 20) return '市场极度恐慌，往往是逆向布局机会'
  if (t <= 40) return '市场情绪偏悲观，可逐步建仓'
  if (t <= 60) return '市场情绪中性，正常配置即可'
  if (t <= 80) return '市场情绪偏乐观，注意控制仓位'
  return '市场极度贪婪，警惕追高风险'
}

/** 建议仓位提示 */
function getPositionHint(pos) {
  const num = parseInt(pos)
  if (isNaN(num)) return '根据市场温度动态调整'
  if (num <= 30) return '低仓位防御为主'
  if (num <= 50) return '适度配置控制风险'
  if (num <= 70) return '均衡配置参与市场'
  return '高仓位参与，注意止盈'
}

/** 获取数据 */
async function fetchData() {
  loading.value = true
  try {
    const data = await api.get('/market/thermometer')
    temperature.value = data.temperature ?? 50
    sentiment.value = data.sentiment ?? '中性'
    pePercentile.value = data.pePercentile ?? 0
    stockBondSpread.value = data.stockBondSpread ?? 0
    suggestedPosition.value = data.suggestedPosition ?? '50-60%'
    description.value = data.description ?? ''
    takeaways.value = data.takeaways ?? []
    historyData.value = data.history ?? []
    await nextTick()
    renderGauge()
    renderHistory()
  } catch (e) {
    console.error('获取市场温度计数据失败:', e)
    // 使用默认 mock 数据渲染
    await nextTick()
    renderGauge()
    renderHistory()
  } finally {
    loading.value = false
  }
}

/** 渲染仪表盘 */
function renderGauge() {
  if (!gaugeRef.value) return
  if (gaugeChart) gaugeChart.dispose()
  gaugeChart = echarts.init(gaugeRef.value)

  gaugeChart.setOption({
    series: [
      {
        type: 'gauge',
        startAngle: 210,
        endAngle: -30,
        min: 0,
        max: 100,
        splitNumber: 10,
        radius: '90%',
        center: ['50%', '55%'],
        axisLine: {
          lineStyle: {
            width: 30,
            color: [
              [0.2, '#52c41a'],
              [0.4, '#a0d911'],
              [0.6, '#faad14'],
              [0.8, '#fa8c16'],
              [1, '#f5222d']
            ]
          }
        },
        pointer: {
          length: '60%',
          width: 8,
          offsetCenter: [0, '-10%'],
          itemStyle: {
            color: 'auto',
            shadowColor: 'rgba(0,0,0,0.3)',
            shadowBlur: 8
          }
        },
        axisTick: {
          length: 8,
          lineStyle: {
            color: 'auto',
            width: 1.5
          }
        },
        splitLine: {
          length: 16,
          lineStyle: {
            color: 'auto',
            width: 2.5
          }
        },
        axisLabel: {
          color: '#8b8b9e',
          fontSize: 12,
          distance: -50,
          rotate: 'tangential',
          formatter: function (value) {
            if (value === 0) return '极度恐惧'
            if (value === 20) return '恐惧'
            if (value === 40) return '偏低'
            if (value === 60) return '中性'
            if (value === 80) return '贪婪'
            if (value === 100) return '极度贪婪'
            return ''
          }
        },
        title: {
          show: false
        },
        detail: {
          valueAnimation: true,
          formatter: '{value}',
          fontSize: 48,
          fontWeight: 800,
          fontFamily: "'SF Mono', 'Fira Code', monospace",
          offsetCenter: [0, '20%'],
          color: 'inherit'
        },
        data: [
          {
            value: temperature.value,
            itemStyle: {
              color: getTemperatureColor(temperature.value)
            }
          }
        ]
      }
    ]
  })
}

/** 获取温度对应颜色 */
function getTemperatureColor(t) {
  if (t <= 20) return '#52c41a'
  if (t <= 40) return '#a0d911'
  if (t <= 60) return '#faad14'
  if (t <= 80) return '#fa8c16'
  return '#f5222d'
}

/** 渲染历史走势图 */
function renderHistory() {
  if (!historyRef.value) return
  if (historyChart) historyChart.dispose()
  historyChart = echarts.init(historyRef.value)

  // 使用 mock 数据如果接口未返回
  let dates, values
  if (historyData.value && historyData.value.length > 0) {
    dates = historyData.value.map(d => d.date)
    values = historyData.value.map(d => d.temperature)
  } else {
    // Mock: 近30日数据
    const now = new Date()
    dates = []
    values = []
    for (let i = 29; i >= 0; i--) {
      const d = new Date(now)
      d.setDate(d.getDate() - i)
      dates.push(`${d.getMonth() + 1}/${d.getDate()}`)
      // 生成围绕当前温度的随机波动
      const base = temperature.value
      const noise = Math.round((Math.random() - 0.5) * 20)
      values.push(Math.max(0, Math.min(100, base + noise)))
    }
  }

  historyChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20,20,30,0.95)',
      borderColor: 'rgba(255,255,255,0.08)',
      borderWidth: 1,
      borderRadius: 8,
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      formatter: function (params) {
        const p = params[0]
        const t = p.value
        let zone = ''
        let color = ''
        if (t <= 20) { zone = '极度恐惧'; color = '#52c41a' }
        else if (t <= 40) { zone = '恐惧'; color = '#a0d911' }
        else if (t <= 60) { zone = '中性'; color = '#faad14' }
        else if (t <= 80) { zone = '贪婪'; color = '#fa8c16' }
        else { zone = '极度贪婪'; color = '#f5222d' }
        return `<div style="font-weight:600;margin-bottom:4px;">${p.axisValue}</div>
          <div style="display:flex;align-items:center;gap:8px;">
            <span style="color:${color};font-size:18px;font-weight:700;font-family:'SF Mono','Fira Code',monospace;">${t}</span>
            <span style="color:#8b8b9e;font-size:12px;">${zone}</span>
          </div>`
      }
    },
    grid: { left: 50, right: 20, top: 20, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { color: '#8b8b9e', fontSize: 11 },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'value',
      min: 0,
      max: 100,
      splitNumber: 5,
      axisLabel: { color: '#8b8b9e', fontSize: 11 },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
    },
    visualMap: {
      show: false,
      pieces: [
        { lte: 20, color: '#52c41a' },
        { gt: 20, lte: 40, color: '#a0d911' },
        { gt: 40, lte: 60, color: '#faad14' },
        { gt: 60, lte: 80, color: '#fa8c16' },
        { gt: 80, color: '#f5222d' }
      ]
    },
    series: [
      {
        type: 'line',
        data: values,
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: { width: 2.5 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(79,142,255,0.15)' },
            { offset: 1, color: 'rgba(79,142,255,0.01)' }
          ])
        },
        markLine: {
          silent: true,
          symbol: 'none',
          lineStyle: {
            color: 'rgba(255,255,255,0.08)',
            type: 'dashed'
          },
          data: [
            { yAxis: 20, label: { show: true, position: 'insideEndTop', formatter: '恐惧', color: '#52c41a', fontSize: 10 } },
            { yAxis: 40, label: { show: true, position: 'insideEndTop', formatter: '偏低', color: '#a0d911', fontSize: 10 } },
            { yAxis: 60, label: { show: true, position: 'insideEndTop', formatter: '中性', color: '#faad14', fontSize: 10 } },
            { yAxis: 80, label: { show: true, position: 'insideEndTop', formatter: '贪婪', color: '#fa8c16', fontSize: 10 } }
          ]
        }
      }
    ]
  })
}

/** 窗口 resize */
function handleResize() {
  gaugeChart?.resize()
  historyChart?.resize()
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (gaugeChart) gaugeChart.dispose()
  if (historyChart) historyChart.dispose()
})
</script>

<style scoped lang="scss">
.page-container {
  max-width: 1400px;
  margin: 0 auto;
  padding: 20px 24px;
}

.card {
  background: var(--bg-card, rgba(16, 16, 24, 0.8));
  border: 1px solid var(--border-primary, rgba(255, 255, 255, 0.06));
  border-radius: 12px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-primary, rgba(255, 255, 255, 0.06));
}

.header-left {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.subtitle {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.refresh-btn {
  background: rgba(255, 255, 255, 0.04) !important;
  border: 1px solid rgba(255, 255, 255, 0.08) !important;
  color: var(--text-secondary, #8b8b9e) !important;

  &:hover {
    color: var(--accent-blue, #4f8eff) !important;
    border-color: rgba(79, 142, 255, 0.3) !important;
  }
}

.thermometer-content {
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 24px;
}

/* Top Row: Gauge + Summary */
.top-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24px;
  align-items: stretch;
}

.gauge-section {
  display: flex;
  flex-direction: column;
  align-items: center;
}

.gauge-chart {
  width: 100%;
  height: 320px;
}

.gauge-sentiment {
  margin-top: -32px;
  text-align: center;
}

.sentiment-label {
  font-size: 18px;
  font-weight: 700;
  padding: 6px 20px;
  border-radius: 20px;

  &.s-extreme-fear {
    color: #52c41a;
    background: rgba(82, 196, 26, 0.12);
  }
  &.s-fear {
    color: #a0d911;
    background: rgba(160, 217, 17, 0.12);
  }
  &.s-neutral {
    color: #faad14;
    background: rgba(250, 173, 20, 0.12);
  }
  &.s-greed {
    color: #fa8c16;
    background: rgba(250, 140, 22, 0.12);
  }
  &.s-extreme-greed {
    color: #f5222d;
    background: rgba(245, 34, 45, 0.12);
  }
}

.summary-section {
  display: flex;
  align-items: stretch;
}

.summary-card {
  flex: 1;
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: 12px;
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.summary-header {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary, #8b8b9e);
  font-size: 13px;
  font-weight: 500;
}

.summary-desc {
  font-size: 15px;
  color: var(--text-primary, #e8e8f0);
  line-height: 1.7;
  margin: 0;
}

.takeaway-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 4px;
}

.takeaway-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
  line-height: 1.5;
}

.takeaway-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--accent-blue, #4f8eff);
  margin-top: 7px;
  flex-shrink: 0;
}

/* Indicator Cards Grid */
.indicators-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.indicator-card {
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: 12px;
  padding: 20px;
  transition: all 0.2s ease;
  display: flex;
  flex-direction: column;
  gap: 12px;

  &:hover {
    background: rgba(255, 255, 255, 0.04);
    border-color: rgba(255, 255, 255, 0.1);
    transform: translateY(-2px);
  }
}

.indicator-header {
  display: flex;
  align-items: center;
  gap: 10px;
}

.indicator-icon {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;

  &.icon-pe {
    background: rgba(79, 142, 255, 0.15);
    color: #4f8eff;
  }
  &.icon-spread {
    background: rgba(168, 85, 247, 0.15);
    color: #a855f7;
  }
  &.icon-sentiment {
    background: rgba(250, 173, 20, 0.15);
    color: #faad14;
  }
  &.icon-position {
    background: rgba(34, 197, 94, 0.15);
    color: #22c55e;
  }
}

.indicator-name {
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
  font-weight: 500;
}

.indicator-value {
  font-size: 28px;
  font-weight: 700;
  color: var(--text-primary, #e8e8f0);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.position-value {
  font-size: 22px;
  background: linear-gradient(135deg, #4f8eff, #a855f7);
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
}

.indicator-progress-track {
  height: 6px;
  background: rgba(255, 255, 255, 0.04);
  border-radius: 3px;
  overflow: hidden;
}

.indicator-progress-fill {
  height: 100%;
  border-radius: 3px;
  transition: width 0.8s ease-out;
}

.progress-pe {
  background: linear-gradient(90deg, #4f8eff, #a855f7);
}

.indicator-hint {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  line-height: 1.4;
}

.sentiment-badge {
  display: inline-block;
  font-size: 14px;
  font-weight: 600;
  padding: 4px 14px;
  border-radius: 6px;

  &.badge-green {
    color: #52c41a;
    background: rgba(82, 196, 26, 0.12);
  }
  &.badge-light-green {
    color: #a0d911;
    background: rgba(160, 217, 17, 0.12);
  }
  &.badge-yellow {
    color: #faad14;
    background: rgba(250, 173, 20, 0.12);
  }
  &.badge-orange {
    color: #fa8c16;
    background: rgba(250, 140, 22, 0.12);
  }
  &.badge-red {
    color: #f5222d;
    background: rgba(245, 34, 45, 0.12);
  }
}

/* History Chart Section */
.history-section {
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: 12px;
  padding: 20px;
}

.section-header {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 16px;

  h3 {
    margin: 0;
    font-size: 15px;
    font-weight: 600;
    color: var(--text-primary, #e8e8f0);
  }
}

.section-subtitle {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.history-chart {
  width: 100%;
  height: 280px;
}

/* Responsive */
@media (max-width: 1200px) {
  .indicators-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .top-row {
    grid-template-columns: 1fr;
  }

  .indicators-grid {
    grid-template-columns: 1fr;
  }

  .gauge-chart {
    height: 260px;
  }

  .history-chart {
    height: 220px;
  }
}
</style>
