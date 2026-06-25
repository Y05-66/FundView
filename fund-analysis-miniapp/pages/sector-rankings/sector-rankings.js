/**
 * 板块涨跌排行页面
 *
 * 展示概念板块和行业板块的实时涨跌排行，支持自动刷新和排序切换。
 * 热门板块自动标记高亮显示。
 *
 * 主要功能：
 * - 概念板块/行业板块切换
 * - 涨跌幅排行榜展示（带涨跌条形图）
 * - 涨跌幅排序切换（升序/降序）
 * - 热门板块标记和快速筛选（AI、半导体、新能源等热点概念）
 * - 5 秒自动刷新实时数据
 */
const { getSectorPerformance } = require('../../utils/api')
const { formatChange, formatMoney, getReturnClass } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

const HOT_KEYWORDS = [
  'CPO', '存储芯片', '半导体', 'AI', '人工智能', '机器人',
  '新能源', '光伏', '锂电', '白酒', '医药', '军工',
  '消费电子', '算力', '数据中心', 'AIGC', 'ChatGPT', '芯片'
]

Page({
  behaviors: [themeBehavior],
  data: {
    sectorType: 'concept',
    sectors: [],
    hotSectors: [],
    loading: false,
    autoRefresh: true,
    // 排序状态：'desc'=涨幅降序, 'asc'=涨幅升序
    sortOrder: 'desc',
    // 排序图标：↓=降序, ↑=升序
    sortIcon: '↓'
  },

  timer: null,

  onLoad() {
    this.fetchSectors()
  },

  onShow() {
    if (this.data.autoRefresh) {
      this.startAutoRefresh()
    }
  },

  onHide() {
    this.stopAutoRefresh()
  },

  onUnload() {
    this.stopAutoRefresh()
  },

  startAutoRefresh() {
    clearInterval(this.timer)
    this.timer = setInterval(() => {
      this.fetchSectors()
    }, 5000)
  },

  stopAutoRefresh() {
    if (this.timer) {
      clearInterval(this.timer)
      this.timer = null
    }
  },

  fetchSectors() {
    this.setData({ loading: true })
    getSectorPerformance(this.data.sectorType).then(res => {
      const list = (res || []).map(item => ({
        name: item.name || item.sectorName,
        price: formatMoney(item.price || item.latestPrice),
        changePct: parseFloat(item.changePct || item.changeRate || 0),
        changeText: formatChange(item.changePct || item.changeRate),
        changeClass: getReturnClass(item.changePct || item.changeRate),
        isHot: HOT_KEYWORDS.some(kw => (item.name || '').includes(kw))
      }))

      const maxAbs = Math.max(0.01, ...list.map(s => Math.abs(s.changePct)))
      const withBar = list.map(s => ({
        ...s,
        barWidth: Math.min(100, (Math.abs(s.changePct) / maxAbs) * 100),
        barClass: s.changePct >= 0 ? 'bar-rise' : 'bar-fall'
      }))

      const hot = withBar.filter(s => s.isHot).slice(0, 12)

      this.setData({
        sectors: withBar,
        hotSectors: hot,
        loading: false
      })
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  setTypeConcept() {
    this.setData({ sectorType: 'concept' })
    this.fetchSectors()
  },

  setTypeIndustry() {
    this.setData({ sectorType: 'industry' })
    this.fetchSectors()
  },

  refresh() {
    this.fetchSectors()
  },

  /**
   * 切换涨跌幅排序方式：降序↓ ↔ 升序↑
   *
   * <p>点击"涨跌幅"列头触发，两态循环切换。</p>
   * <p>对现有数据重新排序，无需重新请求接口。</p>
   */
  toggleSort() {
    const order = this.data.sortOrder === 'desc' ? 'asc' : 'desc'
    const icon = order === 'desc' ? '↓' : '↑'
    this.setData({ sortOrder: order, sortIcon: icon })
    // 按涨跌幅重新排序
    const sorted = [...this.data.sectors].sort((a, b) => {
      const diff = b.changePct - a.changePct
      return order === 'desc' ? diff : -diff
    })
    // 热门板块也跟随排序
    const hot = sorted.filter(s => s.isHot).slice(0, 12)
    this.setData({ sectors: sorted, hotSectors: hot })
  }
})
