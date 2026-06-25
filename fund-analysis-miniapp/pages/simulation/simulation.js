/**
 * 模拟交易页面
 *
 * 虚拟资金基金交易平台，提供 100 万初始虚拟资金，用户可进行基金买卖操作，
 * 实时查看持仓市值和盈亏，并通过绩效报告评估交易策略。
 *
 * 主要功能：
 * - 虚拟账户管理（初始资金 100 万，支持重置）
 * - 基金买入/卖出（含手续费计算，卖出金额 = 份额 x 最新净值）
 * - 持仓查看（实时市值、持仓份额、盈亏金额和收益率）
 * - 交易历史记录（分页加载）
 * - 绩效分析（胜率、最大回撤、平均持仓天数）
 */
const { getSimAccount, createSimAccount, simBuy, simSell, getSimTrades, getSimReport, resetSimAccount, getSimEquityCurve, getSimProfitCalendar } = require('../../utils/api')
const { formatMoney, formatReturn } = require('../../utils/format')
const { isLoggedIn } = require('../../utils/auth')

Page({
  data: {
    isLoggedIn: false,    // 登录状态
    account: null,        // 账户信息
    positions: [],        // 当前持仓列表
    trades: [],           // 交易历史
    report: null,         // 绩效报告
    loading: true,        // 加载状态
    activeTab: 'positions', // 当前Tab: positions=持仓, trades=交易记录, report=绩效
    // 买入弹窗
    showBuyDialog: false,
    buyFundCode: '',
    buyAmount: 10000,
    // 卖出弹窗
    showSellDialog: false,
    sellFundCode: '',
    sellFundName: '',
    sellMaxShares: 0,
    sellShares: 0,
    sellLatestNav: 0,
    tradesPage: 1,
    tradesTotal: 0,
    // 收益曲线
    curveDays: 180,
    curvePeriods: [
      { value: 30, label: '1月' },
      { value: 90, label: '3月' },
      { value: 180, label: '6月' },
      { value: 365, label: '1年' }
    ],
    ecEquity: { onInit: function() {} },
    // 收益日历
    calendarYear: 0,
    calendarMonth: 0,
    calendarData: { days: {}, monthProfit: 0, profitableDays: 0, lossDays: 0 },
    calendarCells: [],
    weekdays: ['一', '二', '三', '四', '五', '六', '日']
  },

  onLoad() {
    // 初始化日历日期（无论是否登录）
    const now = new Date()
    this.setData({
      calendarYear: now.getFullYear(),
      calendarMonth: now.getMonth() + 1
    })
    // 未登录时不加载数据，避免大量 401 错误
    if (!isLoggedIn()) {
      this.setData({ isLoggedIn: false, loading: false })
      return
    }
    this.setData({ isLoggedIn: true })
    this.fetchAccount()
    this.fetchEquityCurve()
    this.fetchCalendar()
  },

  onShow() {
    // 未登录时清除数据，不发起请求
    if (!isLoggedIn()) {
      this.setData({ isLoggedIn: false, account: null, positions: [], trades: [], report: null })
      return
    }
    // 从登录页返回后，检查登录状态并加载数据
    if (!this.data.isLoggedIn) {
      this.setData({ isLoggedIn: true })
      this.fetchAccount()
      this.fetchEquityCurve()
      this.fetchCalendar()
    } else if (this.data.account) {
      this.fetchAccount()
    }
  },

  onUnload() {
    if (this.equityChart) { this.equityChart.dispose(); this.equityChart = null }
  },

  /**
   * 获取模拟账户信息和持仓
   * 调用 GET /api/v1/simulation/account
   */
  async fetchAccount() {
    this.setData({ loading: true })
    try {
      const data = await getSimAccount()
      if (data) {
        const positions = (data.positions || []).map(p => ({
          ...p,
          totalShares: Number(p.totalShares || 0).toFixed(2),
          avgCostNav: Number(p.avgCostNav || 0).toFixed(4),
          latestNav: Number(p.latestNav || 0).toFixed(4),
          marketValue: formatMoney(p.marketValue),
          unrealizedProfit: Number(p.unrealizedProfit || 0).toFixed(2),
          unrealizedReturnRate: Number(p.unrealizedReturnRate || 0).toFixed(2),
          profitClass: (p.unrealizedProfit || 0) >= 0 ? 'text-rise' : 'text-fall'
        }))
        this.setData({
          account: {
            ...data.account,
            totalAssets: formatMoney(data.account.totalAssets),
            cashBalance: formatMoney(data.account.cashBalance),
            totalProfit: formatMoney(data.account.totalProfit),
            totalReturnRate: ((data.account.totalReturnRate || 0) * 100).toFixed(2),
            profitClass: data.account.totalProfit >= 0 ? 'text-rise' : 'text-fall'
          },
          positions,
          loading: false
        })
      } else {
        this.setData({ account: null, positions: [], loading: false })
      }
    } catch (e) {
      // 401 错误时更新登录状态，显示登录提示
      if (!isLoggedIn()) {
        this.setData({ isLoggedIn: false, account: null, positions: [], loading: false })
      } else {
        this.setData({ account: null, positions: [], loading: false })
      }
    }
  },

  /**
   * 获取交易历史（分页）
   * 调用 GET /api/v1/simulation/trades
   */
  async fetchTrades() {
    try {
      const data = await getSimTrades({ page: this.data.tradesPage, size: 20 })
      const trades = (data.records || []).map(t => ({
        ...t,
        tradeTime: t.tradeTime ? t.tradeTime.replace('T', ' ').substring(0, 19) : '',
        tradeAmount: formatMoney(t.tradeAmount),
        tradeShares: Number(t.tradeShares || 0).toFixed(4),
        tradeNav: Number(t.tradeNav || 0).toFixed(4),
        fee: Number(t.fee || 0).toFixed(2),
        typeText: t.tradeType === 'buy' ? '买入' : '卖出',
        typeClass: t.tradeType === 'buy' ? 'text-rise' : 'text-fall'
      }))
      this.setData({ trades, tradesTotal: data.total || 0 })
    } catch (e) {
      console.error('获取交易历史失败', e)
    }
  },

  /**
   * 获取绩效报告
   * 调用 GET /api/v1/simulation/report
   * 包含: 胜率、最大回撤、平均持仓天数等
   */
  async fetchReport() {
    try {
      const report = await getSimReport()
      this.setData({ report })
    } catch (e) {
      console.error('获取绩效报告失败', e)
    }
  },

  /**
   * 获取收益曲线数据
   * 调用 GET /api/v1/simulation/equity-curve
   */
  async fetchEquityCurve() {
    try {
      const data = await getSimEquityCurve(this.data.curveDays)
      if (data && data.length > 0) {
        this.renderEquityCurve(data)
      }
    } catch (e) {
      console.error('获取收益曲线失败', e)
    }
  },

  /**
   * 渲染收益曲线图表
   * 使用 ec-canvas 组件和 ECharts 绘制折线面积图
   */
  renderEquityCurve(data) {
    if (!data || data.length === 0) return
    try {
      if (this.equityChart) { this.equityChart.dispose(); this.equityChart = null }
      const echarts = require('../../ec-canvas/echarts')
      const theme = require('../../utils/theme')
      const dates = data.map(s => s.snapshotDate)
      const assets = data.map(s => Number(s.totalAssets))

      this.setData({
        ecEquity: {
          disableTouch: true,
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            chart.setOption({
              tooltip: {
                trigger: 'axis',
                ...theme.chartTooltipStyle(),
                formatter: function(params) {
                  const p = params[0]
                  return p.axisValue + '\n资产: ¥' + Number(p.value).toLocaleString('zh-CN', { maximumFractionDigits: 0 })
                }
              },
              grid: { left: 50, right: 20, top: 20, bottom: 30 },
              xAxis: {
                type: 'category',
                data: dates,
                ...theme.chartAxisStyle(),
                boundaryGap: false
              },
              yAxis: {
                type: 'value',
                ...theme.chartAxisStyle(),
                axisLabel: {
                  color: theme.chartAxisStyle().axisLabel.color,
                  fontSize: 10,
                  formatter: function(val) {
                    if (val >= 10000) return (val / 10000).toFixed(0) + '万'
                    return val
                  }
                }
              },
              series: [{
                type: 'line',
                data: assets,
                smooth: true,
                symbol: 'none',
                lineStyle: { color: '#4f8eff', width: 2 },
                areaStyle: {
                  color: {
                    type: 'linear', x: 0, y: 0, x2: 0, y2: 1,
                    colorStops: [
                      { offset: 0, color: 'rgba(79,142,255,0.3)' },
                      { offset: 1, color: 'rgba(79,142,255,0)' }
                    ]
                  }
                }
              }]
            })
            this.equityChart = chart
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  },

  /**
   * 切换收益曲线周期
   */
  switchCurvePeriod(e) {
    const days = Number(e.currentTarget.dataset.days)
    this.setData({ curveDays: days })
    this.fetchEquityCurve()
  },

  /**
   * 获取收益日历数据
   * 调用 GET /api/v1/simulation/profit-calendar
   */
  async fetchCalendar() {
    // 确保年月有效，避免后端报错
    let year = this.data.calendarYear
    let month = this.data.calendarMonth
    if (!year || !month || month < 1 || month > 12) {
      const now = new Date()
      year = now.getFullYear()
      month = now.getMonth() + 1
      this.setData({ calendarYear: year, calendarMonth: month })
    }
    try {
      const data = await getSimProfitCalendar(year, month)
      if (data) {
        this.setData({ calendarData: data })
        this.buildCalendarCells()
      }
    } catch (e) {
      console.error('获取收益日历失败', e)
    }
  },

  /**
   * 构建日历网格数据
   * 计算每月日期格子，填充盈亏数据
   */
  buildCalendarCells() {
    const { calendarYear: year, calendarMonth: month, calendarData } = this.data
    const firstDay = new Date(year, month - 1, 1)
    const lastDay = new Date(year, month, 0)
    const daysInMonth = lastDay.getDate()
    // 周一=0, 周日=6
    let startWeekday = firstDay.getDay() - 1
    if (startWeekday < 0) startWeekday = 6

    const cells = []
    // 填充前置空白
    for (let i = 0; i < startWeekday; i++) {
      cells.push({ day: 0, empty: true })
    }
    // 填充日期
    for (let d = 1; d <= daysInMonth; d++) {
      const dateStr = year + '-' + String(month).padStart(2, '0') + '-' + String(d).padStart(2, '0')
      const dayData = (calendarData.days || {})[dateStr]
      cells.push({
        day: d,
        date: dateStr,
        profit: dayData ? dayData.profit : null,
        profitRate: dayData ? dayData.profitRate : null,
        hasData: dayData ? dayData.hasData : false,
        profitClass: dayData && dayData.profit != null ? (dayData.profit >= 0 ? 'text-rise' : 'text-fall') : ''
      })
    }
    this.setData({ calendarCells: cells })
  },

  /**
   * 日历月份切换
   */
  onCalendarMonthChange(e) {
    const delta = Number(e.currentTarget.dataset.delta)
    let m = this.data.calendarMonth + delta
    let y = this.data.calendarYear
    if (m < 1) { m = 12; y-- }
    if (m > 12) { m = 1; y++ }
    this.setData({ calendarYear: y, calendarMonth: m })
    this.fetchCalendar()
  },

  /**
   * 切换Tab（持仓/交易记录/绩效）
   */
  switchTab(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    // 懒加载：首次切换时才请求数据
    if (tab === 'trades' && this.data.trades.length === 0) {
      this.fetchTrades()
    }
    if (tab === 'report' && !this.data.report) {
      this.fetchReport()
    }
  },

  /**
   * 创建模拟账户
   * 调用 POST /api/v1/simulation/account
   */
  async handleCreateAccount() {
    // 未登录时跳转登录页
    if (!isLoggedIn()) {
      wx.navigateTo({ url: '/pages/login/login' })
      return
    }
    try {
      await createSimAccount()
      wx.showToast({ title: '创建成功', icon: 'success' })
      this.fetchAccount()
    } catch (e) {
      wx.showToast({ title: '创建失败', icon: 'none' })
    }
  },

  /** 打开买入弹窗 */
  openBuyDialog(e) {
    const fundCode = e.currentTarget.dataset.code || ''
    this.setData({
      showBuyDialog: true,
      buyFundCode: fundCode,
      buyAmount: 10000
    })
  },

  /** 关闭买入弹窗 */
  closeBuyDialog() {
    this.setData({ showBuyDialog: false })
  },

  /** 买入基金代码输入 */
  onBuyCodeInput(e) {
    this.setData({ buyFundCode: e.detail.value })
  },

  /** 买入金额输入 */
  onBuyAmountInput(e) {
    this.setData({ buyAmount: Number(e.detail.value) })
  },

  /**
   * 确认买入
   * 调用 POST /api/v1/simulation/buy
   * 手续费: netAmount = amount / (1 + feeRate)
   */
  async handleBuy() {
    const { buyFundCode, buyAmount } = this.data
    if (!buyFundCode) {
      wx.showToast({ title: '请输入基金代码', icon: 'none' })
      return
    }
    if (!buyAmount || buyAmount <= 0) {
      wx.showToast({ title: '请输入有效金额', icon: 'none' })
      return
    }
    wx.showLoading({ title: '买入中...' })
    try {
      await simBuy(buyFundCode, buyAmount)
      wx.hideLoading()
      wx.showToast({ title: '买入成功', icon: 'success' })
      this.setData({ showBuyDialog: false })
      this.fetchAccount()
    } catch (e) {
      wx.hideLoading()
      wx.showToast({ title: e.message || '买入失败', icon: 'none' })
    }
  },

  /**
   * 打开卖出弹窗
   * 默认填入全部可卖份额
   */
  openSellDialog(e) {
    const { code, name, shares, nav } = e.currentTarget.dataset
    this.setData({
      showSellDialog: true,
      sellFundCode: code,
      sellFundName: name,
      sellMaxShares: Number(shares),
      sellShares: Number(shares),
      sellLatestNav: Number(nav)
    })
  },

  /** 关闭卖出弹窗 */
  closeSellDialog() {
    this.setData({ showSellDialog: false })
  },

  /** 卖出份额输入 */
  onSellSharesInput(e) {
    this.setData({ sellShares: Number(e.detail.value) })
  },

  /**
   * 确认卖出
   * 调用 POST /api/v1/simulation/sell
   * 卖出金额 = 份额 × 最新净值
   */
  async handleSell() {
    const { sellFundCode, sellShares, sellMaxShares } = this.data
    if (!sellShares || sellShares <= 0) {
      wx.showToast({ title: '请输入有效份额', icon: 'none' })
      return
    }
    if (sellShares > sellMaxShares) {
      wx.showToast({ title: '超出可卖份额', icon: 'none' })
      return
    }
    wx.showLoading({ title: '卖出中...' })
    try {
      const result = await simSell(sellFundCode, sellShares)
      wx.hideLoading()
      wx.showToast({ title: `到账¥${result.sellAmount}`, icon: 'success' })
      this.setData({ showSellDialog: false })
      this.fetchAccount()
    } catch (e) {
      wx.hideLoading()
      wx.showToast({ title: e.message || '卖出失败', icon: 'none' })
    }
  },

  /**
   * 重置模拟账户
   * 清空所有交易记录，余额恢复100万
   */
  handleReset() {
    wx.showModal({
      title: '确认重置',
      content: '将清空所有交易记录，重置余额为100万',
      success: async (res) => {
        if (res.confirm) {
          // async/await 需要 try-catch 捕获网络错误
          try {
            await resetSimAccount()
            wx.showToast({ title: '已重置', icon: 'success' })
            this.fetchAccount()
            this.setData({ trades: [], report: null })
          } catch (e) {
            wx.showToast({ title: '重置失败', icon: 'none' })
          }
        }
      }
    })
  },

  /** 跳转基金详情 */
  goToDetail(e) {
    const code = e.currentTarget.dataset.code
    wx.navigateTo({ url: `/pages/fund-detail/fund-detail?code=${code}` })
  },

  /** 分享 */
  onShareAppMessage() {
    return {
      title: '基金模拟交易 - 100万虚拟资金练手',
      path: '/pages/simulation/simulation'
    }
  }
})
