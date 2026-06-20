function getToken() {
  return wx.getStorageSync('token') || ''
}

function setToken(token) {
  wx.setStorageSync('token', token)
  getApp().globalData.token = token
}

function clearToken() {
  wx.removeStorageSync('token')
  getApp().globalData.token = ''
}

function getUserInfo() {
  return wx.getStorageSync('userInfo') || null
}

function setUserInfo(info) {
  wx.setStorageSync('userInfo', info)
  getApp().globalData.userInfo = info
}

function clearAuth() {
  clearToken()
  wx.removeStorageSync('userInfo')
  getApp().globalData.userInfo = null
}

function isLoggedIn() {
  return !!getToken()
}

function requireAuth() {
  if (!isLoggedIn()) {
    wx.redirectTo({ url: '/pages/login/login' })
    return false
  }
  return true
}

module.exports = {
  getToken, setToken, clearToken,
  getUserInfo, setUserInfo,
  clearAuth, isLoggedIn, requireAuth
}
