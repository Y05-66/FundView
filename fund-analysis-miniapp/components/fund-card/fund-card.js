const { formatReturn, formatPercent, formatNetAsset, getReturnClass, getFundTypeName } = require('../../utils/format')
const api = require('../../utils/api')

/**
 * 基金卡片组件
 *
 * <p>用于自选列表和搜索结果中展示基金摘要信息。</p>
 *
 * <p>功能特性：</p>
 * <ul>
 *   <li>显示基金名称、代码、类型标签</li>
 *   <li>显示日涨跌幅（含估值/实际标记）</li>
 *   <li>显示多周期涨幅（近1周/1月/1年）</li>
 *   <li>显示持仓盈亏（如有买入记录）</li>
 *   <li>显示7日迷你走势图</li>
 *   <li>点击跳转到基金详情页</li>
 * </ul>
 *
 * @property {Object} fund - 基金数据对象
 * @property {Boolean} showFee - 是否显示管理费率
 */
Component({
  properties: {
    /** 基金数据对象，包含 fundCode, fundName, dailyReturn 等字段 */
    fund: {
      type: Object,
      value: {}
    },
    /** 是否显示管理费率 */
    showFee: {
      type: Boolean,
      value: false
    }
  },

  data: {
    /** 日涨跌幅文本（如 "+1.23%"） */
    dailyReturnText: '-',
    /** 日涨跌幅颜色样式类 */
    returnClass: 'text-flat',
    /** 最新净值文本 */
    unitNavText: '-',
    /** 管理费率文本 */
    feeText: '-',
    /** 数据日期标签（美股基金因时差显示） */
    dataDateText: '',
    /** 近1周涨幅文本 */
    return1wText: '-',
    /** 近1周涨幅颜色样式类 */
    return1wClass: 'text-flat',
    /** 近1月涨幅文本 */
    return1mText: '-',
    /** 近1月涨幅颜色样式类 */
    return1mClass: 'text-flat',
    /** 近1年涨幅文本 */
    return1yText: '-',
    /** 近1年涨幅颜色样式类 */
    return1yClass: 'text-flat',
    /** 持仓盈亏文本 */
    profitText: '-',
    /** 持仓盈亏颜色样式类 */
    profitClass: 'text-flat',
    /** 迷你走势图数据（最近7个交易日净值） */
    sparklineData: []
  },

  observers: {
    /**
     * 监听 fund 属性变化，更新所有显示数据
     *
     * <p>当 fund 对象变化时（首次加载或刷新），重新计算：</p>
     * <ul>
     *   <li>日涨跌幅（兼容 dailyReturn 和 return1d 字段）</li>
     *   <li>数据日期标签（美股基金因时差显示实际日期）</li>
     *   <li>多周期涨幅（近1周/1月/1年）</li>
     *   <li>持仓盈亏（如有买入记录）</li>
     *   <li>触发迷你走势图数据加载</li>
     * </ul>
     */
    'fund': function(fund) {
      if (!fund) return
      // 兼容两种字段命名
      const dailyReturn = fund.dailyReturn !== undefined ? fund.dailyReturn : fund.return1d

      // 计算日期标签：美股基金因时差，实际涨幅日期比中国晚一天
      // 例如中国今天是6/17，美股基金显示的是6/16的涨幅，需要标注日期
      let dataDateText = ''
      if (!fund.isEstimate && fund.dataDate) {
        const today = new Date().toISOString().split('T')[0]
        if (fund.dataDate !== today) {
          const date = new Date(fund.dataDate)
          dataDateText = (date.getMonth() + 1) + '/' + date.getDate()
        }
      }

      // 计算持仓盈亏：profitLoss 为盈亏金额（元）
      let profitText = '-'
      let profitClass = 'text-flat'
      if (fund.profitLoss) {
        const profit = Number(fund.profitLoss)
        profitText = (profit >= 0 ? '+' : '') + profit.toFixed(2) + '元'
        profitClass = profit >= 0 ? 'text-rise' : 'text-fall'
      }

      // 更新所有显示数据
      this.setData({
        dailyReturnText: formatReturn(dailyReturn),
        returnClass: getReturnClass(dailyReturn),
        unitNavText: fund.unitNav ? Number(fund.unitNav).toFixed(4) : '-',
        feeText: formatPercent(fund.manageFeeRate),
        dataDateText: dataDateText,
        return1wText: formatReturn(fund.return1w),
        return1wClass: getReturnClass(fund.return1w),
        return1mText: formatReturn(fund.return1m),
        return1mClass: getReturnClass(fund.return1m),
        return1yText: formatReturn(fund.return1y),
        return1yClass: getReturnClass(fund.return1y),
        profitText: profitText,
        profitClass: profitClass
      })

      // 异步获取迷你走势图数据（最近7个交易日净值）
      if (fund.fundCode) {
        this.fetchSparkline(fund.fundCode)
      }
    }
  },

  methods: {
    onTap() {
      const code = this.data.fund.fundCode
      if (code) {
        wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
      }
    },

    /**
     * 获取迷你走势图数据
     */
    fetchSparkline(code) {
      api.getSparklineData(code).then(res => {
        if (res && res.length > 0) {
          const sparklineData = res.map(d => d.unitNav)
          this.setData({ sparklineData })
        }
      }).catch(() => {})
    }
  }
})
