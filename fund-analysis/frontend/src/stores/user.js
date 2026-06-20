import { defineStore } from 'pinia'
import { ref } from 'vue'
import { login as loginApi, register as registerApi, getProfile } from '@/api/user'

export const useUserStore = defineStore('user', () => {
  const token = ref(localStorage.getItem('token') || '')
  const userInfo = ref(JSON.parse(localStorage.getItem('userInfo') || 'null'))

  async function login(form) {
    const res = await loginApi(form)
    token.value = res.accessToken
    userInfo.value = res.user
    localStorage.setItem('token', res.accessToken)
    localStorage.setItem('userInfo', JSON.stringify(res.user))
    // 登录后立即获取完整用户信息（含头像）
    try {
      const profile = await getProfile()
      userInfo.value = profile
      localStorage.setItem('userInfo', JSON.stringify(profile))
    } catch (e) { /* ignore */ }
    return res
  }

  async function register(form) {
    const res = await registerApi(form)
    token.value = res.accessToken
    userInfo.value = res.user
    localStorage.setItem('token', res.accessToken)
    localStorage.setItem('userInfo', JSON.stringify(res.user))
    return res
  }

  async function fetchProfile() {
    const res = await getProfile()
    userInfo.value = res
    localStorage.setItem('userInfo', JSON.stringify(res))
    return res
  }

  function logout() {
    token.value = ''
    userInfo.value = null
    localStorage.removeItem('token')
    localStorage.removeItem('userInfo')
  }

  return { token, userInfo, login, register, fetchProfile, logout }
})
