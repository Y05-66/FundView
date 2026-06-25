<!--
  SectorRotation - 行业轮动分析页面，识别板块轮动趋势与投资信号

  主要功能：
  - 四象限信号展示（领涨/走弱/改善/滞后），板块动量排名与资金流向
  - 板块收益热力图（ECharts heatmap，板块×日期矩阵），sparkline走势
  - 支持概念板块与行业板块切换，辅助板块配置决策
  - 数据来源：GET /api/v1/market/sector-rotation, /sector-flow, /sector-heatmap
-->
<template>
  <div class="sector-rotation-page">
    <!-- 顶部控制 -->
    <div class="controls dark-card">
      <div class="controls-left">
        <h2>行业轮动分析</h2>
        <el-radio-group v-model="sectorType" size="small" @change="fetchAllData">
          <el-radio-button value="concept">概念板块</el-radio-button>
          <el-radio-button value="industry">行业板块</el-radio-button>
        </el-radio-group>
      </div>
      <el-button type="primary" @click="fetchAllData" :loading="loading" size="small">
        刷新数据
      </el-button>
    </div>

    <!-- 四象限信号 -->
    <div v-if="signals" class="signals-section dark-card">
      <h3>轮动信号</h3>
      <div class="quadrant-grid">
        <div class="quadrant leading">
          <div class="quadrant-title">🔥 领涨板块</div>
          <div class="quadrant-desc">高动量 + 高收益</div>
          <div class="quadrant-tags">
            <el-tag v-for="s in signals.leading?.slice(0, 6)" :key="s" type="danger" size="small" class="tag-item">
              {{ s }}
            </el-tag>
            <span v-if="signals.leading?.length > 6" class="more">+{{ signals.leading.length - 6 }}</span>
          </div>
        </div>
        <div class="quadrant weakening">
          <div class="quadrant-title">⚠️ 走弱板块</div>
          <div class="quadrant-desc">高动量 + 低收益</div>
          <div class="quadrant-tags">
            <el-tag v-for="s in signals.weakening?.slice(0, 6)" :key="s" type="warning" size="small" class="tag-item">
              {{ s }}
            </el-tag>
            <span v-if="signals.weakening?.length > 6" class="more">+{{ signals.weakening.length - 6 }}</span>
          </div>
        </div>
        <div class="quadrant improving">
          <div class="quadrant-title">📈 改善板块</div>
          <div class="quadrant-desc">低动量 + 高收益</div>
          <div class="quadrant-tags">
            <el-tag v-for="s in signals.improving?.slice(0, 6)" :key="s" type="success" size="small" class="tag-item">
              {{ s }}
            </el-tag>
            <span v-if="signals.improving?.length > 6" class="more">+{{ signals.improving.length - 6 }}</span>
          </div>
        </div>
        <div class="quadrant lagging">
          <div class="quadrant-title">💤 滞后板块</div>
          <div class="quadrant-desc">低动量 + 低收益</div>
          <div class="quadrant-tags">
            <el-tag v-for="s in signals.lagging?.slice(0, 6)" :key="s" type="info" size="small" class="tag-item">
              {{ s }}
            </el-tag>
            <span v-if="signals.lagging?.length > 6" class="more">+{{ signals.lagging.length - 6 }}</span>
          </div>
        </div>
      </div>
      <div class="rotation-speed">
        轮动速度:
        <el-tag :type="rotationSpeedType" size="small">{{ rotationSpeedLabel }}</el-tag>
      </div>
    </div>

    <!-- 热力图 -->
    <div class="heatmap-section dark-card">
      <div class="section-header">
        <h3>板块收益热力图</h3>
        <span class="subtitle">近{{ heatmapDays }}个交易日</span>
      </div>
      <div v-if="loading && !heatmapData.length" class="chart-placeholder">
        <el-skeleton :rows="6" animated />
      </div>
      <div v-else ref="heatmapChartRef" class="chart-container heatmap-chart"></div>
    </div>

    <!-- 动量排名 -->
    <div class="momentum-section dark-card">
      <div class="section-header">
        <h3>动量排名</h3>
        <el-radio-group v-model="sortBy" size="small">
          <el-radio-button value="momentum">动量</el-radio-button>
          <el-radio-button value="return5d">5日收益</el-radio-button>
          <el-radio-button value="return20d">20日收益</el-radio-button>
        </el-radio-group>
      </div>
      <el-table :data="sortedSectors" stripe style="width: 100%" max-height="600" v-loading="loading && !sortedSectors.length"
        :header-cell-style="{ background: 'var(--bg-secondary)', color: 'var(--text-primary)' }"
        :cell-style="{ background: 'var(--bg-secondary)', color: 'var(--text-primary)' }">
        <el-table-column label="#" width="60" align="center">
          <template #default="{ row }">
            <span :class="['rank-badge', row.rank <= 3 ? 'top' : '']">{{ row.rank }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="板块名称" min-width="150" />
        <el-table-column label="5日收益" width="110" align="right" sortable>
          <template #default="{ row }">
            <span :class="row.return5d >= 0 ? 'text-rise' : 'text-fall'">
              {{ row.return5d >= 0 ? '+' : '' }}{{ row.return5d?.toFixed(2) }}%
            </span>
          </template>
        </el-table-column>
        <el-table-column label="10日收益" width="110" align="right">
          <template #default="{ row }">
            <span :class="row.return10d >= 0 ? 'text-rise' : 'text-fall'">
              {{ row.return10d >= 0 ? '+' : '' }}{{ row.return10d?.toFixed(2) }}%
            </span>
          </template>
        </el-table-column>
        <el-table-column label="20日收益" width="110" align="right">
          <template #default="{ row }">
            <span :class="row.return20d >= 0 ? 'text-rise' : 'text-fall'">
              {{ row.return20d >= 0 ? '+' : '' }}{{ row.return20d?.toFixed(2) }}%
            </span>
          </template>
        </el-table-column>
        <el-table-column label="动量得分" width="110" align="right">
          <template #default="{ row }">
            <span class="momentum-value">{{ row.momentum?.toFixed(2) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="资金流向" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="flowTagType(row.flowDirection)" size="small">
              {{ flowLabel(row.flowDirection) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="近期走势" width="100">
          <template #default="{ row }">
            <div :ref="el => sparklineRefs[row.name] = el" class="sparkline-cell"></div>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import echarts from '@/utils/echarts'
import { ElMessage } from 'element-plus'
import { getSectorRotation, getSectorHeatmap } from '@/api/fund'

/** 板块类型（concept 概念板块 / industry 行业板块） */
const sectorType = ref('concept')
const loading = ref(false)
/** 动量排名排序维度（momentum/return5d/return20d） */
const sortBy = ref('momentum')
/** 热力图展示的交易日天数 */
const heatmapDays = ref(20)

// ========== 数据 ==========
/** 板块动量排名数据 */
const sectors = ref([])
/** 四象限轮动信号数据 */
const signals = ref(null)
/** 热力图原始数据（sector-date-value 三元组） */
const heatmapData = ref([])
/** 热力图板块列表 */
const heatmapSectors = ref([])
/** 热力图日期列表 */
const heatmapDates = ref([])

// ========== 图表 ==========
/** 热力图容器引用 */
const heatmapChartRef = ref(null)
let heatmapChart = null
/** sparkline 各板块的 DOM 引用映射 */
const sparklineRefs = ref({})
/** sparkline 图表实例映射 */
const sparklineCharts = {}

/**
 * 轮动速度对应的标签类型（颜色）
 * fast -> danger, normal -> warning, slow -> info
 * @returns {string} Element Plus 标签类型
 */
const rotationSpeedType = computed(() => {
  const speed = signals.value?.rotationSpeed
  if (speed === 'fast') return 'danger'
  if (speed === 'normal') return 'warning'
  return 'info'
})

/**
 * 轮动速度的中文显示标签
 * @returns {string} '快速轮动' / '正常轮动' / '缓慢轮动'
 */
const rotationSpeedLabel = computed(() => {
  const speed = signals.value?.rotationSpeed
  if (speed === 'fast') return '快速轮动'
  if (speed === 'normal') return '正常轮动'
  return '缓慢轮动'
})

/**
 * 按当前排序维度降序排列的板块列表
 * 每项附加 rank 排名序号
 * @returns {Array<Object>} 排序后的板块数组
 */
const sortedSectors = computed(() => {
  const list = [...sectors.value]
  const key = sortBy.value
  list.sort((a, b) => (b[key] || 0) - (a[key] || 0))
  return list.map((s, i) => ({ ...s, rank: i + 1 }))
})

/**
 * 资金流向状态对应的标签类型
 * @param {string} flow - 流向状态标识（accelerating/decelerating/turning_up 等）
 * @returns {string} Element Plus 标签类型
 */
const flowTagType = (flow) => {
  const map = {
    accelerating: 'danger',
    decelerating: 'warning',
    turning_up: 'success',
    turning_down: 'info',
    stable: '',
    weak: 'info'
  }
  return map[flow] || ''
}

/**
 * 资金流向状态的中文标签
 * @param {string} flow - 流向状态标识
 * @returns {string} 中文描述（加速流入/减速流入/转强/转弱/稳定/弱势）
 */
const flowLabel = (flow) => {
  const map = {
    accelerating: '加速流入',
    decelerating: '减速流入',
    turning_up: '转强',
    turning_down: '转弱',
    stable: '稳定',
    weak: '弱势'
  }
  return map[flow] || flow
}

/**
 * 并行获取轮动数据和热力图数据
 */
const fetchAllData = async () => {
  loading.value = true
  try {
    await Promise.all([fetchRotationData(), fetchHeatmapData()])
  } finally {
    loading.value = false
  }
}

/**
 * 获取板块轮动数据（四象限信号 + 板块动量排名）
 * 成功后自动渲染 sparkline 走势图
 */
const fetchRotationData = async () => {
  try {
    const data = await getSectorRotation({ type: sectorType.value, days: 20 })
    sectors.value = data.sectors || []
    signals.value = data.signals || null
    await nextTick()
    renderSparklines()
  } catch (e) {
    console.error('获取轮动数据失败', e)
    ElMessage.error('获取轮动数据失败，请稍后重试')
  }
}

/**
 * 获取板块收益热力图数据（板块×日期收益矩阵）
 * 成功后自动渲染 ECharts 热力图
 */
const fetchHeatmapData = async () => {
  try {
    const data = await getSectorHeatmap({ type: sectorType.value, days: heatmapDays.value })
    heatmapData.value = data.data || []
    heatmapSectors.value = data.sectors || []
    heatmapDates.value = data.dates || []
    await nextTick()
    renderHeatmap()
  } catch (e) {
    console.error('获取热力图数据失败', e)
    ElMessage.error('获取热力图数据失败，请稍后重试')
  }
}

/**
 * 渲染板块收益热力图
 * 最多展示30个板块，颜色映射为红（涨）-中性-绿（跌）
 * 容器高度根据板块数量动态调整
 */
const renderHeatmap = () => {
  if (!heatmapChartRef.value || heatmapSectors.value.length === 0) return

  if (!heatmapChart) {
    heatmapChart = echarts.init(heatmapChartRef.value)
  }

  const sectors = heatmapSectors.value.slice(0, 30) // 最多显示30个板块
  const dates = heatmapDates.value

  // 构建数据矩阵
  const data = []
  heatmapData.value.forEach(item => {
    const x = dates.indexOf(item.date)
    const y = sectors.indexOf(item.sector)
    if (x >= 0 && y >= 0) {
      data.push([x, y, Number(item.value)])
    }
  })

  const maxVal = Math.max(...data.map(d => Math.abs(d[2])), 1)

  heatmapChart.setOption({
    tooltip: {
      position: 'top',
      backgroundColor: 'rgba(0,0,0,0.8)',
      borderColor: '#333',
      textStyle: { color: '#fff', fontSize: 12 },
      formatter: (params) => {
        const [x, y, val] = params.data
        return `${sectors[y]}<br/>${dates[x]}<br/>收益: ${val >= 0 ? '+' : ''}${val.toFixed(2)}%`
      }
    },
    grid: { left: '15%', right: '10%', top: '5%', bottom: '15%' },
    xAxis: {
      type: 'category',
      data: dates,
      splitArea: { show: true },
      axisLabel: {
        color: '#999',
        fontSize: 10,
        rotate: 45,
        formatter: (val) => val.substring(5) // 只显示 MM-DD
      }
    },
    yAxis: {
      type: 'category',
      data: sectors,
      splitArea: { show: true },
      axisLabel: { color: '#999', fontSize: 11 }
    },
    visualMap: {
      min: -maxVal,
      max: maxVal,
      calculable: true,
      orient: 'horizontal',
      left: 'center',
      bottom: '0%',
      inRange: {
        color: ['#52c41a', '#2a2a4a', '#f5222d']
      },
      textStyle: { color: '#999' }
    },
    series: [{
      type: 'heatmap',
      data: data,
      label: { show: false },
      emphasis: {
        itemStyle: { shadowBlur: 10, shadowColor: 'rgba(0, 0, 0, 0.5)' }
      }
    }]
  })

  // 动态调整高度（始终重置，避免只增不减）
  const height = Math.max(400, sectors.length * 25 + 100)
  heatmapChartRef.value.style.height = height + 'px'
  heatmapChart.resize()
}

/**
 * 渲染各板块的 sparkline 走势迷你图
 * 先清理旧图表实例，再为每个板块初始化独立的 ECharts 实例
 */
const renderSparklines = () => {
  // 先清理所有旧的sparkline图表
  Object.keys(sparklineCharts).forEach(key => {
    if (sparklineCharts[key]) {
      sparklineCharts[key].dispose()
      delete sparklineCharts[key]
    }
  })

  sectors.value.forEach(sector => {
    const el = sparklineRefs.value[sector.name]
    if (!el || !sector.returnHistory?.length) return

    const chart = echarts.init(el)
    sparklineCharts[sector.name] = chart

    const data = sector.returnHistory
    const isUp = data[data.length - 1] >= 0

    chart.setOption({
      grid: { left: 0, right: 0, top: 0, bottom: 0 },
      xAxis: { type: 'category', show: false, data: data.map((_, i) => i) },
      yAxis: { type: 'value', show: false },
      series: [{
        type: 'line',
        data: data,
        smooth: true,
        symbol: 'none',
        lineStyle: { width: 1.5, color: isUp ? '#f5222d' : '#52c41a' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: isUp ? 'rgba(245,34,45,0.2)' : 'rgba(82,196,26,0.2)' },
            { offset: 1, color: 'transparent' }
          ])
        }
      }]
    })
  })
}

/** 窗口大小变化时重绘热力图和所有 sparkline 图表 */
const handleResize = () => {
  heatmapChart?.resize()
  Object.values(sparklineCharts).forEach(c => c?.resize())
}

onMounted(() => {
  fetchAllData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  heatmapChart?.dispose()
  Object.values(sparklineCharts).forEach(c => c?.dispose())
})
</script>

<style scoped>
.sector-rotation-page {
  padding: 20px;
  max-width: 1400px;
  margin: 0 auto;
}

.dark-card {
  background: var(--bg-primary, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a4a);
  border-radius: 12px;
  padding: 24px;
  margin-bottom: 20px;
}

.controls {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.controls-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.controls-left h2 {
  margin: 0;
  font-size: 20px;
  color: var(--text-primary, #fff);
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.section-header h3 {
  margin: 0;
  font-size: 16px;
  color: var(--text-primary, #fff);
}

.subtitle {
  font-size: 12px;
  color: var(--text-secondary, #999);
}

/* 四象限 */
.quadrant-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-top: 16px;
}

.quadrant {
  padding: 16px;
  border-radius: 8px;
  background: var(--bg-secondary, #16162a);
}

.quadrant-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #fff);
  margin-bottom: 4px;
}

.quadrant-desc {
  font-size: 11px;
  color: var(--text-secondary, #999);
  margin-bottom: 12px;
}

.quadrant-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.tag-item {
  margin: 0;
}

.more {
  font-size: 12px;
  color: var(--text-secondary, #999);
  line-height: 24px;
}

.rotation-speed {
  margin-top: 16px;
  text-align: center;
  font-size: 14px;
  color: var(--text-secondary, #999);
}

/* 热力图 */
.heatmap-chart {
  width: 100%;
  min-height: 400px;
}

.chart-placeholder {
  min-height: 400px;
  padding: 20px;
}

/* 动量排名 */
.rank-badge {
  display: inline-block;
  width: 24px;
  height: 24px;
  line-height: 24px;
  text-align: center;
  border-radius: 50%;
  font-size: 12px;
  color: var(--text-secondary, #999);
}

.rank-badge.top {
  background: linear-gradient(135deg, #f5222d, #ff7a45);
  color: #fff;
}

.momentum-value {
  font-weight: 600;
  color: #4f8eff;
}

.sparkline-cell {
  width: 80px;
  height: 30px;
}

.text-rise {
  color: #f5222d !important;
}

.text-fall {
  color: #52c41a !important;
}

@media (max-width: 768px) {
  .sector-rotation-page {
    padding: 10px;
  }

  .controls {
    flex-direction: column;
    gap: 12px;
  }

  .quadrant-grid {
    grid-template-columns: 1fr;
  }

  .heatmap-chart {
    min-height: 300px;
  }
}
</style>
