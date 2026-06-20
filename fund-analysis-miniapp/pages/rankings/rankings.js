const { getRankings } = require('../../utils/api')
const { formatReturn, getReturnClass, formatNetAsset, formatPercent, getFundTypeName } = require('../../utils/format')
const { getDailyReturnStatus, getBeijingTime } = require('../../utils/tradingDay')
const themeBehavior = require('../../utils/theme-behavior')

const RANK_TYPES = [
  { value: 'hot', label: '热门' },
  { value: 'return1w', label: '近1周' },
  { value: 'return1m', label: '近1月' },
  { value: 'return3m', label: '近3月' },
  { value: 'return1y', label: '近1年' },
  { value: 'scale', label: '规模' },
  { value: 'fee', label: '费率' }
]

const METRIC_MAP = {
  hot: { key: 'hotScore', name: '热度', format: v => v || '-' },
  return1w: { key: 'return1w', name: '近1周', format: formatReturn },
  return1m: { key: 'return1m', name: '近1月', format: formatReturn },
  return3m: { key: 'return3m', name: '近3月', format: formatReturn },
  return1y: { key: 'return1y', name: '近1年', format: formatReturn },
  scale: { key: 'netAsset', name: '规模', format: formatNetAsset },
  fee: { key: 'manageFeeRate', name: '管理费', format: formatPercent }
}

Page({
  behaviors: [themeBehavior],
  data: {
    rankTypes: RANK_TYPES,
    rankType: 'hot',
    fundTypeOptions: [
      { value: null, label: '全部类型' },
      { value: 1, label: '股票型' },
      { value: 2, label: '混合型' },
      { value: 3, label: '债券型' },
      { value: 4, label: '货币型' },
      { value: 5, label: '另类投资' },
      { value: 6, label: 'FOF' },
      { value: 7, label: 'QDII' }
    ],
    fundTypeIndex: 0,
    rankList: [],
    page: 1,
    size: 10,
    loading: false,
    loadingMore: false,
    hasMore: true,
    metricClass: '',
    // 热门排行的市场状态
    hotMarketAvailable: true,
    hotMarketMessage: ''
  },

  onLoad() {
    this.checkHotMarketStatus()
    this.fetchRankings()
  },

  /**
   * 检查热门排行的市场状态
   */
  checkHotMarketStatus() {
    const status = getDailyReturnStatus(getBeijingTime())
    this.setData({
      hotMarketAvailable: status.available,
      hotMarketMessage: status.message
    })
  },

  fetchRankings(append = false) {
    // 热门排行需要检查市场状态
    if (this.data.rankType === 'hot' && !this.data.hotMarketAvailable) {
      this.setData({ rankList: [], loading: false })
      return
    }

    const page = append ? this.data.page : 1
    this.setData({ loading: !append, loadingMore: append })

    const params = { page, size: this.data.size }
    const fundType = this.data.fundTypeOptions[this.data.fundTypeIndex].value
    if (fundType) params.fundType = fundType

    const metric = METRIC_MAP[this.data.rankType]

    getRankings(this.data.rankType, params).then(res => {
      const list = (res.records || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType),
        metricText: metric.format(item[metric.key]),
        metricName: metric.name,
        // 多周期涨幅
        return1wText: formatReturn(item.return1w),
        return1wClass: getReturnClass(item.return1w),
        return1mText: formatReturn(item.return1m),
        return1mClass: getReturnClass(item.return1m),
        return1yText: formatReturn(item.return1y),
        return1yClass: getReturnClass(item.return1y)
      }))

      const metricClass = ['return1w', 'return1m', 'return3m', 'return1y'].includes(this.data.rankType)
        ? 'text-rise' : ''

      this.setData({
        rankList: append ? this.data.rankList.concat(list) : list,
        page: page,
        hasMore: list.length >= this.data.size,
        loading: false,
        loadingMore: false,
        metricClass: metricClass
      })
    }).catch(() => {
      this.setData({ loading: false, loadingMore: false })
    })
  },

  switchRankType(e) {
    const type = e.currentTarget.dataset.type
    this.setData({ rankType: type, page: 1, hasMore: true })
    // 切换到热门排行时检查市场状态
    if (type === 'hot') {
      this.checkHotMarketStatus()
    }
    this.fetchRankings()
  },

  onFundTypeChange(e) {
    this.setData({ fundTypeIndex: parseInt(e.detail.value), page: 1, hasMore: true })
    this.fetchRankings()
  },

  loadMore() {
    if (this.data.loadingMore || !this.data.hasMore) return
    this.setData({ page: this.data.page + 1 })
    this.fetchRankings(true)
  },

  goDetail(e) {
    const code = e.currentTarget.dataset.code
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
  },

  goDaily() { wx.navigateTo({ url: '/pages/daily-leaderboard/daily-leaderboard' }) },
  goSector() { wx.navigateTo({ url: '/pages/sector-rankings/sector-rankings' }) }
})
