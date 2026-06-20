const { getHealthScore } = require('../../utils/api')
const { getGradeDesc } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

const DIMENSION_CONFIG = [
  { key: 'returnAbility', name: '收益能力', weight: '25%' },
  { key: 'riskControl', name: '风险控制', weight: '25%' },
  { key: 'managerAbility', name: '经理能力', weight: '20%' },
  { key: 'holdingQuality', name: '持仓质量', weight: '15%' },
  { key: 'scaleFitness', name: '规模适配', weight: '10%' },
  { key: 'feeCompetitiveness', name: '费率竞争力', weight: '5%' }
]

function getScoreColor(score) {
  if (score >= 80) return '#f5222d'
  if (score >= 60) return '#fa8c16'
  if (score >= 40) return '#fadb14'
  return '#555555'
}

function getScoreClass(score) {
  if (score >= 80) return 'text-rise'
  if (score >= 60) return 'text-accent'
  return 'text-flat'
}

Page({
  behaviors: [themeBehavior],
  data: {
    code: '',
    scoreData: null,
    gradeDesc: '',
    dimensions: [],
    loading: false,
    ecRadar: { onInit: function() {} }
  },

  onLoad(options) {
    const code = options.code
    if (!code) return
    this.setData({ code })
    this.fetchScore()
  },

  fetchScore() {
    this.setData({ loading: true })
    getHealthScore(this.data.code).then(res => {
      const dims = DIMENSION_CONFIG.map(cfg => {
        const score = res[cfg.key] || 0
        return {
          ...cfg,
          score: Math.round(score),
          scoreClass: getScoreClass(score),
          barColor: getScoreColor(score)
        }
      })
      this.setData({
        scoreData: res,
        gradeDesc: getGradeDesc(res.grade),
        dimensions: dims,
        loading: false
      })
      this.renderRadar(dims)
    }).catch(() => { this.setData({ loading: false }) })
  },

  renderRadar(dims) {
    try {
      const echarts = require('../../ec-canvas/echarts')
      this.setData({
        ecRadar: {
          onInit: (canvas, width, height, dpr) => {
            const chart = echarts.init(canvas, null, { width, height, dpr })
            chart.setOption({
              tooltip: { trigger: 'item' },
              radar: {
                indicator: dims.map(d => ({ name: d.name, max: 100 })),
                shape: 'polygon',
                splitNumber: 4,
                axisName: { color: '#8b8b9e', fontSize: 11 },
                splitLine: { lineStyle: { color: 'rgba(200,200,220,0.06)' } },
                splitArea: { areaStyle: { color: ['transparent'] } },
                axisLine: { lineStyle: { color: 'rgba(200,200,220,0.1)' } }
              },
              series: [{
                type: 'radar',
                data: [{
                  value: dims.map(d => d.score),
                  areaStyle: { color: 'rgba(79,142,255,0.2)' },
                  lineStyle: { color: '#4f8eff' },
                  itemStyle: { color: '#4f8eff' }
                }]
              }]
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
