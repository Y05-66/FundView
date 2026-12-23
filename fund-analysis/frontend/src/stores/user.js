/**
 * @module stores/user
 * @description 用户认证状态管理 Store
 *
 * 管理用户登录、注册、登出及个人资料等认证相关的全局状态。
 * 使用 Pinia composition API 模式，token 和 userInfo 持久化到 localStorage。
 *
 * @example
 * import { useUserStore } from '@/stores/user'
 * const userStore = useUserStore()
 * await userStore.login({ username: 'admin', password: '123456' })
 */

import { defineStore } from 'pinia'
import { ref } from 'vue'
import { login as loginApi, register as registerApi, getProfile } from '@/api/user'

export const useUserStore = defineStore('user', () => {
  const token = ref(localStorage.getItem('token') || '')
  // 防御性解析：localStorage 数据可能被手动修改或浏览器崩溃导致损坏
  let parsedUserInfo = null
  try {
    parsedUserInfo = JSON.parse(localStorage.getItem('userInfo') || 'null')
  } catch (e) {
    localStorage.removeItem('userInfo')
  }
  const userInfo = ref(parsedUserInfo)

  /**
   * 用户登录
   * 调用登录接口获取 token 和用户信息，持久化到 localStorage，并自动获取完整用户资料（含头像）。
   * @param {{ username: string, password: string }} form - 登录表单
   * @returns {Promise<Object>} 登录响应（含 accessToken 和 user）
   */
  async function login(form) {
    const res = await loginApi(form)
    token.value = res.accessToken
    userInfo.value = res.user
    localStorage.setItem('token', res.accessToken)
    localStorage.setItem('userInfo', JSON.stringify(res.user))
    // 清除游客入口标识：正式登录后，下次进入需重新选择身份
    localStorage.removeItem('guest_entered')
    // 登录后立即获取完整用户信息（含头像）
    try {
      const profile = await getProfile()
      userInfo.value = profile
      localStorage.setItem('userInfo', JSON.stringify(profile))
    } catch (e) { /* ignore */ }
    return res
  }

  /**
   * 用户注册
   * 调用注册接口创建新用户，成功后自动登录并持久化 token。
   * @param {{ username: string, password: string, nickname?: string }} form - 注册表单
   * @returns {Promise<Object>} 注册响应（含 accessToken 和 user）
   */
  async function register(form) {
    const res = await registerApi(form)
    token.value = res.accessToken
    userInfo.value = res.user
    localStorage.setItem('token', res.accessToken)
    localStorage.setItem('userInfo', JSON.stringify(res.user))
    // 清除游客入口标识：正式注册后，下次进入需重新选择身份
    localStorage.removeItem('guest_entered')
    return res
  }

  /**
   * 获取当前用户资料
   * 从后端获取最新用户信息并更新 store 和 localStorage。
   * @returns {Promise<Object>} 用户资料对象
   */
  async function fetchProfile() {
    const res = await getProfile()
    userInfo.value = res
    localStorage.setItem('userInfo', JSON.stringify(res))
    return res
  }

  /**
   * 用户登出
   * 清空 store 中的 token 和 userInfo，并从 localStorage 中移除。
   */
  function logout() {
    token.value = ''
    userInfo.value = null
    localStorage.removeItem('token')
    localStorage.removeItem('userInfo')
    // 清除游客入口标识：退出登录后回到入口选择页，重新选择身份
    localStorage.removeItem('guest_entered')
  }

  return { token, userInfo, login, register, fetchProfile, logout }
})