const api = require('../../utils/api')
const { formatReturn, getReturnClass } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 定投计算器页面
 *
 * <p>模拟基金定投收益，帮助用户评估定投策略的历史表现。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>支持设置定投金额、周期（每周/每两周/每月）、时长（1-5年）</li>
 *   <li>基于历史净值数据模拟定投过程</li>
 *   <li>计算累计收益、收益率、年化收益率</li>
 *   <li>显示每期买入明细</li>
 * </ul>
 *
 * <p>计算逻辑：</p>
 * <ul>
 *   <li>按设定周期间隔，以当日净值买入</li>
 *   <li>累计份额 = 每期买入金额 / 当日净值</li>
 *   <li>期末市值 = 累计份额 × 最新净值</li>
 *   <li>年化收益率 = (期末市值 / 总投入)^(1/年数) - 1</li>
 * </ul>
 */
Page({
  behaviors: [themeBehavior],
  data: {
    /** 基金代码 */
    fundCode: '',
    /** 基金名称（自动填充） */
    fundName: '',
    /** 每期定投金额（元） */
    amount: 1000,
    /** 定投周期索引（默认每月） */
    frequencyIndex: 2,
    /** 定投时长索引（默认3年） */
    durationIndex: 2,
    /** 计算中状态 */
    calculating: false,
    /** 计算结果 */
    result: null,
    /** 定投周期选项 */
    frequencyOptions: [
      { value: 'weekly', label: '每周', days: 7 },
      { value: 'biweekly', label: '每两周', days: 14 },
      { value: 'monthly', label: '每月', days: 30 }
    ],
    /** 定投时长选项 */
    durationOptions: [
      { value: 1, label: '1年' },
      { value: 2, label: '2年' },
      { value: 3, label: '3年' },
      { value: 5, label: '5年' }
    ]
  },

  onLoad(options) {
    if (options.code) {
      this.setData({ fundCode: options.code })
      this.fetchFundInfo()
    }
  },

  onCodeInput(e) {
    this.setData({ fundCode: e.detail.value })
  },

  onAmountInput(e) {
    this.setData({ amount: Number(e.detail.value) || 0 })
  },

  onFrequencyChange(e) {
    this.setData({ frequencyIndex: parseInt(e.detail.value) })
  },

  onDurationChange(e) {
    this.setData({ durationIndex: parseInt(e.detail.value) })
  },

  fetchFundInfo() {
    const code = this.data.fundCode
    if (!code) return

    api.getFundDetail(code).then(res => {
      this.setData({ fundName: res.fundName || '' })
    }).catch(() => {
      this.setData({ fundName: '' })
    })
  },

  /**
   * 执行定投计算
   *
   * <p>计算流程：</p>
   * <ol>
   *   <li>获取基金历史净值数据</li>
   *   <li>按设定周期间隔模拟定投买入</li>
   *   <li>每期买入份额 = 买入金额 / 当日净值</li>
   *   <li>累计市值 = 累计份额 × 当日净值</li>
   *   <li>计算最终收益和年化收益率</li>
   * </ol>
   */
  calculate() {
    const { fundCode, amount, frequencyOptions, frequencyIndex, durationOptions, durationIndex } = this.data

    if (!fundCode) {
      wx.showToast({ title: '请输入基金代码', icon: 'none' })
      return
    }

    if (!amount || amount <= 0) {
      wx.showToast({ title: '请输入定投金额', icon: 'none' })
      return
    }

    this.setData({ calculating: true })

    const frequency = frequencyOptions[frequencyIndex]
    const duration = durationOptions[durationIndex]
    const days = duration.value * 365

    // 获取历史净值数据
    api.getFundNav(fundCode, { size: days, page: 1 }).then(res => {
      const navList = (res.records || []).reverse()

      if (navList.length < 30) {
        wx.showToast({ title: '净值数据不足', icon: 'none' })
        this.setData({ calculating: false })
        return
      }

      const intervalDays = frequency.days
      const details = []
      let totalShares = 0
      let totalInvestment = 0

      // 模拟定投：按设定周期间隔，以当日净值买入
      for (let i = 0; i < navList.length; i += intervalDays) {
        const nav = navList[i]
        if (!nav || !nav.unitNav) continue

        const navValue = Number(nav.unitNav)
        if (navValue <= 0) continue

        // 计算本期买入份额
        const shares = amount / navValue
        totalShares += shares
        totalInvestment += amount

        // 记录本期明细
        details.push({
          date: nav.navDate,
          nav: navValue.toFixed(4),
          shares: shares.toFixed(2),
          totalShares: totalShares.toFixed(2),
          value: (totalShares * navValue).toFixed(2)
        })
      }

      if (details.length === 0) {
        wx.showToast({ title: '无法计算', icon: 'none' })
        this.setData({ calculating: false })
        return
      }

      // 计算最终收益
      const lastNav = Number(navList[navList.length - 1].unitNav)
      const finalValue = totalShares * lastNav
      const profit = finalValue - totalInvestment
      const profitRate = (profit / totalInvestment) * 100
      const years = details.length * intervalDays / 252
      const annualizedRate = (Math.pow(finalValue / totalInvestment, 1 / years) - 1) * 100

      this.setData({
        calculating: false,
        result: {
          totalInvestment: totalInvestment.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
          finalValue: finalValue.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
          profitText: (profit >= 0 ? '+' : '') + '¥' + profit.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
          profitRateText: (profitRate >= 0 ? '+' : '') + profitRate.toFixed(2) + '%',
          annualizedRateText: (annualizedRate >= 0 ? '+' : '') + annualizedRate.toFixed(2) + '%',
          profitClass: profit >= 0 ? 'text-rise' : 'text-fall',
          details: details
        }
      })
    }).catch(() => {
      wx.showToast({ title: '获取净值数据失败', icon: 'none' })
      this.setData({ calculating: false })
    })
  }
})
