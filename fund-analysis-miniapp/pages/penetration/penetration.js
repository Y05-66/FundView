const api = require('../../utils/api')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 持仓穿透页面
 *
 * <p>展示单只基金或自选组合的持仓穿透分析，帮助用户了解底层持仓股票的集中度。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>接收 code 参数：有 code 时展示单只基金穿透，无 code 时展示组合穿透</li>
 *   <li>按持仓比例降序展示重仓股</li>
 *   <li>高亮被 3 只及以上基金共同持有的股票</li>
 * </ul>
 */
Page({
  behaviors: [themeBehavior],
  data: {
    code: '',             // 基金代码（为空时为组合穿透）
    fundName: '',         // 基金名称
    topHoldings: [],      // 重仓股列表（按持仓比例降序）
    loading: false,       // 加载状态
    isPortfolio: false,   // 是否为组合穿透模式
    highlightedCount: 0   // 被3只及以上基金持有的股票数量
  },

  /**
   * 页面加载，判断单基金穿透或组合穿透模式
   */
  onLoad(options) {
    const code = options.code || ''
    const fundName = options.name || ''
    const isPortfolio = !code
    this.setData({ code, fundName, isPortfolio })
    this.fetchData()
  },

  /**
   * 下拉刷新，重新获取穿透数据
   */
  onPullDownRefresh() {
    this.fetchData().then(() => wx.stopPullDownRefresh())
  },

  /**
   * 获取持仓穿透数据，按模式调用不同接口
   * 高亮被3只及以上基金共同持有的股票
   */
  fetchData() {
    this.setData({ loading: true })

    const request = this.data.isPortfolio
      ? api.getPortfolioPenetration()
      : api.getHoldingsPenetration(this.data.code)

    return request.then(res => {
      const holdings = (res.holdings || res.topHoldings || []).map(item => ({
        stockCode: item.stockCode || '',
        stockName: item.stockName || '',
        heldByCount: item.heldByCount || 0,
        totalHoldingRatio: item.totalHoldingRatio || 0,
        ratioText: (item.totalHoldingRatio || 0).toFixed(2) + '%',
        isHighlighted: (item.heldByCount || 0) >= 3
      }))
      const highlightedCount = holdings.filter(h => h.isHighlighted).length
      this.setData({ topHoldings: holdings, highlightedCount, loading: false })
    }).catch(() => {
      this.setData({ topHoldings: [], highlightedCount: 0, loading: false })
      wx.showToast({ title: '获取数据失败', icon: 'none' })
    })
  },

  /**
   * 点击股票跳转到基金详情页
   */
  onStockTap(e) {
    const code = e.currentTarget.dataset.code
    if (code) {
      wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
    }
  }
})
