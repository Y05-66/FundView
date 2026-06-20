const { register } = require('../../utils/api')
const { setToken, setUserInfo } = require('../../utils/auth')
const themeBehavior = require('../../utils/theme-behavior')

Page({
  behaviors: [themeBehavior],
  data: {
    form: {
      username: '',
      phone: '',
      password: '',
      confirmPassword: ''
    }
  },

  onInputUsername(e) { this.setData({ 'form.username': e.detail.value }) },
  onInputPhone(e) { this.setData({ 'form.phone': e.detail.value }) },
  onInputPassword(e) { this.setData({ 'form.password': e.detail.value }) },
  onInputConfirm(e) { this.setData({ 'form.confirmPassword': e.detail.value }) },

  handleRegister() {
    const { username, phone, password, confirmPassword } = this.data.form

    if (!username) {
      wx.showToast({ title: '请输入用户名', icon: 'none' }); return
    }
    if (!phone || !/^1[3-9]\d{9}$/.test(phone)) {
      wx.showToast({ title: '请输入正确的手机号', icon: 'none' }); return
    }
    if (!password || password.length < 6) {
      wx.showToast({ title: '密码至少6位', icon: 'none' }); return
    }
    if (password !== confirmPassword) {
      wx.showToast({ title: '两次密码不一致', icon: 'none' }); return
    }

    wx.showLoading({ title: '注册中...' })
    register({ username, phone, password }).then(res => {
      wx.hideLoading()
      setToken(res.accessToken)
      setUserInfo(res.user)
      wx.switchTab({ url: '/pages/index/index' })
    }).catch(() => {
      wx.hideLoading()
    })
  },

  goLogin() {
    wx.navigateBack()
  }
})
