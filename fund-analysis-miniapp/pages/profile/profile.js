const { getProfile, updateProfile, uploadAvatar } = require('../../utils/api')
const { requireAuth, clearAuth, getUserInfo } = require('../../utils/auth')
const { getRiskLabel } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

const app = getApp()

Page({
  behaviors: [themeBehavior],
  data: {
    userInfo: {},
    avatarLetter: '',
    riskLabel: '',
    form: {
      nickname: ''
    },
    riskIndex: 0,
    riskOptions: [
      { value: 1, label: '保守型 R1' },
      { value: 2, label: '稳健型 R2' },
      { value: 3, label: '平衡型 R3' },
      { value: 4, label: '进取型 R4' },
      { value: 5, label: '激进型 R5' }
    ]
  },

  onShow() {
    if (!requireAuth()) return
    this.fetchProfile()
  },

  fetchProfile() {
    wx.showLoading({ title: '加载中...' })
    getProfile().then(res => {
      wx.hideLoading()
      // 补全头像 URL（后端返回相对路径，需拼接 baseUrl 前缀）
      if (res.avatarUrl && !res.avatarUrl.startsWith('http')) {
        res.avatarUrl = app.globalData.baseUrl.replace(/\/api\/v1$/, '') + res.avatarUrl
      }
      const letter = (res.username || '?')[0].toUpperCase()
      const riskIdx = Math.max(0, (res.riskLevel || 1) - 1)
      this.setData({
        userInfo: res,
        avatarLetter: letter,
        riskLabel: getRiskLabel(res.riskLevel),
        'form.nickname': res.nickname || '',
        riskIndex: riskIdx
      })
      // 同步到 globalData 和 localStorage
      app.globalData.userInfo = res
      wx.setStorageSync('userInfo', res)
    }).catch(() => {
      wx.hideLoading()
    })
  },

  onChooseAvatar() {
    wx.chooseMedia({
      count: 1,
      mediaType: ['image'],
      sourceType: ['album', 'camera'],
      sizeType: ['compressed'],
      success: (res) => {
        const tempFilePath = res.tempFiles[0].tempFilePath
        this.doUploadAvatar(tempFilePath)
      }
    })
  },

  doUploadAvatar(filePath) {
    wx.showLoading({ title: '上传中...' })
    const baseUrl = app.globalData.baseUrl
    wx.uploadFile({
      url: baseUrl + '/users/avatar/upload',
      filePath: filePath,
      name: 'file',
      header: {
        'Authorization': 'Bearer ' + (app.globalData.token || '')
      },
      success: (res) => {
        wx.hideLoading()
        try {
          const data = JSON.parse(res.data)
          if (data.code === 200) {
            const avatarUrl = data.data.avatarUrl
            // 补全为完整 URL
            const fullUrl = avatarUrl.startsWith('http')
              ? avatarUrl
              : app.globalData.baseUrl.replace(/\/api\/v1$/, '') + avatarUrl
            this.setData({ 'userInfo.avatarUrl': fullUrl })
            // 同步到 globalData 和 localStorage
            app.globalData.userInfo = this.data.userInfo
            wx.setStorageSync('userInfo', this.data.userInfo)
            wx.showToast({ title: '头像更新成功', icon: 'success' })
          } else {
            wx.showToast({ title: data.message || '上传失败', icon: 'none' })
          }
        } catch (e) {
          wx.showToast({ title: '上传失败', icon: 'none' })
        }
      },
      fail: () => {
        wx.hideLoading()
        wx.showToast({ title: '网络错误', icon: 'none' })
      }
    })
  },

  onInputNickname(e) {
    this.setData({ 'form.nickname': e.detail.value })
  },

  onRiskChange(e) {
    this.setData({ riskIndex: parseInt(e.detail.value) })
  },

  handleSave() {
    const nickname = this.data.form.nickname
    const riskLevel = this.data.riskOptions[this.data.riskIndex].value

    wx.showLoading({ title: '保存中...' })
    updateProfile({ nickname, riskLevel }).then(() => {
      wx.hideLoading()
      wx.showToast({ title: '保存成功', icon: 'success' })
      this.fetchProfile()
    }).catch(() => {
      wx.hideLoading()
    })
  },

  handleLogout() {
    wx.showModal({
      title: '确认退出',
      content: '确定要退出登录吗？',
      success: (res) => {
        if (res.confirm) {
          clearAuth()
          wx.switchTab({ url: '/pages/index/index' })
        }
      }
    })
  },

  goSettings() {
    wx.navigateTo({ url: '/pages/settings/settings' })
  }
})
