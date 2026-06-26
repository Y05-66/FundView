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
          <span class="live-dot" v-if="session !== 'CLOSED'"></span>
          <span class="live-text" v-if="session !== 'CLOSED'">实时行情</span>
          <span class="live-text closed-text" v-else>已休市</span>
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
              <span class="return-label" :class="getSessionLabelClass(fund.sessionType)">
                {{ getSessionLabel(fund.sessionType) }}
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
          <span class="hint-tag" @click="searchKeyword = '纳斯达克'; handleSearch()">纳斯达克</span>
          <span class="hint-tag" @click="searchKeyword = '标普500'; handleSearch()">标普500</span>
          <span class="hint-tag" @click="searchKeyword = '道琼斯'; handleSearch()">道琼斯</span>
          <span class="hint-tag" @click="searchKeyword = 'QDII'; handleSearch()">QDII</span>
        </div>
      </div>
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
import { Refresh, Plus, Delete, Search } from '@element-plus/icons-vue'
import { getUSSession, getUSIndices, getUSIndexTrend, searchFunds, getMyUSFunds, addMyUSFund, removeMyUSFund } from '@/api/fund'
import { getFundPreMarketEstimate } from '@/api/fund'
import echarts from '@/utils/echarts'

/** localStorage key (未登录时的备用方案) */
const STORAGE_KEY = 'us_market_funds'

/** 当前美股交易时段枚举值 */
const session = ref('CLOSED')
/** 时段中文标签 */
const sessionLabel = ref('休市')
/** 美股指数列表 */
const indices = ref([])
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
  const map = { PRE_MARKET: 'pre-market', REGULAR: 'regular', AFTER_HOURS: 'after-hours', CLOSED: 'closed' }
  return map[session.value] || 'closed'
})

/** 估算标签（随时段变化） */
const estimateLabel = computed(() => {
  const map = { PRE_MARKET: '盘前估值', REGULAR: '盘中估值', AFTER_HOURS: '盘后估值', CLOSED: '估算' }
  return map[session.value] || '估算'
})

/** 时段描述文字 */
const sessionTimeDesc = computed(() => {
  const map = {
    PRE_MARKET: '盘前 4:00-9:30 ET',
    REGULAR: '盘中 9:30-16:00 ET',
    AFTER_HOURS: '盘后 16:00-20:00 ET',
    CLOSED: '休市 20:00-4:00 ET'
  }
  return map[session.value] || ''
})

/** 根据时段决定刷新间隔（毫秒） */
const refreshInterval = computed(() => {
  if (session.value === 'REGULAR') return 10000
  if (session.value === 'PRE_MARKET' || session.value === 'AFTER_HOURS') return 60000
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
    PRE_MARKET: '盘前估值',
    REGULAR: '盘中估值',
    AFTER_HOURS: '盘后估值',
    AUCTION: '集合竞价',
    TRADING: '盘中估值',
    CLOSED: '估算'
  }
  return map[sessionType] || estimateLabel.value
}

function getSessionLabelClass(sessionType) {
  if (sessionType === 'PRE_MARKET') return 'pre-market-label'
  if (sessionType === 'AFTER_HOURS') return 'after-hours-label'
  if (sessionType === 'AUCTION') return 'auction-label'
  return ''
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
  if (isAdded(item.fundCode)) return
  await saveUserFund(item.fundCode, item.fundName)
  // 立即加载这只基金的数据
  fetchFundEstimate(item.fundCode, item.fundName)
}

/** 删除基金 */
async function removeFund(fundCode) {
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

/** 加载用户自选基金的估值数据 */
async function fetchUserFunds() {
  const list = await loadUserFunds()
  if (list.length === 0) {
    funds.value = []
    return
  }

  // 逐只获取盘前估值
  const promises = list.map(item => {
    const existing = funds.value.find(f => f.fundCode === item.code)
    return fetchFundEstimate(item.code, existing?.fundName || item.name)
  })
  await Promise.allSettled(promises)
}

async function fetchAll() {
  refreshing.value = true
  try {
    await Promise.all([fetchSession(), fetchIndices(), fetchUserFunds()])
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
          lineStyle: { color: isUp ? '#f5222d' : '#52c41a', width: 1.5 },
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: isUp ? 'rgba(245,34,45,0.25)' : 'rgba(82,196,26,0.25)' },
              { offset: 1, color: isUp ? 'rgba(245,34,45,0.01)' : 'rgba(82,196,26,0.01)' }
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
        lineStyle: { color: isUp ? '#f5222d' : '#52c41a', width: 3 },
        itemStyle: { color: isUp ? '#f5222d' : '#52c41a' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: isUp ? 'rgba(245,34,45,0.3)' : 'rgba(82,196,26,0.3)' },
            { offset: 1, color: isUp ? 'rgba(245,34,45,0.01)' : 'rgba(82,196,26,0.01)' }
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
  &.regular { border-left-color: #52c41a; }
  &.after-hours { border-left-color: #4f8eff; }
  &.closed { border-left-color: #8b8b9e; }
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
  &.regular { background: #52c41a; animation: pulse 2s ease-in-out infinite; }
  &.after-hours { background: #4f8eff; animation: pulse 2s ease-in-out infinite; }
  &.closed { background: #8b8b9e; }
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
  background: rgba(255,255,255,0.04) !important;
  border: 1px solid rgba(255,255,255,0.08) !important;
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
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #f5222d;
  animation: pulse 2s ease-in-out infinite;
}

.live-text {
  font-size: 12px;
  color: #f5222d;
  font-weight: 600;
}

.closed-text {
  color: var(--text-secondary, #8b8b9e);
}

.fund-count {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  background: rgba(255,255,255,0.04);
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

.index-card {
  background: rgba(255,255,255,0.02);
  border: 1px solid rgba(255,255,255,0.06);
  border-radius: 12px;
  padding: 20px;
  transition: all 0.2s ease;
  position: relative;
  overflow: hidden;
  cursor: pointer;

  &:hover {
    background: rgba(255,255,255,0.04);
    border-color: rgba(255,255,255,0.1);
    transform: translateY(-2px);
  }

  .card-bar {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 4px;

    &.bar-rise { background: linear-gradient(90deg, transparent, #f5222d); }
    &.bar-fall { background: linear-gradient(90deg, transparent, #52c41a); }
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
  font-family: 'SF Mono', 'Fira Code', monospace;

  &.badge-rise { background: rgba(245,34,45,0.12); color: #f5222d; }
  &.badge-fall { background: rgba(82,196,26,0.12); color: #52c41a; }
}

.index-price {
  font-size: 28px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  margin-bottom: 12px;
  letter-spacing: -0.02em;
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
  font-family: 'SF Mono', 'Fira Code', monospace;
}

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
    background: rgba(255,255,255,0.03);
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
  font-family: 'SF Mono', 'Fira Code', monospace;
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
    color: #f5222d !important;
  }
}

/* 搜索弹窗 */
.search-dialog {
  :deep(.el-dialog) {
    background: #1a1a2e;
    border: 1px solid rgba(255,255,255,0.08);
  }

  :deep(.el-dialog__header) {
    border-bottom: 1px solid rgba(255,255,255,0.06);
    padding: 16px 20px;
    margin: 0;
  }

  :deep(.el-dialog__title) {
    color: #e8e8f0;
    font-size: 16px;
    font-weight: 600;
  }

  :deep(.el-dialog__body) {
    padding: 0;
  }
}

.search-box {
  padding: 16px 20px;
  border-bottom: 1px solid rgba(255,255,255,0.06);

  :deep(.el-input__wrapper) {
    background: rgba(255,255,255,0.04);
    border: 1px solid rgba(255,255,255,0.08);
    box-shadow: none !important;

    &:hover, &.is-focus {
      border-color: rgba(79,142,255,0.3);
    }
  }

  :deep(.el-input__inner) {
    color: #e8e8f0;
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

  &:hover {
    background: rgba(255,255,255,0.03);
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
  color: #e8e8f0;
}

.search-item-code {
  font-size: 12px;
  color: #8b8b9e;
}

.added-tag {
  font-size: 12px;
  color: #52c41a;
}

.search-empty {
  text-align: center;
  padding: 40px 20px;
  color: #8b8b9e;
}

.search-hint {
  padding: 20px;
}

.hint-title {
  font-size: 13px;
  color: #8b8b9e;
  margin-bottom: 12px;
}

.hint-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.hint-tag {
  padding: 6px 12px;
  background: rgba(79,142,255,0.1);
  border: 1px solid rgba(79,142,255,0.2);
  border-radius: 6px;
  font-size: 13px;
  color: #4f8eff;
  cursor: pointer;
  transition: all 0.2s;

  &:hover {
    background: rgba(79,142,255,0.2);
    border-color: rgba(79,142,255,0.4);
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
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.detail-change {
  display: flex;
  gap: 12px;
  font-size: 16px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.detail-chart {
  height: 300px;
}

.text-rise { color: #f5222d; }
.text-fall { color: #52c41a; }

/* 响应式 */
@media (max-width: 768px) {
  .indices-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 360px) {
  .indices-grid {
    grid-template-columns: 1fr;
  }
}
</style>
