<!--
  ManagerCompare - 基金经理对比分析页面

  主要功能：
  - 多经理基本信息对比（任职年限、管理规模、从业经历）
  - 业绩指标对比（年化收益、波动率、最大回撤、夏普比率）
  - 旗下基金业绩对比
  - 风险收益散点图
  - 雷达图多维度对比

  路由：/manager/compare?ids=1,2,3
  参数：ids - 逗号分隔的经理 ID 列表
-->
<template>
  <div class="page-container manager-compare-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <el-button link @click="router.back()">
            <el-icon><ArrowLeft /></el-icon> 返回
          </el-button>
          <h3>基金经理对比</h3>
        </div>
      </div>

      <div v-loading="loading" class="compare-content">
        <!-- Comparison Table -->
        <div class="card dark-card table-card">
          <div class="card-header">
            <h3>基本信息对比</h3>
          </div>
          <el-table :data="managers" stripe border size="small" class="compare-table">
            <el-table-column prop="managerName" label="基金经理" width="120" fixed />
            <el-table-column prop="company" label="所属公司" min-width="150" />
            <el-table-column label="任职年限" width="100" align="center">
              <template #default="{ row }">
                <span class="num-cell">{{ formatTenure(row.tenureDays) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="管理规模(亿)" width="120" align="right">
              <template #default="{ row }">
                <span class="num-cell">{{ row.totalScale ? Number(row.totalScale).toFixed(2) : '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="基金数量" width="90" align="center">
              <template #default="{ row }">
                <span class="num-cell">{{ row.fundCount || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="年化收益率" width="110" align="right">
              <template #default="{ row }">
                <span :class="['return-cell', getColorClass(row.annualizedReturn)]">
                  {{ formatReturn(row.annualizedReturn) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="超额收益" width="100" align="right">
              <template #default="{ row }">
                <span :class="['return-cell', getColorClass(row.excessReturn)]">
                  {{ formatReturn(row.excessReturn) }}
                </span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <!-- Radar Chart -->
        <div class="card dark-card chart-card">
          <div class="card-header">
            <h3>综合能力雷达图</h3>
          </div>
          <div ref="radarChartRef" class="chart-container"></div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { compareManagers } from '@/api/fund'
import echarts from '@/utils/echarts'
import { ArrowLeft } from '@element-plus/icons-vue'

/**
 * 基金经理对比页面
 * 对比多位基金经理的基本信息和业绩指标，通过雷达图展示综合能力差异
 */
const route = useRoute()
const router = useRouter()

const loading = ref(false)
const managers = ref([])

const radarChartRef = ref(null)
let radarChart = null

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
 * 从路由参数获取基金经理ID列表，请求对比数据并渲染雷达图
 */
async function fetchData() {
  const ids = route.query.ids
  if (!ids) return

  loading.value = true
  try {
    const res = await compareManagers(ids)
    managers.value = res || []
    await nextTick()
    renderRadar()
  } catch (e) {
    console.error(e)
  } finally {
    loading.value = false
  }
}

/**
 * 渲染基金经理综合能力雷达图，维度包括任职年限、管理规模、年化收益、超额收益、基金数量
 */
function renderRadar() {
  if (!radarChartRef.value || managers.value.length === 0) return
  if (radarChart) radarChart.dispose()
  radarChart = echarts.init(radarChartRef.value)

  const colors = ['#4f8eff', '#a855f7', '#f5222d', '#52c41a', '#faad14', '#ec4899', '#14b8a6']

  // Normalize values for radar dimensions
  const maxTenure = Math.max(...managers.value.map(m => Number(m.tenureDays || 0)), 1)
  const maxScale = Math.max(...managers.value.map(m => Number(m.totalScale || 0)), 1)
  const maxReturn = Math.max(...managers.value.map(m => Math.abs(Number(m.annualizedReturn || 0))), 1)
  const maxExcess = Math.max(...managers.value.map(m => Math.abs(Number(m.excessReturn || 0))), 1)
  const maxFundCount = Math.max(...managers.value.map(m => Number(m.fundCount || 0)), 1)

  const indicator = [
    { name: '任职年限', max: 100 },
    { name: '管理规模', max: 100 },
    { name: '年化收益', max: 100 },
    { name: '超额收益', max: 100 },
    { name: '基金数量', max: 100 }
  ]

  const seriesData = managers.value.map((m, i) => ({
    name: m.managerName,
    value: [
      (Number(m.tenureDays || 0) / maxTenure * 100).toFixed(1),
      (Number(m.totalScale || 0) / maxScale * 100).toFixed(1),
      (Math.abs(Number(m.annualizedReturn || 0)) / maxReturn * 100).toFixed(1),
      (Math.abs(Number(m.excessReturn || 0)) / maxExcess * 100).toFixed(1),
      (Number(m.fundCount || 0) / maxFundCount * 100).toFixed(1)
    ],
    lineStyle: { color: colors[i % colors.length], width: 2 },
    areaStyle: { color: colors[i % colors.length], opacity: 0.15 },
    itemStyle: { color: colors[i % colors.length] }
  }))

  radarChart.setOption({
    tooltip: {
      trigger: 'item',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.1)',
      textStyle: { color: '#e8e8f0', fontSize: 12 }
    },
    legend: {
      data: managers.value.map(m => m.managerName),
      textStyle: { color: '#8b8b9e', fontSize: 11 },
      bottom: 0
    },
    radar: {
      indicator,
      shape: 'polygon',
      radius: '65%',
      center: ['50%', '45%'],
      axisName: {
        color: '#8b8b9e',
        fontSize: 12
      },
      splitArea: {
        areaStyle: {
          color: [
            'rgba(255, 255, 255, 0.01)',
            'rgba(255, 255, 255, 0.02)'
          ]
        }
      },
      splitLine: {
        lineStyle: { color: 'rgba(255, 255, 255, 0.06)' }
      },
      axisLine: {
        lineStyle: { color: 'rgba(255, 255, 255, 0.06)' }
      }
    },
    series: [{
      type: 'radar',
      data: seriesData
    }]
  })
}

/**
 * 窗口大小变化时重新调整图表尺寸
 */
function handleResize() {
  radarChart?.resize()
}

onMounted(() => {
  fetchData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (radarChart) {
    radarChart.dispose()
    radarChart = null
  }
})
</script>

<style scoped>
.manager-compare-page {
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

.compare-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* Table */
.table-card {
  padding: 16px;
}

.compare-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.compare-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.compare-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 8px 0;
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

/* Chart */
.chart-card {
  padding: 16px;
}

.chart-container {
  height: 400px;
}

@media (max-width: 768px) {
  .chart-container {
    height: 320px;
  }
}
</style>
