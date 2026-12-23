<!--
  SectorFunds - 板块基金列表页，展示点击板块后对应的相关基金

  数据来源：GET /api/v1/admin/sectors/{sector}（按板块名称、关键词、tags 匹配基金）
-->
<template>
  <div class="page-container sector-funds-page">
    <!-- Top Bar -->
    <div class="card dark-card top-bar">
      <div class="top-bar-left">
        <el-button text class="back-btn" @click="goBack">
          <el-icon><ArrowLeft /></el-icon>
          <span>返回板块</span>
        </el-button>
        <h2 class="page-title">{{ sectorName }}</h2>
        <el-tag size="small" effect="plain" class="type-tag">{{ typeLabel }}</el-tag>
        <span class="update-time" v-if="funds.length">共 {{ funds.length }} 只相关基金</span>
        <span class="update-time" v-if="navDate">数据日期 {{ navDate }}</span>
      </div>
    </div>

    <!-- Fund Table -->
    <div class="card dark-card table-card">
      <div class="table-toolbar">
        <span class="toolbar-label">排序方式</span>
        <el-select v-model="sortOption" size="small" style="width: 220px">
          <el-option
            v-for="opt in sortOptions"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
      </div>
      <el-table
        :data="sortedFunds"
        v-loading="loading"
        stripe
        style="width: 100%"
        class="sector-funds-table"
        @sort-change="onSortChange"
      >
        <el-table-column prop="fundCode" label="基金代码" width="120" align="center">
          <template #default="{ row }">
            <span class="fund-code">{{ row.fundCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="fundName" label="基金名称" min-width="260">
          <template #default="{ row }">
            <el-link type="primary" @click="goDetail(row.fundCode)" class="fund-name-link">
              {{ row.fundName }}
            </el-link>
          </template>
        </el-table-column>
        <el-table-column prop="fundTypeName" label="基金类型" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" class="type-tag">{{ row.fundTypeName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="板块标签" min-width="180">
          <template #default="{ row }">
            <template v-if="tagsOf(row).length">
              <el-tag
                v-for="tag in tagsOf(row)"
                :key="tag"
                size="small"
                effect="plain"
                class="fund-tag"
              >{{ tag }}</el-tag>
            </template>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="近一日涨跌" prop="dailyReturn" width="120" align="right" sortable="custom" sort-orders="['descending', 'ascending', null]">
          <template #default="{ row }">
            <span
              v-if="row.dailyReturn != null"
              class="daily-return"
              :class="Number(row.dailyReturn) >= 0 ? 'text-rise' : 'text-fall'"
            >{{ formatDailyReturn(row.dailyReturn) }}</span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="最新净值" width="110" align="right">
          <template #default="{ row }">
            <span>{{ formatNav(row.unitNav) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="累计净值" width="110" align="right">
          <template #default="{ row }">
            <span>{{ formatNav(row.cumNav) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="近1周" prop="return1w" width="100" align="right" sortable="custom" sort-orders="['descending', 'ascending', null]">
          <template #default="{ row }">
            <span v-if="row.return1w != null" class="daily-return" :class="retClass(row.return1w)">{{ formatReturn(row.return1w) }}</span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="近1月" prop="return1m" width="100" align="right" sortable="custom" sort-orders="['descending', 'ascending', null]">
          <template #default="{ row }">
            <span v-if="row.return1m != null" class="daily-return" :class="retClass(row.return1m)">{{ formatReturn(row.return1m) }}</span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="近1年" prop="return1y" width="100" align="right" sortable="custom" sort-orders="['descending', 'ascending', null]">
          <template #default="{ row }">
            <span v-if="row.return1y != null" class="daily-return" :class="retClass(row.return1y)">{{ formatReturn(row.return1y) }}</span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="empty-hint" v-if="!loading && !funds.length">暂未识别到该板块下的相关基金，可尝试从其他板块进入</div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft } from '@element-plus/icons-vue'
import api from '@/api'

const route = useRoute()
const router = useRouter()

const sectorName = ref('')
const sectorType = ref('concept')
const funds = ref([])
const loading = ref(false)
const navDate = ref('')

const sortOption = ref('default')
const sortOptions = [
  { value: 'default', label: '默认（相关度优先）' },
  { value: 'dailyReturn_desc', label: '近一日涨幅 ↑' },
  { value: 'dailyReturn_asc', label: '近一日跌幅 ↓' },
  { value: 'return1w_desc', label: '近1周涨幅 ↑' },
  { value: 'return1w_asc', label: '近1周跌幅 ↓' },
  { value: 'return1m_desc', label: '近1月涨幅 ↑' },
  { value: 'return1m_asc', label: '近1月跌幅 ↓' },
  { value: 'return1y_desc', label: '近1年涨幅 ↑' },
  { value: 'return1y_asc', label: '近1年跌幅 ↓' }
]

const sortedFunds = computed(() => {
  const opt = sortOption.value
  if (opt === 'default') return funds.value
  const [field, dir] = opt.split('_')
  const sortDir = dir === 'asc' ? 1 : -1
  return [...funds.value].sort((a, b) => {
    const va = toNum(a[field])
    const vb = toNum(b[field])
    if (va == null && vb == null) return 0
    if (va == null) return 1
    if (vb == null) return -1
    return (va - vb) * sortDir
  })
})

function toNum(v) {
  if (v == null || v === '') return null
  const n = Number(v)
  return isNaN(n) ? null : n
}

const typeLabel = computed(() => (sectorType.value === 'industry' ? '行业板块' : '概念板块'))

function tagsOf(row) {
  if (!row.tags) return []
  try {
    return JSON.parse(row.tags)
  } catch (e) {
    return []
  }
}

function formatDailyReturn(v) {
  const num = Number(v)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatNav(v) {
  if (v == null || v === '') return '-'
  const n = Number(v)
  return isNaN(n) ? '-' : n.toFixed(4)
}

function formatReturn(v) {
  if (v == null || v === '') return '-'
  const n = Number(v)
  if (isNaN(n)) return '-'
  return (n >= 0 ? '+' : '') + n.toFixed(2) + '%'
}

function retClass(v) {
  return Number(v) >= 0 ? 'text-rise' : 'text-fall'
}

function onSortChange({ prop, order }) {
  if (!['dailyReturn', 'return1w', 'return1m', 'return1y'].includes(prop)) {
    return
  }
  sortOption.value = order
    ? `${prop}_${order === 'ascending' ? 'asc' : 'desc'}`
    : 'default'
}

function goDetail(code) {
  router.push(`/funds/${code}`)
}

function goBack() {
  router.push('/sector-rankings')
}

async function fetchFunds() {
  loading.value = true
  try {
    // 每次进入页面都强制拉取最新数据，避免命中 sessionStorage 缓存中的旧板块基金数据
    const res = await api.get(`/admin/sectors/${encodeURIComponent(sectorName.value)}`, {
      params: { _t: Date.now() }
    })
    funds.value = res || []
    if (funds.value.length && funds.value[0].navDate) {
      navDate.value = funds.value[0].navDate
    }
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  const name = route.query.name
  if (!name) {
    router.replace('/sector-rankings')
    return
  }
  sectorName.value = String(name)
  if (route.query.type) {
    sectorType.value = String(route.query.type)
  }
  fetchFunds()
})
</script>

<style scoped>
.sector-funds-page {
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
}

/* Top Bar */
.top-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 20px;
  margin-bottom: 16px;
}

.top-bar-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.back-btn {
  color: var(--text-primary);
  padding: 0 4px;
}

.page-title {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary);
  margin: 0;
}

.type-tag {
  border-color: rgba(255, 255, 255, 0.18);
  color: var(--text-secondary);
}

.update-time {
  font-size: 12px;
  color: var(--text-secondary);
}

/* Table */
.table-card {
  padding: 16px 20px;
}

.table-toolbar {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  margin-bottom: 12px;
}

.toolbar-label {
  font-size: 13px;
  margin-right: 8px;
  color: var(--text-secondary);
}

.fund-code {
  font-family: monospace;
  color: var(--text-secondary);
  font-size: 13px;
}

.fund-name-link {
  font-size: 14px;
}

.fund-tag {
  margin-right: 6px;
  border-color: rgba(255, 255, 255, 0.18);
  color: var(--text-secondary);
}

.daily-return {
  font-weight: 600;
}

.text-rise { color: var(--up-color, #f5484d); }
.text-fall { color: var(--down-color, #00c978); }

.muted {
  color: var(--text-secondary);
}

.empty-hint {
  padding: 40px 0;
  text-align: center;
  color: var(--text-secondary);
  font-size: 14px;
}

@media (max-width: 768px) {
  .table-card {
    padding: 12px;
  }
}
</style>