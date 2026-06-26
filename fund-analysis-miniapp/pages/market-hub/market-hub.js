/**
 * 行情聚合页面
 *
 * 主要功能：
 * - 市场指数实时概览（上证、深证、创业板等）
 * - 聚合所有行情相关功能入口（基金列表、排行、涨幅榜、板块、筛选、温度计、大宗、轮动）
 */
const { getMarketIndices } = require('../../utils/api')
const themeBehavior = require('../../utils/theme-behavior')

Page({
  behaviors: [themeBehavior],
  data: {
    indices: [],
    loading: true,
    features: [
      { id: 'funds', icon: '📊', name: '基金列表', desc: '全部基金、分类浏览', url: '/pages/index/index' },
      { id: 'rankings', icon: '🔥', name: '热门排行', desc: '日涨幅、多周期排行', url: '/pages/rankings/rankings' },
      { id: 'daily', icon: '📈', name: '涨幅榜', desc: '今日涨跌幅排名', url: '/pages/daily-leaderboard/daily-leaderboard' },
      { id: 'sector', icon: '🏢', name: '板块排名', desc: '行业板块涨跌', url: '/pages/sector-rankings/sector-rankings' },
      { id: 'screener', icon: '🔍', name: '基金筛选', desc: '多条件智能筛选', url: '/pages/screener/screener' },
      { id: 'thermometer', icon: '🌡️', name: '市场温度', desc: '估值百分位、情绪', url: '/pages/thermometer/thermometer' },
      { id: 'commodities', icon: '🛢️', name: '大宗行情', desc: '黄金、原油等商品', url: '/pages/commodities/commodities' },
      { id: 'rotation', icon: '🔄', name: '行业轮动', desc: '四象限信号、动量', url: '/pages/sector-rotation/sector-rotation' },
      { id: 'us-market', icon: '🇺🇸', name: '美股行情', desc: '盘前、盘中、盘后', url: '/pages/us-market/us-market' }
    ]
  },

  onLoad() {
    this.fetchIndices()
  },

  onPullDownRefresh() {
    this.fetchIndices().finally(() => {
      wx.stopPullDownRefresh()
    })
  },

  fetchIndices() {
    this.setData({ loading: true })
    return getMarketIndices().then(res => {
      const list = (res || []).slice(0, 6).map(item => ({
        name: item.name,
        price: Number(item.price || item.currentPrice || 0).toFixed(2),
        changePct: Number(item.changePct || item.changeRate || 0).toFixed(2),
        isUp: Number(item.changePct || item.changeRate || 0) >= 0
      }))
      this.setData({ indices: list, loading: false })
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  goFeature(e) {
    const url = e.currentTarget.dataset.url
    wx.navigateTo({ url })
  }
})
