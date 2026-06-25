/**
 * 市场指数面板组件
 *
 * 展示 A 股主要指数（上证、深证、创业板等）的实时行情。
 * 支持三种模式：折叠（仅显示上证指数）、展开（显示所有指数）、详情（单个指数分时图）。
 * 交易时段内每 5 秒自动刷新行情，详情图表每 60 秒刷新。
 */
const { getMarketIndices, getMarketIndexTrend, getMarketIndexMinute } = require('../../utils/api')
const { formatMoney, formatChange, formatAmt, getReturnClass } = require('../../utils/format')
const { createRefreshTimer } = require('../../utils/market')

/**
 * 判断当前是否为 A 股交易时段（含午休）
 *
 * 上午：9:30-11:30（570-690 分钟），下午：13:00-15:00（780-900 分钟）
 * 与 market.js 不同，这里包含午休时段判断，因为图表数据在午休期间不需要刷新
 *
 * @returns {boolean} 是否在交易时段内
 */
function isTradingTime() {
  var now = new Date()
  var day = now.getDay()
  if (day === 0 || day === 6) return false
  var h = now.getHours()
  var m = now.getMinutes()
  var t = h * 60 + m
  return (t >= 570 && t <= 690) || (t >= 780 && t <= 900)
}

/**
 * 格式化成交量/成交额（自动转换亿/万）
 * @param {number|string|null} val - 数值
 * @returns {string} 格式化后的文本，无效值返回 '-'
 */
function fmtVol(val) {
  if (!val) return '-'
  var n = parseFloat(val)
  if (isNaN(n)) return '-'
  if (n >= 100000000) return (n / 100000000).toFixed(2) + '亿'
  if (n >= 10000) return (n / 10000).toFixed(2) + '万'
  return n.toFixed(0)
}

Component({
  _chart: null,

  data: {
    mode: 'collapsed',
    indices: [],
    shanghai: null,
    detailCode: '',
    detailName: '',
    prevClose: '',
    detailInfo: null,
    ecKline: { onInit: function() {} }
  },

  lifetimes: {
    attached() {
      this.fetchIndices()
      this.startAutoRefresh()
    },
    // 组件销毁时清理 ECharts 实例和定时器
    detached() {
      this.stopAutoRefresh()
      if (this._chart) { this._chart.dispose(); this._chart = null }
    }
  },

  methods: {
    /**
     * 启动行情自动刷新定时器
     * 每 5 秒刷新指数数据；图表详情页每 60 秒（12 个周期）刷新图表
     */
    startAutoRefresh() {
      var self = this
      var tick = 0
      // 每 5 秒刷新行情
      this._refreshTimer = setInterval(function() {
        tick++
        self.fetchIndices()
        // 图表页每 60 秒刷新图表
        if (tick % 12 === 0 && self.data.mode === 'detail' && self.data.detailCode && isTradingTime()) {
          self.loadChart()
        }
      }, 5000)
    },

    /** 停止自动刷新定时器 */
    stopAutoRefresh() {
      if (this._refreshTimer) { clearInterval(this._refreshTimer); this._refreshTimer = null }
    },

    /**
     * 获取市场主要指数数据并更新面板
     * 请求接口后格式化价格、涨跌幅、涨跌额，并自动识别上证指数
     */
    fetchIndices() {
      getMarketIndices().then(res => {
        const list = (res || []).map(item => ({
          name: item.name,
          code: item.secid || item.code,
          price: formatMoney(item.price || item.currentPrice),
          changePct: parseFloat(item.changePct || item.changeRate || 0),
          changeAmt: parseFloat(item.changeAmt || 0),
          changePctText: formatChange(item.changePct || item.changeRate || 0),
          changeAmtText: formatAmt(item.changeAmt || 0),
          changeClass: getReturnClass(item.changePct || item.changeRate || 0)
        }))
        const sh = list.find(item =>
          item.name.includes('上证') || item.code.includes('1.000001')
        ) || list[0] || null
        this.setData({ indices: list, shanghai: sh })
      }).catch(() => {})
    },

    /** 切换面板的折叠/展开状态 */
    toggleExpand() {
      this.setData({ mode: this.data.mode === 'collapsed' ? 'expanded' : 'collapsed' })
    },

    /** 收起面板到折叠状态 */
    collapse() {
      this.setData({ mode: 'collapsed' })
    },

    /** 点击遮罩层收起面板 */
    onMaskTap() {
      this.setData({ mode: 'collapsed' })
    },

    /**
     * 点击某个指数，进入该指数的详情图表视图
     * @param {object} e - 点击事件，dataset 中包含 code 和 name
     */
    onIndexTap(e) {
      const { code, name } = e.currentTarget.dataset
      var idx = this.data.indices.find(function(item) { return item.code === code })
      var prevClose = ''
      if (idx) {
        prevClose = (parseFloat(idx.price) - idx.changeAmt).toFixed(2)
      }
      this.setData({ detailCode: code, detailName: name, prevClose: prevClose, mode: 'detail' })
      this.loadChart()
    },

    /** 从指数详情返回到指数列表视图，销毁当前图表实例 */
    backToList() {
      if (this._chart) { this._chart.dispose(); this._chart = null }
      this.setData({ mode: 'expanded' })
    },

    /**
     * 初始化 ECharts 实例并绑定到 ec-canvas 组件
     * @param {object} option - ECharts 配置项
     */
    bindChart(option) {
      var self = this
      var echarts = require('../../ec-canvas/echarts')
      this.setData({
        ecKline: {
          disableTouch: true,
          onInit: function(canvas, width, height, dpr) {
            var chart = echarts.init(canvas, null, { width: width, height: height, dpr: dpr })
            chart.setOption(option)
            canvas.setChart(chart)
            self._chart = chart
          }
        }
      })
    },

    /**
     * 加载指数图表数据
     * 优先使用分时走势接口（getMarketIndexTrend），失败时降级到分钟 K 线接口（getMarketIndexMinute）
     */
    loadChart() {
      const code = this.data.detailCode
      if (!code) return
      getMarketIndexTrend(code).then(res => {
        if (res && res.length > 0) {
          this.renderTrendChart(res)
        } else {
          this.fetchMinuteKline(code)
        }
      }).catch(() => {
        this.fetchMinuteKline(code)
      })
    },

    /**
     * 获取分钟 K 线数据作为走势数据的降级方案
     * @param {string} code - 指数代码（secid 格式，如 1.000001）
     */
    fetchMinuteKline(code) {
      getMarketIndexMinute(code).then(res => {
        if (res && res.length > 0) {
          this.renderMinuteChart(res)
        }
      }).catch(() => {})
    },

    /**
     * 将价格序列拆分为涨/跌两个子序列，用于绘制红绿双色折线
     * 涨（>= 开盘价）用红色，跌（< 开盘价）用绿色
     * @param {number[]} prices - 价格数组
     * @param {number} open - 开盘价
     * @returns {{ rise: (number|null)[], fall: (number|null)[] }} 涨跌分离后的数据
     */
    buildColorSeries(prices, open) {
      var rise = []
      var fall = []
      for (var i = 0; i < prices.length; i++) {
        var v = prices[i]
        var prev = i > 0 ? prices[i - 1] : open
        if (v >= open) {
          rise.push(v)
          fall.push(prev < open ? v : null)
        } else {
          fall.push(v)
          rise.push(prev >= open ? v : null)
        }
      }
      return { rise: rise, fall: fall }
    },

    /**
     * 构建分时图的 ECharts 配置项
     * @param {string[]} times - 时间标签数组
     * @param {{ rise: (number|null)[], fall: (number|null)[] }} s - 涨跌分离数据
     * @param {number} openPrice - 开盘价
     * @param {number} lowPrice - 最低价
     * @param {number} highPrice - 最高价
     * @returns {object} ECharts option
     */
    buildChartOption(times, s, openPrice, lowPrice, highPrice) {
      return {
        tooltip: { show: false },
        dataZoom: [{ type: 'inside', disabled: true }],
        grid: { left: 10, right: 10, top: 10, bottom: 24 },
        xAxis: {
          type: 'category',
          data: times,
          show: true,
          axisLine: { show: false },
          axisTick: { show: false },
          axisLabel: {
            color: '#999',
            fontSize: 10,
            interval: function(index) {
              var t = times[index]
              return t === '09:30' || t === '11:30' || t === '13:00' || t === '15:00'
            }
          },
          splitLine: { show: false }
        },
        yAxis: { type: 'value', show: false, min: lowPrice, max: highPrice },
        series: [
          { type: 'line', data: s.rise, symbol: 'none',
            lineStyle: { width: 2, color: '#f5222d' } },
          { type: 'line', data: s.fall, symbol: 'none',
            lineStyle: { width: 2, color: '#52c41a' } }
        ]
      }
    },

    /**
     * 渲染分时走势图
     * @param {Array<{time: string, price: string}>} data - 分时数据数组
     */
    renderTrendChart(data) {
      if (!data || data.length === 0) return
      try {
        var times = data.map(function(d) {
          var parts = (d.time || '').split(' ')
          return parts.length > 1 ? parts[1] : d.time
        })
        var prices = data.map(function(d) { return parseFloat(d.price) })
        var openPrice = prices[0]
        var highPrice = Math.max.apply(null, prices)
        var lowPrice = Math.min.apply(null, prices)
        var lastPrice = prices[prices.length - 1]
        var diff = lastPrice - openPrice
        this.setData({
          detailInfo: {
            open: openPrice.toFixed(2),
            prevClose: this.data.prevClose || '-',
            high: highPrice.toFixed(2),
            low: lowPrice.toFixed(2),
            volume: '-',
            amount: '-',
            changeClass: diff >= 0 ? 'text-rise' : 'text-fall'
          }
        })

        var s = this.buildColorSeries(prices, openPrice)
        var option = this.buildChartOption(times, s, openPrice, lowPrice, highPrice)
        if (this._chart) {
          this._chart.setOption(option)
        } else {
          this.bindChart(option)
        }
      } catch (e) {
        console.warn('ECharts not loaded:', e.message)
      }
    },

    /**
     * 渲染分钟 K 线图（走势数据的降级方案）
     * @param {Array<{date: string, open: string, close: string, high: string, low: string, volume: string, amount: string}>} data - K 线数据数组
     */
    renderMinuteChart(data) {
      if (!data || data.length === 0) return
      try {
        var times = []
        var prices = []
        var openPrice = parseFloat(data[0].open)
        var highPrice = -Infinity
        var lowPrice = Infinity
        var totalVol = 0
        var totalAmt = 0
        for (var i = 0; i < data.length; i++) {
          var d = data[i]
          var t = (d.date || '').split(' ')
          times.push(t.length > 1 ? t[1] : d.date)
          var p = parseFloat(d.close)
          prices.push(p)
          if (parseFloat(d.high) > highPrice) highPrice = parseFloat(d.high)
          if (parseFloat(d.low) < lowPrice) lowPrice = parseFloat(d.low)
          totalVol += parseFloat(d.volume || 0)
          totalAmt += parseFloat(d.amount || 0)
        }
        var lastClose = prices[prices.length - 1]
        var diff = lastClose - openPrice
        this.setData({
          detailInfo: {
            open: openPrice.toFixed(2),
            prevClose: this.data.prevClose || '-',
            high: highPrice.toFixed(2),
            low: lowPrice.toFixed(2),
            volume: fmtVol(totalVol),
            amount: fmtVol(totalAmt),
            changeClass: diff >= 0 ? 'text-rise' : 'text-fall'
          }
        })

        var s = this.buildColorSeries(prices, openPrice)
        var option = this.buildChartOption(times, s, openPrice, lowPrice, highPrice)
        if (this._chart) {
          this._chart.setOption(option)
        } else {
          this.bindChart(option)
        }
      } catch (e) {
        console.warn('ECharts not loaded:', e.message)
      }
    },
  }
})
