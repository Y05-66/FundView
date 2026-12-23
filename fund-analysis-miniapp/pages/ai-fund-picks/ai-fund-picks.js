const api = require('../../utils/api')
const { getReturnClass, getFundTypeName } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * AI 低位选基页面
 *
 * 展示后端"量化初筛 + AI 二次分析"产出的低位候选基金列表：
 * - 每只基金的位置分位、距高点回撤、区间收益等量化指标
 * - AI 给出的买入评分、评级、推荐理由与风险提示
 * - 支持下拉刷新强制重新调用 AI 分析
 */
Page({
  behaviors: [themeBehavior],

  data: {
    /** AI 总体分析结论 */
    summary: '',
    /** 分析时间 */
    updatedAt: '',
    /** 低位候选基金列表（已做展示字段预处理） */
    picks: [],
    /** 首屏加载状态 */
    loading: false,
    /** 手动刷新状态 */
    refreshing: false
  },

  onLoad() {
    this.loadData(false)
  },

  onPullDownRefresh() {
    this.loadData(true).finally(() => wx.stopPullDownRefresh())
  },

  /** 手动刷新按钮 */
  refresh() {
    this.loadData(true)
  },

  /**
   * 加载 AI 低位选基数据
   * @param {boolean} refresh - 是否强制刷新（跳过缓存）
   */
  loadData(refresh) {
    this.setData({
      loading: this.data.picks.length === 0,
      refreshing: !!refresh
    })

    return api.getAiFundPicks(refresh)
      .then(res => {
        const picks = (res.picks || []).map((item, index) => this.decorate(item, index))
        this.setData({
          summary: res.summary || '',
          updatedAt: this.formatTime(res.updatedAt),
          picks
        })
      })
      .catch(() => {
        wx.showToast({ title: 'AI 分析加载失败', icon: 'none' })
      })
      .finally(() => {
        this.setData({ loading: false, refreshing: false })
      })
  },

  /**
   * 预处理展示字段：格式化数值、计算样式类
   * @param {object} item - 后端返回的候选基金对象
   * @param {number} index - 排序序号
   * @returns {object} 处理后的展示对象
   */
  decorate(item, index) {
    const position = parseFloat(item.positionPercent)
    return Object.assign({}, item, {
      rank: index + 1,
      fundTypeText: getFundTypeName(item.fundType),
      positionText: this.fixed(item.positionPercent),
      positionCls: position <= 20 ? 'low' : '',
      drawdownText: this.fixed(item.drawdownPercent),
      return1mText: this.fixed(item.return1m),
      return1mCls: getReturnClass(item.return1m),
      return3mText: this.fixed(item.return3m),
      return3mCls: getReturnClass(item.return3m),
      return6mText: this.fixed(item.return6m),
      return6mCls: getReturnClass(item.return6m),
      scoreText: this.fixed(item.buyScore),
      scoreCls: this.scoreCls(item.buyScore),
      levelText: item.level || '谨慎关注',
      showScore: item.buyScore !== null && item.buyScore !== undefined
    })
  },

  /** 保留两位小数的数字格式化，无效值返回 '--' */
  fixed(v) {
    const num = parseFloat(v)
    if (isNaN(num) || !isFinite(num)) return '--'
    return num.toFixed(2)
  },

  /** 时间格式化（去掉 T、截取到分钟） */
  formatTime(v) {
    if (!v) return ''
    return String(v).replace('T', ' ').slice(0, 16)
  },

  /** 评分样式类 */
  scoreCls(v) {
    const num = parseFloat(v)
    if (isNaN(num)) return 'level-none'
    if (num >= 80) return 'level-strong'
    if (num >= 60) return 'level-normal'
    return 'level-caution'
  },

  /** 跳转基金详情 */
  goDetail(e) {
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + e.currentTarget.dataset.code })
  }
})