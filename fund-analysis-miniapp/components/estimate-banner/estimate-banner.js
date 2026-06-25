/**
 * 实时估值横幅组件 (estimate-banner)
 *
 * 显示基金当日实时估算收益率的横幅组件，用于基金卡片和详情页。
 * 根据涨跌值自动切换文字颜色（红涨绿跌/平）。
 *
 * 主要功能：
 * - 接收 estimate 对象属性，提取 dailyReturn 字段
 * - 格式化收益率显示文本（如 +1.25%、-0.38%）
 * - 根据涨跌方向自动应用对应 CSS 类名（text-rise/text-fall/text-flat）
 * - 通过 observer 监听 estimate.dailyReturn 变化实时更新
 */
const { formatReturn, getReturnClass } = require('../../utils/format')

Component({
  /**
   * 组件属性
   *
   * @property {Object|null} estimate - 估值数据对象，包含 dailyReturn（日收益率）等字段
   *   - dailyReturn {number} 当日估算收益率（百分比值，如 1.25 表示 +1.25%）
   */
  properties: {
    estimate: {
      type: Object,
      value: null
    }
  },

  data: {
    /** @type {string} 格式化后的收益率显示文本 */
    returnText: '-',
    /** @type {string} 收益率对应的 CSS 类名 */
    returnClass: 'text-flat'
  },

  observers: {
    /**
     * 监听 estimate.dailyReturn 变化
     *
     * 当估值数据更新时，重新格式化收益率文本并更新 CSS 类名。
     *
     * @param {number|null} val - 新的日收益率值
     */
    'estimate.dailyReturn': function(val) {
      this.setData({
        returnText: formatReturn(val),
        returnClass: getReturnClass(val)
      })
    }
  }
})
