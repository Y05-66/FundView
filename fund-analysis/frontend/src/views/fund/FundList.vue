<!--
  FundList - 基金列表页面，展示基金分类概览与筛选

  主要功能：
  - 按类型（股票/混合/债券/货币等）分类浏览，支持搜索与多维度排序
  - 实时估值显示（交易时段自动刷新），分页加载
  - 右侧市场指数面板（上证/深证/创业板等实时行情）
  - 数据来源：GET /api/v1/funds, /api/v1/market/indices
-->
<template>
  <div class="page-container fund-list-page">
    <div class="main-layout">
      <!-- Center: Fund List -->
      <div class="main-left">
        <!-- Category Overview -->
        <div class="card dark-card category-section">
          <div class="card-header">
            <div class="header-left">
              <h3>基金市场概览</h3>
              <div class="market-stats">
                <span class="stat-item">
                  <span class="stat-label">总计</span>
                  <span class="stat-value">{{ totalFunds.toLocaleString() }}</span>
                </span>
                <span class="stat-divider"></span>
                <span class="stat-item amount-stat" v-if="marketTotalAmount">
                  <div class="amount-block">
                    <div class="amount-main">
                      <span class="stat-label">今日实时成交额</span>
                      <span class="stat-value amount-value">{{ marketTotalAmount }}</span>
                    </div>
                    <div class="amount-comparison" v-if="turnoverCompare">
                      <span class="compare-line">
                        <span class="compare-badge" :class="turnoverCompare.cls">
                          {{ turnoverCompare.arrow }} {{ turnoverCompare.diffText }} ({{ turnoverCompare.pctText }})
                        </span>
                        <span class="compare-tag">{{ compareLabel }}</span>
                      </span>
                    </div>
                    <div class="compare-progress" v-if="turnoverProgress">
                      <i class="progress-track">
                        <b
                          class="progress-fill"
                          :class="turnoverCompare ? turnoverCompare.cls : ''"
                          :style="{ width: turnoverBarWidth }"
                        ></b>
                      </i>
                      <span class="progress-note">占昨日全天 {{ turnoverProgress.pctText }}（昨日全天 {{ turnoverProgress.prevDayText }}）</span>
                    </div>
                    <div class="amount-summary" v-if="turnoverSummary">
                      <div class="summary-item">
                        <span class="summary-label">预测全天</span>
                        <span class="summary-value">{{ turnoverSummary.forecastWan ? fmtWanAmountText(turnoverSummary.forecastWan) : '-' }}</span>
                      </div>
                      <div class="summary-item">
                        <span class="summary-label">5日均额</span>
                        <span class="summary-value">{{ turnoverSummary.avg5Wan ? fmtWanAmountText(turnoverSummary.avg5Wan) : '-' }}</span>
                      </div>
                      <div class="summary-item">
                        <span class="summary-label">60日均额</span>
                        <span class="summary-value">{{ turnoverSummary.avg60Wan ? fmtWanAmountText(turnoverSummary.avg60Wan) : '-' }}</span>
                      </div>
                    </div>
                    <div class="compare-date" v-if="prevTurnoverDate">对比基准 {{ prevTurnoverDate }}</div>
                    <div class="fund-flow-block" v-if="marketFundFlow">
                      <div class="flow-header">
                        <span class="flow-label">主力资金</span>
                        <span class="flow-net" :class="fundFlowNetCls">{{ fundFlowNetText }}</span>
                      </div>
                      <div class="flow-detail">
                        <span class="flow-item"><span class="flow-item-label">流入</span><span class="flow-item-val text-rise">{{ fundFlowInflowText }}</span></span>
                        <span class="flow-item"><span class="flow-item-label">流出</span><span class="flow-item-val text-fall">{{ fundFlowOutflowText }}</span></span>
                        <span class="flow-date" v-if="marketFundFlow.snapshotDate">{{ marketFundFlow.snapshotDate }}</span>
                      </div>
                    </div>
                  </div>
                </span>
              </div>
            </div>
          </div>
          <div class="category-grid">
            <div
              class="category-card"
              :class="{ active: filterType === cat.code }"
              v-for="cat in categories"
              :key="cat.code"
              @click="selectCategory(cat.code)"
            >
              <div class="cat-count">{{ getCategoryCount(cat.code) }}</div>
              <div class="cat-name">{{ cat.name }}</div>
            </div>
          </div>
        </div>

        <!-- New Funds -->
        <div class="card dark-card new-funds-section" v-if="newFunds.length">
          <div class="card-header">
            <div class="header-left">
              <h3>新发基金</h3>
              <el-tag type="success" size="small" effect="dark" class="new-tag">近5天</el-tag>
              <span class="new-count">{{ newFundsTotal }} 只</span>
            </div>
          </div>
          <div class="new-funds-list">
            <div
              v-for="fund in newFunds"
              :key="fund.fundCode"
              class="new-fund-item"
              @click="goDetail(fund.fundCode)"
            >
              <div class="nf-left">
                <span class="nf-code">{{ fund.fundCode }}</span>
                <span class="nf-name">{{ fund.fundName }}</span>
              </div>
              <div class="nf-right">
                <span class="nf-type" :class="'type-' + fund.fundType">{{ fund.fundTypeName }}</span>
                <span class="nf-date">{{ fund.setupDate }}</span>
              </div>
            </div>
          </div>
        </div>

        <!-- Search Bar -->
        <div class="card dark-card search-card">
          <div class="search-row">
            <div class="search-input-wrapper" ref="inputWrapperRef"
                 @mouseenter="onSearchAreaEnter"
                 @mouseleave="onSearchAreaLeave">
              <el-input
                v-model="searchKeyword"
                placeholder="输入基金代码或名称"
                clearable
                @keyup.enter="handleSearch"
                @keyup.escape="showSuggestions = false"
                @input="handleSuggestionInput"
                @focus="onSearchFocus"
                @blur="onSearchBlur"
                size="default"
                class="search-input"
              >
                <template #prefix>
                  <el-icon><Search /></el-icon>
                </template>
              </el-input>
              <!-- 搜索建议下拉列表 -->
              <div class="suggestions-dropdown" v-show="showSuggestions && (suggestions.length > 0 || searchHistory.length > 0)">
                <!-- 搜索历史 -->
                <div v-if="!searchKeyword && searchHistory.length > 0" class="search-history">
                  <div class="history-header">
                    <span>搜索历史</span>
                    <el-button type="primary" link size="small" @mousedown.prevent="clearHistory">清空</el-button>
                  </div>
                  <div
                    v-for="item in searchHistory"
                    :key="item.fundCode"
                    class="suggestion-item history-item"
                    @mousedown.prevent="goSuggestion(item)"
                  >
                    <el-icon class="history-icon"><Clock /></el-icon>
                    <span class="suggestion-code">{{ item.fundCode }}</span>
                    <span class="suggestion-name">{{ item.fundName }}</span>
                  </div>
                </div>
                <!-- 热门基金 / 实时建议 -->
                <template v-if="suggestions.length > 0">
                  <div v-if="!searchKeyword && searchHistory.length > 0" class="suggestions-divider">
                    <span>热门基金</span>
                  </div>
                  <div
                    v-for="item in suggestions"
                    :key="item.fundCode"
                    class="suggestion-item"
                    @mousedown.prevent="goSuggestion(item)"
                  >
                    <span class="suggestion-code">{{ item.fundCode }}</span>
                    <span class="suggestion-name">{{ item.fundName }}</span>
                    <span class="suggestion-type">{{ item.fundTypeName }}</span>
                  </div>
                </template>
              </div>
            </div>
            <el-select v-model="filterType" placeholder="基金类型" clearable @change="handleSearch" size="default" class="type-select">
              <el-option label="全部类型" :value="null" />
              <el-option v-for="cat in categories" :key="cat.code" :label="cat.name" :value="cat.code" />
            </el-select>
            <el-button type="primary" @click="handleSearch" size="default" class="search-btn">
              <el-icon><Search /></el-icon> 搜索
            </el-button>
          </div>
        </div>

        <!-- Fund Table -->
        <div class="card dark-card table-card">
          <div class="card-header">
            <div class="header-left">
              <h3>{{ isHotMode && !searchKeyword && !filterType ? '涨幅排行' : '基金列表' }}</h3>
              <el-tag v-if="currentCategory" type="primary" size="small" closable @close="filterType = null; handleSearch()" class="filter-tag">
                {{ currentCategory }}
              </el-tag>
            </div>
            <div class="header-right">
              <span class="count-text">{{ pagination.total.toLocaleString() }} 只基金</span>
            </div>
          </div>
          <!-- 首次加载骨架屏 -->
          <SkeletonLoader v-if="loading && fundList.length === 0" type="table" :rows="15" :columns="7"
            :column-widths="['80px', '260px', '80px', '110px', '80px', '80px', '100px']" />
          <el-table
            v-else
            :data="fundList"
            v-loading="loading && fundList.length > 0"
            stripe
            style="width: 100%"
            @sort-change="handleSortChange"
            :height="tableHeight"
            class="fund-table"
          >
            <el-table-column prop="fundCode" label="代码" width="80">
              <template #default="{ row }">
                <span class="fund-code">{{ row.fundCode }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="fundName" label="名称" min-width="260">
              <template #default="{ row }">
                <el-link type="primary" @click="goDetail(row.fundCode)" class="fund-name-link">
                  {{ row.fundName }}
                </el-link>
              </template>
            </el-table-column>
            <el-table-column prop="fundTypeName" label="类型" width="70">
              <template #default="{ row }">
                <span class="type-badge" :class="'type-' + row.fundType">{{ row.fundTypeName }}</span>
              </template>
            </el-table-column>
            <el-table-column label="板块" min-width="100">
              <template #default="{ row }">
                <template v-if="row.tags && row.tags.length">
                  <span v-for="tag in row.tags" :key="tag" class="sector-tag">{{ tag }}</span>
                </template>
                <span v-else class="empty-value">-</span>
              </template>
            </el-table-column>
            <el-table-column width="110">
              <template #header>
                <div class="sort-header" @click.stop.prevent="toggleDailyReturnSort">
                  <span>今日涨幅</span>
                  <span class="sort-indicator" :class="dailyReturnSortClass">
                    {{ dailyReturnSortIcon }}
                  </span>
                </div>
              </template>
              <template #default="{ row }">
                <div class="return-cell">
                  <template v-if="row.dailyReturn != null">
                    <span :class="getDailyReturnClass(row.dailyReturn)" class="return-value">
                      {{ formatDailyReturn(row.dailyReturn) }}
                    </span>
                    <!-- 日期标记：美股基金因时差显示实际数据日期（如"6/16"） -->
                    <span v-if="row.dataDate && row.dataDate !== today" class="status-tag date">{{ formatDate(row.dataDate) }}</span>
                  </template>
                  <span v-else class="empty-value">-</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column width="100">
              <template #header>
                <span class="col-header">最新净值</span>
              </template>
              <template #default="{ row }">
                <span class="number-value">{{ row.unitNav ? Number(row.unitNav).toFixed(4) : '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="netAsset" width="160" sortable="custom">
              <template #header>
                <span class="col-header">净资产(亿)</span>
              </template>
              <template #default="{ row }">
                <span class="number-value">{{ row.netAsset ? Number(row.netAsset).toFixed(2) : '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="manageFeeRate" label="管理费率" width="80">
              <template #default="{ row }">
                <span class="fee-value">{{ row.manageFeeRate ? (Number(row.manageFeeRate) * 100).toFixed(2) + '%' : '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近1周" width="80" align="right">
              <template #default="{ row }">
                <span :class="getColorClass(row.return1w)" class="period-value">{{ formatReturn(row.return1w) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近1月" width="80" align="right">
              <template #default="{ row }">
                <span :class="getColorClass(row.return1m)" class="period-value">{{ formatReturn(row.return1m) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="近1年" width="80" align="right">
              <template #default="{ row }">
                <span :class="getColorClass(row.return1y)" class="period-value">{{ formatReturn(row.return1y) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150" align="center">
              <template #default="{ row }">
                <div class="action-btns">
                  <el-button class="action-btn" @click="goDetail(row.fundCode)" size="small">详情</el-button>
                  <el-button class="action-btn" @click="goHealth(row.fundCode)" size="small">评分</el-button>
                  <el-button class="action-btn watchlist-btn" :class="{ 'is-active': isWatchlisted(row.fundCode) }" @click="quickAddToWatchlist(row)" size="small" :aria-label="isWatchlisted(row.fundCode) ? '从自选移除' : '添加到自选'">
                    <el-icon><StarFilled v-if="isWatchlisted(row.fundCode)" /><Star v-else /></el-icon>
                  </el-button>
                </div>
              </template>
            </el-table-column>
            <template #empty>
              <div class="empty-state">
                <el-icon :size="48" class="empty-icon"><Search /></el-icon>
                <p class="empty-text" v-if="searchKeyword">未找到 "{{ searchKeyword }}" 相关基金</p>
                <p class="empty-text" v-else>暂无基金数据</p>
              </div>
            </template>
          </el-table>
          <div class="pagination-wrapper">
            <el-pagination
              v-model:current-page="pagination.page"
              v-model:page-size="pagination.size"
              :page-sizes="[10, 20, 50, 100]"
              :total="pagination.total"
              layout="total, sizes, prev, pager, next, jumper"
              @size-change="fetchFunds"
              @current-change="fetchFunds"
            />
          </div>
        </div>
      </div>

      <!-- Right: Market Index Sidebar -->
      <div class="main-right">
        <div class="card dark-card market-card">
          <div class="market-header">
            <div class="market-header-left">
              <span class="market-title">大盘指数</span>
              <span class="market-dot"></span>
            </div>
          </div>
          <div v-if="marketIndices.length > 0" class="index-list">
            <div
              v-for="(index, idx) in marketIndices"
              :key="index.secid"
              class="index-row"
              :class="Number(index.changePct) >= 0 ? 'row-rise' : 'row-fall'"
              @click="onIndexClick(index)"
            >
              <div class="index-left">
                <span class="index-rank">{{ idx + 1 }}</span>
                <div class="index-info">
                  <span class="index-name">{{ index.name }}</span>
                  <span class="index-code">{{ index.code }}</span>
                </div>
              </div>
              <div class="index-right">
                <span class="index-price" :class="Number(index.changePct) >= 0 ? 'text-rise' : 'text-fall'">
                  {{ Number(index.price).toFixed(2) }}
                </span>
                <span class="index-change" :class="Number(index.changePct) >= 0 ? 'text-rise' : 'text-fall'">
                  {{ formatMarketChange(index.changePct) }}
                </span>
              </div>
            </div>
          </div>
          <div v-else class="market-loading">
            <el-icon class="is-loading"><Loading /></el-icon>
            <span>加载中...</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 指数详情弹窗 -->
    <el-dialog v-model="indexDialogVisible" :title="indexDialogTitle" width="640px" class="index-dialog" @opened="onDialogOpened">
      <div v-if="indexDialogInfo" class="index-info-box">
        <div class="info-row">
          <div class="info-cell">
            <span class="info-label">今开</span>
            <span class="info-val">{{ indexDialogInfo.open }}</span>
          </div>
          <div class="info-cell">
            <span class="info-label">最高</span>
            <span class="info-val text-rise">{{ indexDialogInfo.high }}</span>
          </div>
          <div class="info-cell">
            <span class="info-label">成交量</span>
            <span class="info-val">{{ indexDialogInfo.volume }}</span>
          </div>
        </div>
        <div class="info-row">
          <div class="info-cell">
            <span class="info-label">昨收</span>
            <span class="info-val">{{ indexDialogInfo.prevClose }}</span>
          </div>
          <div class="info-cell">
            <span class="info-label">最低</span>
            <span class="info-val text-fall">{{ indexDialogInfo.low }}</span>
          </div>
          <div class="info-cell">
            <span class="info-label">成交额</span>
            <span class="info-val">{{ indexDialogInfo.amount }}</span>
          </div>
        </div>
      </div>
      <div ref="indexChartRef" class="index-detail-chart"></div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { getFundList, getNewFunds, getHotFunds, getMarketIndices, getMarketIndexTrend, getMarketIndexMinute, getSuggestions, getWatchlist, addToWatchlist, removeFromWatchlist, getPreviousDayAmount, getPreviousDaySameTimeAmount, getTurnoverSummary } from '@/api/fund'
import api from '@/api'
import { invalidateCacheByPrefix } from '@/utils/cache'
import { loadFundTypes, getFundTypeName } from '@/utils/fundTypes'
import echarts from '@/utils/echarts'
import { ElMessage } from 'element-plus'
import { Clock, Search, Loading, Star, StarFilled } from '@element-plus/icons-vue'
import dataUpdateWs from '@/utils/websocket'
import SkeletonLoader from '@/components/SkeletonLoader.vue'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const fundList = ref([])
const searchKeyword = ref('')
const filterType = ref(null)
const pagination = ref({ page: 1, size: 10, total: 0 })
const sortParams = ref({ sortBy: 'daily_return', sortOrder: 'desc' })

// 自选状态：已自选基金代码集合（用于热门基金表格最后一列显示勾选状态）
const watchlistCodes = ref(new Set())
// 已自选：返回该基金是否已在自选列表中
function isWatchlisted(code) {
  return watchlistCodes.value.has(code)
}
// 加载当前用户的自选列表，标记表格中已自选的基金
async function loadWatchlistCodes() {
  const token = localStorage.getItem('token')
  if (!token) return
  try {
    const list = await getWatchlist()
    watchlistCodes.value = new Set((list || []).map(f => f.fundCode).filter(Boolean))
  } catch (e) {
    console.error('[FundList] 加载自选列表失败', e)
  }
}

// 搜索历史
const SEARCH_HISTORY_KEY = 'fund_search_history'
const MAX_HISTORY = 10
// 防御性解析：localStorage 数据可能损坏
let parsedSearchHistory = []
try { parsedSearchHistory = JSON.parse(localStorage.getItem(SEARCH_HISTORY_KEY) || '[]') } catch (e) { localStorage.removeItem(SEARCH_HISTORY_KEY) }
const searchHistory = ref(parsedSearchHistory)

function addToHistory(item) {
  const existing = searchHistory.value.findIndex(h => h.fundCode === item.fundCode)
  if (existing >= 0) searchHistory.value.splice(existing, 1)
  searchHistory.value.unshift({ fundCode: item.fundCode, fundName: item.fundName })
  if (searchHistory.value.length > MAX_HISTORY) searchHistory.value.pop()
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(searchHistory.value))
}

function clearHistory() {
  searchHistory.value = []
  localStorage.removeItem(SEARCH_HISTORY_KEY)
}

// 今日涨幅排序状态：'desc'=降序, 'asc'=升序, ''=默认（三态循环）
const dailyReturnSort = ref('desc')

/**
 * 切换今日涨幅排序方式：默认 → 降序 → 升序 → 默认
 * 点击"今日涨幅"列头的排序按钮触发
 */
function toggleDailyReturnSort() {
  if (dailyReturnSort.value === '') dailyReturnSort.value = 'desc'
  else if (dailyReturnSort.value === 'desc') dailyReturnSort.value = 'asc'
  else dailyReturnSort.value = ''

  if (dailyReturnSort.value) {
    sortParams.value.sortBy = 'daily_return'
    sortParams.value.sortOrder = dailyReturnSort.value
    isHotMode.value = false
  } else {
    sortParams.value.sortBy = 'daily_return'
    sortParams.value.sortOrder = 'desc'
    // 恢复默认排序时，不强制关闭热门模式
  }
  pagination.value.page = 1
  fetchFunds()
}

// 排序箭头激活样式
const dailyReturnSortClass = computed(() => dailyReturnSort.value ? 'active' : '')
// 排序箭头图标：↕=默认, ↓=降序, ↑=升序
const dailyReturnSortIcon = computed(() => {
  if (dailyReturnSort.value === 'desc') return '↓'
  if (dailyReturnSort.value === 'asc') return '↑'
  return '↕'
})
const categoryStats = ref({})
const totalFunds = ref(0)

let refreshTimer = null

const newFunds = ref([])
const newFundsTotal = ref(0)
const isHotMode = ref(true)

// 搜索建议（自动补全）
const suggestions = ref([])
const showSuggestions = ref(false)
let suggestionTimer = null
let blurTimer = null

// 输入事件：防抖 300ms 后请求建议
function handleSuggestionInput(val) {
  if (suggestionTimer) clearTimeout(suggestionTimer)
  if (!val || val.trim().length === 0) {
    // 清空输入时显示热门基金
    fetchPopularSuggestions()
    return
  }
  suggestionTimer = setTimeout(() => {
    fetchSuggestions(val.trim())
  }, 300)
}

async function fetchNewFunds() {
  try {
    const res = await getNewFunds({ days: 5, page: 1, size: 10 })
    newFunds.value = res.records || []
    newFundsTotal.value = res.total || 0
  } catch (e) { console.error(e) }
}

// 今天的日期，使用 computed 保证跨午夜自动更新
const today = computed(() => {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
})

const marketIndices = ref([])
let marketRefreshTimer = null
let fundListDebounceTimer = null

// 昨日成交额对比数据（同花顺风格）
// prevSameTimeWan：上一交易日对比基准累计成交额（万元，盘中=同时刻，收盘=全天）
// prevDayYuan：上一交易日全天总成交额（元）
// prevTurnoverDate：上一交易日日期
// compareType：对比口径，same-time=盘中较昨同时刻，full-day=收盘较昨收盘
const prevSameTimeWan = ref(null)
const prevDayYuan = ref(null)
const prevTurnoverDate = ref('')
const compareType = ref('same-time')
const compareLabel = computed(() => (compareType.value === 'full-day' ? '较昨收盘' : '较昨同时刻'))
// 同花顺风格成交额汇总：预测全天 / 5日均额 / 60日均额（后端返回单位均为万元）
const turnoverSummary = ref(null)
// 沪深两市主力资金流向汇总（后端返回单位均为万元）
const marketFundFlow = ref(null)

// 指数详情弹窗
const indexDialogVisible = ref(false)
const indexDialogTitle = ref('')
const indexDialogInfo = ref(null)
const indexChartRef = ref(null)
let indexChart = null
let pendingChartOption = null

const categories = ref([])

const currentCategory = computed(() => {
  if (!filterType.value) return null
  const cat = categories.value.find(c => c.code === filterType.value)
  return cat ? cat.name : null
})

// A股实时成交额原始值（万元）
// 后端对海外指数（美股/港股）amount 已置 "-"，并按外部配置（index-code.cn-amount-secids）
// 为 A股成交额统计指数（上证+深证）打上 cnAmount=true 标记，
// 前端按标记过滤，避免依赖数组顺序或写死 secid 导致误汇总到海外指数异常金额
const marketTotalRaw = computed(() => {
  if (!marketIndices.value.length) return 0
  let total = 0
  for (const idx of marketIndices.value) {
    if (idx.cnAmount !== 'true') continue
    const amt = Number(idx.amount)
    if (!isNaN(amt) && amt > 0) total += amt
  }
  return total
})

// A股实时成交额（上证+深证，单位：万元 → 转为亿）
const marketTotalAmount = computed(() => {
  const total = marketTotalRaw.value
  if (total <= 0) return null
  const yi = total / 10000
  if (yi >= 10000) return (yi / 10000).toFixed(2) + '万亿'
  return yi.toFixed(0) + '亿'
})

// 表格动态高度：表头40px + 每行40px，严丝合缝
const tableHeight = computed(() => {
  const count = fundList.value.length
  if (count === 0) return 80
  return 40 + count * 40
})


function getCategoryCount(code) {
  return categoryStats.value[getFundTypeName(code)] || 0
}

function formatDailyReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatDate(dateStr) {
  if (!dateStr) return ''
  const date = new Date(dateStr)
  const month = date.getMonth() + 1
  const day = date.getDate()
  return `${month}/${day}`
}

function getDailyReturnClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

// 多周期涨幅格式化
function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

// 快速添加/移除自选（切换）
async function quickAddToWatchlist(row) {
  // 游客模式：自选属于个人化功能，需登录后使用
  const token = localStorage.getItem('token')
  if (!token) {
    ElMessage.info('请先登录后添加到自选')
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  try {
    if (isWatchlisted(row.fundCode)) {
      await removeFromWatchlist(row.fundCode)
      const next = new Set(watchlistCodes.value)
      next.delete(row.fundCode)
      watchlistCodes.value = next
      invalidateCacheByPrefix('/users/watchlist')
      ElMessage.success(`已从自选移除 ${row.fundName}`)
    } else {
      await addToWatchlist(row.fundCode, 10000) // 默认1万
      watchlistCodes.value = new Set([...watchlistCodes.value, row.fundCode])
      invalidateCacheByPrefix('/users/watchlist')
      ElMessage.success(`已添加 ${row.fundName} 到自选`)
    }
  } catch (e) {
    if (e.response?.data?.message?.includes('已存在')) {
      // 服务端已存在，说明该基金其实已在自选中，同步本地状态
      watchlistCodes.value = new Set([...watchlistCodes.value, row.fundCode])
      ElMessage.info('该基金已在自选中')
    } else if (e.response?.data?.message?.includes('不存在')) {
      // 服务端已移除，同步本地状态
      const next = new Set(watchlistCodes.value)
      next.delete(row.fundCode)
      watchlistCodes.value = next
      ElMessage.info('该基金已不在自选中')
    } else {
      ElMessage.error('操作失败，请稍后重试')
    }
  }
}

function selectCategory(code) {
  filterType.value = filterType.value === code ? null : code
  isHotMode.value = !filterType.value && !searchKeyword.value
  handleSearch()
}

async function fetchCategoryStats() {
  try {
    const res = await api.get('/admin/classification')
    categoryStats.value = res
    totalFunds.value = Object.values(res).reduce((a, b) => a + b, 0)
  } catch (e) { console.error(e) }
}

async function fetchFunds() {
  // 无搜索/筛选时：统一按当日涨幅排行展示（后端自动切换估值/实际净值口径与基准日期）
  if (isHotMode.value && !searchKeyword.value && !filterType.value) {
    return fetchHotFundsList()
  }
  loading.value = true
  try {
    const params = {
      page: pagination.value.page,
      size: pagination.value.size,
      keyword: searchKeyword.value || undefined,
      fundType: filterType.value || undefined,
      ...sortParams.value
    }
    const res = await getFundList(params)
    fundList.value = res.records || []
    pagination.value.total = res.total || 0
  } catch (e) {
    console.error(e)
    ElMessage.error('加载基金列表失败，请稍后重试')
  }
  finally { loading.value = false }
}

async function fetchHotFundsList() {
  loading.value = true
  try {
    const params = {
      page: pagination.value.page,
      size: pagination.value.size,
      sortBy: 'daily_return',
      sortOrder: 'desc'
    }
    const res = await getFundList(params)
    fundList.value = res.records || []
    pagination.value.total = res.total || 0
  } catch (e) { console.error(e) }
  finally { loading.value = false }
}

function handleSearch() {
  showSuggestions.value = false
  pagination.value.page = 1
  isHotMode.value = !searchKeyword.value && !filterType.value
  fetchFunds()
}

// ========== 搜索建议（自动补全） ==========

let isMouseInSearchArea = false

// 热门基金缓存（5分钟有效期）
let hotFundsCache = null
let hotFundsCacheTime = 0
const HOT_FUNDS_CACHE_TTL = 5 * 60 * 1000

// 预加载热门基金
async function preloadHotFunds() {
  if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
    return
  }
  try {
    const res = await getSuggestions(8)
    hotFundsCache = res || []
    hotFundsCacheTime = Date.now()
  } catch (e) {
    // 静默失败
  }
}

// 输入框获得焦点时：立即显示缓存的热门基金
function onSearchFocus() {
  if (suggestions.value.length > 0) {
    showSuggestions.value = true
  } else if (!searchKeyword.value || searchKeyword.value.trim() === '') {
    // 立即显示缓存的热门基金
    if (hotFundsCache && hotFundsCache.length > 0) {
      suggestions.value = hotFundsCache
      showSuggestions.value = true
    }
    // 后台刷新热门基金（如果缓存过期）
    fetchPopularSuggestions()
  }
}

// 鼠标进入搜索区域
function onSearchAreaEnter() {
  isMouseInSearchArea = true
  clearTimeout(blurTimer)
}

// 鼠标离开搜索区域
function onSearchAreaLeave() {
  isMouseInSearchArea = false
  // 延迟隐藏，允许点击事件先触发
  blurTimer = setTimeout(() => {
    if (!isMouseInSearchArea) {
      showSuggestions.value = false
    }
  }, 150)
}

// 输入框失去焦点时，延迟隐藏（确保 mousedown 事件先触发）
function onSearchBlur() {
  blurTimer = setTimeout(() => {
    if (!isMouseInSearchArea) {
      showSuggestions.value = false
    }
  }, 200)
}

// 请求热门搜索建议（搜索框为空时展示）
async function fetchPopularSuggestions() {
  // 如果缓存有效，直接使用缓存
  if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
    suggestions.value = hotFundsCache
    showSuggestions.value = suggestions.value.length > 0
    return
  }
  try {
    const res = await getSuggestions(8)
    hotFundsCache = res || []
    hotFundsCacheTime = Date.now()
    suggestions.value = hotFundsCache
    showSuggestions.value = suggestions.value.length > 0
  } catch (e) {
    suggestions.value = []
  }
}

// 请求关键词搜索建议
async function fetchSuggestions(keyword) {
  try {
    const res = await getFundList({ page: 1, size: 8, keyword })
    suggestions.value = res.records || []
    showSuggestions.value = suggestions.value.length > 0
  } catch (e) {
    suggestions.value = []
    showSuggestions.value = false
  }
}

// 点击建议项：跳转到基金详情
function goSuggestion(item) {
  showSuggestions.value = false
  searchKeyword.value = ''
  addToHistory(item)
  // 使用 router.push 进行 SPA 跳转
  router.push(`/funds/${item.fundCode}`)
}

function handleSortChange({ prop, order }) {
  isHotMode.value = false
  if (prop) {
    const sortMap = { 'netAsset': 'net_asset', 'dailyReturn': 'daily_return', 'manageFeeRate': 'manage_fee_rate' }
    sortParams.value.sortBy = sortMap[prop] || prop
    sortParams.value.sortOrder = order === 'ascending' ? 'asc' : 'desc'
  } else {
    // Reset to default: sort by daily_return desc
    sortParams.value.sortBy = 'daily_return'
    sortParams.value.sortOrder = 'desc'
  }
  fetchFunds()
}

function goDetail(code) {
  router.push(`/funds/${code}`)
}

function goHealth(code) {
  router.push(`/health-score/${code}`)
}

function isUsMarketOpen() {
  const now = new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Shanghai' }))
  const hour = now.getHours()
  const minute = now.getMinutes()
  const day = now.getDay()
  if (day === 0 || day === 6) return false
  const timeNum = hour * 100 + minute
  return timeNum >= 2130 || timeNum <= 400
}

function startAutoRefresh() {
  // 数据刷新由后台调度器处理，前端不主动轮询
  // 用户切换页面或手动操作时会自动获取最新数据
}

function formatMarketChange(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

async function fetchMarketIndices() {
  try {
    const data = await getMarketIndices()
    marketIndices.value = data || []
  } catch (e) {
    console.error('Failed to fetch market indices:', e)
  }
}

/*
 * 拉取上一交易日成交额对比数据（同花顺风格）
 * - prev-same-time：上一交易日对比基准累计成交额（万元；盘中=同时刻，收盘/非交易时段=全天），
 *                  compareType 字段标识当前口径
 * - prev-amount：上一交易日全天总成交额（元）
 * - turnover-summary：预测全天 / 5日均额 / 60日均额（万元）
 * 三者后端均有 Redis 缓存（交易时段 30 秒），前端可放心每 5 秒刷新
 */
let turnoverFetching = false
async function fetchTurnoverCompare() {
  if (turnoverFetching) return
  turnoverFetching = true
  try {
    const [sameTime, prevDay, summary] = await Promise.all([
      getPreviousDaySameTimeAmount(), getPreviousDayAmount(), getTurnoverSummary()
    ])
    if (sameTime && sameTime.prevSameTimeTotal != null) {
      prevSameTimeWan.value = Number(sameTime.prevSameTimeTotal)
    }
    if (sameTime && sameTime.compareType) {
      compareType.value = sameTime.compareType
    }
    if (prevDay && prevDay.prevTotal != null) {
      prevDayYuan.value = Number(prevDay.prevTotal)
    }
    if (summary && (summary.forecastTotalWan != null || summary.avg5Wan != null || summary.avg60Wan != null)) {
      const s = {
        forecastWan: Number(summary.forecastTotalWan) || 0,
        avg5Wan: Number(summary.avg5Wan) || 0,
        avg60Wan: Number(summary.avg60Wan) || 0
      }
      turnoverSummary.value = s.forecastWan > 0 || s.avg5Wan > 0 || s.avg60Wan > 0 ? s : null
    }
    const date = (sameTime && sameTime.prevDate) || (prevDay && prevDay.prevDate)
    if (date) prevTurnoverDate.value = date
  } catch (e) {
    console.error('Failed to fetch turnover compare:', e)
  } finally {
    turnoverFetching = false
  }
}

/* 万元 → 中文金额文本（用于差值，如 +320亿） */
function fmtWanDiffText(wan) {
  const yi = wan / 10000
  const isUp = wan >= 0
  const sign = isUp ? '+' : '-'
  const abs = Math.abs(yi)
  if (abs >= 10000) return sign + (abs / 10000).toFixed(2) + '万亿'
  if (abs >= 1) return sign + abs.toFixed(0) + '亿'
  return sign + Math.abs(wan).toFixed(0) + '万'
}

/* 万元 → 中文金额文本（用于昨日全天，如 1.25万亿） */
function fmtWanAmountText(wan) {
  const yi = wan / 10000
  if (yi >= 10000) return (yi / 10000).toFixed(2) + '万亿'
  if (yi >= 1) return yi.toFixed(0) + '亿'
  return wan.toFixed(0) + '万'
}

/* 拉取沪深两市主力资金流向汇总（净流入/流入/流出，单位：万元） */
let fundFlowFetching = false
let fundFlowCache = null
async function fetchFundFlow() {
  if (fundFlowFetching) return
  fundFlowFetching = true
  try {
    const res = await api.get('/market/indices/fund-flow')
    const d = res.data
    if (d && (d.totalInflowWan !== undefined || d.totalOutflowWan !== undefined)) {
      fundFlowCache = d
      marketFundFlow.value = d
    }
  } catch (e) {
    console.error('Failed to fetch market fund flow:', e)
    if (fundFlowCache) marketFundFlow.value = fundFlowCache
  } finally {
    fundFlowFetching = false
  }
}

// 主力净流入显示文本（正=净流入红色，负=净流出绿色）
const fundFlowNetText = computed(() => {
  if (!marketFundFlow.value) return ''
  const net = marketFundFlow.value.totalNetInflowWan
  return fmtSignedFundText(Number(net) || 0)
})
const fundFlowNetCls = computed(() => {
  if (!marketFundFlow.value) return ''
  return (Number(marketFundFlow.value.totalNetInflowWan) || 0) >= 0 ? 'text-rise' : 'text-fall'
})
// 流入 / 流出显示文本（不带符号）
const fundFlowInflowText = computed(() => {
  if (!marketFundFlow.value) return ''
  return fmtWanAmountText(Number(marketFundFlow.value.totalInflowWan) || 0)
})
const fundFlowOutflowText = computed(() => {
  if (!marketFundFlow.value) return ''
  return fmtWanAmountText(Number(marketFundFlow.value.totalOutflowWan) || 0)
})

/* 资金净额 → 带符号中文文本，如 +189.6亿 / -28.3亿 */
function fmtSignedFundText(wan) {
  const yi = wan / 10000
  const sign = yi >= 0 ? '+' : '-'
  const abs = Math.abs(yi)
  if (abs >= 10000) return sign + (abs / 10000).toFixed(2) + '万亿'
  if (abs >= 1) return sign + abs.toFixed(1) + '亿'
  return sign + Math.abs(wan).toFixed(0) + '万'
}

/* 同花顺风格：今日 vs 昨日同时刻对比（涨跌额/涨跌幅） */
const turnoverCompare = computed(() => {
  const today = marketTotalRaw.value
  const prev = prevSameTimeWan.value
  if (today <= 0 || prev == null || prev <= 0) return null
  const diff = today - prev
  const isUp = diff >= 0
  const pct = (diff / prev) * 100
  return {
    isUp,
    cls: isUp ? 'text-rise' : 'text-fall',
    arrow: isUp ? '▲' : '▼',
    diffText: fmtWanDiffText(diff),
    pctText: (diff >= 0 ? '+' : '') + pct.toFixed(2) + '%'
  }
})

/* 今日成交额占昨日全天的进度（用于展示"放量/缩量"强度） */
const turnoverProgress = computed(() => {
  const today = marketTotalRaw.value
  if (today <= 0 || !prevDayYuan.value || prevDayYuan.value <= 0) return null
  const prevDayWan = prevDayYuan.value / 10000
  const pct = (today / prevDayWan) * 100
  return {
    pct,
    pctText: pct.toFixed(1) + '%',
    prevDayText: fmtWanAmountText(prevDayWan)
  }
})

/* 进度条宽度，最小 2% 保证可见，最大 100% */
const turnoverBarWidth = computed(() => {
  const p = turnoverProgress.value
  if (!p) return '0%'
  return Math.min(100, Math.max(2, p.pct)).toFixed(1) + '%'
})

function fmtVol(val) {
  if (!val) return '-'
  const n = parseFloat(val)
  if (isNaN(n)) return '-'
  if (n >= 100000000) return (n / 100000000).toFixed(2) + '亿'
  if (n >= 10000) return (n / 10000).toFixed(2) + '万'
  return n.toFixed(0)
}

function buildColorSeries(prices, open) {
  const rise = [], fall = []
  for (let i = 0; i < prices.length; i++) {
    const v = prices[i]
    const prev = i > 0 ? prices[i - 1] : open
    if (v >= open) {
      rise.push(v)
      fall.push(prev < open ? v : null)
    } else {
      fall.push(v)
      rise.push(prev >= open ? v : null)
    }
  }
  return { rise, fall }
}

async function onIndexClick(index) {
  indexDialogTitle.value = index.name
  indexDialogVisible.value = true
  indexDialogInfo.value = null

  const secid = index.secid || index.code
  const prevClose = (parseFloat(index.price) - parseFloat(index.changeAmt)).toFixed(2)

  // 获取分时数据，失败则获取1分钟K线
  let data = null
  let isTrend = false
  try {
    const trend = await getMarketIndexTrend(secid)
    if (trend && trend.length > 0) {
      data = trend
      isTrend = true
    }
  } catch (e) { /* ignore */ }

  if (!data) {
    try {
      const minute = await getMarketIndexMinute(secid)
      if (minute && minute.length > 0) {
        data = minute
      }
    } catch (e) { /* ignore */ }
  }

  if (!data) return

  let times, prices, openPrice, highPrice, lowPrice, lastPrice, totalVol = 0, totalAmt = 0

  if (isTrend) {
    times = data.map(d => {
      const parts = (d.time || '').split(' ')
      return parts.length > 1 ? parts[1] : d.time
    })
    prices = data.map(d => parseFloat(d.price))
    openPrice = prices[0]
    highPrice = Math.max(...prices)
    lowPrice = Math.min(...prices)
    lastPrice = prices[prices.length - 1]
  } else {
    times = []
    prices = []
    openPrice = parseFloat(data[0].open)
    highPrice = -Infinity
    lowPrice = Infinity
    for (const d of data) {
      const t = (d.date || '').split(' ')
      times.push(t.length > 1 ? t[1] : d.date)
      const p = parseFloat(d.close)
      prices.push(p)
      if (parseFloat(d.high) > highPrice) highPrice = parseFloat(d.high)
      if (parseFloat(d.low) < lowPrice) lowPrice = parseFloat(d.low)
      totalVol += parseFloat(d.volume || 0)
      totalAmt += parseFloat(d.amount || 0)
    }
    lastPrice = prices[prices.length - 1]
  }

  const diff = lastPrice - openPrice
  indexDialogInfo.value = {
    open: openPrice.toFixed(2),
    prevClose,
    high: highPrice.toFixed(2),
    low: lowPrice.toFixed(2),
    volume: isTrend ? '-' : fmtVol(totalVol),
    amount: isTrend ? '-' : fmtVol(totalAmt),
    changeClass: diff >= 0 ? 'text-rise' : 'text-fall'
  }

  await nextTick()
  renderIndexChart(times, prices, openPrice, lowPrice, highPrice)
}

function renderIndexChart(times, prices, openPrice, lowPrice, highPrice) {
  const s = buildColorSeries(prices, openPrice)
  pendingChartOption = {
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255,255,255,0.08)',
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      axisPointer: { show: false },
      formatter(params) {
        if (!params || params.length === 0) return ''
        const p = params[0].data
        const diff = p - openPrice
        const pct = openPrice !== 0 ? (diff / openPrice * 100) : 0
        const sign = diff >= 0 ? '+' : ''
        return params[0].axisValue + '  价格 ' + p.toFixed(2) + '  ' + sign + pct.toFixed(2) + '%'
      }
    },
    grid: { left: 60, right: 20, top: 20, bottom: 30, borderColor: 'transparent', borderWidth: 0 },
    xAxis: {
      type: 'category', data: times,
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.15)' } },
      axisLabel: { color: '#8b8b9e', fontSize: 10 },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'value', min: lowPrice, max: highPrice,
      axisLine: { show: false },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } },
      axisLabel: { color: '#8b8b9e', fontSize: 10, formatter: v => v.toFixed(2) }
    },
    series: [
      { type: 'line', data: s.rise, symbol: 'none', lineStyle: { width: 1.5, color: '#f5484d' } },
      { type: 'line', data: s.fall, symbol: 'none', lineStyle: { width: 1.5, color: '#00c978' } }
    ]
  }
}

function doRenderChart() {
  if (!indexChartRef.value || !pendingChartOption) return
  if (indexChart) {
    indexChart.dispose()
    indexChart = null
  }
  indexChart = echarts.init(indexChartRef.value)
  indexChart.setOption(pendingChartOption)
  indexChart.resize()
}

function onDialogOpened() {
  // 等动画结束后再初始化，确保容器尺寸正确
  setTimeout(doRenderChart, 300)
}

watch(indexDialogInfo, () => {
  if (indexDialogVisible.value && pendingChartOption) {
    nextTick(() => doRenderChart())
  }
})

let unsubscribeFundList = null
let unsubscribeMarketIndex = null

onMounted(() => {
  fetchCategoryStats()
  loadFundTypes().then(list => {
    categories.value = list.map(item => ({ code: item.code, name: item.name }))
  })
  // 加载当前用户的自选列表，用于热门基金表格最后一列显示已自选状态
  loadWatchlistCodes()

  // 检查是否有搜索关键词从其他页面传递过来
  const keywordFromQuery = route.query.keyword
  if (keywordFromQuery) {
    searchKeyword.value = keywordFromQuery
    handleSearch()
  } else {
    fetchFunds()
  }

  fetchNewFunds()
  fetchMarketIndices()
  fetchTurnoverCompare()
  fetchFundFlow()
  // 大盘指数：WebSocket 实时推送为主，轮询为备用（WebSocket 断开时才启用）
  marketRefreshTimer = setInterval(() => {
    if (document.visibilityState === 'visible' && !dataUpdateWs.getStatus().isConnected) {
      fetchMarketIndices()
      fetchTurnoverCompare()
      fetchFundFlow()
    }
  }, 10000)
  // 预加载热门基金，点击搜索框时立即显示
  preloadHotFunds()

  // 监听WebSocket基金列表更新（防抖，避免短时间内重复请求）
  unsubscribeFundList = dataUpdateWs.on('fund_list', (data) => {
    console.log('[FundList] 收到基金列表更新通知', data)
    if (fundListDebounceTimer) clearTimeout(fundListDebounceTimer)
    fundListDebounceTimer = setTimeout(() => {
      fetchFunds()
      fetchCategoryStats()
    }, 500)
  })

  // 监听WebSocket市场指数更新
  unsubscribeMarketIndex = dataUpdateWs.on('market_index', (data) => {
    console.log('[FundList] 收到市场指数更新通知', data)
    fetchMarketIndices()
    fetchTurnoverCompare()
    fetchFundFlow()
  })
})

// 清理所有定时器和 WebSocket 订阅
onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
  if (marketRefreshTimer) clearInterval(marketRefreshTimer)
  if (suggestionTimer) clearTimeout(suggestionTimer)
  if (blurTimer) clearTimeout(blurTimer)
  if (fundListDebounceTimer) clearTimeout(fundListDebounceTimer)
  if (indexChart) {
    indexChart.dispose()
    indexChart = null
  }
  // 取消WebSocket监听
  if (unsubscribeFundList) unsubscribeFundList()
  if (unsubscribeMarketIndex) unsubscribeMarketIndex()
})
</script>

<style scoped>
/* 东方财富/同花顺专业金融风格 */
.fund-list-page {
  --rise-color: var(--up-color, #f5484d);
  --fall-color: var(--down-color, #00c978);
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
  --card-bg: rgba(20, 20, 30, 0.8);
}

/* Category Section */
.category-section {
  margin-bottom: 12px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.header-left h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.market-stats {
  display: flex;
  gap: 12px;
}

.stat-item {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.stat-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.stat-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--accent-blue, #4f8eff);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.stat-divider {
  width: 1px;
  height: 16px;
  background: var(--border-color);
  margin: 0 4px;
}

.amount-value {
  color: var(--warning-color);
}

/* 同花顺风格成交额对比 */
.amount-stat {
  flex-direction: column;
  align-items: flex-start;
  border-left: 2px solid var(--warning-color);
  padding-left: 12px;
  min-width: 320px;
}

.amount-block {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.amount-main {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.amount-main .amount-value {
  font-size: 20px;
}

.amount-comparison {
  display: flex;
  align-items: center;
}

.compare-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.compare-badge {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 3px;
}

.compare-badge.text-rise {
  color: var(--rise-color);
  background: rgba(var(--up-rgb, 245,72,77), 0.12);
}

.compare-badge.text-fall {
  color: var(--fall-color);
  background: rgba(var(--down-rgb, 0,201,120), 0.12);
}

.compare-tag {
  font-size: 11px;
  color: var(--text-secondary);
}

.compare-progress {
  display: flex;
  align-items: center;
  gap: 8px;
}

.progress-track {
  display: inline-block;
  width: 120px;
  height: 6px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.progress-fill {
  display: block;
  height: 100%;
  border-radius: 3px;
  transition: width 0.6s ease;
}

.progress-fill.text-rise {
  background: var(--rise-color);
}

.progress-fill.text-fall {
  background: var(--fall-color);
}

.progress-note {
  font-size: 11px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.compare-date {
  font-size: 11px;
  color: rgba(139, 139, 158, 0.7);
}

/* 两市主力资金流向 */
.fund-flow-block {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin-top: 3px;
  padding-left: 10px;
  border-left: 2px solid rgba(255, 255, 255, 0.12);
}

.flow-header {
  display: flex;
  align-items: center;
  gap: 8px;
}

.flow-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.flow-net {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  font-weight: 700;
}

.flow-detail {
  display: flex;
  align-items: center;
  gap: 10px;
}

.flow-item {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.flow-item-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.flow-item-val {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  font-weight: 600;
}

.flow-date {
  font-size: 11px;
  color: var(--text-secondary);
  opacity: 0.85;
}

/* 同花顺风格成交额汇总行：预测全天 / 5日均额 / 60日均额 */
.amount-summary {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-top: 2px;
}

.summary-item {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.summary-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.summary-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-primary);
}

.category-grid {
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  gap: 8px;
}

.category-card {
  text-align: center;
  padding: 12px 8px;
  border-radius: 6px;
  cursor: pointer;
  transition: all 0.2s ease;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid var(--border-color);

  &:hover {
    background: rgba(255, 255, 255, 0.06);
    border-color: rgba(255, 255, 255, 0.1);
  }

  &.active {
    background: rgba(79, 142, 255, 0.15);
    border-color: rgba(79, 142, 255, 0.3);

    .cat-count {
      color: var(--accent-blue, #4f8eff);
    }

    .cat-name {
      color: var(--text-primary);
    }
  }

  .cat-count {
    font-size: 18px;
    font-weight: 700;
    color: var(--text-primary);
    font-family: 'SF Mono', 'Fira Code', monospace;
    line-height: 1;
  }

  .cat-name {
    font-size: 12px;
    color: var(--text-secondary);
    margin-top: 6px;
  }
}

/* New Funds Section */
.new-funds-section {
  margin-bottom: 12px;
}

.new-funds-section .card-header {
  margin-bottom: 0;
  padding: 12px 16px;
  border-bottom: 1px solid var(--border-color);
}

.new-tag {
  margin-left: 4px;
}

.new-count {
  font-size: 12px;
  color: var(--text-secondary);
  margin-left: 4px;
}

.new-funds-list {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 0;
}

.new-fund-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px;
  cursor: pointer;
  transition: background 0.15s ease;
  border-bottom: 1px solid var(--border-color);

  &:hover {
    background: rgba(255, 255, 255, 0.04);
  }

  &:nth-child(odd) {
    border-right: 1px solid var(--border-color);
  }

  &:nth-last-child(-n+2) {
    border-bottom: none;
  }
}

.nf-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.nf-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
  flex-shrink: 0;
}

.nf-name {
  font-size: 13px;
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nf-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.nf-type {
  display: inline-block;
  padding: 1px 5px;
  border-radius: 3px;
  font-size: 11px;
  background: rgba(255, 255, 255, 0.06);
  color: var(--text-secondary);
}

.nf-date {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* Search Section */
.search-card {
  margin-bottom: 12px;
  padding: 12px 16px;
  position: relative;
  overflow: visible;
  z-index: 100;
}

.search-row {
  display: flex;
  gap: 10px;
  align-items: center;
}

.search-input {
  flex: 1;
  width: 100%;
}

/* 搜索建议下拉框 */
.search-input-wrapper {
  flex: 1;
  max-width: 300px;
}

.suggestions-dropdown {
  position: absolute;
  top: 100%;
  left: 16px;
  width: 300px;
  margin-top: 4px;
  background: var(--card-bg, #1a1a1a);
  border: 1px solid var(--border-color, #333);
  border-radius: 8px;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.6);
  z-index: 9999;
  overflow: hidden;
}

.search-history {
  border-bottom: 1px solid var(--border-color, #333);

  .history-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 8px 14px;
    font-size: 12px;
    color: var(--text-secondary);
  }

  .history-item {
    .history-icon {
      color: #666;
      font-size: 14px;
    }
  }
}

.suggestions-divider {
  padding: 8px 14px 4px;
  font-size: 11px;
  color: var(--text-secondary);
  border-top: 1px solid var(--border-color);
}

.suggestion-item {
  display: flex;
  align-items: center;
  padding: 10px 14px;
  gap: 10px;
  cursor: pointer;
  transition: background 0.15s;
}

.suggestion-item:hover {
  background: rgba(79, 142, 255, 0.1);
}

.suggestion-item + .suggestion-item {
  border-top: 1px solid var(--border-color);
}

.suggestion-code {
  font-size: 13px;
  color: #4f8eff;
  font-family: monospace;
  min-width: 60px;
}

.suggestion-name {
  flex: 1;
  font-size: 14px;
  color: #e8e8f0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.suggestion-type {
  font-size: 12px;
  color: #8b8b9e;
  background: rgba(255, 255, 255, 0.06);
  padding: 2px 8px;
  border-radius: 10px;
  flex-shrink: 0;
}

.type-select {
  width: 140px;
}

.search-btn {
  min-width: 80px;
}

/* Table Section */
.table-card {
  padding: 0;
}

.table-card .card-header {
  padding: 12px 16px;
  margin-bottom: 0;
  border-bottom: 1px solid var(--border-color);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.count-text {
  font-size: 13px;
  color: var(--text-secondary);
}

.filter-tag {
  margin-left: 8px;
}

.hot-tag {
  margin-left: 4px;
}

/* Fund Table */
.fund-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
}

.fund-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
  background: rgba(255, 255, 255, 0.02);
  white-space: nowrap !important;
}

.fund-table :deep(.el-table__header th .cell) {
  display: flex !important;
  align-items: center;
  justify-content: center;
  white-space: nowrap !important;
  flex-wrap: nowrap !important;
  gap: 4px;
  overflow: visible;
}

.fund-table :deep(.el-table__body td) {
  font-size: 13px;
  padding: 6px 0;
}

.fund-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
}

.fund-name-link {
  font-weight: 500;
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  width: 100%;
  display: block;
  vertical-align: middle;
}

.type-badge {
  display: inline-block;
  padding: 2px 6px;
  border-radius: 3px;
  font-size: 11px;
  font-weight: 500;
  background: rgba(255, 255, 255, 0.06);
  color: var(--text-secondary);
}

.type-1 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.type-3 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.type-4 { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }
.type-5 { background: rgba(168, 85, 247, 0.1); color: #a855f7; }
.type-6 { background: rgba(236, 72, 153, 0.1); color: #ec4899; }
.type-7 { background: rgba(20, 184, 166, 0.1); color: #14b8a6; }

.sector-tag {
  display: inline-block;
  padding: 1px 5px;
  border-radius: 2px;
  font-size: 11px;
  background: rgba(250, 173, 20, 0.1);
  color: #faad14;
  margin-right: 4px;
  margin-bottom: 2px;
}

.empty-value {
  color: var(--text-secondary);
  font-size: 12px;
}

.empty-state {
  padding: 60px 0;
  text-align: center;
}
.empty-icon {
  color: var(--text-secondary);
  opacity: 0.4;
  margin-bottom: 16px;
}
.empty-text {
  color: var(--text-secondary);
  font-size: 14px;
  margin: 0;
}

.return-cell {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
}

.return-value {
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
}

.status-tag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  border-radius: 2px;
  font-size: 10px;
  font-weight: 600;
}

.status-tag.estimate {
  background: rgba(250, 173, 20, 0.15);
  color: #faad14;
}

.status-tag.updated {
  background: rgba(var(--down-rgb, 0,201,120), 0.15);
  color: var(--down-color, #00c978);
}

.status-tag.date {
  background: rgba(79, 142, 255, 0.15);
  color: #4f8eff;
  width: auto;
  padding: 0 4px;
  font-size: 9px;
}

.number-value {
  font-weight: 600;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
}

.fee-value {
  color: var(--text-secondary);
  font-size: 12px;
}

.date-value {
  font-size: 12px;
  color: var(--text-secondary);
}

.col-header {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
}

/* 排序按钮容器（今日涨幅列头） */
.sort-header {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
  user-select: none;
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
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

.action-btns {
  display: flex;
  gap: 4px;
  justify-content: center;
}

.action-btns .el-button {
  font-size: 12px;
  padding: 2px 4px;
}

/* action-btn styles are now in main.scss */

/* 多周期涨幅 */
.period-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  font-weight: 600;
}

/* 自选按钮 */
.watchlist-btn {
  background: rgba(250, 173, 20, 0.15) !important;
  border: 1px solid rgba(250, 173, 20, 0.3) !important;
  color: #faad14 !important;
  padding: 2px 6px !important;
}

.watchlist-btn:hover {
  background: rgba(250, 173, 20, 0.25) !important;
  border-color: rgba(250, 173, 20, 0.5) !important;
}

/* 已自选状态：实心金色显示 */
.watchlist-btn.is-active {
  background: #faad14 !important;
  border-color: #faad14 !important;
  color: #fff !important;
}

.watchlist-btn.is-active:hover {
  background: #fa9403 !important;
  border-color: #fa9403 !important;
}

/* Pagination */
.pagination-wrapper {
  padding: 12px 16px;
  display: flex;
  justify-content: flex-end;
  border-top: 1px solid var(--border-color);
}

/* Layout */
.main-layout {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.main-left {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.main-right {
  width: 300px;
  flex-shrink: 0;
  position: sticky;
  top: 76px;
}

/* Market Sidebar */
.market-card {
  padding: 0;
  overflow: hidden;
}

.market-header {
  padding: 14px 16px;
  border-bottom: 1px solid var(--border-color);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.market-header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.market-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.market-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--up-color, #f5484d);
  animation: pulse-dot 2s ease-in-out infinite;
}

@keyframes pulse-dot {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.3; }
}

.market-live {
  font-size: 11px;
  color: var(--up-color, #f5484d);
  font-weight: 600;
  letter-spacing: 0.5px;
}

.index-list {
  display: flex;
  flex-direction: column;
  padding: 6px;
  gap: 2px;
}

.index-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  border-radius: 8px;
  transition: all 0.2s ease;
  cursor: pointer;
  cursor: default;

  &:hover {
    background: rgba(255, 255, 255, 0.04);
  }

  &.row-rise {
    border-left: 2px solid rgba(var(--up-rgb, 245,72,77), 0.4);
  }

  &.row-fall {
    border-left: 2px solid rgba(var(--down-rgb, 0,201,120), 0.4);
  }
}

.index-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.index-rank {
  width: 20px;
  height: 20px;
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.04);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;

  &.rank-top {
    background: rgba(var(--up-rgb, 245,72,77), 0.15);
    color: var(--up-color, #f5484d);
  }
}

.index-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.index-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary);
}

.index-code {
  font-size: 10px;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.index-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.index-price {
  font-size: 15px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  letter-spacing: -0.02em;
}

.index-change {
  font-size: 12px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
  padding: 1px 6px;
  border-radius: 3px;
}

.text-rise {
  color: var(--up-color, #f5484d);
}
.text-fall {
  color: var(--down-color, #00c978);
}

.index-row.row-rise .index-change {
  background: rgba(var(--up-rgb, 245,72,77), 0.08);
}
.index-row.row-fall .index-change {
  background: rgba(var(--down-rgb, 0,201,120), 0.08);
}

.market-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 40px 20px;
  color: var(--text-secondary);
  font-size: 13px;
}

/* Responsive */
@media (max-width: 1200px) {
  .category-grid {
    grid-template-columns: repeat(4, 1fr);
  }

  .main-right {
    display: none;
  }
}

@media (max-width: 768px) {
  .category-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .new-funds-list {
    grid-template-columns: 1fr;
  }

  .new-fund-item:nth-child(odd) {
    border-right: none;
  }

  .search-row {
    flex-wrap: wrap;
  }

  .search-input {
    max-width: 100%;
  }

  .search-input-wrapper {
    max-width: 100%;
  }

  .suggestions-dropdown {
    width: calc(100% - 32px);
  }
}

/* 指数详情弹窗 */
.index-info-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px 20px;
  margin-bottom: 16px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.06);
}

.info-row {
  display: flex;
  justify-content: space-between;
}

.info-cell {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.info-label {
  font-size: 12px;
  color: #8b8b9e;
}

.info-val {
  font-size: 16px;
  font-weight: 600;
  color: #e8e8f0;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.index-detail-chart {
  width: 100%;
  height: 360px;
}

.text-rise { color: var(--up-color, #f5484d); }
.text-fall { color: var(--down-color, #00c978); }
</style>

<style>
.index-dialog {
  background: rgba(20, 20, 30, 0.98) !important;
  border: 1px solid rgba(255, 255, 255, 0.08) !important;
  border-radius: 12px !important;
}

.index-dialog .el-dialog__header {
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
  padding: 16px 20px;
  margin: 0;
}

.index-dialog .el-dialog__title {
  color: #e8e8f0;
  font-weight: 600;
}

.index-dialog .el-dialog__headerbtn .el-dialog__close {
  color: #8b8b9e;
}

.index-dialog .el-dialog__body {
  padding: 16px 20px 20px;
}
</style>