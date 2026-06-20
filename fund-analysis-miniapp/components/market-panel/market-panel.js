const { getMarketIndices, getMarketIndexTrend, getMarketIndexMinute } = require('../../utils/api')
const { formatMoney, formatChange, formatAmt, getReturnClass } = require('../../utils/format')
const { createRefreshTimer } = require('../../utils/market')

function isTradingTime() {
  var now = new Date()
  var day = now.getDay()
  if (day === 0 || day === 6) return false
  var h = now.getHours()
  var m = now.getMinutes()
  var t = h * 60 + m
  return (t >= 570 && t <= 690) || (t >= 780 && t <= 900)
}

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
    detached() {
      this.stopAutoRefresh()
    }
  },

  methods: {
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

    stopAutoRefresh() {
      if (this._refreshTimer) { clearInterval(this._refreshTimer); this._refreshTimer = null }
    },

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

    toggleExpand() {
      this.setData({ mode: this.data.mode === 'collapsed' ? 'expanded' : 'collapsed' })
    },

    collapse() {
      this.setData({ mode: 'collapsed' })
    },

    onMaskTap() {
      this.setData({ mode: 'collapsed' })
    },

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

    backToList() {
      this._chart = null
      this.setData({ mode: 'expanded' })
    },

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

    fetchMinuteKline(code) {
      getMarketIndexMinute(code).then(res => {
        if (res && res.length > 0) {
          this.renderMinuteChart(res)
        }
      }).catch(() => {})
    },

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
