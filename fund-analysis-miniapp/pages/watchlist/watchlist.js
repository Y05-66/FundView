const { getWatchlist, getWatchlistEstimates, getFundEstimate, removeFromWatchlist, getSuggestions, getFundList } = require('../../utils/api')
const { getFundTypeName } = require('../../utils/format')
const { createRefreshTimer } = require('../../utils/market')
const { isLoggedIn } = require('../../utils/auth')
const { getHistory, addToHistory, clearHistory } = require('../../utils/searchHistory')
const themeBehavior = require('../../utils/theme-behavior')

// 热门基金缓存（5分钟有效期）
let hotFundsCache = null
let hotFundsCacheTime = 0
const HOT_FUNDS_CACHE_TTL = 5 * 60 * 1000

/**
 * 自选基金页面
 *
 * <p>功能：</p>
 * <ul>
 *   <li>显示用户的自选基金列表</li>
 *   <li>搜索并添加新的自选基金</li>
 *   <li>删除自选基金</li>
 *   <li>实时刷新估值数据</li>
 * </ul>
 */
Page({
  behaviors: [themeBehavior],
  data: {
    fundList: [],           // 自选基金列表
    loading: false,         // 加载状态
    isLoggedIn: false,      // 登录状态
    refreshing: false,      // 下拉刷新状态

    // ========== 搜索相关 ==========
    searchKeyword: '',      // 搜索关键词
    showSuggestions: false, // 是否显示搜索建议下拉框
    suggestions: [],        // 搜索建议列表（输入时实时更新，或显示热门基金）
    searchHistory: [],      // 搜索历史列表

    // ========== 资产汇总 ==========
    totalCurrentValue: '0.00',  // 账户总资产
    totalDailyReturn: '-',      // 当日收益金额
    totalDailyReturnRate: '',   // 当日收益率
    totalReturnClass: '',       // 收益颜色样式（text-rise/text-fall）
    dailyReturnDate: '',        // 收益日期（非交易日显示上一交易日）

    // ========== 排序 ==========
    // 排序状态：''=默认顺序, 'desc'=涨幅降序, 'asc'=涨幅升序
    sortOrder: '',
    // 排序图标：↕=默认, ↓=降序, ↑=升序
    sortIcon: '↕',
    // 排序后的基金列表（用于渲染，避免直接修改 fundList）
    sortedFundList: []
  },

  onShow() {
    // 检查登录状态
    if (!isLoggedIn()) {
      this.setData({ isLoggedIn: false, fundList: [], loading: false })
      return
    }
    this.setData({ isLoggedIn: true })
    this.fetchWatchlist()
    this.loadSearchHistory()
    this.preloadHotFunds()
    this.refreshTimer = createRefreshTimer(() => {
      this.refreshEstimates()
    }, 5000)
  },

  onHide() {
    if (this.refreshTimer) {
      clearInterval(this.refreshTimer)
      this.refreshTimer = null
    }
  },

  onUnload() {
    if (this.refreshTimer) {
      clearInterval(this.refreshTimer)
      this.refreshTimer = null
    }
  },

  /**
   * 下拉刷新
   */
  onPullDownRefresh() {
    this.setData({ refreshing: true })
    this.fetchWatchlist()
    setTimeout(() => {
      this.setData({ refreshing: false })
      wx.stopPullDownRefresh()
    }, 1500)
  },

  /**
   * 手动刷新估值
   */
  manualRefresh() {
    this.setData({ refreshing: true })
    this.refreshEstimates()
    setTimeout(() => {
      this.setData({ refreshing: false })
      wx.showToast({ title: '已刷新', icon: 'success' })
    }, 1000)
  },

  fetchWatchlist() {
    this.setData({ loading: true })
    getWatchlist().then(res => {
      const list = (res || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))
      this.setData({ fundList: list, loading: false })
      this.updateSortedFundList()
      this.refreshEstimates()
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  /**
   * 切换排序方式：默认 → 降序 → 升序 → 默认
   *
   * <p>点击"涨幅"列头的排序按钮触发，三态循环切换。</p>
   * <p>切换后自动调用 updateSortedFundList 重新排序。</p>
   */
  toggleSort() {
    let order = this.data.sortOrder
    if (order === '') order = 'desc'
    else if (order === 'desc') order = 'asc'
    else order = ''

    const icon = order === 'desc' ? '↓' : order === 'asc' ? '↑' : '↕'
    this.setData({ sortOrder: order, sortIcon: icon })
    this.updateSortedFundList()
  },

  /**
   * 根据当前排序方式更新 sortedFundList
   *
   * <p>小程序没有 Vue 的 computed，需要手动计算排序后的列表。</p>
   * <p>排序基于 dailyReturn（日涨幅），默认保持原始顺序。</p>
   */
  updateSortedFundList() {
    const list = [...this.data.fundList]
    const order = this.data.sortOrder
    if (order) {
      list.sort((a, b) => {
        const valA = Number(a.dailyReturn) || 0
        const valB = Number(b.dailyReturn) || 0
        return order === 'desc' ? valB - valA : valA - valB
      })
    }
    this.setData({ sortedFundList: list })
  },

  refreshEstimates() {
    getWatchlistEstimates().then(estimates => {
      if (!estimates) return
      const list = this.data.fundList.map(item => {
        const est = estimates[item.fundCode]
        if (est) {
          return {
            ...item,
            dailyReturn: est.dailyReturn || item.dailyReturn,
            isEstimate: est.isEstimate === 'true',
            currentValue: est.currentValue,
            profitLoss: est.profitLoss,
            profitRate: est.profitRate,
            dataDate: est.dataDate,
            unitNav: est.currentNav
          }
        }
        return item
      })
      this.setData({ fundList: list })
      this.updateSortedFundList()
      this.calculateTotalAssets(estimates)
    }).catch(() => {
      // Fallback: fetch individually
      this.data.fundList.forEach(fund => {
        getFundEstimate(fund.fundCode).then(est => {
          if (est && est.dailyReturn) {
            const key = 'fundList[' + this.data.fundList.findIndex(f => f.fundCode === fund.fundCode) + ']'
            this.setData({
              [key]: { ...fund, dailyReturn: est.dailyReturn, isEstimate: true }
            })
          }
        }).catch(() => {})
      })
    })
  },

  /**
   * 计算账户资产汇总
   */
  calculateTotalAssets(estimates) {
    let totalValue = 0
    let totalReturn = 0
    let hasData = false
    let dataDate = ''

    for (const code of Object.keys(estimates)) {
      const est = estimates[code]
      if (est && est.currentValue) {
        totalValue += Number(est.currentValue)
        if (est.dailyReturn) {
          totalReturn += Number(est.currentValue) * Number(est.dailyReturn) / 100
          hasData = true
        }
        if (est.dataDate && !dataDate) {
          dataDate = est.dataDate
        }
      }
    }

    const totalCurrentValue = totalValue.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
    let totalDailyReturn = '-'
    let totalDailyReturnRate = ''
    let totalReturnClass = ''

    if (hasData && totalValue > 0) {
      totalDailyReturn = (totalReturn >= 0 ? '+' : '') + totalReturn.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
      const rate = (totalReturn / totalValue * 100).toFixed(2)
      totalDailyReturnRate = '(' + (rate >= 0 ? '+' : '') + rate + '%)'
      totalReturnClass = totalReturn >= 0 ? 'text-rise' : 'text-fall'
    }

    // 格式化日期
    let dailyReturnDate = ''
    if (dataDate) {
      const today = new Date().toISOString().split('T')[0]
      if (dataDate !== today) {
        const d = new Date(dataDate)
        dailyReturnDate = `${d.getMonth() + 1}月${d.getDate()}日收益`
      }
    }

    this.setData({
      totalCurrentValue,
      totalDailyReturn,
      totalDailyReturnRate,
      totalReturnClass,
      dailyReturnDate
    })
  },

  handleRemove(e) {
    const code = e.currentTarget.dataset.code
    wx.showModal({
      title: '确认删除',
      content: '确定要从自选中移除该基金吗？',
      success: (res) => {
        if (res.confirm) {
          removeFromWatchlist(code).then(() => {
            wx.showToast({ title: '已移除', icon: 'success' })
            this.fetchWatchlist()
          })
        }
      }
    })
  },

  goDetail(e) {
    const code = e.currentTarget.dataset.code
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
  },

  goFundList() {
    wx.switchTab({ url: '/pages/index/index' })
  },

  goLogin() {
    wx.navigateTo({ url: '/pages/login/login' })
  },

  // ========== 搜索添加功能 ==========
  // 搜索框支持实时搜索建议和热门基金推荐
  // 参考支付宝基金搜索的交互方式

  /**
   * 预加载热门基金（页面加载时调用）
   */
  preloadHotFunds() {
    if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
      return
    }
    getSuggestions(8).then(res => {
      hotFundsCache = (res || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))
      hotFundsCacheTime = Date.now()
    }).catch(() => {
      // 静默失败
    })
  },

  /**
   * 搜索框获得焦点：立即显示缓存的热门基金
   */
  onSearchFocus() {
    if (this.data.suggestions.length > 0) {
      this.setData({ showSuggestions: true })
    } else if (!this.data.searchKeyword || !this.data.searchKeyword.trim()) {
      // 立即显示搜索历史
      let showSuggestions = this.data.searchHistory.length > 0
      // 立即显示缓存的热门基金
      if (hotFundsCache && hotFundsCache.length > 0) {
        this.setData({ suggestions: hotFundsCache, showSuggestions: true })
        showSuggestions = true
      } else {
        this.setData({ showSuggestions })
      }
      // 后台刷新热门基金（如果缓存过期）
      this.fetchPopularSuggestions()
    }
  },

  /**
   * 搜索框失去焦点事件：延迟隐藏（确保点击事件先触发）
   */
  onSearchBlur() {
    setTimeout(() => {
      this.setData({ showSuggestions: false })
    }, 200)
  },

  /**
   * 请求热门搜索建议（搜索框为空时展示）
   */
  fetchPopularSuggestions() {
    // 如果缓存有效，直接使用缓存
    if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
      this.setData({
        suggestions: hotFundsCache,
        showSuggestions: hotFundsCache.length > 0
      })
      return
    }
    getSuggestions(8).then(res => {
      const suggestions = (res || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))
      // 更新缓存
      hotFundsCache = suggestions
      hotFundsCacheTime = Date.now()
      this.setData({
        suggestions: suggestions,
        showSuggestions: suggestions.length > 0
      })
    }).catch(() => {
      this.setData({ suggestions: [], showSuggestions: false })
    })
  },

  /**
   * 搜索输入事件（带 300ms 防抖）
   *
   * <p>逻辑：</p>
   * <ul>
   *   <li>输入为空 → 清空建议，显示热门基金</li>
   *   <li>有输入内容 → 300ms 后请求搜索建议</li>
   * </ul>
   *
   * <p>防抖机制：避免用户每输入一个字符都发请求，减少 API 调用次数。</p>
   */
  onSearchInput(e) {
    const keyword = e.detail.value
    this.setData({ searchKeyword: keyword })

    // 输入为空时，清空搜索结果并显示热门基金
    if (!keyword || !keyword.trim()) {
      this.setData({ suggestions: [], showSuggestions: false })
      this.fetchPopularSuggestions()
      return
    }

    // 防抖：清除上次定时器，300ms 后执行搜索
    if (this.searchTimer) clearTimeout(this.searchTimer)
    this.searchTimer = setTimeout(() => {
      getFundList({ page: 1, size: 8, keyword: keyword.trim() }).then(res => {
        const suggestions = (res.records || []).map(item => ({
          ...item,
          fundTypeName: getFundTypeName(item.fundType)
        }))
        this.setData({
          suggestions: suggestions,
          showSuggestions: suggestions.length > 0
        })
      }).catch(() => {
        this.setData({ suggestions: [], showSuggestions: false })
      })
    }, 300)
  },

  /**
   * 选择搜索建议项：跳转到基金详情
   *
   * <p>点击下拉列表中的基金，跳转到该基金的详情页面。</p>
   */
  selectSuggestion(e) {
    const item = e.currentTarget.dataset.item
    // 添加到搜索历史
    addToHistory(item)
    this.setData({ showSuggestions: false, searchKeyword: '', suggestions: [] })
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + item.fundCode })
  },

  /**
   * 点击搜索按钮执行搜索
   *
   * <p>跳转到基金详情页面查看搜索结果。</p>
   */
  handleSearch() {
    const keyword = this.data.searchKeyword.trim()
    if (!keyword) {
      wx.showToast({ title: '请输入基金代码或名称', icon: 'none' })
      return
    }

    this.setData({ showSuggestions: false })
    // 如果只有一个搜索结果，直接跳转到详情页
    // 否则显示搜索建议列表
    getFundList({ page: 1, size: 10, keyword: keyword }).then(res => {
      const records = res.records || []
      if (records.length === 1) {
        // 只有一个结果，直接跳转
        this.setData({ searchKeyword: '', suggestions: [] })
        wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + records[0].fundCode })
      } else if (records.length > 1) {
        // 多个结果，显示建议列表
        const suggestions = records.map(item => ({
          ...item,
          fundTypeName: getFundTypeName(item.fundType)
        }))
        this.setData({ suggestions, showSuggestions: true })
      } else {
        wx.showToast({ title: '未找到相关基金', icon: 'none' })
      }
    }).catch(() => {
      wx.showToast({ title: '搜索失败', icon: 'none' })
    })
  },

  /**
   * 加载搜索历史
   */
  loadSearchHistory() {
    const history = getHistory()
    this.setData({ searchHistory: history })
  },

  /**
   * 清空搜索历史
   */
  clearSearchHistory() {
    clearHistory()
    this.setData({ searchHistory: [] })
    // 清空后显示热门基金
    this.fetchPopularSuggestions()
  }
})
