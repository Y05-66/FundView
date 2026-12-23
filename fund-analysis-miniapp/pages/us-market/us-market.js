/**
 * 美股行情页面
 *
 * 展示美股三大指数实时行情和用户自选美股基金。
 * 支持盘前/盘中/盘后三个交易时段的自动识别和数据刷新。
 *
 * 主要功能：
 * - 美股交易时段指示（盘前/盘中/盘后/休市）
 * - 美股三大指数实时行情（道琼斯/纳斯达克/标普500）
 * - 用户自选美股基金列表（支持搜索添加/删除）
 * - 盘前/盘中/盘后估值显示
 * - 根据时段自动调整刷新频率
 */
const { getUSSession, getUSIndices, getFundPreMarketEstimate, searchFunds, getMyUSFunds, addMyUSFund, removeMyUSFund } = require('../../utils/api')
const { formatMoney, formatChange, formatAmt, formatReturn, getReturnClass } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

const STORAGE_KEY = 'us_market_funds'

Page({
  behaviors: [themeBehavior],

  data: {
    session: 'CLOSED',
    sessionLabel: '休市',
    sessionTimeDesc: '休市 20:00-4:00 ET',
    sessionClass: 'closed',
    estimateLabel: '估算',
    indices: [],
    funds: [],
    loading: false,
    selectedCode: '',
    klineData: [],
    ecKline: { onInit: function () {} },
    // 搜索相关
    showSearch: false,
    searchKeyword: '',
    searchResults: [],
    searching: false
  },

  onLoad() {
    this.fetchAll()
  },

  onPullDownRefresh() {
    this.fetchAll().finally(() => {
      wx.stopPullDownRefresh()
    })
  },

  onShow() {
    this.startAutoRefresh()
  },

  onHide() {
    this.stopAutoRefresh()
  },

  onUnload() {
    this.stopAutoRefresh()
    if (this.klineChart) { this.klineChart.dispose(); this.klineChart = null }
  },

  // ==================== 自选基金管理 ====================

  /** 从后端加载自选基金（登录用户跨设备同步） */
  loadUserFunds() {
    return getMyUSFunds().then(res => {
      if (res && Array.isArray(res) && res.length > 0) {
        return res.map(item => ({ code: item.fundCode, name: item.fundName }))
      }
      // 后端无数据，使用本地存储
      return this.loadUserFundsLocal()
    }).catch(() => {
      // 未登录，使用本地存储
      return this.loadUserFundsLocal()
    })
  },

  /** 从本地存储加载自选基金 */
  loadUserFundsLocal() {
    try {
      const saved = wx.getStorageSync(STORAGE_KEY)
      if (saved && Array.isArray(saved)) {
        return saved.map(item => {
          if (typeof item === 'string') return { code: item, name: item }
          return item
        })
      }
    } catch (e) {}
    return []
  },

  /** 保存自选基金（后端 + 本地双写） */
  saveUserFund(code, name) {
    addMyUSFund(code, name).catch(() => {})
    // 同时存本地
    const list = this.loadUserFundsLocal()
    if (!list.some(item => item.code === code)) {
      list.push({ code, name })
      wx.setStorageSync(STORAGE_KEY, list)
    }
  },

  /** 删除自选基金 */
  removeUserFund(code) {
    removeMyUSFund(code).catch(() => {})
    const list = this.loadUserFundsLocal().filter(item => item.code !== code)
    wx.setStorageSync(STORAGE_KEY, list)
  },

  /** 判断基金是否已添加（同步，使用本地存储） */
  isAdded(fundCode) {
    return this.loadUserFundsLocal().some(item => item.code === fundCode) ||
           this.data.funds.some(f => f.fundCode === fundCode)
  },

  /** 显示搜索弹窗 */
  showSearchDialog() {
    this.setData({ showSearch: true, searchKeyword: '', searchResults: [] })
  },

  /** 隐藏搜索弹窗 */
  hideSearchDialog() {
    this.setData({ showSearch: false, searchKeyword: '', searchResults: [] })
  },

  /** 搜索输入 */
  onSearchInput(e) {
    const keyword = e.detail.value
    this.setData({ searchKeyword: keyword })
    if (this.searchTimer) clearTimeout(this.searchTimer)
    if (!keyword || keyword.length < 1) {
      this.setData({ searchResults: [] })
      return
    }
    this.setData({ searching: true })
    this.searchTimer = setTimeout(() => {
      searchFunds(keyword, { size: 20 }).then(res => {
        this.setData({
          searchResults: res?.records || [],
          searching: false
        })
      }).catch(() => {
        this.setData({ searchResults: [], searching: false })
      })
    }, 300)
  },

  /** 添加基金 */
  addFund(e) {
    // 游客模式：美股自选属于个人化功能，需登录后使用
    if (!wx.getStorageSync('token')) {
      wx.showToast({ title: '请先登录后使用自选', icon: 'none' })
      wx.navigateTo({ url: '/pages/login/login' })
      return
    }
    const { code, name } = e.currentTarget.dataset
    if (this.isAdded(code)) return
    this.saveUserFund(code, name)
    this.fetchFundEstimate(code, name)
    wx.showToast({ title: '已添加', icon: 'success' })
  },

  /** 删除基金 */
  removeFund(e) {
    // 游客模式：需登录后使用
    if (!wx.getStorageSync('token')) {
      wx.showToast({ title: '请先登录后使用自选', icon: 'none' })
      wx.navigateTo({ url: '/pages/login/login' })
      return
    }
    const code = e.currentTarget.dataset.code
    wx.showModal({
      title: '确认删除',
      content: '确定要从自选中删除这只基金吗？',
      success: (res) => {
        if (res.confirm) {
          this.removeUserFund(code)
          this.setData({
            funds: this.data.funds.filter(f => f.fundCode !== code)
          })
          wx.showToast({ title: '已删除', icon: 'success' })
        }
      }
    })
  },

  // ==================== 数据获取 ====================

  /** 启动自动刷新（根据时段调整间隔） */
  startAutoRefresh() {
    this.stopAutoRefresh()
    const interval = this.getRefreshInterval()
    if (interval > 0) {
      this.refreshTimer = setInterval(() => this.fetchAll(), interval)
    }
    // 每分钟重新检查时段
    this.sessionTimer = setInterval(() => {
      this.fetchSession().then(() => {
        this.startAutoRefresh()
      })
    }, 60000)
  },

  /** 停止自动刷新 */
  stopAutoRefresh() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
    if (this.sessionTimer) { clearInterval(this.sessionTimer); this.sessionTimer = null }
  },

  /** 根据时段返回刷新间隔（毫秒） */
  getRefreshInterval() {
    const s = this.data.session
    if (s === 'REGULAR') return 10000
    if (s === 'PRE_MARKET' || s === 'AFTER_HOURS') return 60000
    return 0
  },

  /** 获取时段对应的CSS类名 */
  getSessionClass(session) {
    const map = { PRE_MARKET: 'pre-market', REGULAR: 'regular', AFTER_HOURS: 'after-hours', CLOSED: 'closed' }
    return map[session] || 'closed'
  },

  /** 获取时段描述 */
  getSessionTimeDesc(session) {
    const map = {
      PRE_MARKET: '盘前 4:00-9:30 ET',
      REGULAR: '盘中 9:30-16:00 ET',
      AFTER_HOURS: '盘后 16:00-20:00 ET',
      CLOSED: '休市 20:00-4:00 ET'
    }
    return map[session] || ''
  },

  fetchAll() {
    this.setData({ loading: true })
    return Promise.all([
      this.fetchSession(),
      this.fetchIndices(),
      this.fetchUserFunds()
    ]).finally(() => {
      this.setData({ loading: false })
    })
  },

  fetchSession() {
    return getUSSession().then(res => {
      if (res) {
        this.setData({
          session: res.session || 'CLOSED',
          sessionLabel: res.sessionLabel || '休市',
          sessionClass: this.getSessionClass(res.session),
          sessionTimeDesc: this.getSessionTimeDesc(res.session),
          estimateLabel: this.getEstimateLabel(res.session)
        })
      }
    }).catch(() => {})
  },

  /** 获取估算标签（随时段变化） */
  getEstimateLabel(session) {
    const map = { PRE_MARKET: '盘前估值', REGULAR: '盘中估值', AFTER_HOURS: '盘后估值', CLOSED: '估算' }
    return map[session] || '估算'
  },

  fetchIndices() {
    return getUSIndices().then(res => {
      const list = (res || []).map(item => ({
        name: item.name,
        secid: item.secid,
        code: item.code,
        price: formatMoney(item.price),
        changePct: parseFloat(item.changePct || 0),
        changeAmt: parseFloat(item.changeAmt || 0),
        isUp: parseFloat(item.changePct || 0) >= 0
      }))
      this.setData({ indices: list })
      if (list.length > 0 && !this.data.selectedCode) {
        this.onSelectIndex(list[0])
      }
    }).catch(() => {})
  },

  /** 加载自选基金的估值数据 */
  fetchUserFunds() {
    return this.loadUserFunds().then(list => {
      if (list.length === 0) {
        this.setData({ funds: [] })
        return
      }
      const promises = list.map(item => this.fetchFundEstimate(item.code, item.name))
      return Promise.allSettled(promises)
    })
  },

  /** 获取单只基金的盘前估值 */
  fetchFundEstimate(fundCode, fundName) {
    return getFundPreMarketEstimate(fundCode).then(res => {
      if (res) {
        const sessionType = res.sessionType || ''
        const existing = this.data.funds.find(f => f.fundCode === fundCode)
        const fundData = {
          fundCode,
          fundName: fundName || fundCode,
          estimateReturn: res.estimateReturn,
          estimateText: this.formatEstimate(res.estimateReturn),
          returnClass: this.getEstimateClass(res.estimateReturn),
          sessionType,
          sessionLabel: this.getSessionLabel(sessionType),
          sessionLabelClass: this.getSessionLabelClass(sessionType),
          isPreMarket: sessionType === 'PRE_MARKET' || sessionType === 'AFTER_HOURS' || sessionType === 'AUCTION'
        }
        if (existing) {
          const funds = this.data.funds.map(f => f.fundCode === fundCode ? { ...f, ...fundData } : f)
          this.setData({ funds })
        } else {
          this.setData({ funds: [...this.data.funds, fundData] })
        }
      }
    }).catch(() => {
      // 失败时也添加到列表
      if (!this.data.funds.find(f => f.fundCode === fundCode)) {
        this.setData({
          funds: [...this.data.funds, {
            fundCode,
            fundName: fundName || fundCode,
            estimateReturn: null,
            estimateText: '-',
            returnClass: '',
            sessionType: 'CLOSED',
            sessionLabel: '估算',
            sessionLabelClass: '',
            isPreMarket: false
          }]
        })
      }
    })
  },

  /** 获取会话标签中文 */
  getSessionLabel(sessionType) {
    const map = {
      PRE_MARKET: '盘前估值',
      REGULAR: '盘中估值',
      AFTER_HOURS: '盘后估值',
      AUCTION: '集合竞价',
      TRADING: '盘中估值',
      CLOSED: '估算'
    }
    return map[sessionType] || this.data.estimateLabel
  },

  /** 获取会话标签CSS类 */
  getSessionLabelClass(sessionType) {
    if (sessionType === 'PRE_MARKET') return 'pre-market-label'
    if (sessionType === 'AFTER_HOURS') return 'after-hours-label'
    if (sessionType === 'AUCTION') return 'auction-label'
    return ''
  },

  /** 格式化估算涨幅 */
  formatEstimate(val) {
    if (val === '-' || val === undefined || val === null) return '-'
    const num = parseFloat(val)
    if (isNaN(num)) return '-'
    return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
  },

  /** 获取估算涨幅的颜色类 */
  getEstimateClass(val) {
    if (val === '-' || val === undefined || val === null) return ''
    const num = parseFloat(val)
    if (isNaN(num)) return ''
    return num >= 0 ? 'text-rise' : 'text-fall'
  },

  // ==================== 跳转 ====================

  goFundDetail(e) {
    const code = e.currentTarget.dataset.code
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
  }
})