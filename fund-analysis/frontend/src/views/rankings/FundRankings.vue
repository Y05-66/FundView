<template>
  <div class="page-container">
    <div class="card dark-card">
      <div class="card-header">
        <div class="title-area">
          <h3>基金排行榜</h3>
          <span v-if="dataDate" class="data-date">数据日期: {{ dataDate }}</span>
        </div>
        <div class="header-controls">
          <el-select v-model="fundType" @change="onFundTypeChange" placeholder="全部类型" clearable size="small" style="width: 120px">
            <el-option label="全部类型" :value="null" />
            <el-option label="股票型" :value="1" />
            <el-option label="混合型" :value="2" />
            <el-option label="债券型" :value="3" />
            <el-option label="货币型" :value="4" />
            <el-option label="另类" :value="5" />
            <el-option label="FOF" :value="6" />
            <el-option label="QDII" :value="7" />
          </el-select>
          <el-radio-group v-model="rankType" @change="fetchRankings" size="small">
            <el-radio-button label="hot">热门排行</el-radio-button>
            <el-radio-button label="return1w">近1周</el-radio-button>
            <el-radio-button label="return1m">近1月</el-radio-button>
            <el-radio-button label="return1y">近1年</el-radio-button>
            <el-radio-button label="scale">规模排行</el-radio-button>
            <el-radio-button label="fee">费率排行</el-radio-button>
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

      <el-table :data="rankList" stripe v-loading="loading" height="600" @sort-change="handleSortChange">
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
        <el-table-column label="数值" width="110" sortable="custom" prop="metricValue">
          <template #default="{ row }">
            <span :class="getColorClass(row.metricValue)" class="metric-value">
              {{ formatMetric(row.metricValue) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="近1周" width="100" sortable="custom" prop="return1w">
          <template #default="{ row }">
            <span :class="getColorClass(row.return1w)">{{ formatMetric(row.return1w) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="近1月" width="100" sortable="custom" prop="return1m">
          <template #default="{ row }">
            <span :class="getColorClass(row.return1m)">{{ formatMetric(row.return1m) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="近1年" width="100" sortable="custom" prop="return1y">
          <template #default="{ row }">
            <span :class="getColorClass(row.return1y)">{{ formatMetric(row.return1y) }}</span>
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
              <span :class="getColorClass(row.return1w)">{{ formatMetric(row.return1w) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近1月" width="80">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1m)">{{ formatMetric(row.return1m) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="近1年" width="80">
            <template #default="{ row }">
              <span :class="getColorClass(row.return1y)">{{ formatMetric(row.return1y) }}</span>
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
import { ref, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getRankings } from '@/api/fund'
import { ElMessage } from 'element-plus'
import { Filter, Download } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const rankList = ref([])
const rankType = ref('hot')
const fundType = ref(null)
const pagination = ref({ page: 1, size: 20, total: 0 })
const dataDate = ref(null)

// 筛选和对比功能
const showFilters = ref(false)
const showCompare = ref(false)
const compareList = ref([])
const filters = ref({
  minAsset: '',
  maxAsset: '',
  minFee: '',
  maxFee: ''
})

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
    if (filters.value.minAsset) params.minAsset = filters.value.minAsset
    if (filters.value.maxAsset) params.maxAsset = filters.value.maxAsset
    if (filters.value.minFee) params.minFee = filters.value.minFee
    if (filters.value.maxFee) params.maxFee = filters.value.maxFee

    const res = await getRankings(rankType.value, params)
    rankList.value = (res.records || []).map(item => ({
      ...item,
      _selected: compareList.value.some(c => c.fundCode === item.fundCode)
    }))
    pagination.value.total = res.total || 0
    if (res.records && res.records.length > 0 && res.records[0].dataDate) {
      dataDate.value = res.records[0].dataDate
    } else {
      dataDate.value = null
    }
  } catch (e) { console.error(e) }
  finally { loading.value = false }
}

function onFundTypeChange() {
  pagination.value.page = 1
  fetchRankings()
}

function handleSizeChange(newSize) {
  pagination.value.size = newSize
  pagination.value.page = 1
  fetchRankings()
}

function applyFilters() {
  pagination.value.page = 1
  fetchRankings()
}

function resetFilters() {
  filters.value = { minAsset: '', maxAsset: '', minFee: '', maxFee: '' }
  pagination.value.page = 1
  fetchRankings()
}

async function handleExport() {
  try {
    const { exportRankings } = await import('@/utils/export')
    exportRankings(rankList.value, rankType.value)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  }
}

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

function toggleCompare(row) {
  if (row._selected) {
    if (compareList.value.length >= 4) {
      row._selected = false
      return
    }
    compareList.value.push(row)
  } else {
    compareList.value = compareList.value.filter(c => c.fundCode !== row.fundCode)
  }
}

function removeCompare(row) {
  compareList.value = compareList.value.filter(c => c.fundCode !== row.fundCode)
  rankList.value.forEach(item => {
    if (item.fundCode === row.fundCode) item._selected = false
  })
}

function clearCompare() {
  compareList.value = []
  rankList.value.forEach(item => { item._selected = false })
}

function goToCompare() {
  if (compareList.value.length < 2) return
  const codes = compareList.value.map(c => c.fundCode).join(',')
  router.push(`/funds/compare?codes=${codes}`)
}

function formatMetric(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

watch(() => route.params.type, (val) => {
  if (val) rankType.value = val
}, { immediate: true })

onMounted(fetchRankings)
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
  font-size: 12.5px;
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
  font-size: 12.5px;
  color: var(--text-secondary, #8b8b9e);
}

.metric-value {
  font-weight: 600;
}

.sector-tag {
  margin-right: 4px;
  margin-bottom: 2px;
}

.action-btn {
  background: rgba(79, 142, 255, 0.15) !important;
  border: 1px solid rgba(79, 142, 255, 0.3) !important;
  color: #4f8eff !important;
  font-weight: 500;
  border-radius: 6px;
  transition: all 0.2s ease;
}

.action-btn:hover {
  background: rgba(79, 142, 255, 0.25) !important;
  border-color: rgba(79, 142, 255, 0.5) !important;
  transform: translateY(-1px);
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
</style>
