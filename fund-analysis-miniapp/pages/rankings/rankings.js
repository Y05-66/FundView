/**
 * 基金排行榜页面
 *
 * 展示多维度基金排行榜，支持热门、收益率、费率、规模等多种排行类型，
 * 可按基金类型筛选，支持下拉刷新和上拉加载更多分页。
 *
 * 主要功能：
 * - 多维度排行切换（热门/近1周/近1月/近3月/近1年/规模/费率）
 * - 基金类型筛选（股票型/混合型/债券型/货币型/QDII等）
 * - 下拉刷新和上拉加载更多分页
 * - 热门排行的市场状态检测（非交易时段提示）
 * - 多周期涨幅同时展示
 * - 跳转到每日龙虎榜和板块排行
 */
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
   * 下拉刷新回调
   *
   * 重置分页状态，清空当前列表，重新加载第一页数据。
   * 加载完成后自动停止下拉刷新动画。
   */
  onPullDownRefresh() {
    this.setData({ page: 1, hasMore: true, rankList: [] })
    this.fetchRankings().finally(() => {
      wx.stopPullDownRefresh()
    })
  },

  /**
   * 检查热门排行的市场状态
   *
   * 根据当前北京时间判断是否处于交易时段，非交易时段热门排行
   * 将显示提示信息而非空白数据。
   */
  checkHotMarketStatus() {
    const status = getDailyReturnStatus(getBeijingTime())
    this.setData({
      hotMarketAvailable: status.available,
      hotMarketMessage: status.message
    })
  },

  /**
   * 获取排行榜数据
   *
   * 根据当前排行类型和筛选条件请求排行榜数据，格式化后渲染列表。
   * 热门排行在非交易时段会清空列表并显示提示。
   *
   * @param {boolean} [append=false] - 是否追加模式（上拉加载更多时为 true）
   * @returns {Promise} 请求 Promise，用于下拉刷新的 finally 回调
   */
  fetchRankings(append = false) {
    // 热门排行需要检查市场状态
    if (this.data.rankType === 'hot' && !this.data.hotMarketAvailable) {
      this.setData({ rankList: [], loading: false })
      return Promise.resolve()
    }

    const page = append ? this.data.page : 1
    this.setData({ loading: !append, loadingMore: append })

    const params = { page, size: this.data.size }
    const fundType = this.data.fundTypeOptions[this.data.fundTypeIndex].value
    if (fundType) params.fundType = fundType

    const metric = METRIC_MAP[this.data.rankType]

    return getRankings(this.data.rankType, params).then(res => {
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

  /**
   * 切换排行类型
   *
   * 点击排行类型标签时触发，重置分页并重新加载数据。
   * 切换到热门排行时额外检查市场状态。
   *
   * @param {Object} e - 点击事件，e.currentTarget.dataset.type 为排行类型值
   */
  switchRankType(e) {
    const type = e.currentTarget.dataset.type
    this.setData({ rankType: type, page: 1, hasMore: true })
    // 切换到热门排行时检查市场状态
    if (type === 'hot') {
      this.checkHotMarketStatus()
    }
    this.fetchRankings()
  },

  /**
   * 基金类型筛选变更
   *
   * 选择器值变更时触发，更新基金类型索引并重新加载排行榜。
   *
   * @param {Object} e - picker 变更事件，e.detail.value 为选中索引
   */
  onFundTypeChange(e) {
    this.setData({ fundTypeIndex: parseInt(e.detail.value), page: 1, hasMore: true })
    this.fetchRankings()
  },

  /**
   * 上拉加载更多
   *
   * 触底时调用，页码加 1 并以追加模式请求下一页数据。
   * 加载中或无更多数据时直接返回。
   */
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
