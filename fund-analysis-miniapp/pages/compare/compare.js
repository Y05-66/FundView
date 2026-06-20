const { compareFunds } = require('../../utils/api')
const { formatReturn, getReturnClass, formatPercent, formatMoney } = require('../../utils/format')

const RISK_INDICATORS = [
  { name: '波动率', max: 50 },
  { name: '最大回撤', max: 50 },
  { name: '夏普比率', max: 3 },
  { name: 'Beta', max: 2 }
]

const HEALTH_INDICATORS = [
  { name: '收益能力', max: 100 },
  { name: '风险控制', max: 100 },
  { name: '经理能力', max: 100 },
  { name: '持仓质量', max: 100 },
  { name: '规模适配', max: 100 },
  { name: '费率竞争力', max: 100 }
]

const COLORS = ['#4f8eff', '#f5222d', '#52c41a', '#fa8c16', '#a855f7']

Page({
  data: {
    fundCodes: [],
    inputValue: '',
    compareResult: null,
    perfRows: [],
    loading: false,
    ecRisk: { onInit: function() {} },
    ecHealth: { onInit: function() {} }
  },

  onInput(e) {
    this.setData({ inputValue: e.detail.value })
  },

  addCode() {
    const code = this.data.inputValue.trim()
    if (!code) return
    if (this.data.fundCodes.length >= 5) {
      wx.showToast({ title: '最多5只基金', icon: 'none' })
      return
    }
    if (this.data.fundCodes.includes(code)) {
      wx.showToast({ title: '已添加该基金', icon: 'none' })
      return
    }
    this.setData({
      fundCodes: [...this.data.fundCodes, code],
      inputValue: ''
    })
  },

  removeCode(e) {
    const idx = e.currentTarget.dataset.index
    const codes = [...this.data.fundCodes]
    codes.splice(idx, 1)
    this.setData({ fundCodes: codes })
  },

  handleCompare() {
    const codes = this.data.fundCodes
    if (codes.length < 2) {
      wx.showToast({ title: '至少需要2只基金', icon: 'none' })
      return
    }

    this.setData({ loading: true })
    compareFunds(codes).then(res => {
      const funds = res.funds || []
      const perfRows = this.buildPerfRows(funds)
      this.setData({
        compareResult: res,
        perfRows: perfRows,
        loading: false
      })
      this.renderRiskRadar(funds)
      this.renderHealthRadar(funds)
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  buildPerfRows(funds) {
    const metrics = [
      { label: '近1周', key: 'return1w' },
      { label: '近1月', key: 'return1m' },
      { label: '近3月', key: 'return3m' },
      { label: '近1年', key: 'return1y' },
      { label: '年化收益', key: 'annualizedReturn' }
    ]
    return metrics.map(m => ({
      label: m.label,
      values: funds.map(f => formatReturn(f.performance && f.performance[m.key])),
      classes: funds.map(f => getReturnClass(f.performance && f.performance[m.key]))
    }))
  },

  renderRiskRadar(funds) {
    try {
      const echarts = require('../../ec-canvas/echarts')
      this.setData({
        ecRisk: {
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            const series = funds.map((f, i) => {
              const rm = f.riskMetrics || {}
              return {
                name: f.fundCode,
                value: [
                  Math.abs(parseFloat(rm.volatility) || 0),
                  Math.abs(parseFloat(rm.maxDrawdown) || 0),
                  Math.abs(parseFloat(rm.sharpeRatio) || 0),
                  Math.abs(parseFloat(rm.beta) || 0)
                ],
                areaStyle: { color: COLORS[i] + '33' },
                lineStyle: { color: COLORS[i] },
                itemStyle: { color: COLORS[i] }
              }
            })
            chart.setOption({
              tooltip: { trigger: 'item' },
              legend: { data: funds.map(f => f.fundCode), bottom: 0, textStyle: { color: '#8b8b9e' } },
              radar: {
                indicator: RISK_INDICATORS,
                shape: 'polygon',
                splitNumber: 4,
                axisName: { color: '#8b8b9e', fontSize: 11 },
                splitLine: { lineStyle: { color: 'rgba(200,200,220,0.06)' } },
                splitArea: { areaStyle: { color: ['transparent'] } },
                axisLine: { lineStyle: { color: 'rgba(200,200,220,0.1)' } }
              },
              series: [{ type: 'radar', data: series }]
            })
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  },

  renderHealthRadar(funds) {
    try {
      const echarts = require('../../ec-canvas/echarts')
      this.setData({
        ecHealth: {
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            const series = funds.map((f, i) => {
              const hs = f.healthScore || {}
              return {
                name: f.fundCode,
                value: [
                  hs.returnAbility || 0,
                  hs.riskControl || 0,
                  hs.managerAbility || 0,
                  hs.holdingQuality || 0,
                  hs.scaleFitness || 0,
                  hs.feeCompetitiveness || 0
                ],
                areaStyle: { color: COLORS[i] + '33' },
                lineStyle: { color: COLORS[i] },
                itemStyle: { color: COLORS[i] }
              }
            })
            chart.setOption({
              tooltip: { trigger: 'item' },
              legend: { data: funds.map(f => f.fundCode), bottom: 0, textStyle: { color: '#8b8b9e' } },
              radar: {
                indicator: HEALTH_INDICATORS,
                shape: 'polygon',
                splitNumber: 4,
                axisName: { color: '#8b8b9e', fontSize: 11 },
                splitLine: { lineStyle: { color: 'rgba(200,200,220,0.06)' } },
                splitArea: { areaStyle: { color: ['transparent'] } },
                axisLine: { lineStyle: { color: 'rgba(200,200,220,0.1)' } }
              },
              series: [{ type: 'radar', data: series }]
            })
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  }
})
