const { formatChange, formatAmt, getReturnClass } = require('../../utils/format')

Component({
  properties: {
    name: { type: String, value: '' },
    code: { type: String, value: '' },
    price: { type: String, value: '' },
    changePct: { type: Number, value: 0 },
    changeAmt: { type: Number, value: 0 },
    selected: { type: Boolean, value: false }
  },

  data: {
    changeText: '-',
    amtText: '-',
    changeClass: ''
  },

  observers: {
    'changePct, changeAmt': function(pct, amt) {
      this.setData({
        changeText: formatChange(pct),
        amtText: formatAmt(amt),
        changeClass: getReturnClass(pct)
      })
    }
  },

  methods: {
    onTap() {
      this.triggerEvent('select', { code: this.data.code, name: this.data.name })
    }
  }
})
