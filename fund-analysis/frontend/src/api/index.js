import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { getCache, setCache } from '@/utils/cache'
import { recordApiPerformance } from '@/utils/performance'

// 重试配置
const RETRY_CONFIG = {
  retries: 2,
  retryDelay: 1000,
  retryCondition: (error) => {
    // 网络错误或5xx服务器错误时重试
    return !error.response || (error.response.status >= 500 && error.response.status <= 599)
  }
}

/**
 * Axios API 实例模块
 *
 * <p>封装 Axios 实例，提供统一的请求/响应处理、错误处理和智能缓存功能。</p>
 *
 * <p>功能特性：</p>
 * <ul>
 *   <li>自动附加 JWT Token 到请求头</li>
 *   <li>GET 请求智能缓存（基于 sessionStorage）</li>
 *   <li>统一的错误处理和用户提示</li>
 *   <li>401 响应自动跳转登录页</li>
 *   <li>自动解包 ApiResponse.data</li>
 * </ul>
 */

/** 创建 Axios 实例 */
const api = axios.create({
  baseURL: '/api/v1',
  timeout: 30000,
  headers: {
    'Content-Type': 'application/json'
  }
})

/**
 * 请求拦截器
 *
 * <p>处理请求前的逻辑：</p>
 * <ul>
 *   <li>自动附加 JWT Token 到 Authorization 头</li>
 *   <li>GET 请求检查缓存，命中时使用自定义适配器返回缓存数据</li>
 * </ul>
 */
api.interceptors.request.use(
  config => {
    const token = localStorage.getItem('token')
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }

    // 记录请求开始时间
    config._requestTime = Date.now()

    // GET 请求检查缓存
    if (config.method === 'get') {
      const cached = getCache(config.url, config.params)
      if (cached) {
        // 使用自定义适配器返回缓存数据，避免发送真实请求
        config.adapter = () => {
          return Promise.resolve({
            data: { code: 200, data: cached },
            status: 200,
            statusText: 'OK',
            headers: {},
            config,
            request: {}
          })
        }
      }
    }

    return config
  },
  error => Promise.reject(error)
)

/**
 * 响应拦截器
 *
 * <p>处理响应后的逻辑：</p>
 * <ul>
 *   <li>解包 ApiResponse.data</li>
 *   <li>缓存 GET 请求的响应</li>
 *   <li>统一错误处理和用户提示</li>
 *   <li>401 响应自动跳转登录页</li>
 * </ul>
 */
api.interceptors.response.use(
  response => {
    // 记录API性能
    const duration = Date.now() - (response.config._requestTime || Date.now())
    recordApiPerformance(response.config.url, duration, true)

    const { data } = response
    if (data.code === 200) {
      // 缓存 GET 请求的响应
      if (response.config.method === 'get') {
        if (data.data != null) {
          setCache(response.config.url, response.config.params, data.data)
        }
      }
      return data.data
    }
    ElMessage.error(data.message || '请求失败')
    return Promise.reject(new Error(data.message))
  },
  async error => {
    // 记录失败的API请求
    if (error.config) {
      const duration = Date.now() - (error.config._requestTime || Date.now())
      recordApiPerformance(error.config.url, duration, false)
    }
    const config = error.config

    // 初始化重试计数
    if (!config.__retryCount) {
      config.__retryCount = 0
    }

    // 检查是否应该重试（只重试GET请求，避免POST/PUT/DELETE重复执行）
    if (
      config.method === 'get' &&
      config.__retryCount < RETRY_CONFIG.retries &&
      RETRY_CONFIG.retryCondition(error)
    ) {
      config.__retryCount++

      // 等待后重试
      await new Promise(resolve => setTimeout(resolve, RETRY_CONFIG.retryDelay))

      // 重新发起请求
      return api(config)
    }

    // 重试耗尽，显示错误
    if (error.response) {
      const { status, data } = error.response
      if (status === 401) {
        // 游客模式：不跳转登录页，只提示需要登录
        localStorage.removeItem('token')
        ElMessage.warning('请登录后操作')
      } else {
        ElMessage.error(data?.message || '服务器错误')
      }
    } else {
      ElMessage.error('网络连接失败')
    }
    return Promise.reject(error)
  }
)

export default api
