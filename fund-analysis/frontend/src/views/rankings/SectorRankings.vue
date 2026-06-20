<template>
  <div class="page-container sector-rankings-page">
    <!-- Top Bar -->
    <div class="card dark-card top-bar">
      <div class="top-bar-left">
        <h2 class="page-title">板块涨幅排行</h2>
        <el-tag type="danger" size="small" effect="dark" class="live-tag">
          <span class="live-dot"></span> 实时
        </el-tag>
        <span class="update-time" v-if="lastUpdate">更新于 {{ lastUpdate }}</span>
      </div>
      <div class="top-bar-right">
        <el-radio-group v-model="sectorType" @change="handleTypeChange" size="small" class="type-switch">
          <el-radio-button label="concept">概念板块</el-radio-button>
          <el-radio-button label="industry">行业板块</el-radio-button>
        </el-radio-group>
        <el-switch
          v-model="autoRefresh"
          active-text="自动刷新"
          inactive-text=""
          size="small"
          class="auto-switch"
        />
        <el-button size="small" @click="fetchSectors" :loading="loading" circle>
          <el-icon><Refresh /></el-icon>
        </el-button>
      </div>
    </div>

    <!-- Hot Sectors Banner -->
    <div class="card dark-card hot-banner" v-if="hotSectors.length > 0">
      <div class="hot-banner-header">
        <span class="hot-banner-title">热门板块</span>
        <span class="hot-banner-sub">跟踪 AI · 半导体 · 新能源等热门赛道</span>
      </div>
      <div class="hot-grid">
        <div
          v-for="(sector, idx) in hotSectors"
          :key="sector.code"
          class="hot-card"
          :class="Number(sector.changePct) >= 0 ? 'rise' : 'fall'"
          @click="goToSectorFunds(sector.name)"
        >
          <div class="hot-rank" :class="idx < 3 ? 'rank-top' : ''">{{ idx + 1 }}</div>
          <div class="hot-info">
            <div class="hot-name">{{ sector.name }}</div>
            <div class="hot-pct" :class="Number(sector.changePct) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatChange(sector.changePct) }}
            </div>
          </div>
          <div :ref="el => setSparklineRef(sector.code, el)" class="hot-sparkline"></div>
          <div class="hot-price">{{ sector.price }}</div>
        </div>
      </div>
    </div>

    <!-- Full Sector Table -->
    <div class="card dark-card table-card">
      <el-table
        :data="sortedSectors"
        stripe
        v-loading="loading"
        style="width: 100%"
        height="600"
        class="sector-table"
      >
        <el-table-column type="index" label="排名" width="70" align="center">
          <template #default="{ $index }">
            <span :class="['rank-badge', $index < 3 ? 'rank-top' : '']">{{ $index + 1 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="板块名称" min-width="160">
          <template #default="{ row }">
            <div class="name-cell">
              <el-link type="primary" @click="goToSectorFunds(row.name)" class="sector-name-link">
                {{ row.name }}
              </el-link>
              <el-tag v-if="isHot(row.name)" type="danger" size="small" effect="dark" class="hot-tag">热</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="price" label="点位" width="110">
          <template #default="{ row }">
            <span class="price-value">{{ row.price }}</span>
          </template>
        </el-table-column>
        <el-table-column width="130">
          <template #header>
            <div class="sort-header" @click.stop.prevent="toggleSort">
              <span>涨跌幅</span>
              <span class="sort-indicator" :class="sortOrderClass">
                {{ sortIcon }}
              </span>
            </div>
          </template>
          <template #default="{ row }">
            <span :class="getColorClass(row.changePct)" class="pct-value">
              {{ formatChange(row.changePct) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="changeAmt" label="涨跌额" width="110">
          <template #default="{ row }">
            <span :class="getColorClass(row.changeAmt)">{{ formatAmt(row.changeAmt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="涨跌幅" min-width="200">
          <template #default="{ row }">
            <div class="change-bar-wrapper">
              <div
                class="change-bar"
                :class="Number(row.changePct) >= 0 ? 'bar-rise' : 'bar-fall'"
                :style="{ width: getBarWidth(row.changePct) + '%' }"
              ></div>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import api from '@/api'
import dataUpdateWs from '@/utils/websocket'

const router = useRouter()
const loading = ref(false)
const sectorType = ref('concept')
const sectors = ref([])
const autoRefresh = ref(true)
const lastUpdate = ref('')
let refreshTimer = null
let unsubscribeWs = null

const HOT_KEYWORDS = [
  'CPO', '存储芯片', '半导体', '芯片', '人工智能', 'AI', '机器人',
  '光伏', '锂电', '算力', '自动驾驶', '低空经济', '消费电子',
  'GPU', '光模块', 'Sora', 'AIGC', '华为', '新能源', '6G',
  '量子', '脑机接口', '卫星', '固态电池', '鸿蒙', '信创'
]

const hotSectors = computed(() => {
  return sectors.value
    .filter(s => {
      if (!s.changePct || s.changePct === '-') return false
      const name = s.name.toUpperCase()
      return HOT_KEYWORDS.some(k => name.includes(k.toUpperCase()))
    })
    .sort((a, b) => Number(b.changePct) - Number(a.changePct))
    .slice(0, 12)
})

// ========== 迷你走势图 ==========
const sparklineRefs = {}
const sparklineCharts = {}

function setSparklineRef(code, el) {
  if (el) {
    sparklineRefs[code] = el
  }
}

async function renderSparklines() {
  const { default: echarts } = await import('echarts')

  for (const sector of hotSectors.value) {
    const container = sparklineRefs[sector.code]
    if (!container) continue

    try {
      // 生成模拟趋势数据（实际应从API获取）
      const data = generateTrendData(sector)

      if (sparklineCharts[sector.code]) {
        sparklineCharts[sector.code].dispose()
      }

      const chart = echarts.init(container, null, { renderer: 'canvas' })
      sparklineCharts[sector.code] = chart

      const isUp = data[data.length - 1] >= data[0]

      chart.setOption({
        grid: { top: 2, right: 2, bottom: 2, left: 2 },
        xAxis: { type: 'category', show: false, data: data.map((_, i) => i) },
        yAxis: { type: 'value', show: false, min: 'dataMin', max: 'dataMax' },
        series: [{
          type: 'line',
          data: data,
          smooth: true,
          symbol: 'none',
          lineStyle: {
            width: 1.5,
            color: isUp ? '#f5222d' : '#52c41a'
          },
          areaStyle: {
            color: {
              type: 'linear',
              x: 0, y: 0, x2: 0, y2: 1,
              colorStops: [
                { offset: 0, color: isUp ? 'rgba(245,34,45,0.3)' : 'rgba(82,196,26,0.3)' },
                { offset: 1, color: isUp ? 'rgba(245,34,45,0.02)' : 'rgba(82,196,26,0.02)' }
              ]
            }
          }
        }],
        animation: false
      })
    } catch (e) {
      // 静默失败
    }
  }
}

function generateTrendData(sector) {
  // 基于当前涨跌幅生成模拟趋势数据
  const basePrice = Number(sector.price) || 1000
  const changePct = Number(sector.changePct) || 0
  const data = []
  let price = basePrice * (1 - changePct / 100)

  for (let i = 0; i < 7; i++) {
    const randomChange = (Math.random() - 0.45) * 2
    price = price * (1 + randomChange / 100)
    data.push(Number(price.toFixed(2)))
  }

  // 确保最后一个价格接近当前价格
  data[data.length - 1] = basePrice
  return data
}

// 涨跌幅排序状态：'desc'=降序, 'asc'=升序（两态切换）
const sectorSortOrder = ref('desc')

/**
 * 切换涨跌幅排序方式：降序↓ ↔ 升序↑
 * 点击"涨跌幅"列头触发
 */
function toggleSort() {
  sectorSortOrder.value = sectorSortOrder.value === 'desc' ? 'asc' : 'desc'
}

// 排序箭头始终激活（板块页面不需要默认态）
const sortOrderClass = computed(() => 'active')
// 排序箭头图标：↓=降序, ↑=升序
const sortIcon = computed(() => sectorSortOrder.value === 'desc' ? '↓' : '↑')

/**
 * 按涨跌幅排序后的板块列表
 * 默认降序（涨幅最大的在前），可切换为升序
 */
const sortedSectors = computed(() => {
  return [...sectors.value].sort((a, b) => {
    const diff = Number(b.changePct) - Number(a.changePct)
    return sectorSortOrder.value === 'desc' ? diff : -diff
  })
})

const maxAbsPct = computed(() => {
  let max = 0
  for (const s of sectors.value) {
    const abs = Math.abs(Number(s.changePct) || 0)
    if (abs > max) max = abs
  }
  return max || 1
})

function isHot(name) {
  return HOT_KEYWORDS.some(k => name.toUpperCase().includes(k.toUpperCase()))
}

function goToSectorFunds(sectorName) {
  router.push({ path: '/funds', query: { keyword: sectorName } })
}

function handleTypeChange() {
  fetchSectors()
}

async function fetchSectors() {
  loading.value = true
  try {
    const res = await api.get('/admin/sectors/performance', { params: { type: sectorType.value } })
    sectors.value = res || []
    const now = new Date()
    lastUpdate.value = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}:${now.getSeconds().toString().padStart(2, '0')}`
    // 渲染热门板块迷你走势图
    setTimeout(() => renderSparklines(), 100)
  } catch (e) {
    console.error('Failed to fetch sectors:', e)
  } finally {
    loading.value = false
  }
}

function startAutoRefresh() {
  // 数据刷新由后台调度器处理，前端不主动轮询
}

function stopAutoRefresh() {
  if (refreshTimer) {
    clearInterval(refreshTimer)
    refreshTimer = null
  }
}

function formatChange(val) {
  if (!val || val === '-') return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatAmt(val) {
  if (!val || val === '-') return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2)
}

function getColorClass(val) {
  if (val == null || val === '-') return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

function getBarWidth(pct) {
  const num = Math.abs(Number(pct) || 0)
  return Math.min((num / maxAbsPct.value) * 100, 100)
}

onMounted(() => {
  fetchSectors()
  // 预取另一种板块类型，切换时直接用缓存
  const otherType = sectorType.value === 'concept' ? 'industry' : 'concept'
  api.get('/admin/sectors/performance', { params: { type: otherType } }).catch(() => {})
  startAutoRefresh()

  // 监听WebSocket数据更新
  unsubscribeWs = dataUpdateWs.on('sector', (data) => {
    console.log('[SectorRankings] 收到板块数据更新通知', data)
    // 如果更新的是当前显示的板块类型，自动刷新
    if (data.data?.sectorType === sectorType.value || !data.data?.sectorType) {
      fetchSectors()
    }
  })
})

onUnmounted(() => {
  stopAutoRefresh()
  // 取消WebSocket监听
  if (unsubscribeWs) {
    unsubscribeWs()
  }
  // 清理迷你走势图
  Object.values(sparklineCharts).forEach(chart => {
    if (chart) chart.dispose()
  })
})
</script>

<style scoped>
.sector-rankings-page {
  --rise-color: #f5222d;
  --fall-color: #52c41a;
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

/* Top Bar */
.top-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16px 20px;
  margin-bottom: 16px;
}

.top-bar-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.page-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary);
  margin: 0;
}

.live-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #fff;
  animation: pulse 1.5s ease-in-out infinite;
}

@keyframes pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.3; }
}

.update-time {
  font-size: 12px;
  color: var(--text-secondary);
}

.top-bar-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.type-switch :deep(.el-radio-button__inner) {
  background: rgba(255, 255, 255, 0.04);
  border-color: var(--border-color);
  color: var(--text-secondary);
  font-size: 13px;
}

.type-switch :deep(.el-radio-button__original-radio:checked + .el-radio-button__inner) {
  background: rgba(79, 142, 255, 0.15);
  border-color: rgba(79, 142, 255, 0.4);
  color: #4f8eff;
}

.auto-switch {
  --el-switch-on-color: rgba(79, 142, 255, 0.6);
}

/* Hot Banner */
.hot-banner {
  padding: 20px;
  margin-bottom: 16px;
}

.hot-banner-header {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 16px;
}

.hot-banner-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
}

.hot-banner-sub {
  font-size: 12px;
  color: var(--text-secondary);
}

.hot-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
}

.hot-card {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  transition: all 0.2s ease;
  cursor: pointer;
  border: 1px solid transparent;

  &:hover {
    transform: translateY(-2px);
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.2);
  }

  &.rise {
    background: rgba(245, 34, 45, 0.06);
    border-color: rgba(245, 34, 45, 0.12);
  }

  &.fall {
    background: rgba(82, 196, 26, 0.06);
    border-color: rgba(82, 196, 26, 0.12);
  }

  &:hover {
    transform: translateY(-1px);
    box-shadow: 0 4px 12px rgba(0, 0, 0, 0.15);
  }
}

.hot-rank {
  width: 24px;
  height: 24px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.04);
  flex-shrink: 0;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.hot-rank.rank-top {
  background: rgba(245, 34, 45, 0.15);
  color: #f5222d;
}

.hot-info {
  flex: 1;
  min-width: 0;
}

.hot-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.hot-pct {
  font-size: 16px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  line-height: 1.2;
}

.hot-price {
  font-size: 11px;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
  flex-shrink: 0;
}

.hot-sparkline {
  width: 60px;
  height: 28px;
  flex-shrink: 0;
}

/* Table */
.table-card {
  padding: 0;
}

.sector-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.02);
  padding: 10px 0;
}

.sector-table :deep(.el-table__body td) {
  font-size: 13px;
  padding: 8px 0;
}

.name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.sector-name {
  font-weight: 500;
  color: var(--text-primary);
}

.sector-name-link {
  font-weight: 500;
}

.hot-tag {
  flex-shrink: 0;
}

.price-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  color: var(--text-primary);
}

.pct-value {
  font-weight: 700;
  font-size: 14px;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* 排序按钮容器（涨跌幅列头） */
.sort-header {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
  user-select: none;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
}

.sort-header:hover {
  color: #4f8eff;
}

/* 排序箭头指示器（默认半透明） */
.sort-indicator {
  font-size: 12px;
  opacity: 0.4;
  transition: opacity 0.2s, color 0.2s;
}

/* 排序箭头激活状态（高亮蓝色） */
.sort-indicator.active {
  opacity: 1;
  color: #4f8eff;
}

.rank-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.04);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.rank-badge.rank-top {
  background: rgba(245, 34, 45, 0.15);
  color: #f5222d;
}

.change-bar-wrapper {
  width: 100%;
  height: 8px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 4px;
  overflow: hidden;
}

.change-bar {
  height: 100%;
  border-radius: 4px;
  transition: width 0.5s ease;
}

.bar-rise {
  background: linear-gradient(90deg, #f5222d, #ff7875);
}

.bar-fall {
  background: linear-gradient(90deg, #52c41a, #95de64);
}

/* Responsive */
@media (max-width: 1200px) {
  .hot-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 768px) {
  .top-bar {
    flex-direction: column;
    gap: 12px;
    align-items: flex-start;
  }

  .hot-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
