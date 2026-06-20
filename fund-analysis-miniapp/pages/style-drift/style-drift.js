const api = require('../../utils/api')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 风格漂移页面
 *
 * <p>展示基金的风格漂移分析，包括风格箱（3x3网格）、漂移指数、漂移历史和分析结论。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>3x3 风格箱展示当前风格（大盘/中盘/小盘 x 价值/平衡/成长）</li>
 *   <li>漂移指数显示（0-1，带颜色编码）</li>
 *   <li>漂移历史记录列表</li>
 *   <li>触发风格漂移检测</li>
 * </ul>
 */

const CAP_LABELS = ['大盘', '中盘', '小盘']
const TYPE_LABELS = ['价值', '平衡', '成长']

/**
 * 根据漂移指数返回颜色
 */
function getDriftColor(val) {
  if (val == null) return '#555'
  const v = Number(val)
  if (v < 0.3) return '#52c41a'
  if (v < 0.6) return '#faad14'
  return '#f5222d'
}

/**
 * 根据漂移指数返回等级文字
 */
function getDriftLevelText(val) {
  if (val == null) return '-'
  const v = Number(val)
  if (v < 0.3) return '稳定'
  if (v < 0.6) return '轻度漂移'
  return '显著漂移'
}

Page({
  behaviors: [themeBehavior],
  data: {
    /** 基金代码 */
    code: '',
    /** 基金名称 */
    fundName: '',
    /** 风格漂移历史列表 */
    driftHistory: [],
    /** 最新一次漂移记录 */
    latestDrift: null,
    /** 当前风格文字 */
    currentStyle: '',
    /** 3x3 风格箱各行数据（3 行，每行 3 个格子） */
    styleRows: [],
    /** 漂移指数值 */
    driftIndex: 0,
    /** 漂移指数格式化文本 */
    driftIndexText: '0.0000',
    /** 漂移指数颜色 */
    driftColor: '#555',
    /** 漂移等级文字 */
    driftLevelText: '-',
    /** 检测中状态 */
    detecting: false,
    /** 加载状态 */
    loading: false,
    /** 分析结论文本 */
    analysisSummary: ''
  },

  /**
   * 页面加载，获取路由参数中的基金代码
   */
  onLoad(options) {
    const code = options.code
    if (!code) return
    this.setData({ code })
    this.fetchData()
  },

  /**
   * 获取基金详情和风格漂移历史
   */
  fetchData() {
    this.setData({ loading: true })
    Promise.all([
      api.getFundDetail(this.data.code),
      api.getStyleDriftHistory(this.data.code)
    ]).then(([detailRes, driftRes]) => {
      const rawHistory = driftRes || []
      const history = rawHistory.map(item => {
        const v = Number(item.driftIndex) || 0
        return {
          ...item,
          driftIndexText: v.toFixed(4),
          driftLevelClass: v < 0.3 ? 'level-green' : v < 0.6 ? 'level-yellow' : 'level-red'
        }
      })
      const latest = history.length > 0 ? history[0] : null
      const currentStyle = latest ? (latest.styleAfter || latest.styleBefore || '') : ''
      const driftIndex = latest ? Number(latest.driftIndex) : 0

      this.setData({
        fundName: detailRes.fundName || '',
        driftHistory: history,
        latestDrift: latest,
        currentStyle: currentStyle,
        styleRows: this.buildStyleRows(currentStyle),
        driftIndex: driftIndex,
        driftIndexText: driftIndex.toFixed(4),
        driftColor: getDriftColor(driftIndex),
        driftLevelText: getDriftLevelText(driftIndex),
        analysisSummary: this.getAnalysisSummary(driftIndex),
        loading: false
      })
    }).catch(() => {
      this.setData({ loading: false })
    })
  },

  /**
   * 构建 3x3 风格箱行数据，每行包含 3 个格子
   */
  buildStyleRows(currentStyle) {
    const rows = []
    for (let cap = 0; cap < 3; cap++) {
      const cells = []
      for (let type = 0; type < 3; type++) {
        const label = CAP_LABELS[cap] + TYPE_LABELS[type]
        const isActive = currentStyle &&
          currentStyle.includes(CAP_LABELS[cap]) &&
          currentStyle.includes(TYPE_LABELS[type])
        cells.push({
          label: label,
          active: isActive
        })
      }
      rows.push({ label: CAP_LABELS[cap], cells: cells })
    }
    return rows
  },

  /**
   * 根据漂移指数生成分析结论
   */
  getAnalysisSummary(driftIndex) {
    if (driftIndex < 0.3) {
      return '该基金风格较为稳定，持仓风格未发生显著变化，投资策略执行一致性较好。'
    }
    if (driftIndex < 0.6) {
      return '该基金存在一定风格漂移，可能受市场环境变化影响，建议关注后续持仓变动。'
    }
    return '该基金风格漂移较为显著，投资策略可能发生较大调整，建议重新评估是否符合自身投资偏好。'
  },

  /**
   * 触发风格漂移检测
   */
  detectDrift() {
    this.setData({ detecting: true })
    api.detectStyleDrift(this.data.code).then(() => {
      wx.showToast({ title: '检测完成', icon: 'success' })
      this.fetchData()
    }).catch(() => {
      wx.showToast({ title: '检测失败', icon: 'none' })
      this.setData({ detecting: false })
    })
  }
})
