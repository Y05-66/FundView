/**
 * 大宗商品行情页面
 *
 * 展示全球主要大宗商品实时价格行情，支持按品类筛选和自动刷新。
 *
 * 主要功能：
 * - 大宗商品实时价格列表展示
 * - 品类筛选（贵金属/能源/有色金属/农产品/其他）
 * - 5 秒自动刷新实时行情数据
 * - 下拉刷新
 * - 涨跌幅和涨跌额格式化显示
 */
const { getCommodities } = require('../../utils/api')
const { formatMoney, formatChange, formatAmt } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

const categories = [
  { key: 'all', name: '全部' },
  { key: 'precious', name: '贵金属' },
  { key: 'energy', name: '能源' },
  { key: 'metal', name: '有色金属' },
  { key: 'agriculture', name: '农产品' },
  { key: 'other', name: '其他' }
]

Page({
  behaviors: [themeBehavior],
  data: {
    commodities: [],
    filtered: [],
    categories: categories,
    activeCategory: 'all',
    loading: false
  },

  onLoad() {
    this.fetchData()
  },

  onShow() {
    clearInterval(this.refreshTimer)
    this.refreshTimer = setInterval(() => this.fetchData(), 5000)
  },

  onHide() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
  },

  onUnload() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
  },

  onPullDownRefresh() {
    this.fetchData().then(() => wx.stopPullDownRefresh())
  },

  fetchData() {
    this.setData({ loading: true })
    return getCommodities().then(res => {
      const list = (res || []).map(item => ({
        name: item.name,
        secid: item.secid,
        category: item.category || 'other',
        price: formatMoney(item.price),
        changePct: item.changePct,
        changePctText: formatChange(item.changePct),
        changeAmt: formatAmt(item.changeAmt),
        unit: item.unit || '',
        isRise: parseFloat(item.changePct) >= 0
      }))
      this.setData({ commodities: list, loading: false })
      this.filterList()
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  onSelectCategory(e) {
    this.setData({ activeCategory: e.currentTarget.dataset.key })
    this.filterList()
  },

  filterList() {
    const { commodities, activeCategory } = this.data
    if (activeCategory === 'all') {
      this.setData({ filtered: commodities })
    } else {
      this.setData({ filtered: commodities.filter(item => item.category === activeCategory) })
    }
  }
})
