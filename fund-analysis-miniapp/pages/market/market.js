/**
 * 大盘指数行情页面
 *
 * 展示主要市场指数的实时行情报价，支持 K 线图查看和周期切换。
 * 数据每 5 秒自动刷新，页面显示时启动定时器，隐藏/卸载时清理。
 *
 * 主要功能：
 * - 市场指数实时报价列表（上证、深证、创业板等）
 * - 指数 K 线走势图（含成交量柱状图）
 * - K 线周期切换（1月/3月/6月/1年）
 * - 5 秒自动刷新实时数据
 * - 跳转到大宗商品行情页
 */
const { getMarketIndices, getMarketIndexKline } = require('../../utils/api')
const { formatMoney, formatChange, formatAmt, getReturnClass } = require('../../utils/format')
const { createRefreshTimer } = require('../../utils/market')

Page({
  data: {
    indices: [],
    selectedCode: '',
    selectedName: '',
    klinePeriod: '30',
    klinePeriods: [
      { value: '30', label: '1月' },
      { value: '90', label: '3月' },
      { value: '180', label: '6月' },
      { value: '365', label: '1年' }
    ],
    loading: false,
    ecKline: { onInit: function() {} }
  },

  onLoad() {
    this.fetchIndices()
  },

  onPullDownRefresh() {
    this.fetchIndices().finally(() => {
      wx.stopPullDownRefresh()
    })
  },

  onShow() {
    if (this.refreshTimer) clearInterval(this.refreshTimer)
    this.refreshTimer = createRefreshTimer(() => {
      this.fetchIndices()
    }, 5000)
  },

  onHide() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
  },

  // 清理定时器和 K 线图 ECharts 实例
  onUnload() {
    if (this.refreshTimer) { clearInterval(this.refreshTimer); this.refreshTimer = null }
    if (this.klineChart) { this.klineChart.dispose(); this.klineChart = null }
  },

  goCommodities() {
    wx.navigateTo({ url: '/pages/commodities/commodities' })
  },

  fetchIndices() {
    this.setData({ loading: true })
    return getMarketIndices().then(res => {
      const list = (res || []).map(item => ({
        name: item.name,
        code: item.secid || item.code,
        price: formatMoney(item.price || item.currentPrice),
        changePct: parseFloat(item.changePct || item.changeRate || 0),
        changeAmt: parseFloat(item.changeAmt || 0)
      }))
      this.setData({ indices: list, loading: false })
      if (list.length > 0 && !this.data.selectedCode) {
        this.onSelectIndex({ detail: { code: list[0].code, name: list[0].name } })
      }
    }).catch(() => { this.setData({ loading: false }) })
  },

  onSelectIndex(e) {
    const { code, name } = e.detail
    this.setData({ selectedCode: code, selectedName: name })
    this.fetchKline()
  },

  switchKlinePeriod(e) {
    this.setData({ klinePeriod: e.currentTarget.dataset.period })
    this.fetchKline()
  },

  fetchKline() {
    if (!this.data.selectedCode) return
    getMarketIndexKline(this.data.selectedCode, { days: parseInt(this.data.klinePeriod) }).then(res => {
      this.renderKlineChart(res || [])
    }).catch(() => { console.warn('K线数据加载失败') })
  },

  renderKlineChart(data) {
    if (!data || data.length === 0) return
    try {
      if (this.klineChart) { this.klineChart.dispose(); this.klineChart = null }
      const echarts = require('../../ec-canvas/echarts')
      const dates = data.map(d => d.date)
      const closePrices = data.map(d => parseFloat(d.close || d.price))
      const volumes = data.map(d => parseFloat(d.volume || 0))

      this.setData({
        ecKline: {
          disableTouch: true,
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            const theme = require('../../utils/theme')
            chart.setOption({
              tooltip: { show: false },
              grid: [
                { left: 50, right: 20, top: 20, height: '55%' },
                { left: 50, right: 20, top: '75%', height: '15%' }
              ],
              xAxis: [
                { type: 'category', data: dates, gridIndex: 0, ...theme.chartAxisStyle() },
                { type: 'category', data: dates, gridIndex: 1, ...theme.chartAxisStyle() }
              ],
              yAxis: [
                { type: 'value', gridIndex: 0, ...theme.chartAxisStyle() },
                { type: 'value', gridIndex: 1, ...theme.chartAxisStyle(), splitNumber: 2 }
              ],
              series: [
                {
                  type: 'line', data: closePrices, xAxisIndex: 0, yAxisIndex: 0,
                  smooth: true, symbol: 'none',
                  lineStyle: { color: '#4f8eff', width: 2 },
                  areaStyle: { color: { type: 'linear', x: 0, y: 0, x2: 0, y2: 1, colorStops: [
                    { offset: 0, color: 'rgba(79,142,255,0.3)' },
                    { offset: 1, color: 'rgba(79,142,255,0)' }
                  ]}}
                },
                {
                  type: 'bar', data: volumes, xAxisIndex: 1, yAxisIndex: 1,
                  itemStyle: {
                    color: function(params) {
                      const idx = params.dataIndex
                      return idx > 0 && closePrices[idx] >= closePrices[idx-1] ? '#f5222d' : '#52c41a'
                    }
                  }
                }
              ]
            })
            this.klineChart = chart
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  }
})
