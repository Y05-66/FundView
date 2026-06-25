/**
 * 基金健康评分页面
 *
 * 展示单只基金的综合健康评分，包含 6 个维度的雷达图和分项得分条形图。
 * 评分体系：收益能力(25%)、风险控制(25%)、经理能力(20%)、持仓质量(15%)、规模适配(10%)、费率竞争力(5%)。
 *
 * 主要功能：
 * - 综合健康评分和等级展示
 * - 6 维度雷达图可视化（ECharts）
 * - 各维度分项得分和进度条展示
 * - 评分颜色分级（>=80 红色高分、>=60 橙色中等、<40 灰色低分）
 * - 通过基金代码参数加载对应数据
 */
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
            this.radarChart = chart
            canvas.setChart(chart)
          }
        }
      })
    } catch (e) {
      console.warn('ECharts not loaded:', e.message)
    }
  },

  // 清理雷达图 ECharts 实例
  onUnload() {
    if (this.radarChart) { this.radarChart.dispose(); this.radarChart = null }
  }
})
