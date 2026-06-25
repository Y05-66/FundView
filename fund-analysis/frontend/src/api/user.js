/**
 * 用户相关 API 模块
 * 提供用户认证、注册、个人信息管理及头像上传等功能
 * @module api/user
 */
import api from './index'

/**
 * 用户登录
 * @param {Object} data - 登录参数
 * @param {string} data.username - 用户名
 * @param {string} data.password - 密码
 * @returns {Promise<Object>} 登录结果，包含 token 和用户信息
 */
export function login(data) {
  return api.post('/auth/login', data)
}

/**
 * 用户注册
 * @param {Object} data - 注册参数
 * @param {string} data.username - 用户名
 * @param {string} data.password - 密码
 * @param {string} [data.email] - 邮箱（可选）
 * @returns {Promise<Object>} 注册结果
 */
export function register(data) {
  return api.post('/auth/register', data)
}

/**
 * 获取当前用户个人信息
 * @returns {Promise<Object>} 用户资料（头像、昵称、手机号等）
 */
export function getProfile() {
  return api.get('/users/profile')
}

/**
 * 更新当前用户个人信息
 * @param {Object} data - 待更新的字段（昵称、手机号等）
 * @returns {Promise<Object>} 更新结果
 */
export function updateProfile(data) {
  return api.put('/users/profile', data)
}

/**
 * 上传用户头像
 * @param {File} file - 图片文件对象
 * @returns {Promise<Object>} 上传结果，包含新头像 URL
 */
export function uploadAvatar(file) {
  const formData = new FormData()
  formData.append('file', file)
  return api.post('/users/avatar/upload', formData, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}
