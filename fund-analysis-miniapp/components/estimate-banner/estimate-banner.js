const { formatReturn, getReturnClass } = require('../../utils/format')

Component({
  properties: {
    estimate: {
      type: Object,
      value: null
    }
  },

  data: {
    returnText: '-',
    returnClass: 'text-flat'
  },

  observers: {
    'estimate.dailyReturn': function(val) {
      this.setData({
        returnText: formatReturn(val),
        returnClass: getReturnClass(val)
      })
    }
  }
})
