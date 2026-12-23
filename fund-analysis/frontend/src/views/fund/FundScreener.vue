<!--
  FundScreener - 多条件基金筛选器

  主要功能：
  - 多维度筛选条件（基金类型、近1年收益、风险等级、基金规模、管理费率）
  - 实时筛选结果展示（表格形式，含基金代码、名称、类型、规模、收益等）
  - 排序控制（支持按收益、规模、费率等排序，升降序切换）
  - 筛选条件标签管理（快速移除单个条件或一键重置）
  - 分页浏览（支持调整每页条数）
  - 快速加入自选基金

  路由：/fund-screener
-->
<template>
  <div class="screener-page">
    <!-- 左侧筛选栏 -->
    <aside class="filter-sidebar">
      <div class="sidebar-header">
        <h2>筛选条件</h2>
        <el-button text @click="resetFilters" class="reset-btn" v-if="activeFilterCount > 0">
          <el-icon><RefreshLeft /></el-icon> 重置
        </el-button>
      </div>

      <div class="sidebar-content">
        <!-- 基金类型 -->
        <div class="filter-group">
          <div class="group-title">基金类型</div>
          <div class="checkbox-list">
            <label v-for="type in fundTypes" :key="type.value"
                   class="checkbox-item" :class="{ checked: filters.fundTypes.includes(type.value) }">
              <input type="checkbox" :value="type.value" v-model="filters.fundTypes" @change="search">
              <span class="checkbox-icon"></span>
              <span class="checkbox-label">{{ type.icon }} {{ type.label }}</span>
            </label>
          </div>
        </div>

        <!-- 业绩范围 -->
        <div class="filter-group">
          <div class="group-title">近1年收益</div>
          <div class="checkbox-list">
            <label v-for="opt in returnOptions" :key="opt.value"
                   class="checkbox-item" :class="{ checked: filters.returnRange === opt.value }">
              <input type="radio" name="returnRange" :value="opt.value" v-model="filters.returnRange" @change="search">
              <span class="radio-icon"></span>
              <span class="checkbox-label">{{ opt.label }}</span>
            </label>
          </div>
        </div>

        <!-- 风险等级 -->
        <div class="filter-group">
          <div class="group-title">风险等级</div>
          <div class="checkbox-list">
            <label v-for="opt in riskOptions" :key="opt.value"
                   class="checkbox-item" :class="{ checked: filters.riskLevel === opt.value }">
              <input type="radio" name="riskLevel" :value="opt.value" v-model="filters.riskLevel" @change="search">
              <span class="radio-icon"></span>
              <span class="checkbox-label">{{ opt.label }}</span>
            </label>
          </div>
        </div>

        <!-- 基金规模 -->
        <div class="filter-group">
          <div class="group-title">基金规模</div>
          <div class="checkbox-list">
            <label v-for="opt in assetPresets" :key="opt.label"
                   class="checkbox-item" :class="{ checked: filters.minAsset === opt.min && filters.maxAsset === opt.max }">
              <input type="radio" name="assetSize" :checked="filters.minAsset === opt.min && filters.maxAsset === opt.max"
                     @change="filters.minAsset = opt.min; filters.maxAsset = opt.max; search()">
              <span class="radio-icon"></span>
              <span class="checkbox-label">{{ opt.label }}</span>
            </label>
          </div>
        </div>

        <!-- 管理费率 -->
        <div class="filter-group">
          <div class="group-title">管理费率</div>
          <div class="checkbox-list">
            <label v-for="opt in feePresets" :key="opt.label"
                   class="checkbox-item" :class="{ checked: filters.minFee === opt.min && filters.maxFee === opt.max }">
              <input type="radio" name="feeRange" :checked="filters.minFee === opt.min && filters.maxFee === opt.max"
                     @change="filters.minFee = opt.min; filters.maxFee = opt.max; search()">
              <span class="radio-icon"></span>
              <span class="checkbox-label">{{ opt.label }}</span>
            </label>
          </div>
        </div>

        <!-- 排序 -->
        <div class="filter-group">
          <div class="group-title">排序方式</div>
          <div class="sort-controls">
            <el-select v-model="filters.sortBy" size="default" class="sort-select" @change="search">
              <el-option label="近1年收益" value="return1y" />
              <el-option label="近1月收益" value="return1m" />
              <el-option label="基金规模" value="netAsset" />
              <el-option label="管理费率" value="manageFeeRate" />
            </el-select>
            <div class="order-toggle">
              <span class="order-opt" :class="{ active: filters.sortOrder === 'desc' }"
                    @click="filters.sortOrder = 'desc'; search()">高→低</span>
              <span class="order-opt" :class="{ active: filters.sortOrder === 'asc' }"
                    @click="filters.sortOrder = 'asc'; search()">低→高</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 筛选按钮 -->
      <div class="sidebar-footer">
        <button class="apply-btn" @click="search" :disabled="loading">
          <span v-if="loading" class="btn-loading"></span>
          <span v-else>
            <el-icon><Search /></el-icon>
            应用筛选
            <span v-if="activeFilterCount > 0" class="btn-badge">{{ activeFilterCount }}</span>
          </span>
        </button>
      </div>
    </aside>

    <!-- 右侧结果区 -->
    <main class="result-main">
      <!-- 顶部信息栏 -->
      <div class="result-header">
        <div class="header-left">
          <h1>基金筛选</h1>
          <span class="result-count">找到 <strong>{{ pagination.total.toLocaleString() }}</strong> 只基金</span>
        </div>
        <div class="header-right">
          <!-- 已选条件 -->
          <div class="active-filters" v-if="activeFilterTags.length > 0">
            <span v-for="tag in activeFilterTags" :key="tag" class="active-tag">
              {{ tag }}
              <el-icon class="tag-close" @click="removeFilter(tag)"><Close /></el-icon>
            </span>
          </div>
        </div>
      </div>

      <!-- 基金列表 -->
      <div class="fund-table" v-loading="loading">
        <!-- 表头 -->
        <div class="table-header">
          <div class="col-code">基金代码</div>
          <div class="col-name">基金名称</div>
          <div class="col-type">类型</div>
          <div class="col-asset">规模</div>
          <div class="col-return-1m">近1月</div>
          <div class="col-return-1y">近1年</div>
          <div class="col-action">操作</div>
        </div>

        <!-- 表格内容 -->
        <div class="table-body">
          <div v-for="fund in fundList" :key="fund.fundCode" class="table-row"
               @click="router.push(`/funds/${fund.fundCode}`)">
            <div class="col-code">
              <span class="code-text">{{ fund.fundCode }}</span>
            </div>
            <div class="col-name">
              <span class="name-text">{{ fund.fundName }}</span>
            </div>
            <div class="col-type">
              <span class="type-tag" :class="'type-' + fund.fundType">{{ fund.fundTypeName }}</span>
            </div>
            <div class="col-asset">
              <span class="asset-text" v-if="fund.netAsset">{{ formatAsset(fund.netAsset) }}</span>
              <span class="asset-text dim" v-else>-</span>
            </div>
            <div class="col-return-1m">
              <span :class="['return-value', getColorClass(fund.return1m)]">{{ formatReturn(fund.return1m) }}</span>
            </div>
            <div class="col-return-1y">
              <span :class="['return-value', getColorClass(fund.return1y)]">{{ formatReturn(fund.return1y) }}</span>
            </div>
            <div class="col-action">
              <el-button size="small" type="primary" link @click.stop="addToWatchlist(fund)">
                + 自选
              </el-button>
            </div>
          </div>

          <!-- 空状态 -->
          <div v-if="!loading && fundList.length === 0" class="empty-state">
            <div class="empty-icon">📊</div>
            <div class="empty-text">没有找到符合条件的基金</div>
            <div class="empty-hint">试试调整筛选条件</div>
          </div>
        </div>

        <!-- 分页 -->
        <div class="table-footer" v-if="pagination.total > 0">
          <el-pagination
            v-model:current-page="pagination.page"
            v-model:page-size="pagination.size"
            :page-sizes="[20, 50, 100]"
            :total="pagination.total"
            layout="total, sizes, prev, pager, next"
            @current-change="search"
            @size-change="handleSizeChange"
          />
        </div>
      </div>
    </main>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getFundList, addToWatchlist as addWatchlist } from '@/api/fund'
import { ElMessage } from 'element-plus'
import { Search, RefreshLeft, Close } from '@element-plus/icons-vue'
import { loadFundTypes, fundTypes as sharedFundTypes } from '@/utils/fundTypes'
import { loadAppConfig, screenerRiskOptions as sharedScreenerRiskOptions } from '@/utils/appConfig'

const router = useRouter()
const loading = ref(false)
const fundList = ref([])
const totalFunds = ref(0)
const pagination = ref({ page: 1, size: 20, total: 0 })

// 基金类型来源于后端 /admin/categories 公开接口（utils/fundTypes 统一加载），
// 前端不写死任何类型名称，仅按类型码生成确定性图标做展示
const TYPE_ICONS = ['📈', '📊', '📋', '💰', '🧺', '🌐', '🌍', '🇺🇸']
const fundTypes = computed(() =>
  sharedFundTypes.value.map((t, i) => ({
    value: t.code,
    label: t.name,
    icon: TYPE_ICONS[i % TYPE_ICONS.length]
  }))
)

const returnOptions = [
  { label: '不限', value: '' },
  { label: '0 ~ 10%', value: '0-10' },
  { label: '10 ~ 30%', value: '10-30' },
  { label: '30 ~ 50%', value: '30-50' },
  { label: '50% 以上', value: '50+' }
]

// 风险等级筛选选项（来自后端公开配置 fund.analysis.screener.risk-options，代码不写死）
const riskOptions = computed(() =>
  Object.entries(sharedScreenerRiskOptions.value).map(([value, label]) => ({ value, label }))
)

const assetPresets = [
  { label: '小型 (<10亿)', min: null, max: 10 },
  { label: '中型 (10-100亿)', min: 10, max: 100 },
  { label: '大型 (100亿+)', min: 100, max: null },
  { label: '不限', min: null, max: null }
]

const feePresets = [
  { label: '低费率 (<0.5%)', min: null, max: 0.5 },
  { label: '中等 (0.5-1.5%)', min: 0.5, max: 1.5 },
  { label: '较高 (>1.5%)', min: 1.5, max: null },
  { label: '不限', min: null, max: null }
]

const filters = reactive({
  fundTypes: [],
  minAsset: null,
  maxAsset: null,
  minFee: null,
  maxFee: null,
  returnRange: '',
  riskLevel: '',
  sortBy: 'return1y',
  sortOrder: 'desc'
})

const activeFilterCount = computed(() => {
  let count = 0
  if (filters.fundTypes.length > 0) count++
  if (filters.minAsset != null || filters.maxAsset != null) count++
  if (filters.minFee != null || filters.maxFee != null) count++
  if (filters.returnRange) count++
  if (filters.riskLevel) count++
  return count
})

const activeFilterTags = computed(() => {
  const tags = []
  if (filters.fundTypes.length > 0) {
    tags.push(filters.fundTypes.map(t => fundTypes.value.find(ft => ft.value === t)?.label).join('+'))
  }
  if (filters.minAsset != null || filters.maxAsset != null) {
    if (filters.minAsset && filters.maxAsset) tags.push(`${filters.minAsset}-${filters.maxAsset}亿`)
    else if (filters.minAsset) tags.push(`>${filters.minAsset}亿`)
    else tags.push(`<${filters.maxAsset}亿`)
  }
  if (filters.minFee != null || filters.maxFee != null) {
    if (filters.minFee && filters.maxFee) tags.push(`费率${filters.minFee}-${filters.maxFee}%`)
    else if (filters.minFee) tags.push(`费率>${filters.minFee}%`)
    else tags.push(`费率<${filters.maxFee}%`)
  }
  if (filters.returnRange) {
    const opt = returnOptions.find(o => o.value === filters.returnRange)
    if (opt) tags.push(`收益${opt.label}`)
  }
  if (filters.riskLevel) {
    const opt = riskOptions.find(o => o.value === filters.riskLevel)
    if (opt) tags.push(opt.label)
  }
  return tags
})

function removeFilter(tag) {
  if (tag.includes('亿') && !tag.includes('费率')) {
    filters.minAsset = null; filters.maxAsset = null
  } else if (tag.includes('费率')) {
    filters.minFee = null; filters.maxFee = null
  } else if (tag.includes('收益')) {
    filters.returnRange = ''
  } else if (tag.includes('风险')) {
    filters.riskLevel = ''
  } else {
    filters.fundTypes = []
  }
  search()
}

function resetFilters() {
  filters.fundTypes = []
  filters.minAsset = null; filters.maxAsset = null
  filters.minFee = null; filters.maxFee = null
  filters.returnRange = ''; filters.riskLevel = ''
  filters.sortBy = 'return1y'; filters.sortOrder = 'desc'
  pagination.value.page = 1
  search()
}

async function search() {
  loading.value = true
  try {
    const params = {
      page: pagination.value.page,
      size: pagination.value.size,
      sortBy: filters.sortBy,
      sortOrder: filters.sortOrder
    }
    if (filters.fundTypes.length > 0) params.fundType = filters.fundTypes[0]
    if (filters.minAsset != null) params.minAsset = filters.minAsset
    if (filters.maxAsset != null) params.maxAsset = filters.maxAsset
    if (filters.minFee != null) params.minFee = filters.minFee / 100
    if (filters.maxFee != null) params.maxFee = filters.maxFee / 100

    const res = await getFundList(params)
    fundList.value = res.records || []
    pagination.value.total = res.total || 0
    if (totalFunds.value === 0) totalFunds.value = res.total || 0
  } catch (e) {
    console.error(e)
  } finally {
    loading.value = false
  }
}

function handleSizeChange(newSize) {
  pagination.value.size = newSize
  pagination.value.page = 1
  search()
}

async function addToWatchlist(row) {
  // 游客模式：自选属于个人化功能，需登录后使用
  const token = localStorage.getItem('token')
  if (!token) {
    ElMessage.info('请先登录后添加到自选')
    router.push({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
    return
  }
  try {
    await addWatchlist(row.fundCode, 10000)
    ElMessage.success(`已添加 ${row.fundName}`)
  } catch (e) {
    if (e.response?.data?.message?.includes('已存在')) ElMessage.info('已在自选中')
    else ElMessage.error('添加失败')
  }
}

function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatAsset(val) {
  const num = Number(val)
  if (num >= 10000) return (num / 10000).toFixed(0) + '万亿'
  if (num >= 100) return num.toFixed(0) + '亿'
  return num.toFixed(1) + '亿'
}

function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'rise' : 'fall'
}

onMounted(() => {
  loadFundTypes()
  loadAppConfig()
  search()
})
</script>

<style lang="scss" scoped>
.screener-page {
  display: flex;
  gap: 20px;
  max-width: 1400px;
  margin: 0 auto;
  min-height: calc(100vh - 80px);
}

/* 左侧筛选栏 */
.filter-sidebar {
  width: 280px;
  flex-shrink: 0;
  background: var(--card-bg);
  border: 1px solid var(--border-color);
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  position: sticky;
  top: 20px;
  max-height: calc(100vh - 100px);
}

.sidebar-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20px 20px 16px;
  border-bottom: 1px solid var(--border-color);

  h2 {
    font-size: 16px;
    font-weight: 600;
    margin: 0;
    color: var(--text-primary);
  }

  .reset-btn {
    font-size: 13px;
    color: var(--text-secondary);
    &:hover { color: var(--primary-color); }
  }
}

.sidebar-content {
  flex: 1;
  overflow-y: auto;
  padding: 16px 20px;

  &::-webkit-scrollbar {
    width: 4px;
  }

  &::-webkit-scrollbar-thumb {
    background: var(--border-color);
    border-radius: 2px;
  }
}

.filter-group {
  margin-bottom: 24px;

  &:last-child {
    margin-bottom: 0;
  }
}

.group-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 12px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--border-color);
}

.checkbox-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.checkbox-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s;
  user-select: none;

  &:hover {
    background: var(--tint-06);
  }

  &.checked {
    background: rgba(79, 142, 255, 0.1);
  }

  input[type="checkbox"],
  input[type="radio"] {
    display: none;
  }
}

.checkbox-icon,
.radio-icon {
  width: 18px;
  height: 18px;
  border: 2px solid var(--border-color);
  border-radius: 4px;
  flex-shrink: 0;
  position: relative;
  transition: all 0.2s;

  .checkbox-item.checked & {
    background: var(--primary-color);
    border-color: var(--primary-color);

    &::after {
      content: '';
      position: absolute;
      left: 5px;
      top: 2px;
      width: 5px;
      height: 9px;
      border: solid #fff;
      border-width: 0 2px 2px 0;
      transform: rotate(45deg);
    }
  }
}

.radio-icon {
  border-radius: 50%;

  .checkbox-item.checked & {
    &::after {
      content: '';
      position: absolute;
      left: 4px;
      top: 4px;
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: #fff;
    }
  }
}

.checkbox-label {
  font-size: 13px;
  color: var(--text-primary);

  .checkbox-item:not(.checked) & {
    color: var(--text-secondary);
  }
}

.sort-controls {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.sort-select {
  width: 100%;
}

.order-toggle {
  display: flex;
  background: var(--tint-06);
  border-radius: 8px;
  overflow: hidden;

  .order-opt {
    flex: 1;
    padding: 8px;
    text-align: center;
    font-size: 13px;
    cursor: pointer;
    transition: all 0.2s;
    color: var(--text-secondary);

    &.active {
      background: var(--primary-color);
      color: #fff;
    }

    &:hover:not(.active) {
      background: var(--tint-10);
    }
  }
}

.sidebar-footer {
  padding: 16px 20px;
  border-top: 1px solid var(--border-color);
}

.apply-btn {
  width: 100%;
  padding: 12px;
  border: none;
  border-radius: 8px;
  background: var(--primary-color);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.2s;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;

  &:hover:not(:disabled) {
    opacity: 0.9;
    transform: translateY(-1px);
  }

  &:disabled {
    opacity: 0.6;
    cursor: not-allowed;
  }

  .btn-badge {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    width: 20px;
    height: 20px;
    border-radius: 50%;
    background: rgba(255, 255, 255, 0.25);
    font-size: 11px;
  }

  .btn-loading {
    width: 16px;
    height: 16px;
    border: 2px solid rgba(255, 255, 255, 0.3);
    border-top-color: #fff;
    border-radius: 50%;
    animation: spin 0.6s linear infinite;
  }
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

/* 右侧结果区 */
.result-main {
  flex: 1;
  min-width: 0;
}

.result-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 20px;
  gap: 20px;
  flex-wrap: wrap;

  .header-left {
    h1 {
      font-size: 24px;
      font-weight: 700;
      margin: 0 0 8px;
      color: var(--text-primary);
    }
  }

  .result-count {
    font-size: 14px;
    color: var(--text-secondary);

    strong {
      color: var(--primary-color);
      font-weight: 600;
    }
  }
}

.active-filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;

  .active-tag {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 6px 12px;
    border-radius: 6px;
    font-size: 12px;
    background: rgba(79, 142, 255, 0.1);
    color: var(--primary-color);
    border: 1px solid rgba(79, 142, 255, 0.2);

    .tag-close {
      cursor: pointer;
      font-size: 12px;
      opacity: 0.7;
      transition: opacity 0.2s;
      &:hover { opacity: 1; }
    }
  }
}

/* 基金表格 */
.fund-table {
  background: var(--card-bg);
  border: 1px solid var(--border-color);
  border-radius: 12px;
  overflow: hidden;
}

.table-header {
  display: grid;
  grid-template-columns: 100px 1fr 80px 80px 80px 80px 70px;
  padding: 14px 20px;
  background: var(--tint-04);
  border-bottom: 1px solid var(--border-color);

  > div {
    font-size: 12px;
    font-weight: 600;
    color: var(--text-secondary);
    text-transform: uppercase;
    letter-spacing: 0.5px;
  }
}

.table-body {
  min-height: 400px;
}

.table-row {
  display: grid;
  grid-template-columns: 100px 1fr 80px 80px 80px 80px 70px;
  padding: 14px 20px;
  border-bottom: 1px solid var(--border-color);
  cursor: pointer;
  transition: background 0.2s;
  align-items: center;

  &:hover {
    background: var(--tint-04);
  }

  &:last-child {
    border-bottom: none;
  }
}

.col-code {
  .code-text {
    font-size: 13px;
    font-family: 'SF Mono', monospace;
    color: var(--text-secondary);
  }
}

.col-name {
  min-width: 0;

  .name-text {
    font-size: 14px;
    color: var(--text-primary);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    display: block;
  }
}

.col-type {
  .type-tag {
    font-size: 11px;
    padding: 3px 8px;
    border-radius: 4px;
    font-weight: 500;

    &.type-1 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
    &.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
    &.type-3 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
    &.type-4 { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }
    &.type-7 { background: rgba(20, 184, 166, 0.1); color: #14b8a6; }
  }
}

.col-asset {
  .asset-text {
    font-size: 13px;
    color: var(--text-primary);

    &.dim {
      color: var(--text-secondary);
    }
  }
}

.col-return-1m,
.col-return-1y {
  text-align: right;

  .return-value {
    font-size: 14px;
    font-weight: 600;
    font-family: 'SF Mono', monospace;

    &.rise { color: var(--danger-color); }
    &.fall { color: var(--success-color); }
  }
}

.col-action {
  text-align: center;
}

.table-footer {
  padding: 16px 20px;
  border-top: 1px solid var(--border-color);
  display: flex;
  justify-content: center;
}

/* 空状态 */
.empty-state {
  text-align: center;
  padding: 60px 20px;

  .empty-icon {
    font-size: 48px;
    margin-bottom: 16px;
  }

  .empty-text {
    font-size: 14px;
    color: var(--text-primary);
    margin-bottom: 8px;
  }

  .empty-hint {
    font-size: 13px;
    color: var(--text-secondary);
  }
}

/* 响应式 */
@media (max-width: 1024px) {
  .screener-page {
    flex-direction: column;
  }

  .filter-sidebar {
    width: 100%;
    position: static;
    max-height: none;
  }

  .sidebar-content {
    max-height: 300px;
  }

  .table-header,
  .table-row {
    grid-template-columns: 80px 1fr 70px 70px 70px 70px 60px;
    padding: 12px 16px;
  }
}

@media (max-width: 768px) {
  .screener-page {
    padding: 12px;
  }

  .table-header,
  .table-row {
    grid-template-columns: 1fr 80px 80px 60px;
  }

  .col-type,
  .col-asset,
  .col-return-1m {
    display: none;
  }

  .table-header {
    > div:nth-child(3),
    > div:nth-child(4),
    > div:nth-child(5) {
      display: none;
    }
  }
}
</style>