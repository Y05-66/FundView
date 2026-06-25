/**
 * 健康度评分环形组件
 *
 * 用半圆环展示基金健康评分（0-100），环的颜色随分值变化：
 * - >= 80: 红色 #f5222d（优秀）
 * - >= 60: 橙色 #fa8c16（良好）
 * - >= 40: 黄色 #fadb14（中等）
 * - < 40:  蓝色 #4f8eff（偏低）
 *
 * 旋转原理：环从左下角（-135度）开始，通过 rotateDeg 控制右侧半圆的显示角度。
 * 当分值 > 50（deg > 180）时，右侧半圆已满，需要显示左侧半圆（showRight 触发）。
 * rotateDeg 计算：deg <= 180 时为 deg - 135（从起始位旋转到目标位置），> 180 时固定为 45（右侧半圆已满）。
 */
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
