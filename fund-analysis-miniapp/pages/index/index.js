const { getFundList, getClassification, getSuggestions } = require('../../utils/api')
const { getFundTypeName } = require('../../utils/format')
const { createRefreshTimer } = require('../../utils/market')
const { getHistory, addToHistory, clearHistory } = require('../../utils/searchHistory')
const themeBehavior = require('../../utils/theme-behavior')

// 热门基金缓存（5分钟有效期）
let hotFundsCache = null
let hotFundsCacheTime = 0
const HOT_FUNDS_CACHE_TTL = 5 * 60 * 1000

Page({
  behaviors: [themeBehavior],
  data: {
    categories: [
      { code: 1, name: '股票型' },
      { code: 2, name: '混合型' },
      { code: 3, name: '债券型' },
      { code: 4, name: '货币型' },
      { code: 5, name: '另类投资' },
      { code: 6, name: 'FOF' },
      { code: 7, name: 'QDII' },
      { code: 8, name: '美股基金' }
    ],
    categoryStats: {},
    searchKeyword: '',
    filterType: null,
    showSuggestions: false,  // 是否显示搜索建议下拉框
    noResults: false,        // 搜索无结果
    suggestions: [],         // 搜索建议列表（热门基金或匹配结果）
    searchHistory: [],       // 搜索历史列表
    fundList: [],
    page: 1,
    size: 10,
    total: 0,
    loading: false,
    loadingMore: false,
    hasMore: true
  },

  onLoad() {
    this.fetchCategoryStats()
    this.fetchFunds()
    this.loadSearchHistory()
    this.preloadHotFunds()
    this._skipNextRefresh = true
  },

  onShow() {
    if (this.refreshTimer) clearInterval(this.refreshTimer)
    this.refreshTimer = createRefreshTimer(() => {
      if (this._skipNextRefresh) {
        this._skipNextRefresh = false
        return
      }
      this.fetchFunds(true)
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
    if (this.searchTimer) {
      clearTimeout(this.searchTimer)
      this.searchTimer = null
    }
  },

  // 下拉刷新：重新加载分类和基金列表
  onPullDownRefresh() {
    this.setData({ page: 1, hasMore: true, fundList: [] })
    Promise.all([
      this.fetchCategoryStats(),
      this.fetchFunds()
    ]).finally(() => wx.stopPullDownRefresh())
  },

  fetchCategoryStats() {
    getClassification().then(res => {
      console.log('分类数据原始返回:', JSON.stringify(res))
      let total = 0
      Object.values(res).forEach(v => { total += v })
      const nameToCode = { '股票型': 1, '混合型': 2, '债券型': 3, '货币型': 4, '另类投资': 5, 'FOF': 6, 'QDII': 7, '美股基金': 8 }
      const stats = {}
      for (const [name, count] of Object.entries(res || {})) {
        const code = nameToCode[name]
        if (code) stats[code] = count
      }
      console.log('转换后的stats:', JSON.stringify(stats), 'total:', total)
      this.setData({ categoryStats: stats, totalFunds: total })
    }).catch(err => {
      console.error('获取分类数据失败:', err)
    })
  },

  fetchFunds(keepPage = false) {
    const page = keepPage ? this.data.page : 1
    if (!keepPage) {
      this.setData({ fundList: [], hasMore: true })
    }
    this.setData({ loading: !keepPage, loadingMore: !!keepPage })

    const params = {
      page: page,
      size: this.data.size
    }
    if (this.data.searchKeyword) params.keyword = this.data.searchKeyword
    if (this.data.filterType) params.fundType = this.data.filterType

    getFundList(params).then(res => {
      const list = (res.records || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))
      this.setData({
        fundList: keepPage ? this.data.fundList.concat(list) : list,
        total: res.total || 0,
        page: page,
        hasMore: (keepPage ? this.data.fundList.length + list.length : list.length) < (res.total || 0),
        loading: false,
        loadingMore: false
      })
    }).catch(() => {
      this.setData({ loading: false, loadingMore: false })
    })
  },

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
   * 搜索框失去焦点：延迟隐藏（确保点击事件先触发）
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
          showSuggestions: true,
          noResults: suggestions.length === 0
        })
      }).catch(() => {
        this.setData({ suggestions: [], showSuggestions: false, noResults: false })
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

  handleSearch() {
    this.setData({ page: 1, showSuggestions: false })
    this.fetchFunds()
  },

  selectCategory(e) {
    const code = e.currentTarget.dataset.code
    this.setData({
      filterType: this.data.filterType === code ? null : code,
      page: 1
    })
    this.fetchFunds()
  },

  loadMore() {
    if (this.data.loadingMore || !this.data.hasMore) return
    this.setData({ page: this.data.page + 1 })
    this.fetchFunds(true)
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
