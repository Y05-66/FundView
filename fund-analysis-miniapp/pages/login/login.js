const { login } = require('../../utils/api')
const { setToken, setUserInfo } = require('../../utils/auth')
const themeBehavior = require('../../utils/theme-behavior')

Page({
  behaviors: [themeBehavior],
  data: {
    form: {
      username: '',
      password: ''
    }
  },

  onInputUsername(e) {
    this.setData({ 'form.username': e.detail.value })
  },

  onInputPassword(e) {
    this.setData({ 'form.password': e.detail.value })
  },

  handleLogin() {
    const { username, password } = this.data.form
    if (!username) {
      wx.showToast({ title: '请输入用户名', icon: 'none' })
      return
    }
    if (!password) {
      wx.showToast({ title: '请输入密码', icon: 'none' })
      return
    }

    wx.showLoading({ title: '登录中...' })
    login({ username, password }).then(res => {
      wx.hideLoading()
      setToken(res.accessToken)
      setUserInfo(res.user)
      wx.switchTab({ url: '/pages/index/index' })
    }).catch(() => {
      wx.hideLoading()
    })
  },

  goRegister() {
    wx.navigateTo({ url: '/pages/register/register' })
  }
})
