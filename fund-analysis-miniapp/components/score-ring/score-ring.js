Component({
  properties: {
    score: {
      type: Number,
      value: 0
    },
    grade: {
      type: String,
      value: ''
    },
    size: {
      type: Number,
      value: 200
    }
  },

  data: {
    ringColor: '#4f8eff',
    rotateDeg: 0,
    showRight: false
  },

  observers: {
    'score': function(score) {
      const clampedScore = Math.max(0, Math.min(100, score || 0))
      const halfSize = this.data.size / 2
      let ringColor = '#4f8eff'
      if (clampedScore >= 80) ringColor = '#f5222d'
      else if (clampedScore >= 60) ringColor = '#fa8c16'
      else if (clampedScore >= 40) ringColor = '#fadb14'

      const deg = (clampedScore / 100) * 360
      this.setData({
        ringColor: ringColor,
        rotateDeg: deg <= 180 ? deg - 135 : 45,
        showRight: deg > 180
      })
    }
  }
})
