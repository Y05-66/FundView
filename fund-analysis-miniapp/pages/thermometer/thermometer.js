const api = require('../../utils/api')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 市场温度计页面
 *
 * <p>展示市场整体温度（0-100），帮助用户判断市场情绪和建议仓位。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>温度仪表盘，带颜色区间（极度恐惧/恐惧/中性/贪婪/极度贪婪）</li>
 *   <li>PE 百分位、股债利差、情绪得分等细分指标</li>
 *   <li>建议仓位和市场描述</li>
 * </ul>
 */

function getGaugeColor(temp) {
  if (temp <= 20) return '#52c41a'
  if (temp <= 40) return '#73d13d'
  if (temp <= 60) return '#faad14'
  if (temp <= 80) return '#fa8c16'
  return '#f5222d'
}

function getSentimentLabel(temp) {
  if (temp <= 20) return '极度恐惧'
  if (temp <= 40) return '恐惧'
  if (temp <= 60) return '中性'
  if (temp <= 80) return '贪婪'
  return '极度贪婪'
}

Page({
  behaviors: [themeBehavior],
  data: {
    temperature: 0,           // 市场温度值（0-100）
    sentiment: '',            // 市场情绪标签（极度恐惧/恐惧/中性/贪婪/极度贪婪）
    pePercentile: 0,          // PE百分位
    stockBondSpread: 0,       // 股债利差
    suggestedPosition: '',    // 建议仓位
    description: '',          // 市场描述
    indicators: [],           // 细分指标列表（PE百分位、股债利差、情绪得分）
    loading: false,           // 加载状态
    gaugeColor: '#faad14'     // 仪表盘颜色
  },

  /**
   * 页面加载，获取市场温度计数据
   */
  onLoad() {
    this.fetchData()
  },

  /**
   * 下拉刷新，重新获取温度计数据
   */
  onPullDownRefresh() {
    this.fetchData().then(() => wx.stopPullDownRefresh())
  },

  /**
   * 获取市场温度计数据，计算仪表盘颜色和情绪标签
   */
  fetchData() {
    this.setData({ loading: true })

    return api.getMarketThermometer().then(res => {
      const temp = res.temperature || 0
      const color = getGaugeColor(temp)
      const sentiment = res.sentiment || getSentimentLabel(temp)

      const indicators = [
        {
          name: 'PE 百分位',
          value: (res.pePercentile || 0).toFixed(1) + '%',
          desc: '当前估值在历史中的位置',
          level: (res.pePercentile || 0) > 70 ? 'high' : (res.pePercentile || 0) < 30 ? 'low' : 'mid'
        },
        {
          name: '股债利差',
          value: (res.stockBondSpread || 0).toFixed(2) + '%',
          desc: '股票相对债券的吸引力',
          level: (res.stockBondSpread || 0) > 3 ? 'high' : (res.stockBondSpread || 0) < 1 ? 'low' : 'mid'
        },
        {
          name: '情绪得分',
          value: (res.sentimentScore || 0).toFixed(0),
          desc: '市场参与者情绪指标',
          level: (res.sentimentScore || 0) > 70 ? 'high' : (res.sentimentScore || 0) < 30 ? 'low' : 'mid'
        }
      ]

      this.setData({
        temperature: temp,
        sentiment: sentiment,
        pePercentile: res.pePercentile || 0,
        stockBondSpread: res.stockBondSpread || 0,
        suggestedPosition: res.suggestedPosition || '暂无建议',
        description: res.description || '暂无市场描述',
        indicators: indicators,
        gaugeColor: color,
        loading: false
      })
    }).catch(() => {
      this.setData({ loading: false })
      wx.showToast({ title: '获取数据失败', icon: 'none' })
    })
  }
})
