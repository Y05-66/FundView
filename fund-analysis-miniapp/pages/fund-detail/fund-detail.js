const api = require('../../utils/api')
const { formatReturn, getReturnClass, formatNetAsset, formatPercent, formatMoney, getFundTypeName, getRiskLabel, getGradeDesc } = require('../../utils/format')
const { createRefreshTimer } = require('../../utils/market')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 基金详情页面
 *
 * <p>展示基金的详细信息，包括实时估值、净值走势、收益分析、风险指标、
 * 健康度评分、持仓数据等。</p>
 *
 * <p>数据加载策略：</p>
 * <ul>
 *   <li>使用批量分析接口一次获取收益、风险、健康度数据</li>
 *   <li>实时估值每5秒自动刷新</li>
 *   <li>支持切换净值走势和日收益率的时间周期</li>
 * </ul>
 */
Page({
  behaviors: [themeBehavior],
  data: {
    code: '',
    fundInfo: null,
    estimate: null,
    healthScore: null,
    navPeriod: '1m',
    navData: [],
    navLoading: false,
    dailyPeriod: '1m',
    dailyReturns: [],
    dailyLoading: false,
    performance: null,
    riskMetrics: null,
    holdings: [],
    holdingsLoading: false,
    isWatchlisted: false,
    loading: false,
    netAssetText: '-',
    totalSharesText: '-',
    periods: [
      { value: '1m', label: '近1月' },
      { value: '3m', label: '近3月' },
      { value: '6m', label: '近6月' },
      { value: '1y', label: '近1年' },
      { value: 'all', label: '全部' }
    ],
    performanceItems: [],
    riskItems: [],
    ecNav: { onInit: function() {} },
    ecAllocation: { onInit: function() {} },
    ecDrawdown: { onInit: function() {} },
    // 基金经理
    managers: [],
    // 持仓分布
    topHoldings: [],
    allocationData: [],
    COLORS: ['#f5222d', '#faad14', '#52c41a', '#4f8eff', '#a855f7', '#ec4899', '#14b8a6', '#f97316', '#06b6d4', '#8b5cf6'],
    // 回撤数据
    drawdownPeriod: '1y',
    drawdownData: [],
    drawdownLoading: false,
    drawdownPeriods: [
      { value: '3m', label: '近3月' },
      { value: '6m', label: '近6月' },
      { value: '1y', label: '近1年' },
      { value: '3y', label: '近3年' }
    ],
    // 持仓管理相关数据
    currentHoldingAmount: '-',
    currentHoldingNav: '-',
    currentMarketValue: '-',
    holdingProfit: '-',
    profitClass: '',
    holdingStatus: '',
    holdingStatusClass: '',
    holdingStatusText: '',
    pendingPurchases: [],
    autoInvestInfo: null
  },

  onLoad(options) {
    const code = options.code
    if (!code) return
    this.setData({ code })
    this.fetchAll()
  },

  onPullDownRefresh() {
    this.fetchAll().finally(() => {
      wx.stopPullDownRefresh()
    })
  },

  // 先清除已有定时器再创建，防止 onShow 重复调用导致多个定时器同时运行
  onShow() {
    if (this.refreshTimer) clearInterval(this.refreshTimer)
    const fundName = this.data.fundInfo ? this.data.fundInfo.fundName : ''
    this.refreshTimer = createRefreshTimer(() => {
      this.fetchEstimate()
    }, 5000, fundName)
  },

  onHide() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
  },

  // 页面卸载时清理定时器和所有 ECharts 实例，防止内存泄漏
  onUnload() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
    if (this.navChart) { this.navChart.dispose(); this.navChart = null }
    if (this.allocationChart) { this.allocationChart.dispose(); this.allocationChart = null }
    if (this.drawdownChart) { this.drawdownChart.dispose(); this.drawdownChart = null }
  },

  /**
   * 并发加载基金详情页所有数据
   * 包括：估值、自选状态、净值走势、日收益率、批量分析、持仓、回撤、基金基本信息
   * @returns {Promise} 基金基本信息请求的 Promise（用于下拉刷新结束判断）
   */
  fetchAll() {
    this.setData({ loading: true })
    const code = this.data.code

    this.fetchEstimate().then(() => this.checkWatchlistStatus())
    this.fetchNav()
    this.fetchDailyReturns()
    this.fetchBatchAnalysis()
    this.fetchHoldings()
    this.fetchDrawdown()

    return api.getFundDetail(code).then(res => {
      const info = { ...res, fundTypeName: getFundTypeName(res.fundType) }
      this.setData({
        fundInfo: info,
        managers: res.managers || [],
        netAssetText: formatNetAsset(res.netAsset),
        totalSharesText: formatNetAsset(res.totalShares),
        loading: false
      })
      wx.setNavigationBarTitle({ title: res.fundName || '基金详情' })
    }).catch(() => { this.setData({ loading: false }) })
  },

  /**
   * 批量获取收益、风险、健康度数据（一次请求）
   * 失败时降级为三个独立串行请求
   */
  fetchBatchAnalysis() {
    api.getBatchAnalysis(this.data.code).then(res => {
      // 处理收益数据
      if (res.performance) {
        const perf = res.performance
        const perfItems = [
          { key: 'return1w', label: '近1周', value: formatReturn(perf.return1w), colorClass: getReturnClass(perf.return1w) },
          { key: 'return1m', label: '近1月', value: formatReturn(perf.return1m), colorClass: getReturnClass(perf.return1m) },
          { key: 'return3m', label: '近3月', value: formatReturn(perf.return3m), colorClass: getReturnClass(perf.return3m) },
          { key: 'return6m', label: '近6月', value: formatReturn(perf.return6m), colorClass: getReturnClass(perf.return6m) },
          { key: 'return1y', label: '近1年', value: formatReturn(perf.return1y), colorClass: getReturnClass(perf.return1y) },
          { key: 'annualizedReturn', label: '年化收益', value: formatReturn(perf.annualizedReturn), colorClass: getReturnClass(perf.annualizedReturn) }
        ]
        this.setData({ performance: perf, performanceItems: perfItems })
      }
      // 处理风险数据
      if (res.risk) {
        const risk = res.risk
        const riskItems = [
          { key: 'volatility', label: '波动率', value: formatPercent(risk.volatility), colorClass: '' },
          { key: 'maxDrawdown', label: '最大回撤', value: formatPercent(risk.maxDrawdown), colorClass: 'text-fall' },
          { key: 'sharpeRatio', label: '夏普比率', value: formatMoney(risk.sharpeRatio), colorClass: '' },
          { key: 'beta', label: 'Beta', value: formatMoney(risk.beta), colorClass: '' },
          { key: 'alpha', label: 'Alpha', value: formatPercent(risk.alpha), colorClass: '' },
          { key: 'riskRating', label: '风险等级', value: getRiskLabel(risk.riskRating), colorClass: '' }
        ]
        this.setData({ riskMetrics: risk, riskItems: riskItems })
      }
      // 处理健康评分
      if (res.healthScore) {
        this.setData({
          healthScore: {
            ...res.healthScore,
            gradeDesc: getGradeDesc(res.healthScore.grade)
          }
        })
      }
    }).catch(() => {
      // 降级：串行请求
      this.fetchPerformance()
      this.fetchRiskMetrics()
      this.fetchHealthScore()
    })
  },

  /** 获取基金实时估值数据 */
  fetchEstimate() {
    return api.getFundEstimate(this.data.code).then(res => {
      this.setData({ estimate: res })
    }).catch(() => { console.warn('估值数据加载失败') })
  },

  /** 获取基金净值走势数据并渲染图表 */
  fetchNav() {
    this.setData({ navLoading: true })
    const startDate = this.getStartDate(this.data.navPeriod)
    api.getFundNav(this.data.code, { size: 200, startDate }).then(res => {
      const records = res.records || []
      this.setData({ navData: records.reverse(), navLoading: false })
      this.renderNavChart(records)
    }).catch(() => { this.setData({ navLoading: false }) })
  },

  /** 获取基金日收益率列表 */
  fetchDailyReturns() {
    this.setData({ dailyLoading: true })
    const startDate = this.getStartDate(this.data.dailyPeriod)
    api.getFundNav(this.data.code, { size: 30, startDate }).then(res => {
      const list = (res.records || []).map(item => ({
        ...item,
        returnText: formatReturn(item.dailyReturn),
        returnClass: getReturnClass(item.dailyReturn)
      }))
      this.setData({ dailyReturns: list, dailyLoading: false })
    }).catch(() => { this.setData({ dailyLoading: false }) })
  },

  /** 获取收益分析数据（降级方案，批量接口失败时使用） */
  fetchPerformance() {
    api.getPerformance(this.data.code).then(res => {
      const items = [
        { key: 'return1w', label: '近1周', value: formatReturn(res.return1w), colorClass: getReturnClass(res.return1w) },
        { key: 'return1m', label: '近1月', value: formatReturn(res.return1m), colorClass: getReturnClass(res.return1m) },
        { key: 'return3m', label: '近3月', value: formatReturn(res.return3m), colorClass: getReturnClass(res.return3m) },
        { key: 'return6m', label: '近6月', value: formatReturn(res.return6m), colorClass: getReturnClass(res.return6m) },
        { key: 'return1y', label: '近1年', value: formatReturn(res.return1y), colorClass: getReturnClass(res.return1y) },
        { key: 'annualizedReturn', label: '年化收益', value: formatReturn(res.annualizedReturn), colorClass: getReturnClass(res.annualizedReturn) }
      ]
      this.setData({ performance: res, performanceItems: items })
    }).catch(() => { console.warn('业绩数据加载失败') })
  },

  /** 获取风险指标数据（降级方案，批量接口失败时使用） */
  fetchRiskMetrics() {
    api.getRiskMetrics(this.data.code).then(res => {
      const items = [
        { key: 'volatility', label: '波动率', value: formatPercent(res.volatility) },
        { key: 'maxDrawdown', label: '最大回撤', value: formatPercent(res.maxDrawdown), colorClass: 'text-fall' },
        { key: 'sharpeRatio', label: '夏普比率', value: formatMoney(res.sharpeRatio) },
        { key: 'beta', label: 'Beta', value: formatMoney(res.beta) },
        { key: 'alpha', label: 'Alpha', value: formatPercent(res.alpha) },
        { key: 'riskRating', label: '风险等级', value: getRiskLabel(res.riskRating) }
      ]
      this.setData({ riskMetrics: res, riskItems: items })
    }).catch(() => { console.warn('风险数据加载失败') })
  },

  /** 获取健康度评分数据（降级方案，批量接口失败时使用） */
  fetchHealthScore() {
    api.getHealthScore(this.data.code).then(res => {
      this.setData({
        healthScore: {
          ...res,
          gradeDesc: getGradeDesc(res.grade)
        }
      })
    }).catch(() => { console.warn('健康度数据加载失败') })
  },

  /**
   * 获取基金持仓数据
   *
   * <p>注意事项：</p>
   * <ul>
   *   <li>股票 logo 从后端 API 加载：/api/v1/admin/stock-logo/{stockCode}</li>
   *   <li>小程序必须配置正确的局域网 IP（运行 sync-server.js），不能使用 127.0.0.1</li>
   *   <li>如果 logo 加载失败，自动回退显示股票名称首字符</li>
   * </ul>
   */
  fetchHoldings() {
    this.setData({ holdingsLoading: true })
    api.getFundHoldingsWithQuotes(this.data.code).then(res => {
      const app = getApp()
      const baseUrl = app.globalData.baseUrl.replace('/api/v1', '')
      const list = (res || []).slice(0, 20).map(item => ({
        ...item,
        changeText: formatReturn(item.changePct),
        changeClass: getReturnClass(item.changePct),
        ratioText: formatPercent(item.holdingRatio),
        ratioPercent: Math.min(100, (item.holdingRatio || 0) * 5),
        logoUrl: baseUrl + '/api/v1/admin/stock-logo/' + item.stockCode
      }))
      this.setData({ holdings: list, holdingsLoading: false })

      // 计算持仓分布（Top 10）
      const topHoldings = list.slice(0, 10).map((item, index) => ({
        ...item,
        color: this.data.COLORS[index % this.data.COLORS.length]
      }))
      this.setData({ topHoldings })
      this.renderAllocationChart(topHoldings)
    }).catch(() => { this.setData({ holdingsLoading: false }) })
  },

  /**
   * 渲染持仓分布饼图
   */
  renderAllocationChart(holdings) {
    if (!holdings || holdings.length === 0) return
    try {
      if (this.allocationChart) { this.allocationChart.dispose(); this.allocationChart = null }
      const echarts = require('../../ec-canvas/echarts')
      const data = holdings.map(h => ({
        name: h.stockName,
        value: h.holdingRatio || 0,
        itemStyle: { color: h.color }
      }))

      // 计算其他持仓
      const topRatio = data.reduce((sum, d) => sum + d.value, 0)
      if (topRatio < 100) {
        data.push({
          name: '其他',
          value: 100 - topRatio,
          itemStyle: { color: 'rgba(255,255,255,0.1)' }
        })
      }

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

  /**
   * 获取回撤数据
   */
  fetchDrawdown() {
    this.setData({ drawdownLoading: true })
    const daysMap = { '3m': 90, '6m': 180, '1y': 365, '3y': 1095 }
    const days = daysMap[this.data.drawdownPeriod] || 365

    api.getDrawdownData(this.data.code, days).then(res => {
      const data = res || []
      this.setData({ drawdownData: data, drawdownLoading: false })
      this.renderDrawdownChart(data)
    }).catch(() => {
      this.setData({ drawdownLoading: false })
    })
  },

  /**
   * 渲染回撤走势图
   */
  renderDrawdownChart(data) {
    if (!data || data.length === 0) return
    try {
      if (this.drawdownChart) { this.drawdownChart.dispose(); this.drawdownChart = null }
      const echarts = require('../../ec-canvas/echarts')
      const dates = data.map(d => d.navDate)
      const values = data.map(d => Number(d.drawdown))

      this.setData({
        ecDrawdown: {
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            chart.setOption({
              tooltip: {
                trigger: 'axis',
                formatter: '{b}<br/>回撤: {c}%',
                ...require('../../utils/theme').chartTooltipStyle()
              },
              xAxis: { type: 'category', data: dates, ...require('../../utils/theme').chartAxisStyle() },
              yAxis: {
                type: 'value',
                axisLabel: { formatter: '{value}%', ...require('../../utils/theme').chartAxisStyle().axisLabel },
                splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
              },
              series: [{
                type: 'line',
                data: values,
                smooth: true,
                symbol: 'none',
                lineStyle: { color: '#faad14', width: 2 },
                areaStyle: {
                  color: {
                    type: 'linear', x: 0, y: 0, x2: 0, y2: 1,
                    colorStops: [
                      { offset: 0, color: 'rgba(250,173,20,0.3)' },
                      { offset: 1, color: 'rgba(250,173,20,0)' }
                    ]
                  }
                }
              }],
              grid: { left: 60, right: 20, top: 20, bottom: 40 }
            })
            this.drawdownChart = chart
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  },

  /**
   * 切换回撤周期
   */
  switchDrawdownPeriod(e) {
    const period = e.currentTarget.dataset.period
    this.setData({ drawdownPeriod: period })
    this.fetchDrawdown()
  },

  /**
   * 股票 logo 加载失败时的兜底处理
   * 标记该持仓 logo 加载失败，并显示股票名称首字符作为替代
   * @param {object} e - 错误事件，dataset 中包含 index 和 name
   */
  onLogoError(e) {
    const index = e.currentTarget.dataset.index
    const name = e.currentTarget.dataset.name || ''
    const ch = name.length > 0 ? name.charAt(0) : '?'
    // 用一个透明1px图片作为兜底，同时设置文本标记
    this.setData({
      ['holdings[' + index + '].logoFailed']: true,
      ['holdings[' + index + '].logoChar']: ch
    })
  },

  /**
   * 检查自选状态
   *
   * <p>检查当前基金是否已在自选列表中，如果是则加载持仓管理信息。</p>
   * <p>游客模式：未登录时跳过自选状态查询，不触发个人化接口。</p>
   */
  checkWatchlistStatus() {
    if (!wx.getStorageSync('token')) return
    api.checkWatchlist(this.data.code).then(res => {
      this.setData({ isWatchlisted: res && res.inWatchlist })
      if (res && res.inWatchlist) {
        this.fetchHoldingInfo()
      }
    }).catch(() => { console.warn('自选状态查询失败') })
  },

  /**
   * 获取持仓管理信息
   *
   * <p>获取当前基金的持仓详情，包括：</p>
   * <ul>
   *   <li>持仓金额和买入净值</li>
   *   <li>当前市值和盈亏（根据最新净值计算）</li>
   *   <li>定投计划信息（如有）</li>
   * </ul>
   */
  fetchHoldingInfo() {
    const code = this.data.code
    api.getWatchlist().then(list => {
      const item = (list || []).find(f => f.fundCode === code)
      if (item) {
        const currentAmount = item.purchaseAmount ? '¥' + Number(item.purchaseAmount).toLocaleString() : '-'
        const currentNav = item.purchaseNav || '-'

        // 计算当前市值和盈亏
        let currentMarketValue = '-'
        let holdingProfit = '-'
        let profitClass = ''

        // 公式：当前市值 = 买入金额 × (当前净值 / 买入净值)
        if (item.purchaseAmount && item.purchaseNav && this.data.estimate && this.data.estimate.nav) {
          const currentNavVal = Number(this.data.estimate.nav)
          const purchaseNav = Number(item.purchaseNav)
          const purchaseAmount = Number(item.purchaseAmount)

          if (purchaseNav > 0 && currentNavVal > 0) {
            const marketValue = purchaseAmount * (currentNavVal / purchaseNav)
            const profit = marketValue - purchaseAmount
            const profitRate = (profit / purchaseAmount * 100).toFixed(2)

            currentMarketValue = '¥' + marketValue.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })
            holdingProfit = (profit >= 0 ? '+' : '') + '¥' + profit.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 }) + ' (' + profitRate + '%)'
            profitClass = profit >= 0 ? 'text-rise' : 'text-fall'
          }
        }

        // 定投信息（包括暂停状态的定投计划）
        let autoInvestInfo = null
        if (item.autoInvestEnabled != null && item.autoInvestEnabled >= 0 && item.autoInvestAmount > 0) {
          autoInvestInfo = {
            enabled: item.autoInvestEnabled === 1,  // true=运行中, false=已暂停
            amount: item.autoInvestAmount,
            amountText: Number(item.autoInvestAmount).toLocaleString(),
            frequency: item.autoInvestFrequency || 'daily',
            frequencyText: this.getFrequencyText(item.autoInvestFrequency || 'daily'),
            lastDate: item.autoInvestLastDate
          }
        }

        this.setData({
          currentHoldingAmount: currentAmount,
          currentHoldingNav: currentNav,
          currentMarketValue: currentMarketValue,
          holdingProfit: holdingProfit,
          profitClass: profitClass,
          autoInvestInfo: autoInvestInfo
        })
      }

      // 获取待确认记录
      this.fetchPendingPurchases()
    }).catch(() => { console.warn('持仓信息加载失败') })
  },

  /**
   * 获取待确认的买入记录
   *
   * <p>买入后需要等待确认（15:00前买入下个交易日确认，15:00后买入下下个交易日确认）。
   * 确认前可以撤销买入操作。</p>
   */
  fetchPendingPurchases() {
    api.getPendingPurchases().then(list => {
      const pendingList = (list || []).map(item => ({
        ...item,
        purchaseAmountText: Number(item.purchaseAmount).toLocaleString()
      }))
      this.setData({ pendingPurchases: pendingList })
    }).catch(() => { console.warn('待确认记录加载失败') })
  },

  /**
   * 获取定投频率文本
   *
   * @param {string} frequency - 定投频率代码
   * @returns {string} 中文显示文本
   */
  getFrequencyText(frequency) {
    const map = {
      'daily': '每天',
      'mon': '每周一',
      'tue': '每周二',
      'wed': '每周三',
      'thu': '每周四',
      'fri': '每周五'
    }
    return map[frequency] || frequency
  },

  /**
   * 显示修改持仓对话框
   *
   * <p>直接修改持仓金额，立即生效，立即计入账户资产。
   * 不需要等待确认，不可撤销。</p>
   */
  showModifyHoldingDialog() {
    const code = this.data.code

    wx.showModal({
      title: '修改持仓',
      content: '输入新的持仓金额（直接生效）',
      editable: true,
      placeholderText: '请输入金额',
      confirmText: '确认修改',
      success: (res) => {
        if (!res.confirm) return
        const val = (res.content || '').trim()
        if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
          wx.showToast({ title: '请输入有效的金额', icon: 'none' })
          return
        }
        api.updateHolding(code, Number(val)).then(() => {
          wx.showToast({ title: '持仓已更新', icon: 'success' })
          this.fetchHoldingInfo()
        }).catch(() => {
          wx.showToast({ title: '更新失败', icon: 'none' })
        })
      }
    })
  },

  /**
   * 显示买入对话框
   *
   * <p>买入基金需要等待确认：</p>
   * <ul>
   *   <li>15:00前买入 → 下个交易日确认</li>
   *   <li>15:00后买入 → 下下个交易日确认</li>
   * </ul>
   * <p>确认前可以撤销买入操作。</p>
   */
  showBuyDialog() {
    const code = this.data.code

    // 先选择买入时间
    wx.showActionSheet({
      itemList: ['15:00前买入（下个交易日确认）', '15:00后买入（下下个交易日确认）'],
      success: (timeRes) => {
        const purchaseTimeType = timeRes.tapIndex === 0 ? 'before_15' : 'after_15'

        // 再输入买入金额
        wx.showModal({
          title: '买入基金',
          content: '输入买入金额',
          editable: true,
          placeholderText: '请输入金额',
          confirmText: '确认买入',
          success: (res) => {
            if (!res.confirm) return
            const val = (res.content || '').trim()
            if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
              wx.showToast({ title: '请输入有效的金额', icon: 'none' })
              return
            }
            api.buyFund(code, Number(val), purchaseTimeType).then(result => {
              wx.showToast({ title: '买入成功，预计' + result.confirmDate + '确认', icon: 'success', duration: 3000 })
              this.fetchHoldingInfo()
            }).catch(() => {
              wx.showToast({ title: '买入失败', icon: 'none' })
            })
          }
        })
      }
    })
  },

  /**
   * 显示定投设置对话框
   *
   * <p>设置定投计划：</p>
   * <ul>
   *   <li>选择定投频率（每天/每周一至周五）</li>
   *   <li>输入每期定投金额</li>
   *   <li>定投在下一个交易日自动扣款（15:00前）</li>
   *   <li>不需要判断三点前/后</li>
   * </ul>
   */
  showAutoInvestDialog() {
    const code = this.data.code

    // 先选择定投频率
    wx.showActionSheet({
      itemList: ['每天', '每周一', '每周二', '每周三', '每周四', '每周五'],
      success: (freqRes) => {
        const frequencies = ['daily', 'mon', 'tue', 'wed', 'thu', 'fri']
        const frequency = frequencies[freqRes.tapIndex]

        // 再输入定投金额
        wx.showModal({
          title: '设置定投',
          content: '输入每期定投金额',
          editable: true,
          placeholderText: '请输入金额',
          confirmText: '开始定投',
          success: (res) => {
            if (!res.confirm) return
            const val = (res.content || '').trim()
            if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
              wx.showToast({ title: '请输入有效的金额', icon: 'none' })
              return
            }
            api.setAutoInvest(code, Number(val), frequency).then(() => {
              wx.showToast({ title: '定投计划已设置', icon: 'success' })
              this.fetchHoldingInfo()
            }).catch(() => {
              wx.showToast({ title: '设置失败', icon: 'none' })
            })
          }
        })
      }
    })
  },

  /**
   * 撤销买入
   *
   * <p>只能撤销待确认的买入操作，撤销后资金将不计入账户资产。</p>
   */
  handleCancelPurchase(e) {
    const id = e.currentTarget.dataset.id
    wx.showModal({
      title: '确认撤销',
      content: '确定要撤销这笔买入吗？撤销后资金将不计入账户资产。',
      confirmText: '确认撤销',
      confirmColor: '#f5222d',
      success: (res) => {
        if (!res.confirm) return
        api.cancelPurchase(id).then(() => {
          wx.showToast({ title: '已撤销', icon: 'success' })
          this.fetchHoldingInfo()
        }).catch(() => {
          wx.showToast({ title: '撤销失败', icon: 'none' })
        })
      }
    })
  },

  /**
   * 切换定投状态（暂停/恢复）
   *
   * <p>暂停后定投计划仍然存在，但不会自动扣款。
   * 恢复后定投计划继续执行。</p>
   */
  toggleAutoInvestStatus() {
    const code = this.data.code
    api.toggleAutoInvest(code).then(() => {
      wx.showToast({ title: this.data.autoInvestInfo.enabled ? '定投已暂停' : '定投已恢复', icon: 'success' })
      this.fetchHoldingInfo()
    }).catch(() => {
      wx.showToast({ title: '操作失败', icon: 'none' })
    })
  },

  /**
   * 取消定投计划
   *
   * <p>删除定投计划后将不再自动扣款，此操作不可撤销。
   * 如需重新设置定投，需要再次点击定投按钮。</p>
   */
  cancelAutoInvestPlan() {
    const code = this.data.code
    wx.showModal({
      title: '确认删除',
      content: '确定要删除定投计划吗？删除后将不再自动扣款。',
      confirmText: '确认删除',
      confirmColor: '#f5222d',
      success: (res) => {
        if (!res.confirm) return
        api.cancelAutoInvest(code).then(() => {
          wx.showToast({ title: '定投计划已删除', icon: 'success' })
          this.fetchHoldingInfo()
        }).catch(() => {
          wx.showToast({ title: '删除失败', icon: 'none' })
        })
      }
    })
  },

  /**
   * 添加/移除自选基金
   *
   * <p>添加时需要选择买入时间和输入买入金额。</p>
   * <p>系统会根据基金类型显示确认规则：</p>
   * <ul>
   *   <li>股票型、混合型、债券型等：T+1（下一个交易日确认）</li>
   *   <li>QDII基金：T+2（下两个交易日确认）</li>
   * </ul>
   */
  toggleWatchlist() {
    const code = this.data.code
    // 游客模式：自选属于个人化功能，需登录后使用
    if (!wx.getStorageSync('token')) {
      wx.showToast({ title: '请先登录后添加自选', icon: 'none' })
      wx.navigateTo({ url: '/pages/login/login' })
      return
    }
    if (this.data.isWatchlisted) {
      // 确认对话框防止误操作
      wx.showModal({
        title: '取消自选',
        content: `确定将 ${this.data.fundInfo.fundName || code} 从自选中移除吗？`,
        confirmText: '移除',
        confirmColor: '#f5222d',
        success: (res) => {
          if (res.confirm) {
            api.removeFromWatchlist(code).then(() => {
              this.setData({ isWatchlisted: false })
              wx.showToast({ title: '已取消自选', icon: 'success' })
            }).catch(() => {
              wx.showToast({ title: '操作失败', icon: 'none' })
            })
          }
        }
      })
    } else {
      // 先选择买入时间
      wx.showActionSheet({
        itemList: ['15:00前买入（按当天净值）', '15:00后买入（按下个交易日净值）'],
        success: (timeRes) => {
          const purchaseTimeType = timeRes.tapIndex === 0 ? 'before_15' : 'after_15'
          const timeDesc = timeRes.tapIndex === 0 ? '当天净值' : '下个交易日净值'

          // 再输入买入金额
          wx.showModal({
            title: '添加到自选',
            content: '按' + timeDesc + '计算，填写模拟买入金额',
            editable: true,
            placeholderText: '例如：10000',
            confirmText: '确定添加',
            success: (res) => {
              if (!res.confirm) return
              const val = (res.content || '').trim()
              if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
                wx.showToast({ title: '请输入有效的金额', icon: 'none' })
                return
              }
              api.addToWatchlist(code, Number(val), purchaseTimeType).then((result) => {
                this.setData({ isWatchlisted: true })
                // 构建成功提示信息
                let msg = '已添加自选'
                if (result) {
                  // 显示确认规则（T+1 或 T+2）
                  if (result.confirmRule) {
                    msg += '，' + result.confirmRule + '确认'
                  }
                  // 显示申购费
                  if (result.fee > 0) {
                    msg += '，申购费' + result.fee + '元'
                  }
                }
                wx.showToast({ title: msg, icon: 'success', duration: 3000 })
              }).catch(() => {
                wx.showToast({ title: '添加失败', icon: 'none' })
              })
            }
          })
        }
      })
    }
  },

  /**
   * 修改持仓
   *
   * <p>功能：</p>
   * <ul>
   *   <li>修改模拟买入金额</li>
   *   <li>设置/修改定投计划（可选）</li>
   *   <li>暂停/恢复/取消定投</li>
   * </ul>
   */
  editPurchaseAmount() {
    const code = this.data.code

    // 先获取当前自选信息
    api.getWatchlist().then(list => {
      const item = (list || []).find(f => f.fundCode === code)
      const currentAmount = item && item.purchaseAmount ? String(item.purchaseAmount) : ''
      const hasAutoInvest = item && item.autoInvestEnabled != null && item.autoInvestEnabled >= 0 && item.autoInvestAmount > 0
      const autoInvestAmount = item && item.autoInvestAmount ? String(item.autoInvestAmount) : ''
      const autoInvestFreq = item && item.autoInvestFrequency ? item.autoInvestFrequency : 'daily'

      // 构建操作选项
      const options = ['修改买入金额']
      if (hasAutoInvest) {
        options.push('修改定投计划')
        options.push(item.autoInvestEnabled === 1 ? '暂停定投' : '恢复定投')
        options.push('取消定投')
      } else {
        options.push('设置定投')
      }

      wx.showActionSheet({
        itemList: options,
        success: (optionRes) => {
          const optionIndex = optionRes.tapIndex
          if (optionIndex === 0) {
            // 修改买入金额
            this._showEditAmountDialog(code, currentAmount)
          } else if (optionIndex === 1) {
            // 设置/修改定投
            this._showAutoInvestDialog(code, autoInvestAmount, autoInvestFreq)
          } else if (optionIndex === 2 && hasAutoInvest) {
            // 暂停/恢复定投
            this._toggleAutoInvest(code)
          } else if (optionIndex === 3 && hasAutoInvest) {
            // 取消定投
            this._cancelAutoInvest(code)
          }
        }
      })
    }).catch(() => {
      // 获取失败时直接修改金额
      this._showEditAmountDialog(code, '')
    })
  },

  /**
   * 显示修改金额对话框
   */
  _showEditAmountDialog(code, currentAmount) {
    wx.showActionSheet({
      itemList: ['15:00前买入（按当天净值）', '15:00后买入（按下个交易日净值）'],
      success: (timeRes) => {
        const purchaseTimeType = timeRes.tapIndex === 0 ? 'before_15' : 'after_15'
        const timeDesc = timeRes.tapIndex === 0 ? '当天净值' : '下个交易日净值'

        wx.showModal({
          title: '修改持仓',
          content: '按' + timeDesc + '计算' + (currentAmount ? '\n当前金额: ' + currentAmount + ' 元' : ''),
          editable: true,
          placeholderText: '输入新的买入金额',
          confirmText: '保存',
          success: (res) => {
            if (!res.confirm) return
            const val = (res.content || '').trim()
            if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
              wx.showToast({ title: '请输入有效的金额', icon: 'none' })
              return
            }
            api.addToWatchlist(code, Number(val), purchaseTimeType).then(() => {
              wx.showToast({ title: '买入金额已更新', icon: 'success' })
              this.fetchEstimate()
            }).catch(() => {
              wx.showToast({ title: '更新失败', icon: 'none' })
            })
          }
        })
      }
    })
  },

  /**
   * 显示定投设置对话框
   */
  _showAutoInvestDialog(code, currentAmount, currentFreq) {
    // 频率选项
    const freqOptions = [
      { value: 'daily', label: '每天' },
      { value: 'mon', label: '每周一' },
      { value: 'tue', label: '每周二' },
      { value: 'wed', label: '每周三' },
      { value: 'thu', label: '每周四' },
      { value: 'fri', label: '每周五' }
    ]
    const freqLabels = freqOptions.map(f => f.label)
    const currentFreqIndex = freqOptions.findIndex(f => f.value === currentFreq)

    // 先选择频率
    wx.showActionSheet({
      itemList: freqLabels,
      success: (freqRes) => {
        const selectedFreq = freqOptions[freqRes.tapIndex]

        // 再输入金额
        wx.showModal({
          title: '定投设置',
          content: '频率: ' + selectedFreq.label + (currentAmount ? '\n当前定投金额: ' + currentAmount + ' 元' : ''),
          editable: true,
          placeholderText: '输入每次定投金额',
          confirmText: '设置',
          success: (res) => {
            if (!res.confirm) return
            const val = (res.content || '').trim()
            if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
              wx.showToast({ title: '请输入有效的金额', icon: 'none' })
              return
            }
            api.setAutoInvest(code, Number(val), selectedFreq.value).then(() => {
              wx.showToast({ title: '定投已设置', icon: 'success' })
            }).catch(() => {
              wx.showToast({ title: '设置失败', icon: 'none' })
            })
          }
        })
      }
    })
  },

  /**
   * 暂停/恢复定投
   */
  _toggleAutoInvest(code) {
    api.toggleAutoInvest(code).then(() => {
      wx.showToast({ title: '操作成功', icon: 'success' })
    }).catch(() => {
      wx.showToast({ title: '操作失败', icon: 'none' })
    })
  },

  /**
   * 取消定投
   */
  _cancelAutoInvest(code) {
    wx.showModal({
      title: '取消定投',
      content: '确定要取消定投计划吗？',
      success: (res) => {
        if (res.confirm) {
          api.cancelAutoInvest(code).then(() => {
            wx.showToast({ title: '定投已取消', icon: 'success' })
          }).catch(() => {
            wx.showToast({ title: '取消失败', icon: 'none' })
          })
        }
      }
    })
  },

  /** 手动触发从后端采集最新持仓数据 */
  collectHoldings() {
    wx.showLoading({ title: '获取中...' })
    api.collectHoldings(this.data.code).then(() => {
      wx.hideLoading()
      wx.showToast({ title: '获取成功', icon: 'success' })
      this.fetchHoldings()
    }).catch(() => { wx.hideLoading() })
  },

 /** 刷新持仓列表 */
  refreshHoldings() {
    this.fetchHoldings()
  },

  /**
   * 切换净值走势的时间周期
   * @param {object} e - 点击事件，dataset.period 为周期值（1m/3m/6m/1y/all）
   */
  switchNavPeriod(e) {
    const period = e.currentTarget.dataset.period
    this.setData({ navPeriod: period })
    this.fetchNav()
  },

  /**
   * 切换日收益率列表的时间周期
   * @param {object} e - 点击事件，dataset.period 为周期值
   */
  switchDailyPeriod(e) {
    const period = e.currentTarget.dataset.period
    this.setData({ dailyPeriod: period })
    this.fetchDailyReturns()
  },

  /**
   * 根据周期代码计算起始日期
   * @param {string} period - 周期代码：'1m'(1月) / '3m'(3月) / '6m'(6月) / '1y'(1年) / 'all'(10年)
   * @returns {string} 格式为 'YYYY-MM-DD' 的起始日期
   */
  getStartDate(period) {
    const now = new Date()
    const map = {
      '1m': () => { now.setMonth(now.getMonth() - 1) },
      '3m': () => { now.setMonth(now.getMonth() - 3) },
      '6m': () => { now.setMonth(now.getMonth() - 6) },
      '1y': () => { now.setFullYear(now.getFullYear() - 1) },
      'all': () => { now.setFullYear(now.getFullYear() - 10) }
    }
    if (map[period]) map[period]()
    // 使用本地时间而非 UTC，避免凌晨时段日期偏移
    const y = now.getFullYear()
    const m = String(now.getMonth() + 1).padStart(2, '0')
    const d = String(now.getDate()).padStart(2, '0')
    return `${y}-${m}-${d}`
  },

  /**
   * 渲染净值走势折线图
   * @param {Array<{navDate: string, unitNav: string}>} data - 净值数据数组
   */
  renderNavChart(data) {
    if (!data || data.length === 0) return
    try {
      if (this.navChart) { this.navChart.dispose(); this.navChart = null }
      const echarts = require('../../ec-canvas/echarts')
      this.setData({
        ecNav: {
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            const dates = data.map(d => d.navDate)
            const values = data.map(d => parseFloat(d.unitNav))
            const minVal = Math.min(...values) * 0.998
            const maxVal = Math.max(...values) * 1.002
            chart.setOption({
              tooltip: { trigger: 'axis', ...require('../../utils/theme').chartTooltipStyle() },
              xAxis: { type: 'category', data: dates, ...require('../../utils/theme').chartAxisStyle() },
              yAxis: { type: 'value', min: minVal, max: maxVal, ...require('../../utils/theme').chartAxisStyle() },
              series: [{
                type: 'line', data: values, smooth: true, symbol: 'none',
                lineStyle: { color: '#4f8eff', width: 2 },
                areaStyle: { color: { type: 'linear', x: 0, y: 0, x2: 0, y2: 1, colorStops: [
                  { offset: 0, color: 'rgba(79,142,255,0.3)' },
                  { offset: 1, color: 'rgba(79,142,255,0)' }
                ]}}
              }],
              grid: { left: 60, right: 20, top: 20, bottom: 40 }
            })
            canvas.setChart(chart)
            this.navChart = chart
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  },

  /** 跳转到健康度评分详情页 */
  goHealthScore() {
    wx.navigateTo({ url: '/pages/health-score/health-score?code=' + this.data.code })
  },

  /**
   * 跳转到定投计算器
   */
  goDcaCalculator() {
    wx.navigateTo({ url: '/pages/dca-calculator/dca-calculator?code=' + this.data.code })
  },

  /**
   * 跳转到基金诊断
   */
  goDiagnosis() {
    wx.navigateTo({ url: '/pages/fund-diagnosis/fund-diagnosis?code=' + this.data.code })
  },

  /**
   * 跳转到风格漂移
   */
  goStyleDrift() {
    wx.navigateTo({ url: '/pages/style-drift/style-drift?code=' + this.data.code })
  },

  /**
   * 跳转到业绩归因
   */
  goAttribution() {
    wx.navigateTo({ url: '/pages/attribution/attribution?code=' + this.data.code })
  },

  /**
   * 跳转到持仓穿透
   */
  goPenetration() {
    wx.navigateTo({ url: '/pages/penetration/penetration?code=' + this.data.code })
  }
})