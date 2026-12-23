<!--
  FundRankings - 基金排行榜页面，按多维度展示基金排名

  主要功能：
  - 多榜单切换（热门/收益/费率/规模排名），按基金类型筛选
  - 支持基金对比选择、导出排名数据
  - 排名数据定时刷新，支持分页浏览
  - 数据来源：GET /api/v1/rankings
-->
<template>
  <div class="page-container">
    <div class="card dark-card">
      <div class="card-header">
        <div class="title-area">
          <h3>基金排行榜</h3>
          <span v-if="dataDate" class="data-date">数据日期: {{ dataDate }}</span>
          <span v-if="estimateMode" class="estimate-mode-tag">盘中估值 · 19:00 后自动切换实际净值</span>
        </div>
        <div class="header-controls">
          <el-select v-model="fundType" @change="onFundTypeChange" placeholder="全部类型" clearable size="small" style="width: 120px">
            <el-option label="全部类型" :value="null" />
            <el-option v-for="cat in sharedFundTypes" :key="cat.code" :label="cat.name" :value="cat.code" />
          </el-select>
          <el-radio-group v-model="rankType" @change="onRankTypeChange" size="small">
            <el-radio-button v-for="opt in rankTypeOptions" :key="opt.value" :label="opt.value">{{ opt.label }}</el-radio-button>
          </el-radio-group>
          <el-button size="small" @click="handleExport">
            <el-icon><Download /></el-icon> 导出
          </el-button>
          <el-button size="small" @click="showFilters = !showFilters" :type="showFilters ? 'primary' : ''">
            <el-icon><Filter /></el-icon> 筛选
          </el-button>
          <el-button size="small" @click="showCompare = !showCompare" :type="compareList.length > 0 ? 'primary' : ''">
            对比 ({{ compareList.length }})
          </el-button>
        </div>
      </div>

      <!-- 高级筛选面板 -->
      <div v-show="showFilters" class="filter-panel">
        <div class="filter-row">
          <div class="filter-item">
            <span class="filter-label">规模范围（亿）</span>
            <div class="filter-range">
              <el-input v-model="filters.minAsset" placeholder="最小" size="small" type="number" />
              <span class="range-sep">-</span>
              <el-input v-model="filters.maxAsset" placeholder="最大" size="small" type="number" />
            </div>
          </div>
          <div class="filter-item">
            <span class="filter-label">费率范围（%）</span>
            <div class="filter-range">
              <el-input v-model="filters.minFee" placeholder="最小" size="small" type="number" />
              <span class="range-sep">-</span>
              <el-input v-model="filters.maxFee" placeholder="最大" size="small" type="number" />
            </div>
          </div>
          <div class="filter-item">
            <el-button type="primary" size="small" @click="applyFilters">应用筛选</el-button>
            <el-button size="small" @click="resetFilters">重置</el-button>
          </div>
        </div>
      </div>

      <el-table :data="rankList" stripe v-loading="loading" height="600" @sort-change="handleSortChange" empty-text="暂无排行数据">
        <template #empty>
          <div style="padding: 40px 0; text-align: center;">
            <el-icon :size="48" style="color: var(--text-secondary, #8b8b9e); margin-bottom: 12px;"><Histogram /></el-icon>
            <p style="color: var(--text-secondary, #8b8b9e); margin: 0;">暂无排行数据</p>
            <p style="color: var(--text-tertiary, #555); font-size: 13px; margin-top: 4px;">请稍后再试或切换排行类型</p>
          </div>
        </template>
        <el-table-column prop="rank" label="排名" width="70" align="center">
          <template #default="{ row }">
            <span :class="['rank-badge', row.rank <= 3 ? 'rank-top' : '']">{{ row.rank }}</span>
          </template>
        </el-table-column>
        <el-table-column width="40" align="center">
          <template #default="{ row }">
            <el-checkbox v-model="row._selected" @change="toggleCompare(row)" />
          </template>
        </el-table-column>
        <el-table-column prop="fundCode" label="基金代码" width="100">
          <template #default="{ row }">
            <span class="fund-code">{{ row.fundCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="fundName" label="基金名称" min-width="200">
          <template #default="{ row }">
            <el-link type="primary" @click="router.push(`/funds/${row.fundCode}`)" class="fund-name-link">
              {{ row.fundName }}<span v-if="row.navDateLabel" class="nav-date-label">{{ row.navDateLabel }}</span>
            </el-link>
          </template>
        </el-table-column>
        <el-table-column label="板块" width="180">
          <template #default="{ row }">
            <template v-if="row.tags && row.tags.length">
              <el-tag v-for="tag in row.tags.slice(0, 2)" :key="tag" size="small" type="warning" class="sector-tag">{{ tag }}</el-tag>
            </template>
            <span v-else class="metric-label">-</span>
          </template>
        </el-table-column>
        <el-table-column :label="metricLabel" width="110" sortable="custom" prop="metricValue">
          <template #default="{ row }">
            <span :class="getColorClass(row.metricValue)" class="metric-value">
              {{ formatMetric(row.metricValue) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="近1周" width="100" sortable="custom" prop="return1w">
          <template #default="{ row }">
            <span :class="getColorClass(row.return1w)" class="metric-value">{{ formatMetric(row.return1w) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="近1月" width="100" sortable="custom" prop="return1m">
          <template #default="{ row }">
            <span :class="getColorClass(row.return1m)" class="metric-value">{{ formatMetric(row.return1m) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="近1年" width="100" sortable="custom" prop="return1y">
          <template #default="{ row }">
            <span :class="getColorClass(row.return1y)" class="metric-value">{{ formatMetric(row.return1y) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80">
          <template #default="{ row }">
            <el-button class="action-btn" @click="router.push(`/funds/${row.fundCode}`)" size="small">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrapper">
        <el-pagination
          v-model:current-page="pagination.page"
          v-model:page-size="pagination.size"
          :page-sizes="[10, 20, 50, 100]"
          :total="pagination.total"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="fetchRankings"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <!-- 基金对比面板 -->
    <el-dialog v-model="showCompare" title="基金对比" width="900px" top="5vh">
      <div v-if="compareList.length === 0" class="compare-empty">
        <p>请在排行榜中勾选基金进行对比（最多4只）</p>
      </div>
      <div v-else class="compare-content">
        <el-table :data="compareList" stripe border size="small">
          <el-table-column prop="fundCode" label="代码" width="80" />
          <el-table-column prop="fundName" label="名称" min-width="120" />
          <el-table-column label="近1周" width="80">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1w)" class="metric-value">{{ formatMetric(row.return1w) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近1月" width="80">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1m)" class="metric-value">{{ formatMetric(row.return1m) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近1年" width="80">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1y)" class="metric-value">{{ formatMetric(row.return1y) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="60">
            <template #default="{ row }">
              <el-button type="danger" size="small" link @click="removeCompare(row)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="compare-actions">
          <el-button type="primary" @click="goToCompare">查看详情对比</el-button>
          <el-button @click="clearCompare">清空</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted, watch, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getRankings } from '@/api/fund'
import { invalidateCacheByPrefix } from '@/utils/cache'
import { ElMessage } from 'element-plus'
import { Filter, Download, Histogram } from '@element-plus/icons-vue'
import { loadFundTypes, fundTypes as sharedFundTypes } from '@/utils/fundTypes'
import { loadAppConfig, rankingTypeNames as sharedRankingTypeNames } from '@/utils/appConfig'

const route = useRoute()
const router = useRouter()
/** 排行数据加载状态 */
const loading = ref(false)
/** 排行列表数据 */
const rankList = ref([])
/** 当前排行类型（hot/return1w/return1m/return1y/scale/fee） */
const rankType = ref('hot')
/** 排行类型选项（显示名称来自后端公开配置，代码不写死） */
const rankTypeOptions = computed(() =>
  Object.entries(sharedRankingTypeNames.value).map(([value, label]) => ({ value, label }))
)
/** 基金类型筛选（null 表示全部） */
const fundType = ref(null)
/** 分页配置 */
const pagination = ref({ page: 1, size: 20, total: 0 })
/** 排行数据日期 */
const dataDate = ref(null)
/** 是否为盘中估值口径（19:00 前显示当日估值涨幅，实际净值入库后自动切换） */
const estimateMode = ref(false)

/** 指标列名称（热榜按当前口径显示，19:00 前为估值涨幅，之后为实际日涨幅） */
const metricLabel = computed(() => {
  if (rankType.value === 'hot') return estimateMode.value ? '估值涨幅(%)' : '日涨幅(%)'
  return '数值'
})

// ========== 筛选和对比功能 ==========
/** 是否显示高级筛选面板 */
const showFilters = ref(false)
/** 是否显示对比弹窗 */
const showCompare = ref(false)
/** 对比基金列表（最多4只） */
const compareList = ref([])
/** 高级筛选条件 */
const filters = ref({
  minAsset: '',
  maxAsset: '',
  minFee: '',
  maxFee: ''
})

/**
 * 切换排行类型时清除缓存并重新加载数据
 */
function onRankTypeChange() {
  pagination.value.page = 1
  invalidateCacheByPrefix('/rankings/')
  fetchRankings()
}

/**
 * 请求排行数据
 * 组合排行类型、基金类型、筛选条件等参数，返回带分页的排名列表
 * 同步勾选状态到对比列表
 */
async function fetchRankings() {
  loading.value = true
  try {
    const params = {
      page: pagination.value.page,
      size: pagination.value.size
    }
    if (fundType.value != null) {
      params.fundType = fundType.value
    }
    // 添加筛选参数
    if (filters.value.minAsset) params.minAsset = Number(filters.value.minAsset)
    if (filters.value.maxAsset) params.maxAsset = Number(filters.value.maxAsset)
    if (filters.value.minFee) params.minFee = Number(filters.value.minFee)
    if (filters.value.maxFee) params.maxFee = Number(filters.value.maxFee)

    const res = await getRankings(rankType.value, params)
    rankList.value = (res.records || []).map(item => ({
      ...item,
      _selected: compareList.value.some(c => c.fundCode === item.fundCode)
    }))
    pagination.value.total = res.total || 0
    if (res.records && res.records.length > 0 && res.records[0].dataDate) {
      dataDate.value = res.records[0].dataDate
      estimateMode.value = res.records[0].isEstimate === true
    } else {
      dataDate.value = null
      estimateMode.value = false
    }
  } catch (e) {
    console.error(e)
    ElMessage.error('加载排行数据失败，请稍后重试')
  }
  finally { loading.value = false }
}

/**
 * 基金类型筛选变更，重置分页并重新加载
 */
function onFundTypeChange() {
  pagination.value.page = 1
  invalidateCacheByPrefix('/rankings/')
  fetchRankings()
}

/**
 * 分页大小变更，重置到第一页
 * @param {number} newSize - 新的每页条数
 */
function handleSizeChange(newSize) {
  pagination.value.size = newSize
  pagination.value.page = 1
  fetchRankings()
}

/** 应用高级筛选条件，重置分页并请求数据 */
function applyFilters() {
  pagination.value.page = 1
  fetchRankings()
}

/** 重置所有筛选条件并重新加载数据 */
function resetFilters() {
  filters.value = { minAsset: '', maxAsset: '', minFee: '', maxFee: '' }
  pagination.value.page = 1
  fetchRankings()
}

/**
 * 导出当前排行数据为文件
 * 动态导入 export 工具模块
 */
async function handleExport() {
  try {
    const { exportRankings } = await import('@/utils/export')
    await exportRankings(rankList.value, rankType.value)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  }
}

/**
 * 表格列排序变更处理（前端本地排序）
 * @param {Object} param0 - 排序参数
 * @param {string} param0.prop - 排序字段
 * @param {string} param0.order - 排序方向（ascending/descending）
 */
function handleSortChange({ prop, order }) {
  if (!prop || !order) {
    fetchRankings()
    return
  }
  const sorted = [...rankList.value].sort((a, b) => {
    const valA = Number(a[prop]) || 0
    const valB = Number(b[prop]) || 0
    return order === 'ascending' ? valA - valB : valB - valA
  })
  rankList.value = sorted
}

/**
 * 切换基金的对比勾选状态
 * 对比列表最多容纳4只基金，超出时给出提示
 * @param {Object} row - 排行行数据
 */
function toggleCompare(row) {
  if (row._selected) {
    if (compareList.value.length >= 4) {
      row._selected = false
      ElMessage.warning('最多只能同时对比4只基金')
      return
    }
    compareList.value.push(row)
  } else {
    compareList.value = compareList.value.filter(c => c.fundCode !== row.fundCode)
  }
}

/**
 * 从对比列表中移除指定基金
 * @param {Object} row - 待移除的基金数据
 */
function removeCompare(row) {
  compareList.value = compareList.value.filter(c => c.fundCode !== row.fundCode)
  rankList.value.forEach(item => {
    if (item.fundCode === row.fundCode) item._selected = false
  })
}

/** 清空对比列表并取消所有勾选 */
function clearCompare() {
  compareList.value = []
  rankList.value.forEach(item => { item._selected = false })
}

/**
 * 跳转到基金详情对比页面（至少需选择2只基金）
 */
function goToCompare() {
  if (compareList.value.length < 2) return
  const codes = compareList.value.map(c => c.fundCode).join(',')
  router.push(`/funds/compare?codes=${codes}`)
}

/**
 * 格式化排行指标数值（带正负号和百分号）
 * @param {number|string} val - 指标值
 * @returns {string} 格式化后的字符串，如 +12.34%
 */
function formatMetric(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

/**
 * 根据数值正负返回涨跌 CSS 类名
 * @param {number|string} val - 数值
 * @returns {string} 'text-rise' / 'text-fall' / ''
 */
function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

watch(() => route.params.type, (val) => {
  if (val) rankType.value = val
  fetchRankings()
}, { immediate: true })

// onMounted 仅负责加载基金类型选项与业务配置（排行数据已由 watcher immediate: true 触发）
onMounted(() => {
  loadFundTypes()
  loadAppConfig()
})
</script>

<style scoped>
.title-area {
  display: flex;
  align-items: center;
  gap: 12px;
}

.data-date {
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--border-primary, var(--tint-04));
  padding: 4px 10px;
  border-radius: 6px;
}

.estimate-mode-tag {
  font-size: 12px;
  color: #f5a623;
  background: rgba(245, 166, 35, 0.12);
  border: 1px solid rgba(245, 166, 35, 0.4);
  padding: 3px 10px;
  border-radius: 6px;
  white-space: nowrap;
}

.estimate-badge {
  color: #f5a623;
  background: rgba(245, 166, 35, 0.12);
  border: 1px solid rgba(245, 166, 35, 0.4);
}

.estimate-notice {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 10px 0 0;
  padding: 8px 12px;
  font-size: 12.5px;
  line-height: 1.6;
  color: #f5a623;
  background: rgba(245, 166, 35, 0.08);
  border: 1px solid rgba(245, 166, 35, 0.25);
  border-radius: 8px;
}

.metric-header {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.metric-question {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  cursor: pointer;
  vertical-align: -1px;
}

.est-tag {
  display: inline-block;
  margin-left: 4px;
  padding: 0 4px;
  font-size: 10px;
  line-height: 14px;
  font-weight: 500;
  color: #f5a623;
  background: rgba(245, 166, 35, 0.12);
  border: 1px solid rgba(245, 166, 35, 0.35);
  border-radius: 4px;
  vertical-align: 1px;
  cursor: default;
}

.header-controls {
  display: flex;
  align-items: center;
  gap: 12px;
}

.pagination-wrapper {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.rank-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary, #8b8b9e);
  background: var(--border-primary, var(--tint-04));
}

.rank-top {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  color: var(--text-on-accent, #e8e8f0);
}

.fund-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.fund-name-link {
  font-weight: 500;
}

.nav-date-label {
  font-size: 11px;
  color: var(--text-dim, #666);
  margin-left: 4px;
  font-weight: 400;
}

.metric-label {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.metric-value {
  font-weight: 600;
}

.sector-tag {
  margin-right: 4px;
  margin-bottom: 2px;
}

/* 筛选面板 */
.filter-panel {
  margin: 12px 0;
  padding: 16px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 8px;
  border: 1px solid rgba(255, 255, 255, 0.06);
}

.filter-row {
  display: flex;
  align-items: center;
  gap: 20px;
  flex-wrap: wrap;
}

.filter-item {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-label {
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
  white-space: nowrap;
}

.filter-range {
  display: flex;
  align-items: center;
  gap: 4px;
}

.filter-range .el-input {
  width: 80px;
}

.range-sep {
  color: var(--text-secondary, #8b8b9e);
}

/* 对比面板 */
.compare-empty {
  text-align: center;
  padding: 40px;
  color: var(--text-secondary, #8b8b9e);
}

.compare-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.compare-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

/* 移动端适配 */
@media (max-width: 768px) {
  .rankings-page {
    padding: 12px;
  }

  .page-header {
    flex-direction: column;
    gap: 12px;
    align-items: flex-start;
  }

  .header-controls {
    width: 100%;
    flex-wrap: wrap;
    gap: 8px;
  }

  .filter-panel {
    padding: 12px;
  }

  .filter-row {
    flex-direction: column;
    gap: 8px;
  }

  .filter-item {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }

  .pagination-wrapper {
    justify-content: center;
  }

  :deep(.el-table) {
    font-size: 12px;
  }

  :deep(.el-table .el-table__cell) {
    padding: 6px 4px;
  }
}
</style>