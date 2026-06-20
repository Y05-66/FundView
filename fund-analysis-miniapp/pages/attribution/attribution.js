const api = require('../../utils/api')
const { formatReturn, getReturnClass, formatPercent } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 业绩归因页面
 *
 * 展示基金的 Brinson 业绩归因分析，包括资产配置效应、选股效应、
 * 交互效应，以及行业贡献明细。
 */
Page({
  behaviors: [themeBehavior],

  data: {
    code: '',             // 基金代码
    fundName: '',         // 基金名称
    period: '1y',         // 当前选中的时间周期
    periods: [            // 可选时间周期列表
      { value: '1y', label: '近1年' },
      { value: '3y', label: '近3年' },
      { value: '5y', label: '近5年' }
    ],
    attribution: null,    // 业绩归因分析数据
    loading: false        // 加载状态
  },

  /**
   * 页面加载，获取路由参数中的基金代码
   */
  onLoad(options) {
    const code = options.code
    if (!code) return
    this.setData({ code, loading: true })
    this.fetchFundName(code)
    this.fetchAttribution(code, this.data.period)
  },

  /**
   * 获取基金名称并设置导航栏标题
   * @param {string} code - 基金代码
   */
  fetchFundName(code) {
    api.getFundDetail(code).then(res => {
      if (res && res.fundName) {
        this.setData({ fundName: res.fundName })
        wx.setNavigationBarTitle({ title: res.fundName + ' - 业绩归因' })
      }
    }).catch(() => {})
  },

  /**
   * 获取业绩归因数据，格式化三因子和行业贡献
   * @param {string} code - 基金代码
   * @param {string} period - 时间周期
   */
  fetchAttribution(code, period) {
    this.setData({ loading: true })
    api.getAttribution(code, period).then(res => {
      if (!res) {
        this.setData({ attribution: null, loading: false })
        return
      }

      // 格式化三因子
      const allocationEffect = res.allocationEffect
      const selectionEffect = res.selectionEffect
      const interactionEffect = res.interactionEffect
      const totalExcessReturn = res.totalExcessReturn

      const attribution = {
        allocationEffectText: formatReturn(allocationEffect),
        allocationEffectClass: getReturnClass(allocationEffect),
        selectionEffectText: formatReturn(selectionEffect),
        selectionEffectClass: getReturnClass(selectionEffect),
        interactionEffectText: formatReturn(interactionEffect),
        interactionEffectClass: getReturnClass(interactionEffect),
        totalExcessText: formatReturn(totalExcessReturn),
        totalExcessClass: getReturnClass(totalExcessReturn),
        // 行业贡献列表
        sectorContributions: (res.sectorContributions || []).map(item => ({
          ...item,
          contributionText: formatReturn(item.contribution),
          contributionClass: getReturnClass(item.contribution),
          weightText: formatPercent(item.weight)
        }))
      }

      this.setData({ attribution, loading: false })
    }).catch(() => {
      this.setData({ attribution: null, loading: false })
      wx.showToast({ title: '加载失败', icon: 'none' })
    })
  },

  /**
   * 切换时间周期
   */
  switchPeriod(e) {
    const period = e.currentTarget.dataset.period
    if (period === this.data.period) return
    this.setData({ period })
    this.fetchAttribution(this.data.code, period)
  }
})
