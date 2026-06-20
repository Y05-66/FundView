const { getRankings } = require('../../utils/api')
const { formatReturn, getReturnClass, getFundTypeName } = require('../../utils/format')
const { getBeijingTime, getLastTradingDay } = require('../../utils/tradingDay')
const themeBehavior = require('../../utils/theme-behavior')

Page({
  behaviors: [themeBehavior],
  data: {
    fundTypeOptions: [
      { value: null, label: '全部类型' },
      { value: 1, label: '股票型' },
      { value: 2, label: '混合型' },
      { value: 3, label: '债券型' },
      { value: 7, label: 'QDII' }
    ],
    fundTypeIndex: 0,
    sortOrder: 'desc',
    rankList: [],       // 所有已加载的数据
    displayList: [],    // 当前显示的数据
    page: 1,
    size: 10,
    loading: false,
    loadingMore: false,
    hasMore: true,
    expanded: false,    // 是否展开状态
    countdown: 5,
    // 数据日期（非交易日显示上一个交易日日期）
    dataDate: ''
  },

  timer: null,
  countdownTimer: null,

  onLoad() {
    this.initPage()
  },

  onUnload() {
    this.stopAutoRefresh()
  },

  /**
   * 初始化页面
   *
   * <p>排行榜始终可用，后端会自动判断显示今天还是上一个交易日的数据。</p>
   */
  initPage() {
    // 显示上一个交易日日期作为参考
    const dataDate = getLastTradingDay(getBeijingTime())
    this.setData({ dataDate: dataDate })

    // 直接获取数据
    this.fetchRanking()
    this.startAutoRefresh()
  },

  startAutoRefresh() {
    this.countdownTimer = setInterval(() => {
      this.setData({ countdown: this.data.countdown - 1 })
      if (this.data.countdown <= 0) {
        this.setData({ countdown: 5 })
        this.fetchRanking()
      }
    }, 1000)
  },

  stopAutoRefresh() {
    if (this.countdownTimer) {
      clearInterval(this.countdownTimer)
      this.countdownTimer = null
    }
  },

  /**
   * 获取排行数据
   * @param {boolean} append - 是否追加数据（加载更多时为true）
   */
  fetchRanking(append) {
    const page = append ? this.data.page : 1
    this.setData({ loading: !append, loadingMore: append })

    const params = { page, size: this.data.size, sortOrder: this.data.sortOrder }
    const fundType = this.data.fundTypeOptions[this.data.fundTypeIndex].value
    if (fundType) params.fundType = fundType

    getRankings('hot', params).then(res => {
      const list = (res.records || []).map((item, idx) => ({
        ...item,
        rank: (page - 1) * this.data.size + idx + 1,
        fundTypeName: getFundTypeName(item.fundType),
        returnText: formatReturn(item.dailyReturn || item.return1d),
        returnClass: getReturnClass(item.dailyReturn || item.return1d)
      }))

      // 合并所有已加载的数据
      const allList = append ? this.data.rankList.concat(list) : list

      // 追加数据时自动展开显示
      const expanded = append ? true : this.data.expanded
      // 计算显示列表：收起状态只显示前10条
      const displayList = expanded ? allList : allList.slice(0, this.data.size)

      this.setData({
        rankList: allList,
        displayList: displayList,
        page: page,
        expanded: expanded,
        hasMore: list.length >= this.data.size,
        loading: false,
        loadingMore: false
      })
    }).catch(() => {
      this.setData({ loading: false, loadingMore: false })
    })
  },

  /**
   * 加载更多数据（每次加载10条）
   */
  loadMore() {
    if (this.data.loadingMore || !this.data.hasMore) return
    this.setData({ page: this.data.page + 1 })
    this.fetchRanking(true)
  },

  /**
   * 收起列表，只显示前10条
   */
  collapse() {
    this.setData({
      expanded: false,
      displayList: this.data.rankList.slice(0, this.data.size)
    })
  },

  /**
   * 切换为涨幅排序
   */
  setSortDesc() {
    this.setData({ sortOrder: 'desc', page: 1, expanded: false })
    this.fetchRanking()
  },

  /**
   * 切换为跌幅排序
   */
  setSortAsc() {
    this.setData({ sortOrder: 'asc', page: 1, expanded: false })
    this.fetchRanking()
  },

  /**
   * 切换基金类型筛选
   */
  onFundTypeChange(e) {
    this.setData({ fundTypeIndex: parseInt(e.detail.value), page: 1, expanded: false })
    this.fetchRanking()
  },

  refresh() {
    this.setData({ page: 1, countdown: 5, expanded: false })
    this.fetchRanking()
  }
})
