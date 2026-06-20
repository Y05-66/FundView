const { formatChange, getReturnClass } = require('../../utils/format')

Component({
  properties: {
    rank: { type: Number, value: 0 },
    name: { type: String, value: '' },
    changePct: { type: Number, value: 0 }
  },

  data: {
    changeText: '-',
    changeClass: ''
  },

  observers: {
    'changePct': function(val) {
      this.setData({
        changeText: formatChange(val),
        changeClass: getReturnClass(val)
      })
    }
  }
})
