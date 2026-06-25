/**
 * 注册页面
 *
 * 用户填写用户名、手机号、密码完成注册，成功后自动登录并跳转首页。
 *
 * 手机号校验正则 /^1[3-9]\d{9}$/ 含义：
 * - 1      — 中国大陆手机号以 1 开头
 * - [3-9]  — 第二位为 3-9（覆盖三大运营商及虚拟运营商号段）
 * - \d{9}  — 后续 9 位数字
 */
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

  /** 用户名输入事件 */
  onInputUsername(e) { this.setData({ 'form.username': e.detail.value }) },
  /** 手机号输入事件 */
  onInputPhone(e) { this.setData({ 'form.phone': e.detail.value }) },
  /** 密码输入事件 */
  onInputPassword(e) { this.setData({ 'form.password': e.detail.value }) },
  /** 确认密码输入事件 */
  onInputConfirm(e) { this.setData({ 'form.confirmPassword': e.detail.value }) },

  /** 提交注册，校验表单后调用注册接口 */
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

  /** 返回登录页面（优先 navigateBack，失败时 redirectTo） */
  goLogin() {
    wx.navigateBack({
      fail: () => wx.redirectTo({ url: '/pages/login/login' })
    })
  }
})
