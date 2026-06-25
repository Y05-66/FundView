<!--
  MarketIndex - 市场指数概览页面，展示主要股指与K线图

  主要功能：
  - 主要市场指数实时行情卡片（上证/深证/创业板/恒生/纳斯达克等）
  - 指数K线走势图（支持日K/周K/月K切换）
  - 商品指数行情（黄金/原油等）
  - 数据来源：GET /api/v1/market/indices, /api/v1/market/indices/{code}/kline
-->
<template>
  <div class="page-container">
    <!-- Index Cards -->
    <div class="card dark-card indices-card">
      <div class="card-header">
        <div class="header-left">
          <span class="page-title">大盘指数</span>
          <span class="live-dot"></span>
          <span class="live-text">实时行情</span>
        </div>
        <el-button :icon="Refresh" size="small" circle @click="fetchIndices" :loading="refreshing" class="refresh-btn" />
      </div>
      <div class="indices-grid">
        <div
          v-for="index in indices"
          :key="index.secid"
          class="index-card"
          :class="Number(index.changePct) >= 0 ? 'rise' : 'fall'"
          @click="showIndexDetail(index)"
        >
          <div class="card-top">
            <span class="index-name">{{ index.name }}</span>
            <span class="index-badge" :class="Number(index.changePct) >= 0 ? 'badge-rise' : 'badge-fall'">
              {{ formatChange(index.changePct) }}
            </span>
          </div>
          <div class="index-price" :class="Number(index.changePct) >= 0 ? 'text-rise' : 'text-fall'">
            {{ Number(index.price).toFixed(2) }}
          </div>
          <div class="card-bottom">
            <span class="index-amt-label">涨跌额</span>
            <span class="index-amt" :class="Number(index.changeAmt) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatAmt(index.changeAmt) }}
            </span>
          </div>
          <div class="card-bar" :class="Number(index.changePct) >= 0 ? 'bar-rise' : 'bar-fall'"></div>
        </div>
      </div>
    </div>

    <!-- Index Detail Dialog -->
    <el-dialog v-model="detailVisible" :title="detailIndex?.name" width="600px" top="10vh">
      <div v-if="detailIndex" class="index-detail">
        <div class="detail-header">
          <div class="detail-price" :class="Number(detailIndex.changePct) >= 0 ? 'text-rise' : 'text-fall'">
            {{ Number(detailIndex.price).toFixed(2) }}
          </div>
          <div class="detail-change">
            <span :class="Number(detailIndex.changePct) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatChange(detailIndex.changePct) }}
            </span>
            <span :class="Number(detailIndex.changeAmt) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatAmt(detailIndex.changeAmt) }}
            </span>
          </div>
        </div>
        <div ref="chartRef" class="detail-chart"></div>
      </div>
    </el-dialog>

  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getMarketIndices, getMarketIndexTrend } from '@/api/fund'
import echarts from '@/utils/echarts'

/** 主要市场指数列表 */
const indices = ref([])
/** 手动刷新加载状态 */
const refreshing = ref(false)
/** 指数详情弹窗是否可见 */
const detailVisible = ref(false)
/** 当前查看详情的指数对象 */
const detailIndex = ref(null)
/** 详情图表容器引用 */
const chartRef = ref(null)
let chart = null

/** 自动刷新定时器 */
let refreshTimer = null

/**
 * 格式化涨跌幅显示（带正负号和百分号）
 * @param {number|string} val - 涨跌幅值
 * @returns {string} 格式化后的涨跌幅，如 +1.23%
 */
function formatChange(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

/**
 * 格式化涨跌额显示（带正负号）
 * @param {number|string} val - 涨跌额值
 * @returns {string} 格式化后的涨跌额
 */
function formatAmt(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2)
}

/**
 * 获取主要市场指数实时行情数据
 */
async function fetchIndices() {
  refreshing.value = true
  try {
    const data = await getMarketIndices()
    indices.value = data || []
  } catch (e) {
    console.error('Failed to fetch market indices:', e)
  } finally {
    refreshing.value = false
  }
}

/**
 * 展示指数详情弹窗并渲染走势图
 * @param {Object} index - 指数对象（含 secid、name 等）
 */
async function showIndexDetail(index) {
  detailIndex.value = index
  detailVisible.value = true
  await nextTick()
  renderChart(index)
}

/**
 * 渲染指数走势图（折线图带面积填充）
 * 根据起止价格判断涨跌并设置对应颜色
 * @param {Object} index - 指数对象
 */
async function renderChart(index) {
  if (!chartRef.value) return
  if (chart) chart.dispose()
  chart = echarts.init(chartRef.value)

  try {
    const trendData = await getMarketIndexTrend(index.secid)
    if (!trendData || trendData.length === 0) return

    const dates = trendData.map(d => d.date)
    const values = trendData.map(d => Number(d.price))
    const isUp = values.length > 1 && values[values.length - 1] >= values[0]

    chart.setOption({
      tooltip: {
        trigger: 'axis',
        backgroundColor: 'rgba(20,20,30,0.95)',
        textStyle: { color: '#e8e8f0' }
      },
      grid: { left: 60, right: 20, top: 20, bottom: 30 },
      xAxis: {
        type: 'category',
        data: dates,
        axisLabel: { color: '#8b8b9e' },
        axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
      },
      yAxis: {
        type: 'value',
        scale: true,
        axisLabel: { color: '#8b8b9e' },
        splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
      },
      series: [{
        type: 'line',
        data: values,
        smooth: true,
        symbol: 'none',
        lineStyle: { color: isUp ? '#f5222d' : '#52c41a', width: 2 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: isUp ? 'rgba(245,34,45,0.2)' : 'rgba(82,196,26,0.2)' },
            { offset: 1, color: isUp ? 'rgba(245,34,45,0.01)' : 'rgba(82,196,26,0.01)' }
          ])
        }
      }]
    })
  } catch (e) {
    console.error('Failed to render chart:', e)
  }
}

onMounted(() => {
  fetchIndices()
  refreshTimer = setInterval(fetchIndices, 10000)
})

onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
  if (chart) chart.dispose()
})
</script>

<style scoped lang="scss">
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-primary, rgba(255,255,255,0.06));
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #f5222d;
  animation: pulse 2s ease-in-out infinite;
}

@keyframes pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.3; }
}

.live-text {
  font-size: 12px;
  color: #f5222d;
  font-weight: 600;
}

.refresh-btn {
  background: rgba(255,255,255,0.04) !important;
  border: 1px solid rgba(255,255,255,0.08) !important;
  color: var(--text-secondary, #8b8b9e) !important;

  &:hover {
    color: var(--accent-blue, #4f8eff) !important;
    border-color: rgba(79,142,255,0.3) !important;
  }
}

/* Index Cards Grid */
.indices-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 12px;
  padding: 16px 20px;
}

.index-card {
  background: rgba(255,255,255,0.02);
  border: 1px solid rgba(255,255,255,0.06);
  border-radius: 10px;
  padding: 16px;
  transition: all 0.2s ease;
  position: relative;
  overflow: hidden;
  cursor: pointer;

  &:hover {
    background: rgba(255,255,255,0.04);
    border-color: rgba(255,255,255,0.1);
    transform: translateY(-2px);
  }

  .card-bar {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 3px;

    &.bar-rise { background: linear-gradient(90deg, transparent, #f5222d); }
    &.bar-fall { background: linear-gradient(90deg, transparent, #52c41a); }
  }
}

/* Index Detail Dialog */
.index-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-header {
  display: flex;
  align-items: baseline;
  gap: 16px;
}

.detail-price {
  font-size: 32px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.detail-change {
  display: flex;
  gap: 12px;
  font-size: 16px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.detail-chart {
  height: 300px;
}

.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.index-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
}

.index-badge {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 3px;
  font-family: 'SF Mono', 'Fira Code', monospace;

  &.badge-rise {
    background: rgba(245,34,45,0.12);
    color: #f5222d;
  }
  &.badge-fall {
    background: rgba(82,196,26,0.12);
    color: #52c41a;
  }
}

.index-price {
  font-size: 22px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  margin-bottom: 10px;
  letter-spacing: -0.02em;
}

.card-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.index-amt-label {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
}

.index-amt {
  font-size: 12px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.text-rise { color: #f5222d; }
.text-fall { color: #52c41a; }

/* Responsive */
@media (max-width: 1200px) {
  .indices-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 768px) {
  .indices-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
