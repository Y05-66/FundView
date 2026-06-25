/**
 * 设置页面
 *
 * 小程序服务器连接配置页面，支持手动输入 IP/端口、自动发现局域网服务器、
 * 使用 sync-server.js 自动同步地址等多种配置方式。
 *
 * 主要功能：
 * - 手动输入服务器 IP 地址和端口
 * - 自动发现局域网内可用的后端服务器
 * - 使用 sync-server.js 自动同步的本机 IP 地址
 * - 连接测试（验证服务器可达性）
 * - 配置重置（清除手动配置，恢复自动搜索）
 * - 域名/IP 自动协议判断（ngrok 等域名使用 HTTPS）
 */
const app = getApp()
const { autoDiscover } = require('../../utils/discovery')
const themeBehavior = require('../../utils/theme-behavior')

Page({
  behaviors: [themeBehavior],
  data: {
    serverIp: '',
    serverPort: '8080',
    fullUrl: '',
    discovering: false
  },

  onLoad() {
    this.loadCurrentConfig()
  },

  loadCurrentConfig() {
    const baseUrl = app.globalData.baseUrl || ''
    const match = baseUrl.match(/https?:\/\/([^/:]+)(?::(\d+))?/)
    if (match) {
      const serverIp = match[1]
      const serverPort = match[2] || (baseUrl.startsWith('https') ? '443' : '80')
      this.setData({
        serverIp: serverIp,
        serverPort: serverPort,
        fullUrl: baseUrl
      })
    }
  },

  onIpInput(e) {
    this.setData({ serverIp: e.detail.value })
  },

  onPortInput(e) {
    this.setData({ serverPort: e.detail.value })
  },

  onSave() {
    const { serverIp, serverPort } = this.data
    if (!serverIp) {
      wx.showToast({ title: '请输入服务器地址', icon: 'none' })
      return
    }

    // 判断是域名还是 IP
    const isDomain = serverIp.includes('ngrok') || serverIp.includes('.com') || serverIp.includes('.cn') || serverIp.includes('.app')
    const protocol = isDomain ? 'https' : 'http'
    const port = isDomain ? '' : `:${serverPort}`
    const baseUrl = `${protocol}://${serverIp}${port}/api/v1`

    app.globalData.baseUrl = baseUrl
    wx.setStorageSync('serverConfig', { ip: serverIp, port: serverPort, isDomain })
    this.setData({ fullUrl: baseUrl })
    wx.showToast({ title: '保存成功', icon: 'success' })
  },

  onTest() {
    wx.showLoading({ title: '测试中...' })
    wx.request({
      url: app.globalData.baseUrl + '/funds?page=1&size=1',
      method: 'GET',
      timeout: 10000,
      success: (res) => {
        wx.hideLoading()
        if (res.statusCode === 200 && res.data.code === 200) {
          wx.showToast({ title: '连接成功!', icon: 'success' })
        } else {
          wx.showToast({ title: '服务器响应异常', icon: 'none' })
        }
      },
      fail: (err) => {
        wx.hideLoading()
        wx.showToast({ title: '连接失败: ' + (err.errMsg || '未知错误'), icon: 'none' })
      }
    })
  },

  async onAutoDiscover() {
    this.setData({ discovering: true })
    wx.showLoading({ title: '正在搜索服务器...' })

    const server = await autoDiscover()

    wx.hideLoading()
    this.setData({ discovering: false })

    if (server) {
      app.globalData.baseUrl = server.baseUrl
      wx.setStorageSync('serverConfig', { ip: server.ip, port: server.port })
      this.setData({
        serverIp: server.ip,
        serverPort: server.port,
        fullUrl: server.baseUrl
      })
      wx.showToast({ title: '发现服务器!', icon: 'success' })
    } else {
      wx.showToast({ title: '未发现服务器，请手动输入', icon: 'none' })
    }
  },

  onReset() {
    wx.showModal({
      title: '重置配置',
      content: '将清除保存的服务器配置，下次启动时自动搜索',
      success: (res) => {
        if (res.confirm) {
          wx.removeStorageSync('serverConfig')
          this.setData({ serverIp: '', serverPort: '8080', fullUrl: '' })
          wx.showToast({ title: '已重置', icon: 'success' })
        }
      }
    })
  },

  onUseAutoSync() {
    wx.showModal({
      title: '使用自动同步地址',
      content: '将清除手动配置，使用 sync-server.js 自动同步的本机 IP 地址',
      success: (res) => {
        if (res.confirm) {
          wx.removeStorageSync('serverConfig')
          // 重新加载自动同步的配置
          let autoConfig = null
          try {
            autoConfig = require('../../config/server.json')
          } catch (e) {}
          if (autoConfig && autoConfig.baseUrl) {
            app.globalData.baseUrl = autoConfig.baseUrl
            this.setData({
              serverIp: autoConfig.ip,
              serverPort: autoConfig.port,
              fullUrl: autoConfig.baseUrl
            })
            wx.showToast({ title: '已切换到自动同步地址', icon: 'success' })
          } else {
            wx.showToast({ title: '未找到自动同步配置，请先运行 sync-server.js', icon: 'none' })
          }
        }
      }
    })
  }
})
