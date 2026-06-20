/**
 * 主题 Behavior — 注入到需要主题切换的页面
 * 用法：在 Page 中引入 behaviors: [themeBehavior]
 */
const { getTheme } = require('./theme')

const themeBehavior = Behavior({
  data: {
    theme: 'dark'
  },

  lifetimes: {
    attached() {
      this.setData({ theme: getTheme() })
    }
  },

  pageLifetimes: {
    show() {
      const theme = getTheme()
      if (this.data.theme !== theme) {
        this.setData({ theme })
      }
    }
  }
})

module.exports = themeBehavior
