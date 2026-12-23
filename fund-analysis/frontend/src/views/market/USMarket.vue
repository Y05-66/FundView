<!--
  USMarket - 美股行情页面

  主要功能：
  - 美股交易时段指示（盘前/盘中/盘后/休市）
  - 美股三大指数实时行情卡片（道琼斯/纳斯达克/标普500）
  - 指数分时走势图（点击卡片展开）
  - 用户自选美股基金列表（支持搜索添加/删除）
  - 数据来源：GET /api/v1/market/us/*
-->
<template>
  <div class="page-container">
    <!-- 时段指示器 -->
    <div class="session-banner dark-card" :class="sessionClass">
      <div class="session-info">
        <span class="session-dot" :class="sessionClass"></span>
        <span class="session-label">美股{{ sessionLabel }}</span>
        <span class="session-time">{{ sessionTimeDesc }}</span>
      </div>
      <el-button :icon="Refresh" size="small" circle @click="fetchAll" :loading="refreshing" class="refresh-btn" />
    </div>

    <!-- 美股指数卡片 -->
    <div class="card dark-card indices-card">
      <div class="card-header">
        <div class="header-left">
          <span class="page-title">美股指数</span>
          <span class="session-tag" :class="'session-' + sessionClass">{{ sessionTagLabel }}</span>
        </div>
      </div>
      <div class="indices-grid" v-if="indices.length > 0">
        <div
          v-for="index in indices"
          :key="index.secid"
          class="index-card"
          :class="Number(index.changePct) >= 0 ? 'rise' : 'fall'"
          @click="showIndexDetail(index)"
        >
          <div class="card-top">
            <span class="index-name">{{ index.name }}</span>
            <span class="index-badge" :class="Number(index.changePct) >= 0 ? 'badge-rise' : 'badge-fall'">
              {{ formatChange(index.changePct) }}
            </span>
          </div>
          <div class="index-price" :class="Number(index.changePct) >= 0 ? 'text-rise' : 'text-fall'">
            {{ Number(index.price).toFixed(2) }}
          </div>
          <div class="card-bottom">
            <span class="index-amt-label">涨跌额</span>
            <span class="index-amt" :class="Number(index.changeAmt) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatAmt(index.changeAmt) }}
            </span>
          </div>
          <div class="card-bar" :class="Number(index.changePct) >= 0 ? 'bar-rise' : 'bar-fall'"></div>
        </div>
      </div>
      <div v-else class="empty-hint">{{ refreshing ? '加载中...' : '暂无数据' }}</div>
    </div>

    <!-- 美股指数期货卡片 -->
    <div class="card dark-card futures-card">
      <div class="card-header">
        <div class="header-left">
          <span class="futures-title">美股指数期货</span>
          <span class="sector-desc">CME 芝商所 · 24小时交易</span>
          <span class="session-tag" :class="'session-' + sessionClass">{{ sessionTagLabel }}</span>
        </div>
      </div>
      <div class="futures-grid" v-if="futures.length > 0">
        <div
          v-for="future in futures"
          :key="future.code"
          class="future-card"
          :class="getChangeClass(future.changePct)"
        >
          <div class="card-top">
            <span class="index-name">{{ future.name }}</span>
            <span class="future-badge" :class="getChangeClass(future.changePct)">
              {{ formatChange(future.changePct) }}
            </span>
          </div>
          <div class="index-price" :class="getChangeClass(future.changePct)">
            {{ Number(future.price).toFixed(2) }}
          </div>
          <div class="card-bottom">
            <span class="index-amt-label">涨跌额</span>
            <span class="index-amt" :class="getChangeClass(future.changePct)">
              {{ formatAmt(future.changeAmt) }}
            </span>
          </div>
          <div class="card-bar" :class="Number(future.changePct) >= 0 ? 'bar-rise' : 'bar-fall'"></div>
        </div>
      </div>
      <div v-else class="empty-hint">{{ refreshing ? '加载中...' : '暂无数据' }}</div>
    </div>

    <!-- 美股热门题材板块涨幅 -->
    <div class="card dark-card sectors-card">
      <div class="card-header">
        <div class="header-left">
          <span class="page-title">热门题材板块</span>
          <span class="sector-desc">半导体 · 存储 · CPO 等概念板块</span>
          <span class="session-tag" :class="'session-' + sessionClass">{{ sessionTagLabel }}</span>
        </div>
      </div>
      <div class="sectors-grid" v-if="sectors.length > 0">
        <div
          v-for="sector in sectors"
          :key="sector.themeCode"
          class="sector-item"
          :class="getChangeClass(sector.changePct)"
          @click="showSectorDetail(sector)"
        >
          <div class="sector-top">
            <span class="sector-name">{{ sector.sectorName }}</span>
            <span
              class="sector-change"
              :class="getChangeClass(sector.changePct)"
            >
              {{ formatChange(sector.changePct) }}
            </span>
          </div>
          </div>
      </div>
      <div v-else class="empty-hint">{{ refreshing ? '加载中...' : '暂无板块数据' }}</div>
    </div>

    <!-- 美股个股涨幅榜单 -->
    <div class="card dark-card stocks-card">
      <div class="card-header">
        <div class="header-left">
          <div class="stock-tabs">
            <span
              class="stock-tab"
              :class="{ active: stockTab === 'gainers' }"
              @click="switchStockTab('gainers')"
            >涨幅榜</span>
            <span
              class="stock-tab"
              :class="{ active: stockTab === 'decliners' }"
              @click="switchStockTab('decliners')"
            >跌幅榜</span>
          </div>
          <span class="session-tag" :class="'session-' + sessionClass">{{ sessionTagLabel }}</span>
        </div>
      </div>
      <div class="stocks-list" v-if="stocks.length > 0">
        <div
          v-for="stock in stocks"
          :key="stock.stockCode"
          class="stock-item"
        >
          <div class="stock-info">
            <div class="stock-name-box">
              <span class="stock-name">{{ stock.stockName }}</span>
              <span class="stock-code">{{ stock.stockCode }}</span>
            </div>
          </div>
          <div class="stock-right">
            <div class="stock-price-box">
              <span class="stock-price">{{ stock.price }}</span>
            </div>
            <span
              class="stock-change"
              :class="getChangeClass(stock.changePct)"
            >
              {{ formatChange(stock.changePct) }}
            </span>
          </div>
        </div>
      </div>
      <div v-else class="empty-hint">{{ refreshing ? '加载中...' : '暂无个股数据' }}</div>
    </div>

    <!-- 美股基金列表 -->
    <div class="card dark-card funds-card">
      <div class="card-header">
        <div class="header-left">
          <span class="page-title">我的美股基金</span>
          <span class="fund-count" v-if="funds.length > 0">{{ funds.length }}只</span>
        </div>
        <el-button type="primary" size="small" @click="showSearchDialog = true" class="add-btn">
          <el-icon><Plus /></el-icon> 添加基金
        </el-button>
      </div>
      <div class="fund-list" v-if="funds.length > 0">
        <div
          v-for="fund in funds"
          :key="fund.fundCode"
          class="fund-item"
        >
          <div class="fund-info" @click="$router.push(`/funds/${fund.fundCode}`)">
            <span class="fund-name">{{ fund.fundName }}</span>
            <span class="fund-code">{{ fund.fundCode }}</span>
          </div>
          <div class="fund-right">
            <div class="fund-return">
              <span
                class="return-value"
                :class="getReturnClass(fund.estimateReturn)"
              >
                {{ formatReturn(fund.estimateReturn) }}
              </span>
            </div>
            <el-button
              type="danger"
              size="small"
              link
              @click.stop="removeFund(fund.fundCode)"
              class="remove-btn"
            >
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>
      </div>
      <div v-else class="empty-hint">
        <div class="empty-icon">📊</div>
        <div class="empty-text">还没有添加美股基金</div>
        <div class="empty-desc">点击上方"添加基金"按钮搜索并添加</div>
      </div>
    </div>

    <!-- 搜索弹窗 -->
    <el-dialog
      v-model="showSearchDialog"
      title="搜索美股基金"
      width="500px"
      top="15vh"
      class="search-dialog"
    >
      <div class="search-box">
        <el-input
          v-model="searchKeyword"
          placeholder="输入基金代码或名称搜索"
          clearable
          @input="handleSearch"
          class="search-input"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>
      <div class="search-results" v-if="searchResults.length > 0">
        <div
          v-for="item in searchResults"
          :key="item.fundCode"
          class="search-item"
          :class="{ 'is-added': isAdded(item.fundCode) }"
          @click="addFund(item)"
        >
          <div class="search-item-info">
            <span class="search-item-name">{{ item.fundName }}</span>
            <span class="search-item-code">{{ item.fundCode }}</span>
          </div>
          <div class="search-item-action">
            <span v-if="isAdded(item.fundCode)" class="added-tag">已添加</span>
            <el-button v-else type="primary" size="small" link>添加</el-button>
          </div>
        </div>
      </div>
      <div v-else-if="searchKeyword && !searching" class="search-empty">
        未找到相关基金
      </div>
      <div v-else-if="searching" class="search-empty">
        搜索中...
      </div>
      <div v-else class="search-hint">
        <div class="hint-title">热门美股基金</div>
        <div class="hint-tags">
          <span v-for="kw in hotSearchKeywords" :key="kw" class="hint-tag" @click="searchKeyword = kw; handleSearch()">{{ kw }}</span>
        </div>
      </div>
    </el-dialog>

    <!-- 题材板块成分股弹窗 -->
    <el-dialog
      v-model="sectorDetailVisible"
      :title="sectorDetail?.sectorName + ' 成分股'"
      width="560px"
      top="10vh"
      class="sector-detail-dialog"
    >
      <div class="sector-summary" v-if="sectorDetail">
        <span class="sector-summary-name">{{ sectorDetail.sectorNameEn }}</span>
        <span class="sector-summary-pct" :class="getChangeClass(sectorDetail.changePct)">
          {{ formatChange(sectorDetail.changePct) }}
        </span>
        <span class="sector-summary-time" v-if="sectorDetail.sessionType">
          {{ sessionText(sectorDetail.sessionType) }}
        </span>
      </div>
      <div class="sector-stocks" v-if="sectorDetail?.stocks?.length">
        <div
          v-for="stock in sectorDetail.stocks"
          :key="stock.stockCode"
          class="sector-stock-item"
        >
          <div class="sector-stock-info">
            <span class="sector-stock-name">{{ stock.stockName }}</span>
            <span class="sector-stock-code">{{ stock.stockCode }}</span>
          </div>
          <div class="sector-stock-right">
            <span class="sector-stock-price">${{ formatPrice(stock.price) }}</span>
            <span class="sector-stock-pct" :class="getChangeClass(stock.changePct)">
              {{ formatChange(stock.changePct) }}
            </span>
          </div>
        </div>
      </div>
      <div v-else class="empty-hint">暂无成分股行情</div>
    </el-dialog>

    <!-- 指数详情弹窗 -->
    <el-dialog v-model="detailVisible" :title="detailIndex?.name" width="600px" top="10vh">
      <div v-if="detailIndex" class="index-detail">
        <div class="detail-header">
          <div class="detail-price" :class="Number(detailIndex.changePct) >= 0 ? 'text-rise' : 'text-fall'">
            {{ Number(detailIndex.price).toFixed(2) }}
          </div>
          <div class="detail-change">
            <span :class="Number(detailIndex.changePct) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatChange(detailIndex.changePct) }}
            </span>
            <span :class="Number(detailIndex.changeAmt) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatAmt(detailIndex.changeAmt) }}
            </span>
          </div>
        </div>
        <div ref="chartRef" class="detail-chart"></div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Refresh, Plus, Delete, Search } from '@element-plus/icons-vue'
import { getUSSession, getUSIndices, getUSIndexFutures, getUSIndexTrend, searchFunds, getMyUSFunds, addMyUSFund, removeMyUSFund, getUSSectors, getUSStockRank, getUSFundsEstimates } from '@/api/fund'
import { getFundPreMarketEstimate } from '@/api/fund'
import api from '@/api'
import echarts from '@/utils/echarts'

const router = useRouter()

/** 是否已登录（游客模式：美股自选属于个人化功能，需登录后使用） */
function isLoggedIn() {
  return !!localStorage.getItem('token')
}

/** 游客模式：引导登录 */
function requireLogin() {
  ElMessage.info('请先登录后使用美股自选')
  router.push({ path: '/login', query: { redirect: router.currentRoute.value.fullPath } })
}

/** localStorage key (未登录时的备用方案) */
const STORAGE_KEY = 'us_market_funds'

/** 当前美股交易时段枚举值 */
const session = ref('CLOSED')
/** 时段中文标签 */
const sessionLabel = ref('休市')
/** 美股指数列表 */
const indices = ref([])
/** 美股三大指数期货列表 */
const futures = ref([])
/** 美股行业板块涨幅列表 */
const sectors = ref([])
/** 题材板块成分股详情弹窗可见性 */
const sectorDetailVisible = ref(false)
/** 当前查看详情的题材板块 */
const sectorDetail = ref(null)
/** 美股个股榜单列表 */
const stocks = ref([])
/** 完整股票池数据缓存（供涨幅/跌幅榜切换本地秒切，避免切换时空白等待） */
let stockPoolCache = []
/** 个股榜单tab: gainers=涨幅榜, decliners=跌幅榜 */
const stockTab = ref('gainers')
/** 用户自选美股基金列表 */
const funds = ref([])
/** 手动刷新加载状态 */
const refreshing = ref(false)
/** 指数详情弹窗可见性 */
const detailVisible = ref(false)
/** 当前查看详情的指数 */
const detailIndex = ref(null)
/** 图表容器引用 */
const chartRef = ref(null)
let chart = null
let refreshTimer = null

/** 搜索相关 */
const showSearchDialog = ref(false)
const searchKeyword = ref('')
const searchResults = ref([])
const searching = ref(false)
/** 美股基金热门搜索关键词（来自后端公开接口 /admin/fund/hot-search-keywords，代码不写死） */
const hotSearchKeywords = ref([])
let searchTimer = null

/** 从后端API加载用户自选基金，未登录时从localStorage加载 */
async function loadUserFunds() {
  try {
    // 优先从后端获取（登录用户跨设备同步）
    const res = await getMyUSFunds()
    if (res && Array.isArray(res) && res.length > 0) {
      return res.map(item => ({ code: item.fundCode, name: item.fundName }))
    }
  } catch (e) {
    // 未登录或请求失败，使用localStorage
  }
  // 备用方案：localStorage
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved) {
      const data = JSON.parse(saved)
      if (Array.isArray(data)) {
        return data.map(item => {
          if (typeof item === 'string') return { code: item, name: item }
          return item
        })
      }
    }
  } catch (e) {}
  return []
}

/** 保存用户自选基金（后端 + localStorage双写） */
async function saveUserFund(fundCode, fundName) {
  try {
    await addMyUSFund(fundCode, fundName)
  } catch (e) {
    // 未登录时只存localStorage
  }
  // 同时存localStorage作为备份
  const list = loadUserFundsFromLocal()
  if (!list.some(item => item.code === fundCode)) {
    list.push({ code: fundCode, name: fundName })
    localStorage.setItem(STORAGE_KEY, JSON.stringify(list))
  }
}

/** 删除自选基金 */
async function removeUserFund(fundCode) {
  try {
    await removeMyUSFund(fundCode)
  } catch (e) {}
  // 同时删localStorage
  const list = loadUserFundsFromLocal().filter(item => item.code !== fundCode)
  localStorage.setItem(STORAGE_KEY, JSON.stringify(list))
}

/** 从localStorage加载（同步） */
function loadUserFundsFromLocal() {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved) {
      const data = JSON.parse(saved)
      if (Array.isArray(data)) {
        return data.map(item => {
          if (typeof item === 'string') return { code: item, name: item }
          return item
        })
      }
    }
  } catch (e) {}
  return []
}

/** 时段对应的 CSS 类名 */
const sessionClass = computed(() => {
  const map = { NIGHT: 'night', PRE_MARKET: 'pre-market', REGULAR: 'regular', AFTER_HOURS: 'after-hours', CLOSED: 'closed', DARK: 'dark' }
  return map[session.value] || 'closed'
})

/** 卡片时段标签文案：休市显示"已休市"，暗盘显示"暗盘行情"，其余为「盘前/盘中/盘后/夜盘行情」 */
const sessionTagLabel = computed(() => {
  if (session.value === 'CLOSED') return '已休市'
  return `${sessionLabel.value}行情`
})

/** 估算标签（随时段变化） */
const estimateLabel = computed(() => {
  const map = { NIGHT: '夜盘估值', PRE_MARKET: '盘前估值', REGULAR: '盘中估值', AFTER_HOURS: '盘后估值', CLOSED: '估算', DARK: '暗盘估值' }
  return map[session.value] || '估算'
})

/** 时段描述文字 */
const sessionTimeDesc = computed(() => {
  const map = {
    NIGHT: '夜盘 21:00-4:00 ET',
    PRE_MARKET: '盘前 4:00-9:30 ET',
    REGULAR: '盘中 9:30-16:00 ET',
    AFTER_HOURS: '盘后 16:00-20:00 ET',
    CLOSED: '休市 20:00-21:00 ET',
    DARK: '暗盘 非交易日'
  }
  return map[session.value] || ''
})

/** 根据时段决定刷新间隔（毫秒） */
const refreshInterval = computed(() => {
  if (session.value === 'REGULAR') return 10000
  if (session.value === 'NIGHT' || session.value === 'PRE_MARKET' || session.value === 'AFTER_HOURS' || session.value === 'DARK') return 60000
  return 0
})

function formatChange(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatAmt(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2)
}

function formatReturn(val) {
  if (val === '-' || val === undefined || val === null) return '-'
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function getReturnClass(val) {
  if (val === '-' || val === undefined || val === null) return ''
  const num = Number(val)
  if (isNaN(num)) return ''
  return num >= 0 ? 'text-rise' : 'text-fall'
}

function getSessionLabel(sessionType) {
  const map = {
    NIGHT: '夜盘估值',
    PRE_MARKET: '盘前估值',
    REGULAR: '盘中估值',
    AFTER_HOURS: '盘后估值',
    AUCTION: '集合竞价',
    TRADING: '盘中估值',
    CLOSED: '估算',
    DARK: '暗盘估值'
  }
  return map[sessionType] || estimateLabel.value
}

function getSessionLabelClass(sessionType) {
  if (sessionType === 'NIGHT') return 'night-label'
  if (sessionType === 'PRE_MARKET') return 'pre-market-label'
  if (sessionType === 'AFTER_HOURS') return 'after-hours-label'
  if (sessionType === 'AUCTION') return 'auction-label'
  if (sessionType === 'DARK') return 'dark-label'
  return ''
}

/** 涨跌样式：涨=红，跌=绿（美股惯例） */
function getChangeClass(val) {
  const num = Number(val)
  if (isNaN(num)) return ''
  if (num > 0) return 'rise'
  if (num < 0) return 'fall'
  return 'text-flat'
}

/** 交易时段中文标签 */
function sessionText(sessionType) {
  const map = {
    NIGHT: '夜盘',
    PRE_MARKET: '盘前',
    REGULAR: '盘中',
    AFTER_HOURS: '盘后',
    AUCTION: '集合竞价',
    TRADING: '盘中',
    CLOSED: '休市',
    DARK: '暗盘'
  }
  return map[sessionType] || sessionType
}

/** 价格格式化：最多保留两位小数 */
function formatPrice(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return num.toFixed(2)
}

/** 切换个股榜单tab：基于已有股票池数据本地即时切换，再异步刷新最新行情 */
function switchStockTab(tab) {
  if (stockTab.value === tab) return
  stockTab.value = tab
  // 先用缓存数据即时渲染，避免切换时等待网络响应而"卡住不动"的感觉
  if (stockPoolCache.length > 0) {
    applyStockTab()
  }
  fetchStocks()
}

/** 根据当前tab，从股票池缓存中过滤排序出榜单列表 */
function applyStockTab() {
  const isDecliners = stockTab.value === 'decliners'
  let list = stockPoolCache.filter(s =>
    isDecliners ? Number(s.changePct) < 0 : Number(s.changePct) > 0
  )
  // 按涨跌幅排序：涨幅榜降序（涨幅最大在前），跌幅榜升序（跌幅最大在前）
  list.sort((a, b) => isDecliners
    ? Number(a.changePct) - Number(b.changePct)
    : Number(b.changePct) - Number(a.changePct))
  // 极端行情下过滤结果为空时回退展示原始榜单，避免空白
  stocks.value = list.length ? list : stockPoolCache.slice(0, 50)
}

/** 获取美股行业板块涨幅 */
async function fetchSectors() {
  try {
    const data = await getUSSectors()
    sectors.value = data || []
  } catch (e) {
    console.error('获取美股板块涨幅失败', e)
  }
}

/** 获取美股个股涨幅/跌幅榜 */
async function fetchStocks() {
  try {
    const sort = stockTab.value === 'decliners' ? 'asc' : 'desc'
    const data = await getUSStockRank(sort, 50)
    if (!data) {
      stocks.value = []
      return
    }
    // 合并进完整股票池缓存（后端 asc/desc 同源，返回即为同一批股票池的最新行情）
    const poolMap = new Map(stockPoolCache.map(s => [s.stockCode, s]))
    for (const s of data) {
      poolMap.set(s.stockCode, s)
    }
    stockPoolCache = Array.from(poolMap.values())
    applyStockTab()
  } catch (e) {
    console.error('获取美股个股榜单失败', e)
  }
}

/** 查看题材板块成分股明细 */
function showSectorDetail(sector) {
  sectorDetail.value = sector
  sectorDetailVisible.value = true
}

function getSourceLabel(source) {
  const map = { sina: '新浪', tencent: '腾讯', eastmoney: '东方财富' }
  return map[source] || source
}

/** 判断基金是否已添加 */
function isAdded(fundCode) {
  return loadUserFundsFromLocal().some(item => item.code === fundCode) ||
         funds.value.some(f => f.fundCode === fundCode)
}

/** 添加基金 */
async function addFund(item) {
  // 游客模式：美股自选属于个人化功能，需登录后使用
  if (!isLoggedIn()) {
    requireLogin()
    return
  }
  if (isAdded(item.fundCode)) return
  await saveUserFund(item.fundCode, item.fundName)
  // 立即加载这只基金的数据
  fetchFundEstimate(item.fundCode, item.fundName)
}

/** 删除基金 */
async function removeFund(fundCode) {
  // 游客模式：需登录后使用
  if (!isLoggedIn()) {
    requireLogin()
    return
  }
  await removeUserFund(fundCode)
  funds.value = funds.value.filter(f => f.fundCode !== fundCode)
}

/** 搜索基金 */
async function handleSearch() {
  if (searchTimer) clearTimeout(searchTimer)
  if (!searchKeyword.value || searchKeyword.value.length < 1) {
    searchResults.value = []
    return
  }
  searching.value = true
  searchTimer = setTimeout(async () => {
    try {
      const res = await searchFunds(searchKeyword.value, { size: 20 })
      // API返回 { records: [...] }，提取 records 数组
      searchResults.value = res?.records || []
    } catch (e) {
      console.error('搜索失败', e)
      searchResults.value = []
    } finally {
      searching.value = false
    }
  }, 300)
}

/** 获取单只基金的盘前估值 */
async function fetchFundEstimate(fundCode, fundName) {
  try {
    const preMarketRes = await getFundPreMarketEstimate(fundCode)
    if (preMarketRes) {
      const existing = funds.value.find(f => f.fundCode === fundCode)
      if (existing) {
        existing.estimateReturn = preMarketRes.estimateReturn
        existing.sessionType = preMarketRes.sessionType
        existing.source = preMarketRes.source
      } else {
        funds.value.push({
          fundCode,
          fundName: fundName || fundCode,
          estimateReturn: preMarketRes.estimateReturn,
          sessionType: preMarketRes.sessionType,
          source: preMarketRes.source
        })
      }
    }
  } catch (e) {
    console.error(`获取基金 ${fundCode} 盘前估值失败`, e)
    // 即使失败也添加到列表
    if (!funds.value.find(f => f.fundCode === fundCode)) {
      funds.value.push({
        fundCode,
        fundName: fundName || fundCode,
        estimateReturn: null,
        sessionType: 'CLOSED',
        source: 'none'
      })
    }
  }
}

async function fetchSession() {
  try {
    const data = await getUSSession()
    session.value = data?.session || 'CLOSED'
    sessionLabel.value = data?.sessionLabel || '休市'
  } catch (e) {
    console.error('获取美股时段失败', e)
  }
}

async function fetchIndices() {
  try {
    const data = await getUSIndices()
    indices.value = data || []
  } catch (e) {
    console.error('获取美股指数失败', e)
  }
}

/** 获取美股三大指数期货行情 */
async function fetchFutures() {
  try {
    const data = await getUSIndexFutures()
    futures.value = data || []
  } catch (e) {
    console.error('获取美股指数期货失败', e)
  }
}

/** 加载用户自选基金的估值数据（批量请求，避免逐只请求的多次网络往返） */
async function fetchUserFunds() {
  const list = await loadUserFunds()
  if (list.length === 0) {
    funds.value = []
    return
  }

  let estimatesList = []
  try {
    const res = await getUSFundsEstimates(list.map(item => item.code))
    estimatesList = Array.isArray(res) ? res : []
  } catch (e) {
    console.error('批量获取美股基金估值失败', e)
  }

  const estimatesMap = {}
  estimatesList.forEach(est => {
    if (est && est.fundCode) estimatesMap[est.fundCode] = est
  })

  funds.value = list.map(item => {
    const est = estimatesMap[item.code]
    return {
      fundCode: item.code,
      fundName: item.fundName || item.name || item.code,
      estimateReturn: est && est.estimateReturn !== '-' ? est.estimateReturn : null,
      sessionType: est && est.sessionType ? est.sessionType : 'CLOSED',
      source: est && est.source ? est.source : 'none'
    }
  })
}

async function fetchAll() {
  refreshing.value = true
  try {
    await Promise.all([fetchSession(), fetchIndices(), fetchFutures(), fetchSectors(), fetchStocks(), fetchUserFunds()])
  } finally {
    refreshing.value = false
  }
}

async function showIndexDetail(index) {
  detailIndex.value = index
  detailVisible.value = true
  await nextTick()
  renderChart(index)
}

async function renderChart(index) {
  if (!chartRef.value) return
  if (chart) chart.dispose()
  chart = echarts.init(chartRef.value)

  try {
    // 优先获取分时走势数据
    const { getUSIndexIntraday, getUSIndexKline } = await import('@/api/fund')
    let intradayData = await getUSIndexIntraday(index.secid)

    if (intradayData && intradayData.length > 1) {
      // 有分时数据，绘制分时走势图
      const times = intradayData.map(d => d.time)
      const prices = intradayData.map(d => Number(d.price))
      const dateStr = intradayData[0]?.date || ''
      const firstPrice = prices[0]
      const lastPrice = prices[prices.length - 1]
      const isUp = lastPrice >= firstPrice

      chart.setOption({
        title: {
          text: `${dateStr} 分时走势`,
          left: 'center',
          top: 10,
          textStyle: { color: '#e8e8f0', fontSize: 14 }
        },
        tooltip: {
          trigger: 'axis',
          backgroundColor: 'rgba(20,20,30,0.95)',
          textStyle: { color: '#e8e8f0' },
          formatter: function(params) {
            const p = params[0]
            return `${p.name}<br/>价格: ${p.value.toFixed(2)}`
          }
        },
        grid: { left: 60, right: 20, top: 50, bottom: 30 },
        xAxis: {
          type: 'category',
          data: times,
          axisLabel: {
            color: '#8b8b9e',
            fontSize: 10,
            interval: Math.floor(times.length / 6)
          },
          axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
        },
        yAxis: {
          type: 'value',
          scale: true,
          axisLabel: {
            color: '#8b8b9e',
            formatter: function(val) { return val.toFixed(0) }
          },
          splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
        },
        series: [{
          type: 'line',
          data: prices,
          smooth: true,
          symbol: 'none',
          lineStyle: { color: isUp ? '#f5484d' : '#00c978', width: 1.5 },
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: isUp ? 'rgba(245,72,77,0.25)' : 'rgba(0,201,120,0.25)' },
              { offset: 1, color: isUp ? 'rgba(245,72,77,0.01)' : 'rgba(0,201,120,0.01)' }
            ])
          }
        }]
      })
      return
    }

    // 没有分时数据，用K线数据绘制上一交易日走势
    const klineData = await getUSIndexKline(index.secid, { days: 3 })
    if (!klineData || klineData.length === 0) {
      chart.setOption({
        title: { text: '暂无走势数据', left: 'center', top: 'center', textStyle: { color: '#8b8b9e', fontSize: 14 } }
      })
      return
    }

    const lastDay = klineData[klineData.length - 1]
    const prevDay = klineData.length > 1 ? klineData[klineData.length - 2] : null

    const points = []
    const labels = []
    if (prevDay) {
      points.push(Number(prevDay.close))
      labels.push('昨收')
    }
    points.push(Number(lastDay.open))
    labels.push('开盘')
    points.push(Number(lastDay.high))
    labels.push('最高')
    points.push(Number(lastDay.close))
    labels.push('收盘')
    points.push(Number(lastDay.low))
    labels.push('最低')

    const isUp = Number(lastDay.close) >= Number(lastDay.open)

    chart.setOption({
      title: {
        text: `${lastDay.date} 走势`,
        left: 'center',
        top: 10,
        textStyle: { color: '#e8e8f0', fontSize: 14 }
      },
      tooltip: {
        trigger: 'axis',
        backgroundColor: 'rgba(20,20,30,0.95)',
        textStyle: { color: '#e8e8f0' },
        formatter: function(params) {
          const p = params[0]
          return `${p.name}: ${p.value.toFixed(2)}`
        }
      },
      grid: { left: 60, right: 20, top: 50, bottom: 30 },
      xAxis: {
        type: 'category',
        data: labels,
        axisLabel: { color: '#8b8b9e', fontSize: 12 },
        axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
      },
      yAxis: {
        type: 'value',
        scale: true,
        axisLabel: {
          color: '#8b8b9e',
          formatter: function(val) { return val.toFixed(0) }
        },
        splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
      },
      series: [{
        type: 'line',
        data: points,
        smooth: false,
        symbol: 'circle',
        symbolSize: 8,
        lineStyle: { color: isUp ? '#f5484d' : '#00c978', width: 3 },
        itemStyle: { color: isUp ? '#f5484d' : '#00c978' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: isUp ? 'rgba(245,72,77,0.3)' : 'rgba(0,201,120,0.3)' },
            { offset: 1, color: isUp ? 'rgba(245,72,77,0.01)' : 'rgba(0,201,120,0.01)' }
          ])
        },
        label: {
          show: true,
          position: 'top',
          color: '#e8e8f0',
          fontSize: 11,
          formatter: function(params) { return params.value.toFixed(0) }
        }
      }]
    })
  } catch (e) {
    console.error('渲染图表失败', e)
  }
}

function setupAutoRefresh() {
  if (refreshTimer) clearInterval(refreshTimer)
  if (refreshInterval.value > 0) {
    refreshTimer = setInterval(fetchAll, refreshInterval.value)
  }
}

onMounted(async () => {
  // 热门搜索关键词来自后端公开接口，代码不写死
  try {
    const keywords = await api.get('/admin/fund/hot-search-keywords')
    hotSearchKeywords.value = keywords || []
  } catch (e) { console.error('加载美股基金热门搜索词失败', e) }
  await fetchAll()
  setupAutoRefresh()
  setInterval(async () => {
    await fetchSession()
    setupAutoRefresh()
  }, 60000)
})

onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
  if (chart) chart.dispose()
})
</script>

<style scoped lang="scss">
/* 时段指示器 */
.session-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  margin-bottom: 16px;
  border-left: 3px solid;

  &.pre-market { border-left-color: #fa8c16; }
  &.regular { border-left-color: var(--down-color, #00c978); }
  &.after-hours { border-left-color: #4f8eff; }
  &.closed { border-left-color: #8b8b9e; }
  &.dark { border-left-color: #eb2f96; }
}

.session-info {
  display: flex;
  align-items: center;
  gap: 8px;
}

.session-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;

  &.pre-market { background: #fa8c16; animation: pulse 2s ease-in-out infinite; }
  &.regular { background: var(--down-color, #00c978); animation: pulse 2s ease-in-out infinite; }
  &.after-hours { background: #4f8eff; animation: pulse 2s ease-in-out infinite; }
  &.closed { background: #8b8b9e; }
  &.dark { background: #eb2f96; }
}

@keyframes pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.3; }
}

.session-label {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.session-time {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.refresh-btn {
  background: rgba(var(--ink-rgb), 0.04) !important;
  border: 1px solid rgba(var(--ink-rgb), 0.08) !important;
  color: var(--text-secondary, #8b8b9e) !important;

  &:hover {
    color: var(--accent-blue, #4f8eff) !important;
    border-color: rgba(79,142,255,0.3) !important;
  }
}

/* 卡片通用 */
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-primary, rgba(255,255,255,0.06));
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.live-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--up-color, #f5484d);
  box-shadow: 0 0 6px var(--up-color, #f5484d);
  animation: pulse 2s ease-in-out infinite;
}

.live-text {
  font-size: 12px;
  color: var(--up-color, #f5484d);
  font-weight: 600;
}

.closed-text {
  color: var(--text-secondary, #8b8b9e);
}

.fund-count {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  background: rgba(var(--ink-rgb), 0.04);
  padding: 2px 8px;
  border-radius: 10px;
}

.add-btn {
  background: rgba(79,142,255,0.1) !important;
  border: 1px solid rgba(79,142,255,0.3) !important;
  color: #4f8eff !important;

  &:hover {
    background: rgba(79,142,255,0.2) !important;
  }
}

.empty-hint {
  text-align: center;
  color: var(--text-secondary, #8b8b9e);
  padding: 40px 20px;
  font-size: 13px;
}

.empty-icon {
  font-size: 48px;
  margin-bottom: 12px;
}

.empty-text {
  font-size: 15px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  margin-bottom: 8px;
}

.empty-desc {
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
}

/* 指数卡片网格 */
.indices-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  padding: 20px;
}

/* 指数期货卡片网格 */
.futures-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  padding: 20px;
}

.futures-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.future-card {
  background: linear-gradient(170deg, var(--bg-surface-hover, rgba(26,26,26,0.8)) 0%, rgba(var(--ink-rgb), 0.02) 100%);
  border: 1px solid rgba(var(--ink-rgb), 0.07);
  border-radius: var(--radius-md, 12px);
  padding: 20px;
  position: relative;
  overflow: hidden;
  transition: all 0.25s ease;

  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 15%;
    right: 15%;
    height: 1px;
    background: var(--card-glow-line);
  }

  &:hover {
    background: rgba(var(--ink-rgb), 0.04);
    border-color: rgba(var(--ink-rgb), 0.12);
    transform: translateY(-2px);
    box-shadow: 0 8px 30px rgba(0,0,0,0.35);
  }

  &.rise { border-left: 3px solid var(--up-color, #f5484d); }
  &.fall { border-left: 3px solid var(--down-color, #00c978); }

  .card-bar {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 4px;

    &.bar-rise { background: linear-gradient(90deg, transparent, var(--up-color, #f5484d)); }
    &.bar-fall { background: linear-gradient(90deg, transparent, var(--down-color, #00c978)); }
  }
}

.future-badge {
  font-size: 13px;
  font-weight: 600;
  padding: 4px 10px;
  border-radius: 6px;
  font-family: var(--font-num);

  &.rise { background: color-mix(in srgb, var(--up-color, #f5484d) 14%, transparent); color: var(--up-color, #f5484d); }
  &.fall { background: color-mix(in srgb, var(--down-color, #00c978) 14%, transparent); color: var(--down-color, #00c978); }
  &.text-flat { background: rgba(139,139,158,0.12); color: #8b8b9e; }
}

@media (max-width: 900px) {
  .indices-grid,
  .futures-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 600px) {
  .indices-grid,
  .futures-grid {
    grid-template-columns: 1fr;
  }
}

.index-card {
  background: linear-gradient(170deg, var(--bg-surface-hover, rgba(26,26,26,0.8)) 0%, rgba(var(--ink-rgb), 0.02) 100%);
  border: 1px solid rgba(var(--ink-rgb), 0.07);
  border-radius: var(--radius-md, 12px);
  padding: 20px;
  transition: all 0.25s ease;
  position: relative;
  overflow: hidden;
  cursor: pointer;

  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 15%;
    right: 15%;
    height: 1px;
    background: var(--card-glow-line);
  }

  &:hover {
    background: rgba(var(--ink-rgb), 0.04);
    border-color: rgba(var(--ink-rgb), 0.12);
    transform: translateY(-2px);
    box-shadow: 0 8px 30px rgba(0,0,0,0.35);
  }

  .card-bar {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 4px;

    &.bar-rise { background: linear-gradient(90deg, transparent, var(--up-color, #f5484d)); }
    &.bar-fall { background: linear-gradient(90deg, transparent, var(--down-color, #00c978)); }
  }
}

.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.index-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.index-badge {
  font-size: 13px;
  font-weight: 600;
  padding: 4px 10px;
  border-radius: 6px;
  font-family: var(--font-num);

  &.badge-rise { background: color-mix(in srgb, var(--up-color, #f5484d) 14%, transparent); color: var(--up-color, #f5484d); }
  &.badge-fall { background: color-mix(in srgb, var(--down-color, #00c978) 14%, transparent); color: var(--down-color, #00c978); }
}

.index-price {
  font-size: 30px;
  font-weight: 700;
  font-family: var(--font-num);
  margin-bottom: 12px;
  letter-spacing: -0.02em;
  line-height: 1.1;
  text-shadow: 0 0 24px color-mix(in srgb, currentColor 18%, transparent);
}

.card-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.index-amt-label {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.index-amt {
  font-size: 14px;
  font-weight: 600;
  font-family: var(--font-num);
}

/* 行业板块涨幅卡片 */
.sectors-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  padding: 20px;
}

.sector-desc {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  background: rgba(var(--ink-rgb), 0.04);
  padding: 2px 8px;
  border-radius: 10px;
}

/* 交易时段标签：盘前 / 盘中 / 盘后 / 夜盘 */
.session-tag {
  font-size: 12px;
  font-weight: 600;
  padding: 2px 10px;
  border-radius: 12px;
  white-space: nowrap;
}

.session-tag.session-night {
  color: #f39c12;
  background: rgba(243,156,18,0.12);
  border: 1px solid rgba(243,156,18,0.3);
}

.session-tag.session-pre-market {
  color: #4f8eff;
  background: rgba(79,142,255,0.12);
  border: 1px solid rgba(79,142,255,0.3);
}

.session-tag.session-regular {
  color: #3ddc84;
  background: rgba(61,220,132,0.12);
  border: 1px solid rgba(61,220,132,0.3);
}

.session-tag.session-after-hours {
  color: #722ed1;
  background: rgba(114,46,209,0.15);
  border: 1px solid rgba(114,46,209,0.3);
}

.session-tag.session-closed {
  color: var(--text-secondary, #8b8b9e);
  background: rgba(var(--ink-rgb), 0.04);
  border: 1px solid rgba(var(--ink-rgb), 0.1);
}

.session-tag.session-dark {
  color: #eb2f96;
  background: rgba(235,47,150,0.12);
  border: 1px solid rgba(235,47,150,0.3);
}

.sector-item {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px 16px;
  background: var(--tint-03, rgba(255,255,255,0.02));
  border: 1px solid rgba(var(--ink-rgb), 0.06);
  border-radius: var(--radius-sm, 10px);
  cursor: pointer;
  position: relative;
  overflow: hidden;
  transition: all 0.22s ease;

  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 25%;
    right: 25%;
    height: 1px;
    background: var(--card-glow-line);
    opacity: 0.6;
  }

  &:hover {
    background: rgba(var(--ink-rgb), 0.04);
    border-color: rgba(var(--ink-rgb), 0.12);
    transform: translateY(-2px);
    box-shadow: 0 6px 20px rgba(0,0,0,0.3);
  }
}

.sector-top {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sector-name {
  flex: 1;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.sector-change {
  font-size: 14px;
  font-weight: 700;
  font-family: var(--font-num);
}

/* 题材板块成分股弹窗 */
.sector-detail-dialog {
  .sector-summary {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 4px 0 14px;

    .sector-summary-name {
      font-size: 13px;
      color: var(--text-secondary, #8b8b9e);
    }

    .sector-summary-pct {
      font-size: 18px;
      font-weight: 700;
      font-family: var(--font-num);
    }

    .sector-summary-time {
      margin-left: auto;
      font-size: 12px;
      color: var(--text-secondary, #8b8b9e);
      background: rgba(var(--ink-rgb), 0.04);
      padding: 2px 8px;
      border-radius: 10px;
    }
  }

  .sector-stocks {
    max-height: 46vh;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }

  .sector-stock-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 10px 12px;
    background: rgba(var(--ink-rgb), 0.02);
    border: 1px solid rgba(var(--ink-rgb), 0.06);
    border-radius: 8px;

    &:hover {
      background: rgba(var(--ink-rgb), 0.04);
    }
  }

  .sector-stock-info {
    display: flex;
    align-items: center;
    gap: 10px;
    min-width: 0;
  }

  .sector-stock-name {
    font-size: 14px;
    font-weight: 600;
    color: var(--text-primary, #e8e8f0);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .sector-stock-code {
    font-size: 12px;
    color: var(--text-secondary, #8b8b9e);
    font-family: var(--font-num);
  }

  .sector-stock-right {
    display: flex;
    align-items: center;
    gap: 14px;
    margin-left: 12px;
  }

  .sector-stock-price {
    font-size: 13px;
    font-family: var(--font-num);
    color: var(--text-primary, #e8e8f0);
  }

  .sector-stock-pct {
    font-size: 14px;
    font-weight: 600;
    font-family: var(--font-num);
    min-width: 56px;
    text-align: right;
  }
}

/* 个股涨幅榜单 */
.stock-tabs {
  display: flex;
  gap: 4px;
  background: rgba(var(--ink-rgb), 0.04);
  border-radius: 8px;
  padding: 3px;
}

.stock-tab {
  font-size: 13px;
  padding: 4px 12px;
  border-radius: 6px;
  cursor: pointer;
  color: var(--text-secondary, #8b8b9e);
  transition: all 0.2s ease;

  &.active {
    background: rgba(79,142,255,0.15);
    color: #4f8eff;
    font-weight: 600;
  }
}

.stock-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  transition: background 0.2s ease;

  &:hover {
    background: rgba(var(--ink-rgb), 0.02);
  }

  & + .stock-item {
    border-top: 1px solid rgba(var(--ink-rgb), 0.04);
  }
}

.stock-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.stock-name-box {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.stock-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.stock-code {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  font-family: var(--font-num);
}

.stock-right {
  display: flex;
  align-items: center;
  gap: 16px;
}

.stock-price-box {
  display: flex;
  align-items: center;
  gap: 6px;
}

.stock-price {
  font-size: 14px;
  font-weight: 600;
  font-family: var(--font-num);
  color: var(--text-primary, #e8e8f0);
}

.stock-change {
  font-size: 14px;
  font-weight: 700;
  font-family: var(--font-num);
  min-width: 76px;
  text-align: right;
}

/* 美股涨跌色（涨红跌绿） */
.rise { color: var(--up-color); }
.fall { color: var(--down-color); }
.text-flat { color: var(--text-secondary, #8b8b9e); }

/* 夜盘时段标签色 */
.night-label { color: #f39c12; }
.pre-market-label { color: #4f8eff; }
.after-hours-label { color: #722ed1; }
.auction-label { color: #faad14; }
.dark-label { color: #eb2f96; }

/* 基金列表 */
.fund-list {
  padding: 8px 0;
}

.fund-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  transition: background 0.15s;

  &:hover {
    background: rgba(var(--ink-rgb), 0.03);
  }
}

.fund-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  flex: 1;
  cursor: pointer;
}

.fund-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fund-code {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.fund-right {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
  margin-left: 16px;
}

.fund-return {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.return-value {
  font-size: 15px;
  font-weight: 700;
  font-family: var(--font-num);
}

.return-label {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
}

.return-label.pre-market-label {
  color: #a855f7;
}

.return-label.after-hours-label {
  color: #ec4899;
}

.return-label.auction-label {
  color: #f59e0b;
}

.return-label.dark-label {
  color: #ec4899;
}

.source-tag {
  font-size: 10px;
  color: #a855f7;
  background: rgba(168, 85, 247, 0.1);
  padding: 1px 4px;
  border-radius: 2px;
}

.remove-btn {
  color: var(--text-secondary, #8b8b9e) !important;
  opacity: 0;
  transition: opacity 0.2s;

  .fund-item:hover & {
    opacity: 1;
  }

  &:hover {
    color: var(--up-color, #f5484d) !important;
  }
}

/* 搜索弹窗 */
.search-dialog {
  color: var(--text-primary);

  :deep(.el-dialog) {
    background: var(--bg-elevated);
    border: 1px solid var(--border-secondary);
  }

  :deep(.el-dialog__header) {
    border-bottom: 1px solid var(--border-primary);
    padding: 16px 20px;
    margin: 0;
  }

  :deep(.el-dialog__title) {
    color: var(--text-primary);
    font-size: 16px;
    font-weight: 600;
  }

  :deep(.el-dialog__body) {
    padding: 0;
  }
}

.search-box {
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-primary);

  :deep(.el-input__wrapper) {
    background: var(--tint-05);
    border: 1px solid var(--border-secondary);
    box-shadow: none !important;

    &:hover, &.is-focus {
      border-color: rgba(var(--accent-blue-rgb, 79,142,255), 0.3);
    }
  }

  :deep(.el-input__inner) {
    color: var(--text-primary);
  }
}

.search-results {
  max-height: 400px;
  overflow-y: auto;
}

.search-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  cursor: pointer;
  transition: background 0.15s;
  color: var(--text-primary);

  &:hover {
    background: var(--tint-04);
  }

  &.is-added {
    opacity: 0.6;
  }
}

.search-item-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.search-item-name {
  font-size: 14px;
  color: var(--text-primary);
}

.search-item-code {
  font-size: 12px;
  color: var(--text-secondary);
}

.added-tag {
  font-size: 12px;
  color: var(--down-color, #00c978);
}

.search-empty {
  text-align: center;
  padding: 40px 20px;
  color: var(--text-secondary);
}

.search-hint {
  padding: 20px;
}

.hint-title {
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 12px;
}

.hint-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.hint-tag {
  padding: 6px 12px;
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.1);
  border: 1px solid rgba(var(--accent-blue-rgb, 79,142,255), 0.2);
  border-radius: 6px;
  font-size: 13px;
  color: var(--accent-blue, #4f8eff);
  cursor: pointer;
  transition: all 0.2s;

  &:hover {
    background: rgba(var(--accent-blue-rgb, 79,142,255), 0.2);
    border-color: rgba(var(--accent-blue-rgb, 79,142,255), 0.4);
  }
}

/* 详情弹窗 */
.index-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-header {
  display: flex;
  align-items: baseline;
  gap: 16px;
}

.detail-price {
  font-size: 32px;
  font-weight: 700;
  font-family: var(--font-num);
}

.detail-change {
  display: flex;
  gap: 12px;
  font-size: 16px;
  font-weight: 600;
  font-family: var(--font-num);
}

.detail-chart {
  height: 300px;
}

.text-rise { color: var(--up-color); }
.text-fall { color: var(--down-color); }

/* 响应式 */
@media (max-width: 768px) {
  .indices-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .sectors-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 360px) {
  .indices-grid {
    grid-template-columns: 1fr;
  }
  .sectors-grid {
    grid-template-columns: 1fr;
  }
}
</style>