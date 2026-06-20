<template>
  <div class="page-container watchlist-page">
    <div class="main-layout">
      <!-- 左侧：自选基金表格 -->
      <div class="main-left">
        <!-- 搜索添加区域 -->
        <div class="card dark-card search-card">
          <div class="search-row">
            <div class="search-input-wrapper"
                 @mouseenter="onSearchAreaEnter"
                 @mouseleave="onSearchAreaLeave">
              <el-input
                v-model="searchKeyword"
                placeholder="输入基金代码或名称搜索"
                clearable
                @keyup.enter="handleSearch"
                @input="onSearchInput"
                @focus="onSearchFocus"
                @blur="onSearchBlur"
                @clear="clearSearch"
                size="default"
                class="search-input"
              >
                <template #prefix>
                  <el-icon><Search /></el-icon>
                </template>
              </el-input>
              <!-- 搜索建议下拉列表 -->
              <div class="suggestions-dropdown" v-show="showSuggestions && (suggestions.length > 0 || searchHistory.length > 0)">
                <!-- 搜索历史 - 胶囊标签样式 -->
                <div v-if="!searchKeyword && searchHistory.length > 0" class="search-history-section">
                  <div class="section-header">
                    <span class="section-title">搜索历史</span>
                    <el-button type="primary" link size="small" @mousedown.prevent="clearHistory">
                      <el-icon><Delete /></el-icon> 清空
                    </el-button>
                  </div>
                  <div class="history-tags">
                    <span
                      v-for="item in searchHistory"
                      :key="item.fundCode"
                      class="history-tag"
                      @mousedown.prevent="selectSuggestion(item)"
                    >
                      {{ item.fundCode }}
                      <el-icon class="tag-close" @mousedown.prevent.stop="removeHistoryItem(item.fundCode)">
                        <Close />
                      </el-icon>
                    </span>
                  </div>
                </div>
                <!-- 热门基金 -->
                <template v-if="suggestions.length > 0">
                  <div class="hot-funds-section">
                    <div class="section-header">
                      <span class="section-title">
                        <el-icon><TrendCharts /></el-icon> 热门基金
                      </span>
                    </div>
                    <div
                      v-for="(item, index) in suggestions"
                      :key="item.fundCode"
                      class="hot-fund-item"
                      @mousedown.prevent="selectSuggestion(item)"
                    >
                      <span class="fund-rank" :class="{ 'rank-top': index < 3 }">{{ index + 1 }}</span>
                      <div class="fund-info">
                        <span class="fund-name">{{ item.fundName }}</span>
                        <span class="fund-code">{{ item.fundCode }}</span>
                      </div>
                      <span class="fund-type">{{ item.fundTypeName }}</span>
                      <span class="fund-add" @mousedown.prevent.stop="handleAddToWatchlist(item)">
                        + 自选
                      </span>
                    </div>
                  </div>
                </template>
              </div>
            </div>
            <el-button type="primary" @click="handleSearch" size="default" class="search-btn">
              <el-icon><Search /></el-icon> 搜索
            </el-button>
          </div>
        </div>

        <div class="card dark-card">
          <div class="card-header">
            <div class="header-left">
              <h3>自选基金</h3>
              <span class="count-text">{{ filteredWatchlist.length }} 只</span>
            </div>
            <div class="header-right">
              <el-button size="small" @click="handleExport" class="export-btn">
                <el-icon><Download /></el-icon> 导出
              </el-button>
              <el-button size="small" @click="showGroupDialog = true" class="group-btn">
                <el-icon><Folder /></el-icon> 分组
              </el-button>
              <el-button type="primary" size="small" @click="refreshEstimates" :loading="refreshing" class="refresh-btn">
                <el-icon><Refresh /></el-icon> 刷新涨幅
              </el-button>
            </div>
          </div>

          <!-- 分组标签 -->
          <div v-if="groups.length > 0" class="group-tabs">
            <el-tabs v-model="activeGroupId" @tab-change="onGroupChange">
              <el-tab-pane label="全部" name="all" />
              <el-tab-pane label="未分组" name="ungrouped" />
              <el-tab-pane v-for="group in groups" :key="group.id" :label="group.groupName" :name="String(group.id)" />
            </el-tabs>
          </div>

          <!-- 资产汇总 -->
          <div v-if="watchlist.length > 0" class="summary-bar">
            <div class="summary-left">
              <span class="summary-label">账户资产</span>
              <span class="summary-value">¥{{ totalCurrentValue }}</span>
            </div>
            <div class="summary-right">
              <span class="summary-label">当日收益</span>
              <span :class="totalDailyReturnClass" class="summary-profit">{{ totalDailyReturn }} {{ totalDailyReturnRate }}</span>
              <span v-if="dailyReturnDate" class="summary-date">{{ dailyReturnDate }}</span>
            </div>
          </div>

          <el-table :data="sortedWatchlist" stripe v-loading="loading" style="width: 100%" class="fund-table">
            <el-table-column prop="fundCode" label="代码" width="80">
              <template #default="{ row }">
                <span class="fund-code">{{ row.fundCode }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="fundName" label="名称" width="350">
              <template #default="{ row }">
                <div class="fund-name-cell">
                  <el-link type="primary" @click="router.push(`/funds/${row.fundCode}`)" class="fund-name-link">
                    {{ row.fundName }}
                  </el-link>
                  <span v-if="row.autoInvestEnabled === 1" class="auto-invest-badge">定</span>
                  <div :ref="el => setSparklineRef(row.fundCode, el)" class="sparkline-container"></div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="净值" width="80">
              <template #default="{ row }">
                <span class="number-value">{{ getNav(row.fundCode) }}</span>
              </template>
            </el-table-column>
            <el-table-column width="110">
              <template #header>
                <div class="sort-header" @click.stop.prevent="toggleSort">
                  <span>日涨幅</span>
                  <span class="sort-icon" :class="sortOrderClass">
                    <span v-if="sortOrder === 'desc'">↓</span>
                    <span v-else-if="sortOrder === 'asc'">↑</span>
                    <span v-else>↕</span>
                  </span>
                </div>
              </template>
              <template #default="{ row }">
                <div class="return-cell">
                  <span :class="getEstimateClass(row.fundCode)" class="return-value">
                    {{ getEstimateReturn(row.fundCode) }}
                  </span>
                  <span v-if="isEstimate(row.fundCode)" class="status-tag estimate">估</span>
                  <span v-else-if="getDataDate(row.fundCode) && getDataDate(row.fundCode) !== today" class="status-tag date">{{ formatDate(getDataDate(row.fundCode)) }}</span>
                  <span v-else-if="getEstimateReturn(row.fundCode) !== '-'" class="status-tag updated">实</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="1周" width="80" align="right">
              <template #default="{ row }">
                <span :class="getPeriodClass(row.fundCode, 'return1w')" class="period-value">
                  {{ getPeriodReturn(row.fundCode, 'return1w') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="1月" width="80" align="right">
              <template #default="{ row }">
                <span :class="getPeriodClass(row.fundCode, 'return1m')" class="period-value">
                  {{ getPeriodReturn(row.fundCode, 'return1m') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="1年" width="80" align="right">
              <template #default="{ row }">
                <span :class="getPeriodClass(row.fundCode, 'return1y')" class="period-value">
                  {{ getPeriodReturn(row.fundCode, 'return1y') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="持仓盈亏" width="120" align="center">
              <template #default="{ row }">
                <div v-if="getProfitLoss(row.fundCode)" class="profit-cell">
                  <span :class="getProfitClass(row.fundCode)" class="profit-value">
                    {{ getProfitLoss(row.fundCode) }}
                  </span>
                  <span :class="getProfitClass(row.fundCode)" class="profit-rate">
                    {{ getProfitRate(row.fundCode) }}
                  </span>
                </div>
                <span v-else class="empty-value">-</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="160">
              <template #default="{ row }">
                <div class="action-btns">
                  <el-button class="action-btn buy-btn" @click="handleQuickBuy(row)" size="small">买入</el-button>
                  <el-button class="action-btn" @click="router.push(`/funds/${row.fundCode}`)" size="small">详情</el-button>
                  <el-dropdown trigger="click" @command="(cmd) => handleMoreAction(cmd, row)">
                    <el-button class="action-btn" size="small">更多</el-button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item command="move">移动到分组</el-dropdown-item>
                        <el-dropdown-item command="remove" divided>移除自选</el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </div>
              </template>
            </el-table-column>
          </el-table>

          <el-empty v-if="!loading && watchlist.length === 0" description="暂无自选基金">
            <el-button type="primary" @click="router.push('/funds')">去添加基金</el-button>
          </el-empty>
        </div>
      </div>

      <!-- 右侧：收益日历 -->
      <div class="main-right">
        <div class="card dark-card calendar-card">
          <!-- 日历头部：点击年月可选择 -->
          <div class="calendar-header">
            <el-date-picker
              v-model="calendarDate"
              type="month"
              placeholder="选择月份"
              format="YYYY年MM月"
              value-format="YYYY-MM"
              :clearable="false"
              @change="onCalendarDateChange"
              size="small"
              class="calendar-date-picker"
            />
          </div>

          <!-- 收益汇总（下拉选择） -->
          <div class="calendar-summary">
            <div class="summary-item">
              <el-select v-model="profitViewType" size="small" class="profit-type-select">
                <el-option label="月收益" value="month" />
                <el-option label="年收益" value="year" />
                <el-option label="投资以来" value="allTime" />
              </el-select>
            </div>
            <div class="summary-item">
              <span class="summary-label">收益</span>
              <span :class="currentProfitClass" class="summary-amount">{{ currentProfitText }}</span>
            </div>
            <div class="summary-item">
              <span class="summary-label">收益率</span>
              <span :class="currentProfitClass" class="summary-rate">{{ currentProfitRateText }}</span>
            </div>
          </div>

          <!-- 星期标题 -->
          <div class="calendar-weekdays">
            <span v-for="day in weekdays" :key="day" class="weekday">{{ day }}</span>
          </div>

          <!-- 日历网格 -->
          <div class="calendar-grid">
            <div
              v-for="(cell, idx) in calendarCells"
              :key="idx"
              class="calendar-cell"
              :class="cellClass(cell)"
            >
              <span class="cell-day">{{ cell.day || '' }}</span>
              <span v-if="cell.profitText" class="cell-profit">{{ cell.profitText }}</span>
            </div>
          </div>

          <!-- 图例 -->
          <div class="calendar-legend">
            <span class="legend-item">
              <span class="legend-dot rise"></span> 盈利
            </span>
            <span class="legend-item">
              <span class="legend-dot fall"></span> 亏损
            </span>
            <span class="legend-item">
              <span class="legend-dot none"></span> 无数据
            </span>
          </div>
        </div>
      </div>
    </div>

    <!-- 快速买入对话框 -->
    <el-dialog v-model="buyDialogVisible" title="快速买入" width="400px" :close-on-click-modal="false">
      <div class="buy-dialog-content">
        <div class="buy-fund-info">
          <span class="buy-fund-code">{{ buyFundCode }}</span>
          <span class="buy-fund-name">{{ buyFundName }}</span>
        </div>
        <el-input v-model="buyAmount" placeholder="请输入买入金额（元）" type="number" min="1">
          <template #prefix>¥</template>
        </el-input>
      </div>
      <template #footer>
        <el-button @click="buyDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmQuickBuy">确认买入</el-button>
      </template>
    </el-dialog>

    <!-- 分组管理对话框 -->
    <el-dialog v-model="showGroupDialog" title="分组管理" width="500px">
      <div class="group-dialog-content">
        <div class="group-create">
          <el-input v-model="newGroupName" placeholder="新分组名称" clearable @keyup.enter="createGroup">
            <template #append>
              <el-button @click="createGroup">创建</el-button>
            </template>
          </el-input>
        </div>
        <div class="group-list">
          <div v-for="group in groups" :key="group.id" class="group-item">
            <span class="group-name">{{ group.groupName }}</span>
            <el-button type="danger" link size="small" @click="removeGroup(group.id)">删除</el-button>
          </div>
          <el-empty v-if="groups.length === 0" description="暂无分组" :image-size="60" />
        </div>
      </div>
    </el-dialog>

    <!-- 移动到分组对话框 -->
    <el-dialog v-model="moveDialogVisible" title="移动到分组" width="400px">
      <div class="move-dialog-content">
        <p class="move-hint">选择目标分组：</p>
        <el-radio-group v-model="moveTargetGroup" class="move-options">
          <el-radio :value="null">未分组</el-radio>
          <el-radio v-for="group in groups" :key="group.id" :value="group.id">{{ group.groupName }}</el-radio>
        </el-radio-group>
      </div>
      <template #footer>
        <el-button @click="moveDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmMove">确认移动</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { getWatchlist, removeFromWatchlist, getWatchlistEstimates, getWatchlistProfitCalendar, getFundList, addToWatchlist, getSuggestions } from '@/api/fund'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search, Folder, Download, Clock, Delete, Close, TrendCharts } from '@element-plus/icons-vue'
import * as echarts from 'echarts'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const refreshing = ref(false)
const watchlist = ref([])
const estimates = ref({})
let refreshTimer = null
let lastPath = ''

// ========== 迷你走势图 ==========
const sparklineRefs = {}
const sparklineCharts = {}

function setSparklineRef(code, el) {
  if (el) {
    sparklineRefs[code] = el
  }
}

async function renderSparklines() {
  const { getSparklineData } = await import('@/api/fund')
  for (const fund of watchlist.value) {
    const code = fund.fundCode
    const container = sparklineRefs[code]
    if (!container) continue

    try {
      const data = await getSparklineData(code)
      if (!data || data.length === 0) continue

      const navValues = data.map(d => Number(d.unitNav))
      const isUp = navValues[navValues.length - 1] >= navValues[0]

      // 销毁旧图表
      if (sparklineCharts[code]) {
        sparklineCharts[code].dispose()
      }

      const chart = echarts.init(container, null, { renderer: 'canvas' })
      sparklineCharts[code] = chart

      chart.setOption({
        grid: { top: 2, right: 2, bottom: 2, left: 2 },
        xAxis: { type: 'category', show: false, data: data.map(d => d.navDate) },
        yAxis: { type: 'value', show: false, min: 'dataMin', max: 'dataMax' },
        series: [{
          type: 'line',
          data: navValues,
          smooth: true,
          symbol: 'none',
          lineStyle: {
            width: 1.5,
            color: isUp ? '#f5222d' : '#52c41a'
          },
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: isUp ? 'rgba(245,34,45,0.2)' : 'rgba(82,196,26,0.2)' },
              { offset: 1, color: isUp ? 'rgba(245,34,45,0.01)' : 'rgba(82,196,26,0.01)' }
            ])
          }
        }],
        animation: false
      })
    } catch (e) {
      // 静默失败
    }
  }
}

// ========== 分组功能 ==========
const groups = ref([])
const activeGroupId = ref('all')
const showGroupDialog = ref(false)
const newGroupName = ref('')
const moveDialogVisible = ref(false)
const moveTargetGroup = ref(null)
const moveFundCode = ref('')

// 根据分组筛选后的自选列表
const filteredWatchlist = computed(() => {
  if (activeGroupId.value === 'all') return watchlist.value
  if (activeGroupId.value === 'ungrouped') return watchlist.value.filter(f => !f.groupId)
  const groupId = Number(activeGroupId.value)
  return watchlist.value.filter(f => f.groupId === groupId)
})

// 排序后的列表（基于筛选后的列表）
const sortedWatchlist = computed(() => {
  const list = filteredWatchlist.value
  if (!sortOrder.value) return list
  return [...list].sort((a, b) => {
    const valA = Number(estimates.value[a.fundCode]?.dailyReturn) || 0
    const valB = Number(estimates.value[b.fundCode]?.dailyReturn) || 0
    return sortOrder.value === 'desc' ? valB - valA : valA - valB
  })
})

async function fetchGroups() {
  try {
    const { getWatchlistGroups } = await import('@/api/fund')
    groups.value = await getWatchlistGroups() || []
  } catch (e) { /* ignore */ }
}

function onGroupChange() {
  // 分组切换时不需要重新获取数据，computed会自动更新
}

async function createGroup() {
  if (!newGroupName.value.trim()) return
  try {
    const { createWatchlistGroup } = await import('@/api/fund')
    await createWatchlistGroup(newGroupName.value.trim())
    ElMessage.success('分组创建成功')
    newGroupName.value = ''
    fetchGroups()
  } catch (e) {
    ElMessage.error('创建失败')
  }
}

async function removeGroup(groupId) {
  try {
    await ElMessageBox.confirm('删除分组后，组内基金将移回默认分组', '确认删除', { type: 'warning' })
    const { deleteWatchlistGroup } = await import('@/api/fund')
    await deleteWatchlistGroup(groupId)
    ElMessage.success('分组已删除')
    if (activeGroupId.value === String(groupId)) activeGroupId.value = 'all'
    fetchGroups()
    fetchWatchlist()
  } catch (e) { /* cancelled */ }
}

function openMoveDialog(code) {
  moveFundCode.value = code
  moveTargetGroup.value = null
  moveDialogVisible.value = true
}

async function confirmMove() {
  try {
    const { moveFundToGroup } = await import('@/api/fund')
    await moveFundToGroup(moveFundCode.value, moveTargetGroup.value)
    ElMessage.success('移动成功')
    moveDialogVisible.value = false
    fetchWatchlist()
  } catch (e) {
    ElMessage.error('移动失败')
  }
}

// ========== 排序功能 ==========
// 排序状态：''=默认顺序, 'desc'=涨幅降序, 'asc'=涨幅升序
const sortOrder = ref('')

/**
 * 切换排序方式：默认 → 降序 → 升序 → 默认（三态循环）
 * 点击"涨幅"列头的排序按钮触发
 */
function toggleSort() {
  if (sortOrder.value === '') sortOrder.value = 'desc'
  else if (sortOrder.value === 'desc') sortOrder.value = 'asc'
  else sortOrder.value = ''
}

// 排序箭头激活样式
const sortOrderClass = computed(() => {
  return sortOrder.value ? 'active' : ''
})

// 监听路由变化，当返回自选页面时刷新数据
watch(() => route.path, (newPath, oldPath) => {
  lastPath = oldPath || ''
  if (newPath === '/watchlist' && lastPath !== '/watchlist') {
    // 从其他页面返回自选页面时，清除缓存并刷新数据
    import('@/utils/cache').then(({ clearAllCache }) => {
      clearAllCache()
      fetchWatchlist()
    })
  }
})

// ========== 搜索功能 ==========
const searchKeyword = ref('')
const showSuggestions = ref(false)
const suggestions = ref([])
// 搜索历史存储对象格式：{ fundCode, fundName }
const SEARCH_HISTORY_KEY = 'fund_search_history'
const MAX_HISTORY = 10
const searchHistory = ref(JSON.parse(localStorage.getItem(SEARCH_HISTORY_KEY) || '[]'))
let searchTimer = null
let blurTimer = null
let isMouseInSearchArea = false

/**
 * 添加到搜索历史
 */
function addToSearchHistory(item) {
  const history = searchHistory.value
  const idx = history.findIndex(h => h.fundCode === item.fundCode)
  if (idx >= 0) history.splice(idx, 1)
  history.unshift({ fundCode: item.fundCode, fundName: item.fundName })
  if (history.length > MAX_HISTORY) history.pop()
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(history))
}

/**
 * 删除单条搜索历史
 */
function removeHistoryItem(fundCode) {
  searchHistory.value = searchHistory.value.filter(h => h.fundCode !== fundCode)
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(searchHistory.value))
}

/**
 * 清空搜索历史
 */
function clearHistory() {
  searchHistory.value = []
  localStorage.removeItem(SEARCH_HISTORY_KEY)
  fetchPopularSuggestions()
}

// 热门基金缓存（5分钟有效期）
let hotFundsCache = null
let hotFundsCacheTime = 0
const HOT_FUNDS_CACHE_TTL = 5 * 60 * 1000

/**
 * 预加载热门基金（页面加载时调用）
 */
async function preloadHotFunds() {
  if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
    return
  }
  try {
    const res = await getSuggestions(8)
    hotFundsCache = (res || []).map(item => ({
      ...item,
      fundTypeName: getFundTypeName(item.fundType)
    }))
    hotFundsCacheTime = Date.now()
  } catch (e) {
    // 静默失败
  }
}

/**
 * 输入框获得焦点时：立即显示缓存的热门基金
 */
function onSearchFocus() {
  if (suggestions.value.length > 0) {
    showSuggestions.value = true
  } else if (!searchKeyword.value || searchKeyword.value.trim() === '') {
    // 立即显示搜索历史
    showSuggestions.value = searchHistory.value.length > 0
    // 立即显示缓存的热门基金
    if (hotFundsCache && hotFundsCache.length > 0) {
      suggestions.value = hotFundsCache
      showSuggestions.value = true
    }
    // 后台刷新热门基金（如果缓存过期）
    fetchPopularSuggestions()
  }
}

/**
 * 鼠标进入搜索区域
 */
function onSearchAreaEnter() {
  isMouseInSearchArea = true
  clearTimeout(blurTimer)
}

/**
 * 鼠标离开搜索区域
 */
function onSearchAreaLeave() {
  isMouseInSearchArea = false
  // 延迟隐藏，允许点击事件先触发
  blurTimer = setTimeout(() => {
    if (!isMouseInSearchArea) {
      showSuggestions.value = false
    }
  }, 150)
}

/**
 * 请求热门搜索建议（搜索框为空时展示）
 */
async function fetchPopularSuggestions() {
  // 如果缓存有效，直接使用缓存
  if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
    suggestions.value = hotFundsCache
    showSuggestions.value = suggestions.value.length > 0
    return
  }
  try {
    const res = await getSuggestions(8)
    const data = (res || []).map(item => ({
      ...item,
      fundTypeName: getFundTypeName(item.fundType)
    }))
    // 更新缓存
    hotFundsCache = data
    hotFundsCacheTime = Date.now()
    suggestions.value = data
    showSuggestions.value = suggestions.value.length > 0
  } catch (e) {
    suggestions.value = []
  }
}

/**
 * 输入框失去焦点时，延迟隐藏（确保 mousedown 事件先触发）
 */
function onSearchBlur() {
  blurTimer = setTimeout(() => {
    if (!isMouseInSearchArea) {
      showSuggestions.value = false
    }
  }, 200)
}

/**
 * 输入时实时搜索建议
 */
function onSearchInput() {
  const keyword = searchKeyword.value.trim()
  if (!keyword || keyword.length < 1) {
    // 清空输入时显示搜索历史和热门基金
    suggestions.value = []
    showSuggestions.value = searchHistory.value.length > 0
    fetchPopularSuggestions()
    return
  }
  // 防抖：300ms后执行搜索
  clearTimeout(searchTimer)
  searchTimer = setTimeout(async () => {
    try {
      const res = await getFundList({ page: 1, size: 8, keyword })
      suggestions.value = (res.records || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))
      showSuggestions.value = suggestions.value.length > 0
    } catch (e) {
      suggestions.value = []
      showSuggestions.value = false
    }
  }, 300)
}

/**
 * 选择建议项：跳转到基金详情
 */
function selectSuggestion(item) {
  clearTimeout(blurTimer)
  // 添加到搜索历史
  addToSearchHistory(item)
  showSuggestions.value = false
  searchKeyword.value = ''
  // 使用 window.location 确保跳转
  window.location.href = `/funds/${item.fundCode}`
}

/**
 * 搜索基金：跳转到基金列表页面并显示搜索结果
 */
function handleSearch() {
  const keyword = searchKeyword.value.trim()
  if (!keyword) {
    ElMessage.warning('请输入基金代码或名称')
    return
  }

  showSuggestions.value = false
  // 跳转到基金列表页面，并传递搜索关键词
  router.push({ path: '/funds', query: { keyword } })
}

/**
 * 清空搜索
 */
function clearSearch() {
  searchKeyword.value = ''
}

/**
 * 获取基金类型名称
 */
function getFundTypeName(type) {
  const map = { 1: '股票型', 2: '混合型', 3: '债券型', 4: '货币型', 5: '另类投资', 6: 'FOF', 7: 'QDII', 8: '美股基金' }
  return map[type] || '未知'
}

/**
 * 添加到自选
 */
async function handleAddToWatchlist(item) {
  try {
    const { value } = await ElMessageBox.prompt('请输入模拟买入金额', '添加到自选', {
      confirmButtonText: '确定添加',
      cancelButtonText: '取消',
      inputPlaceholder: '例如：10000',
      inputValidator: (val) => {
        if (!val || !/^[1-9]\d*(\.\d{1,2})?$/.test(val.trim())) {
          return '请输入有效的金额（大于0）'
        }
        return true
      }
    })

    const amount = Number(value.trim())
    const result = await addToWatchlist(item.fundCode, amount, 'before_15')

    // 构建成功提示
    let msg = `已添加 ${item.fundName} 到自选`
    if (result) {
      if (result.confirmRule) {
        msg += `，${result.confirmRule}确认`
      }
      if (result.fee > 0) {
        msg += `，申购费 ${result.fee} 元`
      }
    }
    ElMessage.success(msg)

    // 清空搜索并刷新列表
    clearSearch()
    fetchWatchlist()
  } catch {
    // 用户取消
  }
}

// 今天的日期，用于判断是否显示日期标签
const today = new Date().toISOString().split('T')[0]

// ========== 收益日历 ==========
const calendarYear = ref(new Date().getFullYear())
const calendarMonth = ref(new Date().getMonth() + 1)
const calendarDate = ref(`${calendarYear.value}-${String(calendarMonth.value).padStart(2, '0')}`)
const calendarData = ref({ days: {}, totalProfit: 0, totalProfitRate: 0, yearProfit: 0, yearProfitRate: 0, allTimeProfit: 0, allTimeProfitRate: 0 })
const weekdays = ['日', '一', '二', '三', '四', '五', '六']

/**
 * 日历日期选择器变更事件
 *
 * <p>用户点击年月后弹出日期选择器，选择后自动刷新日历数据。</p>
 */
function onCalendarDateChange(val) {
  if (!val) return
  const parts = val.split('-')
  calendarYear.value = parseInt(parts[0])
  calendarMonth.value = parseInt(parts[1])
  fetchCalendar()
}

// 收益视图类型选择（月/年）
const profitViewType = ref('month')

// 月度汇总
const monthProfitText = computed(() => {
  const val = Number(calendarData.value.totalProfit || 0)
  return (val >= 0 ? '+' : '') + val.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
})

const monthProfitRateText = computed(() => {
  const val = Number(calendarData.value.totalProfitRate || 0)
  return (val >= 0 ? '+' : '') + val.toFixed(2) + '%'
})

const monthProfitClass = computed(() => {
  return Number(calendarData.value.totalProfit || 0) >= 0 ? 'text-rise' : 'text-fall'
})

// 年度汇总
const yearProfitText = computed(() => {
  const val = Number(calendarData.value.yearProfit || 0)
  return (val >= 0 ? '+' : '') + val.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
})

const yearProfitRateText = computed(() => {
  const val = Number(calendarData.value.yearProfitRate || 0)
  return (val >= 0 ? '+' : '') + val.toFixed(2) + '%'
})

const yearProfitClass = computed(() => {
  return Number(calendarData.value.yearProfit || 0) >= 0 ? 'text-rise' : 'text-fall'
})

// 投资以来汇总
const allTimeProfitText = computed(() => {
  const val = Number(calendarData.value.allTimeProfit || 0)
  return (val >= 0 ? '+' : '') + val.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
})

const allTimeProfitRateText = computed(() => {
  const val = Number(calendarData.value.allTimeProfitRate || 0)
  return (val >= 0 ? '+' : '') + val.toFixed(2) + '%'
})

const allTimeProfitClass = computed(() => {
  return Number(calendarData.value.allTimeProfit || 0) >= 0 ? 'text-rise' : 'text-fall'
})

// 当前选择的收益视图
const currentProfitText = computed(() => {
  switch (profitViewType.value) {
    case 'year': return yearProfitText.value
    case 'allTime': return allTimeProfitText.value
    default: return monthProfitText.value
  }
})

const currentProfitRateText = computed(() => {
  switch (profitViewType.value) {
    case 'year': return yearProfitRateText.value
    case 'allTime': return allTimeProfitRateText.value
    default: return monthProfitRateText.value
  }
})

const currentProfitClass = computed(() => {
  switch (profitViewType.value) {
    case 'year': return yearProfitClass.value
    case 'allTime': return allTimeProfitClass.value
    default: return monthProfitClass.value
  }
})

// 日历单元格
const calendarCells = computed(() => {
  const year = calendarYear.value
  const month = calendarMonth.value
  const firstDay = new Date(year, month - 1, 1).getDay() // 本月1日是星期几
  const daysInMonth = new Date(year, month, 0).getDate() // 本月天数
  const cells = []

  // 前面的空白
  for (let i = 0; i < firstDay; i++) {
    cells.push({ day: null, empty: true })
  }

  // 每一天
  for (let d = 1; d <= daysInMonth; d++) {
    const dateStr = `${year}-${String(month).padStart(2, '0')}-${String(d).padStart(2, '0')}`
    const dayData = calendarData.value.days?.[dateStr]
    const cell = { day: d, date: dateStr }

    if (dayData && dayData.hasData) {
      const profit = Number(dayData.profit || 0)
      const profitRate = Number(dayData.profitRate || 0)
      cell.profit = profit
      cell.profitRate = profitRate
      cell.profitText = (profitRate >= 0 ? '+' : '') + profitRate.toFixed(2) + '%'
      cell.hasData = true
    } else {
      cell.hasData = false
    }

    cells.push(cell)
  }

  return cells
})

function cellClass(cell) {
  if (cell.empty) return 'empty'
  if (!cell.hasData) return 'no-data'
  return cell.profit >= 0 ? 'rise' : 'fall'
}

async function fetchCalendar() {
  try {
    const res = await getWatchlistProfitCalendar(calendarYear.value, calendarMonth.value)
    if (res) {
      calendarData.value = res
    }
  } catch (e) {
    console.error('Failed to fetch calendar', e)
  }
}

// ========== 汇总计算 ==========
const totalCurrentValue = computed(() => {
  let total = 0
  for (const code of Object.keys(estimates.value)) {
    const val = estimates.value[code]?.currentValue
    if (val) total += Number(val)
  }
  return total.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
})

const totalDailyReturn = computed(() => {
  let totalReturn = 0
  let hasData = false
  for (const code of Object.keys(estimates.value)) {
    const dailyReturn = estimates.value[code]?.dailyReturn
    const currentValue = estimates.value[code]?.currentValue
    if (dailyReturn != null && currentValue != null) {
      totalReturn += Number(currentValue) * Number(dailyReturn) / 100
      hasData = true
    }
  }
  if (!hasData) return '-'
  return (totalReturn >= 0 ? '+' : '') + totalReturn.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
})

const totalDailyReturnRate = computed(() => {
  let totalReturn = 0
  let totalAssets = 0
  for (const code of Object.keys(estimates.value)) {
    const dailyReturn = estimates.value[code]?.dailyReturn
    const currentValue = estimates.value[code]?.currentValue
    if (dailyReturn != null && currentValue != null) {
      totalReturn += Number(currentValue) * Number(dailyReturn) / 100
      totalAssets += Number(currentValue)
    }
  }
  if (totalAssets <= 0) return ''
  const rate = totalReturn / totalAssets * 100
  return '(' + (rate >= 0 ? '+' : '') + rate.toFixed(2) + '%)'
})

const totalDailyReturnClass = computed(() => {
  let totalReturn = 0
  for (const code of Object.keys(estimates.value)) {
    const dailyReturn = estimates.value[code]?.dailyReturn
    const currentValue = estimates.value[code]?.currentValue
    if (dailyReturn != null && currentValue != null) {
      totalReturn += Number(currentValue) * Number(dailyReturn) / 100
    }
  }
  return totalReturn >= 0 ? 'text-rise' : 'text-fall'
})

const dailyReturnDate = computed(() => {
  for (const code of Object.keys(estimates.value)) {
    const dataDate = estimates.value[code]?.dataDate
    if (dataDate && dataDate !== today) {
      const d = new Date(dataDate)
      return `${d.getMonth() + 1}月${d.getDate()}日收益`
    }
  }
  return ''
})

// ========== 辅助函数 ==========
function getNav(code) {
  return estimates.value[code]?.currentNav || estimates.value[code]?.nav || '-'
}

function getEstimateReturn(code) {
  const val = estimates.value[code]?.dailyReturn
  if (!val) return '-'
  return (Number(val) >= 0 ? '+' : '') + Number(val).toFixed(2) + '%'
}

function getEstimateClass(code) {
  const val = estimates.value[code]?.dailyReturn
  if (!val) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

function isEstimate(code) {
  return estimates.value[code]?.isEstimate === 'true'
}

function getDataDate(code) {
  return estimates.value[code]?.dataDate || ''
}

function formatDate(dateStr) {
  if (!dateStr) return ''
  const date = new Date(dateStr)
  const month = date.getMonth() + 1
  const day = date.getDate()
  return `${month}/${day}`
}

// 多周期涨幅
function getPeriodReturn(code, period) {
  const val = estimates.value[code]?.[period]
  if (!val && val !== 0) return '-'
  return (Number(val) >= 0 ? '+' : '') + Number(val).toFixed(2) + '%'
}

function getPeriodClass(code, period) {
  const val = estimates.value[code]?.[period]
  if (!val && val !== 0) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

// 持仓盈亏
function getProfitLoss(code) {
  const val = estimates.value[code]?.profitLoss
  if (val == null || val === '') return null
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '元'
}

function getProfitRate(code) {
  const val = estimates.value[code]?.profitRate
  if (val == null || val === '') return ''
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function getProfitClass(code) {
  const val = estimates.value[code]?.profitLoss
  if (val == null || val === '') return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

// 快速买入
const buyDialogVisible = ref(false)
const buyFundCode = ref('')
const buyFundName = ref('')
const buyAmount = ref('')

function handleQuickBuy(row) {
  buyFundCode.value = row.fundCode
  buyFundName.value = row.fundName
  buyAmount.value = ''
  buyDialogVisible.value = true
}

async function confirmQuickBuy() {
  if (!buyAmount.value || Number(buyAmount.value) <= 0) {
    ElMessage.warning('请输入买入金额')
    return
  }
  try {
    const { buyFund } = await import('@/api/fund')
    await buyFund(buyFundCode.value, Number(buyAmount.value))
    ElMessage.success('买入申请已提交')
    buyDialogVisible.value = false
    fetchWatchlist()
  } catch (e) {
    ElMessage.error('买入失败: ' + (e.message || '未知错误'))
  }
}

// ========== 数据获取 ==========
async function fetchWatchlist() {
  loading.value = true
  try {
    const res = await getWatchlist()
    watchlist.value = res || []
    // 并行获取估值数据，不等待
    refreshEstimates()
  } catch (e) { console.error(e) }
  finally { loading.value = false }
}

async function refreshEstimates() {
  refreshing.value = true
  try {
    const data = await getWatchlistEstimates()
    if (data) {
      estimates.value = data
    }
  } catch (e) {
    console.error('获取估值失败:', e)
  } finally {
    refreshing.value = false
    // 渲染迷你走势图
    setTimeout(() => renderSparklines(), 100)
  }
}

async function handleRemove(code) {
  try {
    await ElMessageBox.confirm('确定要从自选中移除该基金吗？', '确认', { type: 'warning' })
    await removeFromWatchlist(code)
    ElMessage.success('已移除')
    fetchWatchlist()
  } catch (e) { /* cancelled */ }
}

function handleMoreAction(command, row) {
  if (command === 'move') {
    openMoveDialog(row.fundCode)
  } else if (command === 'remove') {
    handleRemove(row.fundCode)
  }
}

async function handleExport() {
  try {
    const { exportWatchlist } = await import('@/utils/export')
    exportWatchlist(watchlist.value, estimates.value)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  }
}

function startAutoRefresh() {
  // 数据刷新由后台调度器处理，前端不主动轮询
}

onMounted(() => {
  fetchWatchlist()
  fetchCalendar()
  fetchGroups()
  startAutoRefresh()
  // 预加载热门基金，点击搜索框时立即显示
  preloadHotFunds()
})

onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
  // 清理迷你走势图
  Object.values(sparklineCharts).forEach(chart => {
    if (chart) chart.dispose()
  })
})
</script>

<style scoped>
/* 东方财富/同花顺专业金融风格 */
.watchlist-page {
  --rise-color: #f5222d;
  --fall-color: #52c41a;
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

/* 布局 */
.main-layout {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

.main-left {
  flex: 1;
  min-width: 0;
  overflow-x: visible;
}

.main-right {
  width: 320px;
  flex-shrink: 0;
  position: sticky;
  top: 76px;
}

/* ========== 搜索区域 ========== */
.search-card {
  margin-bottom: 12px;
  padding: 12px 16px;
  position: relative;
  z-index: 100;
  overflow: visible !important;
}

.search-row {
  display: flex;
  gap: 10px;
  align-items: center;
}

.search-input-wrapper {
  flex: 1;
  position: relative;
}

.search-input {
  flex: 1;
}

.search-btn {
  min-width: 80px;
}

/* 搜索建议下拉框 */
.suggestions-dropdown {
  position: absolute;
  top: calc(100% + 4px);
  left: 0;
  right: 0;
  background: var(--card-bg, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a3a);
  border-radius: 10px;
  z-index: 9999;
  max-height: 400px;
  overflow-y: auto;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.3);
}

.suggestion-item {
  display: flex;
  align-items: center;
  padding: 10px 16px;
  cursor: pointer;
  transition: background 0.15s;
  gap: 12px;
}

.suggestion-item:hover {
  background: rgba(79, 142, 255, 0.08);
}

.suggestion-item + .suggestion-item {
  border-top: 1px solid var(--border-color, rgba(255, 255, 255, 0.06));
}

.suggestion-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  flex: 1;
  min-width: 0;
}

.suggestion-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: 1;
  min-width: 0;
}

.suggestion-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.suggestion-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 2px 8px;
  border-radius: 4px;
  min-width: 60px;
  text-align: center;
}

.suggestion-right {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}

.suggestion-type {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  padding: 3px 8px;
  border-radius: 4px;
  white-space: nowrap;
}

.suggestion-add {
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 4px 10px;
  border-radius: 6px;
  white-space: nowrap;
  font-weight: 500;
  transition: all 0.15s;
}

.suggestion-add:hover {
  background: rgba(79, 142, 255, 0.2);
}

/* ========== 搜索历史区域（胶囊标签样式） ========== */
.search-history-section {
  padding: 12px 16px;
  border-bottom: 1px solid var(--border-color, rgba(255, 255, 255, 0.06));
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary, #8b8b9e);
  display: flex;
  align-items: center;
  gap: 6px;
}

.history-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.history-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  border: 1px solid var(--border-color, rgba(255, 255, 255, 0.08));
  border-radius: 20px;
  font-size: 12px;
  color: var(--text-primary, #e8e8f0);
  cursor: pointer;
  transition: all 0.15s;
}

.history-tag:hover {
  background: var(--tint-10, rgba(255, 255, 255, 0.1));
  border-color: var(--accent-blue, #4f8eff);
}

.tag-close {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  cursor: pointer;
}

.tag-close:hover {
  color: var(--text-primary, #e8e8f0);
}

/* ========== 热门基金区域 ========== */
.hot-funds-section {
  padding: 12px 16px;
}

.hot-fund-item {
  display: flex;
  align-items: center;
  padding: 10px 0;
  cursor: pointer;
  transition: background 0.15s;
  border-radius: 8px;
  padding-left: 8px;
  padding-right: 8px;
}

.hot-fund-item:hover {
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
}

.hot-fund-item + .hot-fund-item {
  border-top: 1px solid var(--border-color, rgba(255, 255, 255, 0.04));
}

.fund-rank {
  width: 24px;
  height: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  border-radius: 6px;
  margin-right: 12px;
  flex-shrink: 0;
}

.fund-rank.rank-top {
  background: linear-gradient(135deg, #4f8eff, #6366f1);
  color: #fff;
}

.fund-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.fund-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fund-code {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  font-family: 'SF Mono', monospace;
}

.fund-type {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  padding: 3px 8px;
  border-radius: 4px;
  margin-left: 12px;
  white-space: nowrap;
}

.fund-add {
  font-size: 12px;
  font-weight: 500;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 5px 12px;
  border-radius: 6px;
  margin-left: 12px;
  white-space: nowrap;
  transition: all 0.15s;
}

.fund-add:hover {
  background: rgba(79, 142, 255, 0.2);
}

.search-empty {
  text-align: center;
  padding: 16px;
  color: var(--text-secondary);
  font-size: 13px;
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
  gap: 12px;
}

.header-left h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.count-text {
  font-size: 13px;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.04);
  padding: 2px 8px;
  border-radius: 4px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.refresh-btn {
  font-size: 12px;
}

/* 盈亏汇总 */
.summary-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  margin-bottom: 12px;
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid var(--border-color);
  border-radius: 8px;
}

.summary-left,
.summary-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.summary-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.summary-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.summary-profit {
  font-size: 16px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.summary-date {
  font-size: 11px;
  color: var(--text-secondary);
  background: rgba(79, 142, 255, 0.1);
  padding: 2px 6px;
  border-radius: 4px;
  white-space: nowrap;
}

/* Fund Table */
.fund-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
  --el-table-row-hover-bg-color: rgba(255, 255, 255, 0.04);
  max-height: none !important;
}

/* 表格容器 */
.watchlist-page .el-table {
  max-height: none !important;
}

.watchlist-page .el-table__body-wrapper {
  max-height: none !important;
}

/* 表格外层容器横向滚动（排除搜索卡片） */
.watchlist-page .main-left .card.dark-card:not(.search-card) {
  overflow-x: auto !important;
  overflow-y: visible !important;
}

.watchlist-page .main-left .card.dark-card:not(.search-card)::-webkit-scrollbar {
  height: 10px;
}

.watchlist-page .main-left .card.dark-card:not(.search-card)::-webkit-scrollbar-thumb {
  background: rgba(255,255,255,0.25);
  border-radius: 5px;
  border: 2px solid transparent;
  background-clip: content-box;
}

.watchlist-page .main-left .card.dark-card:not(.search-card)::-webkit-scrollbar-thumb:hover {
  background: rgba(255,255,255,0.4);
  background-clip: content-box;
}

.watchlist-page .main-left .card.dark-card:not(.search-card)::-webkit-scrollbar-track {
  background: rgba(255,255,255,0.05);
  border-radius: 5px;
}

.fund-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 6px 0;
  background: rgba(255, 255, 255, 0.02);
}

.fund-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 4px 0;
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
}

.auto-invest-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 4px;
  background: linear-gradient(135deg, #a855f7, #ec4899);
  color: #fff;
  font-size: 10px;
  font-weight: 700;
  flex-shrink: 0;
}

.fund-table :deep(.el-table__body td .cell) {
  overflow: visible;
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

.type-1 { background: rgba(245, 34, 45, 0.1); color: #f5222d; }
.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.type-3 { background: rgba(82, 196, 26, 0.1); color: #52c41a; }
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
  background: rgba(82, 196, 26, 0.15);
  color: #52c41a;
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

.col-header {
  font-size: 12px;
  color: var(--text-secondary);
}

/* 排序按钮容器（涨幅列头） */
.sort-header {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
  user-select: none;
  transition: color 0.2s;
  font-size: 12px;
  color: var(--text-secondary);
  padding: 4px 0;
}

.sort-header:hover {
  color: #4f8eff;
}

/* 排序箭头图标（默认半透明） */
.sort-icon {
  font-size: 12px;
  opacity: 0.4;
  transition: opacity 0.2s, color 0.2s;
}

/* 排序箭头激活状态（高亮蓝色） */
.sort-icon.active {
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

.action-btn.danger {
  background: rgba(245, 34, 45, 0.15) !important;
  border: 1px solid rgba(245, 34, 45, 0.3) !important;
  color: #f5222d !important;
}

.action-btn.danger:hover {
  background: rgba(245, 34, 45, 0.25) !important;
  border-color: rgba(245, 34, 45, 0.5) !important;
}

/* 多周期涨幅 */
.period-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  font-weight: 600;
}

/* 持仓盈亏 */
.profit-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}

.profit-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  font-weight: 600;
}

.profit-rate {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 11px;
  opacity: 0.8;
}

/* 买入按钮 */
.buy-btn {
  background: rgba(245, 34, 45, 0.15) !important;
  border: 1px solid rgba(245, 34, 45, 0.3) !important;
  color: #f5222d !important;
}

.buy-btn:hover {
  background: rgba(245, 34, 45, 0.25) !important;
  border-color: rgba(245, 34, 45, 0.5) !important;
}

/* 买入对话框 */
.buy-dialog-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.buy-fund-info {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 8px;
}

.buy-fund-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  color: var(--text-secondary);
}

.buy-fund-name {
  font-size: 14px;
  color: var(--text-primary);
}

/* 基金名称单元格 */
.fund-name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 4px;
}

.fund-name-link {
  white-space: nowrap;
  font-size: 13px;
}

/* 迷你走势图 */
.sparkline-container {
  width: 60px;
  height: 24px;
  flex-shrink: 0;
}

/* ========== 收益日历 ========== */
.calendar-card {
  padding: 16px;
}

.calendar-header {
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 12px;
}

.calendar-date-picker {
  width: 200px;
}

.calendar-date-picker :deep(.el-input__wrapper) {
  background: var(--border-primary, var(--tint-04));
  border: none;
  box-shadow: none;
  display: flex;
  flex-direction: row;
  align-items: center;
}

.calendar-date-picker :deep(.el-input) {
  display: flex;
  flex: 1;
}

.calendar-date-picker :deep(.el-input__inner) {
  color: var(--text-primary);
  font-weight: 600;
  font-size: 15px;
  text-align: center;
  flex: 1;
  padding: 0;
}

.calendar-date-picker :deep(.el-input__prefix) {
  position: static;
  margin-right: 8px;
}

.calendar-date-picker :deep(.el-input__suffix) {
  position: static;
  margin-left: 8px;
}

/* 月度汇总 */
.calendar-summary {
  display: flex;
  justify-content: space-around;
  align-items: center;
  padding: 10px 0;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--border-color);
  gap: 8px;
}

.summary-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.profit-type-select {
  width: 100px;
}

.profit-type-select :deep(.el-input__wrapper) {
  background: rgba(79, 142, 255, 0.1);
  border: 1px solid rgba(79, 142, 255, 0.3);
  box-shadow: none;
}

.profit-type-select :deep(.el-input__inner) {
  color: #4f8eff;
  font-weight: 600;
  font-size: 13px;
  text-align: center;
}

.summary-item .summary-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.summary-amount {
  font-size: 15px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.summary-rate {
  font-size: 14px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* 星期标题 */
.calendar-weekdays {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 2px;
  margin-bottom: 4px;
}

.weekday {
  text-align: center;
  font-size: 11px;
  color: var(--text-secondary);
  padding: 4px 0;
  font-weight: 500;
}

/* 日历网格 */
.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 2px;
}

.calendar-cell {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 4px 2px;
  border-radius: 4px;
  min-height: 44px;
  transition: all 0.2s;
}

.calendar-cell.empty {
  background: transparent;
}

.calendar-cell.no-data {
  background: rgba(255, 255, 255, 0.01);
}

.calendar-cell.rise {
  background: rgba(245, 34, 45, 0.08);
}

.calendar-cell.fall {
  background: rgba(82, 196, 26, 0.08);
}

.cell-day {
  font-size: 11px;
  color: var(--text-secondary);
  font-weight: 500;
  line-height: 1;
}

.calendar-cell.rise .cell-day {
  color: #f5222d;
}

.calendar-cell.fall .cell-day {
  color: #52c41a;
}

.cell-profit {
  font-size: 9px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
  line-height: 1;
  margin-top: 2px;
}

.calendar-cell.rise .cell-profit {
  color: #f5222d;
}

.calendar-cell.fall .cell-profit {
  color: #52c41a;
}

/* 图例 */
.calendar-legend {
  display: flex;
  justify-content: center;
  gap: 16px;
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--border-color);
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: var(--text-secondary);
}

.legend-dot {
  width: 8px;
  height: 8px;
  border-radius: 2px;
}

.legend-dot.rise {
  background: rgba(245, 34, 45, 0.3);
}

.legend-dot.fall {
  background: rgba(82, 196, 26, 0.3);
}

.legend-dot.none {
  background: rgba(255, 255, 255, 0.05);
}

.text-rise {
  color: #f5222d;
}

.text-fall {
  color: #52c41a;
}

/* 导出按钮 */
.export-btn {
  background: rgba(82, 196, 26, 0.15) !important;
  border: 1px solid rgba(82, 196, 26, 0.3) !important;
  color: #52c41a !important;
}

.export-btn:hover {
  background: rgba(82, 196, 26, 0.25) !important;
}

/* 分组相关 */
.group-btn {
  background: rgba(168, 85, 247, 0.15) !important;
  border: 1px solid rgba(168, 85, 247, 0.3) !important;
  color: #a855f7 !important;
}

.group-btn:hover {
  background: rgba(168, 85, 247, 0.25) !important;
}

.group-tabs {
  padding: 0 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}

.group-tabs :deep(.el-tabs__header) {
  margin: 0;
}

.group-tabs :deep(.el-tabs__nav-wrap::after) {
  display: none;
}

.group-tabs :deep(.el-tabs__item) {
  font-size: 13px;
  height: 36px;
  line-height: 36px;
}

.group-dialog-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.group-create {
  display: flex;
  gap: 8px;
}

.group-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 300px;
  overflow-y: auto;
}

.group-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 6px;
}

.group-name {
  font-size: 14px;
  color: var(--text-primary);
}

.move-dialog-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.move-hint {
  font-size: 14px;
  color: var(--text-secondary);
  margin: 0;
}

.move-options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

/* 响应式 */
@media (max-width: 1200px) {
  .main-right {
    display: none;
  }
}
</style>
