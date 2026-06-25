/**
 * 登录页面
 *
 * 用户输入用户名和密码进行登录，成功后存储 Token 和用户信息，
 * 并跳转到首页。支持跳转到注册页面。
 */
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

  /** 用户名输入事件 */
  onInputUsername(e) {
    this.setData({ 'form.username': e.detail.value })
  },

  /** 密码输入事件 */
  onInputPassword(e) {
    this.setData({ 'form.password': e.detail.value })
  },

  /** 提交登录，校验表单后调用登录接口 */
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
      if (res && res.accessToken) {
        setToken(res.accessToken)
        setUserInfo(res.user)
        wx.showToast({ title: '登录成功', icon: 'success' })
        setTimeout(() => {
          wx.switchTab({ url: '/pages/simulation/simulation' })
        }, 500)
      } else {
        wx.showToast({ title: '登录失败，请重试', icon: 'none' })
      }
    }).catch(e => {
      wx.hideLoading()
      // 错误消息已由 request.js 的拦截器显示
    })
  },

  /** 跳转到注册页面 */
  goRegister() {
    wx.navigateTo({ url: '/pages/register/register' })
  }
})
