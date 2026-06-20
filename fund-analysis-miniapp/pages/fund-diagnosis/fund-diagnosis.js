const api = require('../../utils/api')
const { getGradeDesc } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 基金诊断页面
 *
 * <p>综合展示基金的健康评分、六维分析、收益风险指标、优劣势和投资建议。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>整体健康评分（0-100）及等级（AAA-B）</li>
 *   <li>六维评分：收益能力、风险控制、经理能力、持仓质量、规模适配、费率竞争力</li>
 *   <li>每个维度带进度条和说明</li>
 *   <li>优势/劣势列表</li>
 *   <li>投资建议</li>
 * </ul>
 */

const DIMENSION_CONFIG = [
  { key: 'returnAbility', name: '收益能力', weight: '25%', icon: '📈', desc: '衡量基金的历史收益表现和超额收益能力' },
  { key: 'riskControl', name: '风险控制', weight: '25%', icon: '🛡️', desc: '衡量基金的波动率、最大回撤和下行风险控制' },
  { key: 'managerAbility', name: '经理能力', weight: '20%', icon: '👤', desc: '衡量基金经理的从业经验和历史管理能力' },
  { key: 'holdingQuality', name: '持仓质量', weight: '15%', icon: '📊', desc: '衡量基金持仓的集中度和选股质量' },
  { key: 'scaleFitness', name: '规模适配', weight: '10%', icon: '📐', desc: '衡量基金规模是否适合其投资策略' },
  { key: 'feeCompetitiveness', name: '费率竞争力', weight: '5%', icon: '💰', desc: '衡量基金管理费率在同类中的竞争力' }
]

/**
 * 根据分数返回颜色
 */
function getScoreColor(score) {
  if (score >= 80) return '#f5222d'
  if (score >= 60) return '#fa8c16'
  if (score >= 40) return '#fadb14'
  return '#555555'
}

/**
 * 根据分数返回 CSS 类
 */
function getScoreClass(score) {
  if (score >= 80) return 'score-excellent'
  if (score >= 60) return 'score-good'
  if (score >= 40) return 'score-medium'
  return 'score-low'
}

/**
 * 根据分数返回文字描述
 */
function getScoreDesc(score) {
  if (score >= 80) return '优秀'
  if (score >= 60) return '良好'
  if (score >= 40) return '一般'
  return '较差'
}

Page({
  behaviors: [themeBehavior],
  data: {
    /** 基金代码 */
    code: '',
    /** 基金详情 */
    fundInfo: null,
    /** 健康评分数据 */
    healthScore: null,
    /** 收益分析数据 */
    performance: null,
    /** 风险指标数据 */
    riskMetrics: null,
    /** 加载状态 */
    loading: false,
    /** 等级文字 */
    grade: '',
    /** 等级颜色 */
    gradeColor: '',
    /** 等级描述 */
    gradeDesc: '',
    /** 总分 */
    totalScore: 0,
    /** 六维评分列表 */
    dimensions: [],
    /** 优势列表 */
    strengths: [],
    /** 劣势列表 */
    weaknesses: [],
    /** 投资建议 */
    suggestion: '',
    /** 夏普比率格式化文本 */
    sharpeRatioText: '-'
  },

  /**
   * 页面加载，获取路由参数中的基金代码
   */
  onLoad(options) {
    const code = options.code
    if (!code) return
    this.setData({ code })
    this.fetchAllData()
  },

  /**
   * 并行获取所有诊断数据
   */
  fetchAllData() {
    this.setData({ loading: true })
    const { code } = this.data

    Promise.all([
      api.getFundDetail(code),
      api.getHealthScore(code),
      api.getPerformance(code),
      api.getRiskMetrics(code)
    ]).then(([detailRes, healthRes, perfRes, riskRes]) => {
      const totalScore = healthRes.totalScore || 0
      const grade = healthRes.grade || ''
      const dims = DIMENSION_CONFIG.map(cfg => {
        const score = Math.round(healthRes[cfg.key] || 0)
        return {
          ...cfg,
          score: score,
          scoreClass: getScoreClass(score),
          scoreDesc: getScoreDesc(score),
          barColor: getScoreColor(score)
        }
      })

      this.setData({
        fundInfo: detailRes,
        healthScore: healthRes,
        performance: perfRes,
        riskMetrics: riskRes,
        totalScore: totalScore,
        grade: grade,
        gradeColor: this.getGradeColor(grade),
        gradeDesc: getGradeDesc(grade),
        dimensions: dims,
        strengths: this.buildStrengths(dims, perfRes, riskRes),
        weaknesses: this.buildWeaknesses(dims, perfRes, riskRes),
        suggestion: this.buildSuggestion(totalScore, grade, dims),
        sharpeRatioText: riskRes && riskRes.sharpeRatio ? Number(riskRes.sharpeRatio).toFixed(2) : '-',
        loading: false
      })
    }).catch(() => {
      this.setData({ loading: false })
      wx.showToast({ title: '数据加载失败', icon: 'none' })
    })
  },

  /**
   * 根据等级返回颜色
   */
  getGradeColor(grade) {
    if (!grade) return '#555'
    const g = grade.toUpperCase()
    if (g === 'AAA') return '#f5222d'
    if (g === 'AA') return '#fa8c16'
    if (g === 'A') return '#fadb14'
    if (g === 'BBB') return '#4f8eff'
    if (g === 'BB') return '#8b8b9e'
    return '#555555'
  },

  /**
   * 构建优势列表
   */
  buildStrengths(dims, perf, risk) {
    const list = []
    dims.forEach(d => {
      if (d.score >= 70) {
        list.push(d.name + '突出（' + d.score + '分）')
      }
    })
    if (perf && perf.return1y && Number(perf.return1y) > 15) {
      list.push('近1年收益表现优异（' + perf.return1y + '%）')
    }
    if (risk && risk.sharpeRatio && Number(risk.sharpeRatio) > 1) {
      list.push('夏普比率优秀（' + Number(risk.sharpeRatio).toFixed(2) + '）')
    }
    return list
  },

  /**
   * 构建劣势列表
   */
  buildWeaknesses(dims, perf, risk) {
    const list = []
    dims.forEach(d => {
      if (d.score < 50) {
        list.push(d.name + '不足（' + d.score + '分）')
      }
    })
    if (risk && risk.maxDrawdown && Number(risk.maxDrawdown) < -30) {
      list.push('最大回撤较大（' + risk.maxDrawdown + '%）')
    }
    if (perf && perf.return1y && Number(perf.return1y) < 0) {
      list.push('近1年收益为负（' + perf.return1y + '%）')
    }
    return list
  },

  /**
   * 生成投资建议
   */
  buildSuggestion(totalScore, grade, dims) {
    const g = (grade || '').toUpperCase()
    if (g === 'AAA' || g === 'AA') {
      return '该基金综合评分优秀，各项指标表现均衡，适合作为核心持仓。建议长期持有，定期关注风格变化。'
    }
    if (g === 'A') {
      return '该基金综合表现良好，大部分指标达标。可适量配置，建议结合自身风险偏好决定仓位比例。'
    }
    if (g === 'BBB') {
      return '该基金表现中等，部分指标有待改善。建议谨慎配置，关注其弱势维度的变化趋势。'
    }
    if (g === 'BB' || g === 'B') {
      return '该基金综合评分偏低，多项指标表现不佳。建议观望或减仓，考虑配置表现更优的同类基金。'
    }
    if (totalScore >= 60) {
      return '该基金整体表现尚可，建议结合市场环境和个人投资目标综合考虑。'
    }
    return '数据不足，建议获取更多持仓和历史数据后重新诊断。'
  }
})
