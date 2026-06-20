// 默认地址，优先读取 sync-server.js 自动生成的配置
const DEFAULT_BASE_URL = 'http://127.0.0.1:8080/api/v1'
const { getTheme, applyTheme, THEMES } = require('./utils/theme')

// 尝试加载自动同步的服务器配置（由 sync-server.js 生成）
let autoConfig = null
try {
  autoConfig = require('./config/server.json')
} catch (e) {
  // 配置文件不存在，使用默认地址
}

App({
  globalData: {
    baseUrl: autoConfig ? autoConfig.baseUrl : DEFAULT_BASE_URL,
    token: '',
    userInfo: null,
    theme: 'dark',
    themeColors: THEMES.dark
  },

  onLaunch() {
    // 加载主题
    const theme = getTheme()
    applyTheme(theme)

    // 优先级：手动配置 > 自动同步配置 > 默认地址
    const serverConfig = wx.getStorageSync('serverConfig')
    if (serverConfig && serverConfig.ip) {
      const isDomain = serverConfig.isDomain || serverConfig.ip.includes('ngrok')
      const protocol = isDomain ? 'https' : 'http'
      const port = isDomain ? '' : `:${serverConfig.port || '8080'}`
      this.globalData.baseUrl = `${protocol}://${serverConfig.ip}${port}/api/v1`
    } else if (autoConfig && autoConfig.baseUrl) {
      this.globalData.baseUrl = autoConfig.baseUrl
    }

    const token = wx.getStorageSync('token')
    if (token) {
      this.globalData.token = token
    }
    const userInfo = wx.getStorageSync('userInfo')
    if (userInfo) {
      this.globalData.userInfo = userInfo
    }
  }
})
