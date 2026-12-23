<!--
  DailyLeaderboard - 每日涨跌幅排行榜，展示当日领涨/领跌基金

  主要功能：
  - 涨幅榜与跌幅榜切换，按基金类型筛选
  - 实时更新当日涨跌数据，支持查看详情
  - 数据来源：GET /api/v1/rankings/daily
-->
<template>
  <div class="page-container">
    <!-- Leaderboard -->
    <div class="leaderboard-card dark-card">
      <div class="card-header">
        <div class="header-left">
          <h3>涨幅排行</h3>
          <span v-if="dataDate" class="data-date-tag">{{ dataDate }}</span>
          <span v-if="estimateMode" class="estimate-mode-tag">盘中估值 · 19:00 后更新实际净值</span>
        </div>
        <div class="header-right">
          <!-- Sort Direction Toggle -->
          <div class="sort-toggle">
            <el-button
              :type="sortOrder === 'desc' ? 'danger' : 'default'"
              size="small"
              @click="toggleSortOrder('desc')"
            >
              <el-icon><Top /></el-icon> 涨
            </el-button>
            <el-button
              :type="sortOrder === 'asc' ? 'success' : 'default'"
              size="small"
              @click="toggleSortOrder('asc')"
            >
              <el-icon><Bottom /></el-icon> 跌
            </el-button>
          </div>
          <el-select v-model="fundType" @change="onFilterChange" placeholder="全部类型" clearable size="small" style="width: 110px">
            <el-option label="全部" :value="null" />
            <el-option v-for="cat in sharedFundTypes" :key="cat.code" :label="cat.name" :value="cat.code" />
          </el-select>
          <el-button size="small" circle @click="manualRefresh" :loading="refreshing" class="refresh-btn">
            <el-icon><Refresh /></el-icon>
          </el-button>
        </div>
      </div>

      <!-- Leaderboard List -->
      <div class="leaderboard-list" v-loading="loading && displayList.length === 0">
        <div
          v-for="(item, index) in displayList"
          :key="item.fundCode"
          class="leaderboard-item"
          :class="{ 'rank-top-3': index < 3 }"
          @click="router.push(`/funds/${item.fundCode}`)"
        >
          <!-- Rank -->
          <div class="rank-cell">
            <div v-if="index < 3" class="rank-medal" :class="'medal-' + (index + 1)">
              {{ index + 1 }}
            </div>
            <span v-else class="rank-num">{{ index + 1 }}</span>
          </div>

          <!-- Fund Info -->
          <div class="fund-info">
            <div class="fund-name">{{ item.fundName }}<span v-if="item.navDateLabel" class="nav-date-label">{{ item.navDateLabel }}</span></div>
            <div class="fund-meta">
              <span class="fund-code">{{ item.fundCode }}</span>
              <span v-if="item.fundTypeName" class="fund-type-tag">{{ item.fundTypeName }}</span>
              <span v-if="item.netAsset" class="fund-scale">{{ Number(item.netAsset).toFixed(2) }}亿</span>
            </div>
          </div>

          <!-- Daily Return -->
          <div class="return-cell">
            <span :class="item.metricValue >= 0 ? 'text-rise' : 'text-fall'" class="return-value">
              {{ formatReturn(item.metricValue) }}
            </span>
            <span v-if="item.unitNav" class="nav-value">{{ Number(item.unitNav).toFixed(4) }}</span>
          </div>
        </div>

        <!-- Empty State -->
        <div v-if="!loading && displayList.length === 0" class="empty-state">
          <el-icon :size="48" :color="'var(--text-dim, #555)'"><DataLine /></el-icon>
          <p>暂无排行数据</p>
          <p class="empty-hint">等待更新实际涨幅数据</p>
        </div>
      </div>

      <!-- 更多/收起按钮 -->
      <div v-if="hasMore || expanded" class="load-more-wrapper">
        <!-- 向下箭头：加载更多 -->
        <el-icon
          v-if="hasMore"
          class="arrow-btn arrow-down"
          @click="loadMore"
        >
          <ArrowDown />
        </el-icon>
        <!-- 向上箭头：收起 -->
        <el-icon
          v-if="expanded"
          class="arrow-btn arrow-up"
          @click="collapse"
        >
          <ArrowUp />
        </el-icon>
      </div>

    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { getRankings } from '@/api/fund'
import { getBeijingTime, getLastTradingDay, initTradingDay, holidayDataReady } from '@/utils/tradingDay'
import { invalidateCacheByPrefix } from '@/utils/cache'
import { Refresh, Top, Bottom, DataLine, ArrowDown, ArrowUp } from '@element-plus/icons-vue'
import { loadFundTypes, fundTypes as sharedFundTypes } from '@/utils/fundTypes'

const router = useRouter()

// State
const loading = ref(false)
const loadingMore = ref(false)
const refreshing = ref(false)
const fundType = ref(null)
const sortOrder = ref('desc') // 'desc' for top gainers, 'asc' for top losers
const allList = ref([]) // 所有已加载的数据
const currentPage = ref(1)
const totalCount = ref(0)
const pageSize = 10
const refreshCountdown = ref(30)
const expanded = ref(false) // 是否展开状态
/** 是否为盘中估值口径（19:00 前显示当日估值涨幅，实际净值入库后自动切换） */
const estimateMode = ref(false)

// 显示的列表（收起时只显示前10条）
const displayList = computed(() => {
  return expanded.value ? allList.value : allList.value.slice(0, pageSize)
})

/**
 * 数据日期：以后端返回记录中出现最多的数据日期为准（收盘后显示今日实际涨幅日，
 * 盘中/非交易日自动回退上一交易日），无数据时兜底取本地计算的上一交易日
 * （节假日数据动态加载，就绪后自动重算）
 */
const dataDate = computed(() => {
  if (allList.value.length === 0) {
    // 读取就绪标志建立响应式依赖，节假日数据加载完成后自动重新计算
    holidayDataReady.value
    return getLastTradingDay(getBeijingTime())
  }
  const countMap = {}
  for (const item of allList.value) {
    if (item.dataDate) countMap[item.dataDate] = (countMap[item.dataDate] || 0) + 1
  }
  const mainDate = Object.keys(countMap).reduce((a, b) => countMap[a] >= countMap[b] ? a : b, '')
  if (!mainDate || !/^\d{4}-\d{2}-\d{2}$/.test(mainDate)) {
    return getLastTradingDay(getBeijingTime())
  }
  const parts = mainDate.split('-')
  return `${Number(parts[1])}月${Number(parts[2])}日`
})

// Timers
let refreshTimer = null
let countdownTimer = null

// Computed
const hasMore = computed(() => allList.value.length < totalCount.value)

// 格式化涨跌幅
function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

// 切换排序方向
function toggleSortOrder(order) {
  sortOrder.value = order
  currentPage.value = 1
  expanded.value = false
  // 清除排行榜所有缓存，确保获取新排序的数据
  invalidateCacheByPrefix('/rankings/hot')
  fetchRanking(1, pageSize)
  resetCountdown()
}

// 获取数据
async function fetchRanking(page, size, append = false) {
  if (append) loadingMore.value = true
  else loading.value = true

  try {
    const params = {
      page,
      size,
      sortOrder: sortOrder.value
    }
    if (fundType.value != null) params.fundType = fundType.value
    const res = await getRankings('hot', params)
    const records = res.records || []
    totalCount.value = res.total || 0

    if (append) {
      // 追加数据
      allList.value = [...allList.value, ...records]
    } else {
      // 重置数据
      allList.value = records
      expanded.value = false
      estimateMode.value = records.length > 0 && records[0].isEstimate === true
    }
  } catch (e) {
    console.error('Failed to fetch leaderboard', e)
  } finally {
    loading.value = false
    loadingMore.value = false
  }
}

/**
 * 加载更多数据（每次加载10条）
 */
async function loadMore() {
  currentPage.value++
  await fetchRanking(currentPage.value, pageSize, true)
  expanded.value = true
}

/**
 * 收起列表，只显示前10条
 */
function collapse() {
  expanded.value = false
}

// Refresh (保持当前已加载的条目数)
async function refresh() {
  refreshing.value = true
  const currentSize = Math.max(pageSize, allList.value.length)
  currentPage.value = 1
  await fetchRanking(1, currentSize)
  refreshing.value = false
  resetCountdown()
}

function manualRefresh() {
  refresh()
}

// 切换基金类型筛选
function onFilterChange() {
  currentPage.value = 1
  expanded.value = false
  fetchRanking(1, pageSize)
  resetCountdown()
}

// Countdown
function resetCountdown() {
  refreshCountdown.value = 30
}

function startCountdown() {
  countdownTimer = setInterval(() => {
    refreshCountdown.value--
    // !refreshing.value 防止 API 响应慢时重复触发刷新
    if (refreshCountdown.value <= 0 && !refreshing.value) {
      refresh()
    }
  }, 1000)
}

function startAutoRefresh() {
  startCountdown()
}

function stopAutoRefresh() {
  if (countdownTimer) clearInterval(countdownTimer)
  if (refreshTimer) clearInterval(refreshTimer)
}

// 生命周期
onMounted(() => {
  initTradingDay()
  loadFundTypes()
  fetchRanking(1, pageSize)
  startAutoRefresh()
})

onUnmounted(() => {
  stopAutoRefresh()
})
</script>

<style scoped>
.leaderboard-card {
  max-width: 680px;
  margin: 0 auto;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.header-left h3 {
  white-space: nowrap;
}

.data-date-tag {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--border-primary, var(--tint-04));
  padding: 2px 8px;
  border-radius: 4px;
}

.estimate-mode-tag {
  font-size: 11px;
  color: #f5a623;
  background: rgba(245, 166, 35, 0.12);
  border: 1px solid rgba(245, 166, 35, 0.4);
  padding: 1px 8px;
  border-radius: 4px;
  white-space: nowrap;
}

.refresh-info {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-dim, #555);
}

.refresh-icon {
  font-size: 13px;
  transition: transform 0.3s;
}

.refresh-icon.spinning {
  animation: spin 0.8s linear infinite;
}

@keyframes spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.refresh-text {
  min-width: 90px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sort-toggle {
  display: flex;
  gap: 4px;
}

.refresh-btn {
  background: var(--border-primary, var(--tint-04)) !important;
  border: 1px solid var(--border-secondary, var(--tint-08)) !important;
  color: var(--text-secondary, #8b8b9e) !important;
}

.refresh-btn:hover {
  color: var(--accent-blue, #4f8eff) !important;
  border-color: rgba(var(--accent-blue-rgb, 79,142,255), 0.3) !important;
}

/* Leaderboard List */
.leaderboard-list {
  min-height: 200px;
}

.leaderboard-item {
  display: flex;
  align-items: center;
  padding: 12px 14px;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.2s ease;
  gap: 14px;
}

.leaderboard-item:hover {
  background: var(--border-primary, var(--tint-04));
}

.leaderboard-item.rank-top-3 {
  background: var(--border-primary, rgba(200,200,220,0.02));
}

.leaderboard-item.rank-top-3:hover {
  background: var(--border-secondary, var(--tint-06));
}

/* Rank */
.rank-cell {
  width: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.rank-medal {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  color: var(--text-on-accent, #e8e8f0);
}

.medal-1 {
  background: linear-gradient(135deg, #f59e0b 0%, #f97316 100%);
  box-shadow: 0 2px 8px rgba(245, 158, 11, 0.3);
}

.medal-2 {
  background: linear-gradient(135deg, #94a3b8 0%, #64748b 100%);
  box-shadow: 0 2px 8px rgba(148, 163, 184, 0.2);
}

.medal-3 {
  background: linear-gradient(135deg, #d97706 0%, #b45309 100%);
  box-shadow: 0 2px 8px rgba(217, 119, 6, 0.2);
}

.rank-num {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-dim, #555);
  width: 28px;
  text-align: center;
}

/* Fund Info */
.fund-info {
  flex: 1;
  min-width: 0;
}

.fund-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.4;
}

.nav-date-label {
  font-size: 11px;
  color: var(--text-dim, #666);
  margin-left: 4px;
  font-weight: 400;
}

.fund-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 2px;
}

.fund-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--text-dim, #555);
}

.fund-type-tag {
  font-size: 11px;
  color: var(--text-dim, #666);
  background: var(--border-primary, var(--tint-04));
  padding: 1px 6px;
  border-radius: 4px;
}

.fund-scale {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* Return */
.return-cell {
  flex-shrink: 0;
  text-align: right;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.return-value {
  font-size: 15px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  letter-spacing: -0.02em;
}

.nav-value {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* Empty State */
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 60px 0;
  gap: 12px;
}

.empty-state p {
  color: var(--text-dim, #555);
  font-size: 14px;
  margin: 0;
}

.empty-hint {
  font-size: 12px !important;
  color: var(--text-secondary, #8b8b9e) !important;
}

/* 更多/收起按钮 */
.load-more-wrapper {
  padding: 12px 0;
  display: flex;
  justify-content: center;
  gap: 16px;
}

.arrow-btn {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: all 0.2s ease;
  background: var(--border-primary, var(--tint-04));
  color: var(--text-secondary, #8b8b9e);
  font-size: 16px;
}

.arrow-btn:hover {
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.15);
  color: var(--accent-blue, #4f8eff);
}

.arrow-btn:active {
  transform: scale(0.95);
}

/* Color Classes */
.text-rise {
  color: var(--up-color) !important;
}

.text-fall {
  color: var(--down-color) !important;
}

/* Responsive */
@media (max-width: 600px) {
  .leaderboard-card {
    max-width: 100%;
  }

  .header-left {
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }

  .header-right {
    flex-wrap: wrap;
  }

  .leaderboard-item {
    padding: 10px 8px;
    gap: 10px;
  }

  .return-value {
    font-size: 14px;
  }

  .period-returns {
    gap: 8px;
  }

  .period-item {
    min-width: 44px;
  }

  .period-value {
    font-size: 11px;
  }
}
</style>