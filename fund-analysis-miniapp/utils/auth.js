/**
 * 用户认证模块
 *
 * 管理小程序的登录状态，包括 Token 的存取、用户信息的缓存，
 * 以及登录态检查和强制登录跳转。
 *
 * 存储方式：使用 wx.setStorageSync / getStorageSync 持久化到本地，
 * 同时同步到 getApp().globalData 供全局快速访问。
 */

/**
 * 获取当前存储的 JWT Token
 * @returns {string} Token 字符串，未登录时返回空字符串
 */
function getToken() {
  return wx.getStorageSync('token') || ''
}

/**
 * 存储 Token 到本地和全局数据
 * @param {string} token - JWT Token 字符串
 */
function setToken(token) {
  wx.setStorageSync('token', token)
  getApp().globalData.token = token
}

/**
 * 清除本地和全局的 Token
 */
function clearToken() {
  wx.removeStorageSync('token')
  getApp().globalData.token = ''
}

/**
 * 获取缓存的用户信息对象
 * @returns {Object|null} 用户信息对象，未登录时返回 null
 */
function getUserInfo() {
  return wx.getStorageSync('userInfo') || null
}

/**
 * 存储用户信息到本地和全局数据
 * @param {Object} info - 用户信息对象（包含 username、role 等字段）
 */
function setUserInfo(info) {
  wx.setStorageSync('userInfo', info)
  getApp().globalData.userInfo = info
}

/**
 * 清除全部认证信息（Token + 用户信息），用于退出登录
 */
function clearAuth() {
  clearToken()
  wx.removeStorageSync('userInfo')
  getApp().globalData.userInfo = null
}

/**
 * 判断当前是否已登录
 * @returns {boolean} 已登录返回 true，否则返回 false
 */
function isLoggedIn() {
  return !!getToken()
}

/**
 * 要求登录，未登录时自动跳转到登录页
 * @returns {boolean} 已登录返回 true，未登录返回 false（已跳转）
 */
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
