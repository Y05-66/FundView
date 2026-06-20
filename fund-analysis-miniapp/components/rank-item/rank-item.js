const { formatReturn, getReturnClass } = require('../../utils/format')

Component({
  properties: {
    rank: { type: Number, value: 0 },
    fundCode: { type: String, value: '' },
    fundName: { type: String, value: '' },
    fundTypeName: { type: String, value: '' },
    metricValue: { type: String, value: '' },
    metricName: { type: String, value: '' },
    metricClass: { type: String, value: '' },
    return1w: { type: Number, value: null },
    return1m: { type: Number, value: null },
    return1y: { type: Number, value: null },
    showReturns: { type: Boolean, value: false }
  },

  data: {
    return1wText: '-',
    return1mText: '-',
    return1yText: '-',
    return1wClass: '',
    return1mClass: '',
    return1yClass: ''
  },

  observers: {
    'return1w, return1m, return1y': function(w, m, y) {
      this.setData({
        return1wText: formatReturn(w),
        return1mText: formatReturn(m),
        return1yText: formatReturn(y),
        return1wClass: getReturnClass(w),
        return1mClass: getReturnClass(m),
        return1yClass: getReturnClass(y)
      })
    }
  },

  methods: {
    onTap() {
      if (this.data.fundCode) {
        wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + this.data.fundCode })
      }
    }
  }
})
