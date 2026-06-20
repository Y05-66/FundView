const api = require('../../utils/api')
const { formatReturn, getReturnClass, formatNetAsset, getFundTypeName } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 基金经理画像页面
 *
 * 展示基金经理的详细信息，包括个人资料、关键业绩指标、管理基金列表。
 */
Page({
  behaviors: [themeBehavior],

  data: {
    managerId: '',        // 基金经理ID
    managerInfo: null,    // 基金经理基本信息
    fundList: [],         // 管理基金列表
    loading: false        // 加载状态
  },

  /**
   * 页面加载，获取路由参数中的经理ID
   */
  onLoad(options) {
    const id = options.id
    if (!id) return
    this.setData({ managerId: id, loading: true })
    this.fetchManagerProfile(id)
  },

  /**
   * 获取基金经理画像数据，格式化后设置到页面数据
   * @param {string} id - 基金经理ID
   */
  fetchManagerProfile(id) {
    api.getManagerProfile(id).then(res => {
      if (!res) {
        this.setData({ loading: false })
        return
      }

      const info = {
        ...res,
        tenureText: this.formatTenure(res.tenure),
        totalScaleText: this.formatScale(res.totalScale)
      }

      const funds = (res.fundList || []).map(f => ({
        ...f,
        fundTypeName: getFundTypeName(f.fundType),
        returnText: formatReturn(f.return1y),
        returnClass: getReturnClass(f.return1y),
        scaleText: this.formatScale(f.scale)
      }))

      this.setData({
        managerInfo: info,
        fundList: funds,
        loading: false
      })

      wx.setNavigationBarTitle({ title: res.managerName || '基金经理画像' })
    }).catch(() => {
      this.setData({ loading: false })
      wx.showToast({ title: '加载失败', icon: 'none' })
    })
  },

  /**
   * 格式化任职年限
   * 输入天数，输出 "X年Y个月" 格式
   */
  formatTenure(days) {
    if (!days || days <= 0) return '-'
    const years = Math.floor(days / 365)
    const months = Math.floor((days % 365) / 30)
    if (years > 0 && months > 0) return years + '年' + months + '个月'
    if (years > 0) return years + '年'
    return months + '个月'
  },

  /**
   * 格式化规模（亿元）
   */
  formatScale(val) {
    if (val === null || val === undefined) return '-'
    const num = parseFloat(val)
    if (isNaN(num)) return '-'
    if (num >= 10000) return (num / 10000).toFixed(2) + '万亿'
    if (num >= 1) return num.toFixed(2) + '亿'
    return (num * 10000).toFixed(0) + '万'
  },

  /**
   * 跳转到基金详情
   */
  goFundDetail(e) {
    const code = e.currentTarget.dataset.code
    if (!code) return
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
  }
})
