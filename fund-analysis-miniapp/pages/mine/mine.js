/**
 * 我的（个人中心）页面
 *
 * 用户个人中心页面，展示登录状态、自选组合分析、收益日历，
 * 并提供主题切换、服务器配置、基金筛选器等功能入口。
 *
 * 主要功能：
 * - 用户登录/退出和头像展示
 * - 自选基金组合分析（资产配置饼图、加权收益率、总资产/总盈亏）
 * - 收益日历（月度每日收益可视化、月份切换）
 * - 主题一键切换（9 种主题循环切换）
 * - 服务器地址自动发现和手动配置
 * - 功能入口导航（筛选器、市场温度计、行业轮动、模拟交易、预警管理、设置）
 */
const app = getApp()
const { autoDiscover } = require('../../utils/discovery')
const { getTheme, setTheme, THEMES, getNextTheme } = require('../../utils/theme')
const { getProfile, getWatchlistProfitCalendar, getWatchlist, getWatchlistEstimates } = require('../../utils/api')
const { formatReturn, getReturnClass } = require('../../utils/format')

Page({
  data: {
    isLoggedIn: false,
    userInfo: {},
    serverIp: '',
    discovering: false,
    theme: 'deep-blue',
    themeLabel: '深色模式',
    themeIcon: '🌙',
    // 收益日历
    calendarYear: new Date().getFullYear(),
    calendarMonth: new Date().getMonth() + 1,
    calendarDays: {},
    monthProfit: '0.00',
    monthProfitRate: '0.00',
    monthProfitClass: '',
    weekdays: ['日', '一', '二', '三', '四', '五', '六'],
    calendarCells: [],
    calendarLoading: false,
    // 组合分析
    watchlist: [],
    totalAsset: '-',
    totalProfit: '-',
    totalProfitClass: '',
    allocationData: [],
    portfolioRisk: null,
    ecAllocation: { onInit: function() {} },
    COLORS: ['#f5222d', '#faad14', '#52c41a', '#4f8eff', '#a855f7', '#ec4899', '#14b8a6']
  },

  onShow() {
    this.updateServerStatus()
    this.applyTheme()
    if (app.globalData.token) {
      this.setData({ isLoggedIn: true })
      // 先用缓存立即显示（含头像）
      const cached = app.globalData.userInfo || wx.getStorageSync('userInfo')
      if (cached && cached.username) {
        this.setData({ userInfo: this._fixAvatarUrl(cached) })
      }
      // 从 API 获取最新数据
      getProfile().then(res => {
        if (res && res.username) {
          const fixed = this._fixAvatarUrl(res)
          // 合并：保留缓存中的头像（API 可能不返回 avatarUrl）
          if (!fixed.avatarUrl && cached && cached.avatarUrl) {
            fixed.avatarUrl = cached.avatarUrl
          }
          app.globalData.userInfo = fixed
          wx.setStorageSync('userInfo', fixed)
          this.setData({ userInfo: fixed })
        }
      }).catch(err => {
        console.error('mine: 获取用户信息失败', err)
      })
      // 获取收益日历
      this.fetchCalendar()
      // 获取组合分析数据
      this.fetchPortfolio()
    } else {
      this.setData({ isLoggedIn: false, userInfo: {} })
    }
  },

  _fixAvatarUrl(user) {
    if (!user) return user
    if (user.avatarUrl && !user.avatarUrl.startsWith('http')) {
      return { ...user, avatarUrl: app.globalData.baseUrl.replace(/\/api\/v1$/, '') + user.avatarUrl }
    }
    return user
  },

  applyTheme() {
    const theme = getTheme()
    const t = THEMES[theme]
    this.setData({
      theme,
      themeLabel: t.label,
      themeIcon: t.icon
    })
  },

  onToggleTheme() {
    const next = getNextTheme()
    setTheme(next)
    const t = THEMES[next]
    this.setData({
      theme: next,
      themeLabel: t.label,
      themeIcon: t.icon
    })
    wx.showToast({ title: '已切换为' + t.label, icon: 'none' })
  },

  updateServerStatus() {
    const baseUrl = app.globalData.baseUrl || ''
    const match = baseUrl.match(/https?:\/\/([^/:]+)/)
    if (match) {
      this.setData({ serverIp: match[1] })
    }
  },

  goLogin() {
    wx.navigateTo({ url: '/pages/login/login' })
  },

  /**
   * 游客模式：个人化功能需登录，未登录时提示并跳转登录页
   * @returns {boolean} 是否已登录
   */
  requireLogin() {
    if (wx.getStorageSync('token')) return true
    wx.showToast({ title: '请先登录后使用', icon: 'none' })
    wx.navigateTo({ url: '/pages/login/login' })
    return false
  },

  goProfile() {
    if (!this.requireLogin()) return
    wx.navigateTo({ url: '/pages/profile/profile' })
  },

  goSettings() {
    wx.navigateTo({ url: '/pages/settings/settings' })
  },

  goScreener() {
    wx.navigateTo({ url: '/pages/screener/screener' })
  },

  goAiPicks() {
    if (!this.requireLogin()) return
    wx.navigateTo({ url: '/pages/ai-fund-picks/ai-fund-picks' })
  },

  goThermometer() {
    wx.navigateTo({ url: '/pages/thermometer/thermometer' })
  },

  goSectorRotation() {
    wx.navigateTo({ url: '/pages/sector-rotation/sector-rotation' })
  },

  goSimulation() {
    if (!this.requireLogin()) return
    wx.navigateTo({ url: '/pages/simulation/simulation' })
  },

  goAlerts() {
    if (!this.requireLogin()) return
    wx.navigateTo({ url: '/pages/alerts/alerts' })
  },

  async onAutoDiscover() {
    this.setData({ discovering: true })
    wx.showLoading({ title: '正在搜索服务器...' })

    const server = await autoDiscover()

    wx.hideLoading()
    this.setData({ discovering: false })

    if (server) {
      app.globalData.baseUrl = server.baseUrl
      const isDomain = server.ip.includes('ngrok') || server.ip.includes('.com') || server.ip.includes('.cn') || server.ip.includes('.app')
      wx.setStorageSync('serverConfig', { ip: server.ip, port: server.port, isDomain })
      this.setData({ serverIp: server.ip })
      wx.showToast({ title: '发现服务器: ' + server.ip, icon: 'success' })
    } else {
      wx.showToast({ title: '未发现服务器', icon: 'none' })
    }
  },

  onResetServer() {
    wx.showModal({
      title: '重置服务器',
      content: '清除保存的服务器配置，下次启动时自动搜索',
      success: (res) => {
        if (res.confirm) {
          wx.removeStorageSync('serverConfig')
          this.setData({ serverIp: '' })
          wx.showToast({ title: '已重置', icon: 'success' })
        }
      }
    })
  },

  handleLogout() {
    wx.showModal({
      title: '确认退出',
      content: '确定要退出登录吗？',
      success: (res) => {
        if (res.confirm) {
          wx.removeStorageSync('token')
          wx.removeStorageSync('userInfo')
          app.globalData.token = ''
          app.globalData.userInfo = null
          this.setData({
            isLoggedIn: false,
            userInfo: {}
          })
          wx.showToast({ title: '已退出', icon: 'success' })
        }
      }
    })
  },

  // ========== 收益日历 ==========

  /**
   * 获取收益日历数据
   */
  async fetchCalendar() {
    this.setData({ calendarLoading: true })
    try {
      const res = await getWatchlistProfitCalendar(this.data.calendarYear, this.data.calendarMonth)
      if (res) {
        const totalProfit = Number(res.totalProfit || 0)
        const totalProfitRate = Number(res.totalProfitRate || 0)
        this.setData({
          calendarDays: res.days || {},
          monthProfit: (totalProfit >= 0 ? '+' : '') + totalProfit.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
          monthProfitRate: (totalProfitRate >= 0 ? '+' : '') + totalProfitRate.toFixed(2) + '%',
          monthProfitClass: totalProfit >= 0 ? 'text-rise' : 'text-fall'
        })
        this.buildCalendarCells()
      }
    } catch (e) {
      console.error('获取收益日历失败', e)
    } finally {
      this.setData({ calendarLoading: false })
    }
  },

  /**
   * 构建日历单元格
   */
  buildCalendarCells() {
    const year = this.data.calendarYear
    const month = this.data.calendarMonth
    const firstDay = new Date(year, month - 1, 1).getDay()
    const daysInMonth = new Date(year, month, 0).getDate()
    const days = this.data.calendarDays
    const cells = []

    // 前面的空白
    for (let i = 0; i < firstDay; i++) {
      cells.push({ day: '', empty: true, cls: '' })
    }

    // 每一天
    for (let d = 1; d <= daysInMonth; d++) {
      const dateStr = `${year}-${String(month).padStart(2, '0')}-${String(d).padStart(2, '0')}`
      const dayData = days[dateStr]
      const cell = { day: d, empty: false, cls: '', profitText: '' }

      if (dayData && dayData.hasData) {
        const profitRate = Number(dayData.profitRate || 0)
        cell.profitText = (profitRate >= 0 ? '+' : '') + profitRate.toFixed(2) + '%'
        cell.cls = profitRate >= 0 ? 'rise' : 'fall'
      } else {
        cell.cls = 'none'
      }

      cells.push(cell)
    }

    this.setData({ calendarCells: cells })
  },

  /**
   * 日期选择器变更事件
   *
   * <p>用户点击年月后弹出系统日期选择器，选择后自动刷新日历。</p>
   */
  onDateChange(e) {
    const value = e.detail.value // 格式: "2026-06"
    const parts = value.split('-')
    const calendarYear = parseInt(parts[0])
    const calendarMonth = parseInt(parts[1])
    this.setData({ calendarYear, calendarMonth })
    this.fetchCalendar()
  },

  // ========== 组合分析 ==========

  /**
   * 获取组合分析数据
   */
  async fetchPortfolio() {
    try {
      const [watchlistRes, estimatesRes] = await Promise.all([
        getWatchlist(),
        getWatchlistEstimates()
      ])

      const watchlist = watchlistRes || []
      const estimates = estimatesRes || {}

      if (watchlist.length === 0) {
        this.setData({ watchlist: [] })
        return
      }

      // 计算总资产和总盈亏
      let totalAsset = 0
      let totalProfit = 0
      const typeMap = {}
      const typeNames = { 1: '股票型', 2: '混合型', 3: '债券型', 4: '货币型', 5: '另类投资', 6: 'FOF', 7: 'QDII', 8: '美股基金' }

      for (const fund of watchlist) {
        const est = estimates[fund.fundCode] || {}
        const amount = Number(est.currentValue) || Number(fund.purchaseAmount) || 0
        const profit = Number(est.profitLoss) || 0

        totalAsset += amount
        totalProfit += profit

        // 按类型统计
        const type = fund.fundType || 2
        if (!typeMap[type]) {
          typeMap[type] = { type, typeName: typeNames[type] || '其他', amount: 0 }
        }
        typeMap[type].amount += amount
      }

      // 计算资产配置
      const allocationData = Object.values(typeMap)
        .map((item, index) => ({
          ...item,
          percentage: totalAsset > 0 ? ((item.amount / totalAsset) * 100).toFixed(1) : '0',
          color: this.data.COLORS[index % this.data.COLORS.length]
        }))
        .sort((a, b) => b.amount - a.amount)

      // 计算组合风险指标
      let weightedReturn = 0
      let totalWeight = 0
      for (const fund of watchlist) {
        const est = estimates[fund.fundCode] || {}
        const amount = Number(est.currentValue) || Number(fund.purchaseAmount) || 0
        const dailyReturn = Number(est.dailyReturn) || 0
        if (amount > 0) {
          weightedReturn += dailyReturn * amount
          totalWeight += amount
        }
      }

      const portfolioReturn = totalWeight > 0 ? weightedReturn / totalWeight : 0

      this.setData({
        watchlist,
        totalAsset: '¥' + totalAsset.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
        totalProfit: (totalProfit >= 0 ? '+' : '') + '¥' + totalProfit.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 }),
        totalProfitClass: totalProfit >= 0 ? 'text-rise' : 'text-fall',
        allocationData,
        portfolioRisk: {
          returnText: formatReturn(portfolioReturn),
          returnClass: getReturnClass(portfolioReturn),
          count: watchlist.length
        }
      })

      // 渲染资产配置饼图
      this.renderAllocationChart(allocationData)
    } catch (e) {
      console.error('获取组合分析数据失败', e)
    }
  },

  /**
   * 渲染资产配置饼图
   */
  renderAllocationChart(allocationData) {
    if (!allocationData || allocationData.length === 0) return
    try {
      if (this.allocationChart) { this.allocationChart.dispose(); this.allocationChart = null }
      const echarts = require('../../ec-canvas/echarts')
      const data = allocationData.map(item => ({
        name: item.typeName,
        value: item.amount,
        itemStyle: { color: item.color }
      }))

      this.setData({
        ecAllocation: {
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            chart.setOption({
              tooltip: {
                trigger: 'item',
                formatter: '{b}: {d}%',
                ...require('../../utils/theme').chartTooltipStyle()
              },
              series: [{
                type: 'pie',
                radius: ['40%', '70%'],
                center: ['50%', '50%'],
                data: data,
                label: { show: false },
                emphasis: {
                  label: { show: true, fontSize: 14, fontWeight: 'bold' }
                }
              }]
            })
            this.allocationChart = chart
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  },

  // 页面卸载时清理 ECharts 实例
  onUnload() {
    if (this.allocationChart) { this.allocationChart.dispose(); this.allocationChart = null }
  }
})