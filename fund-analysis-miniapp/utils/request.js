const app = getApp()

let isHandling401 = false

/**
 * 小程序 HTTP 请求模块
 *
 * <p>封装 wx.request，提供统一的请求/响应处理、错误处理和智能缓存功能。</p>
 *
 * <p>缓存策略：GET 请求会自动缓存响应数据，不同数据类型使用不同的缓存过期时间。</p>
 */

// ========== 缓存系统 ==========

/** 缓存 key 前缀 */
const CACHE_PREFIX = 'api_cache_'

/**
 * 缓存过期时间配置（毫秒）
 *
 * <p>后端每5秒刷新数据，前端缓存仅用于避免重复请求：</p>
 * <ul>
 *   <li>基金列表：5秒</li>
 *   <li>基金详情：5秒</li>
 *   <li>排行榜：5秒</li>
 *   <li>板块数据：5秒</li>
 *   <li>分析数据：2分钟（计算耗时，数据变化慢）</li>
 * </ul>
 */
const CACHE_TTL = {
  fundList: 5000,       // 5秒
  fundDetail: 5000,     // 5秒
  sparkline: 60000,     // 1分钟
  rankings: 5000,       // 5秒
  sectors: 5000,        // 5秒
  sectorRotation: 600000, // 10分钟（后端缓存10分钟）
  analysis: 120000,     // 2分钟
  default: 5000         // 5秒
}

/**
 * 根据 URL 判断缓存类型
 *
 * @param {string} url - API 请求 URL
 * @returns {string} 缓存类型名称
 */
function getCacheType(url) {
  if (url.includes('/funds/') && url.includes('/nav')) return 'fundDetail'
  if (url.includes('/funds/') && url.includes('/sparkline')) return 'sparkline'
  if (url.includes('/funds/') && url.includes('/drawdown')) return 'analysis'
  if (url.includes('/funds') && !url.includes('/funds/')) return 'fundList'
  if (url.includes('/rankings')) return 'rankings'
  if (url.includes('/sectors')) return 'sectors'
  if (url.includes('/sector-rotation') || url.includes('/sector-flow') || url.includes('/sector-heatmap')) return 'sectorRotation'
  if (url.includes('/analysis')) return 'analysis'
  return 'default'
}

/**
 * 生成缓存 key，URL + 排序后的查询参数拼接
 * @param {string} url - API 路径
 * @param {object} [params] - 查询参数对象
 * @returns {string} 带前缀的完整缓存 key
 */
function getCacheKey(url, params) {
  if (!params) return CACHE_PREFIX + url
  const sorted = Object.keys(params).sort().filter(k => params[k] != null).map(k => k + '=' + params[k]).join('&')
  return CACHE_PREFIX + url + (sorted ? '?' + sorted : '')
}

/**
 * 读取缓存，超过 TTL 自动失效
 * @param {string} url - API 路径
 * @param {object} [params] - 查询参数
 * @returns {*} 缓存的数据，不存在或已过期返回 null
 */
function getCache(url, params) {
  const type = getCacheType(url)
  const ttl = CACHE_TTL[type] || CACHE_TTL.default
  const key = getCacheKey(url, params)

  try {
    const cached = wx.getStorageSync(key)
    if (!cached) return null
    if (Date.now() - cached.timestamp > ttl) {
      wx.removeStorageSync(key)
      return null
    }
    return cached.data
  } catch (e) {
    return null
  }
}

/**
 * 写入缓存，存储空间满时自动清理过期缓存后重试
 * @param {string} url - API 路径
 * @param {object} [params] - 查询参数
 * @param {*} data - 要缓存的数据
 */
function setCache(url, params, data) {
  const key = getCacheKey(url, params)
  try {
    wx.setStorageSync(key, { data, timestamp: Date.now() })
  } catch (e) {
    // 存储满了，清理旧缓存
    clearExpiredCache()
    try {
      wx.setStorageSync(key, { data, timestamp: Date.now() })
    } catch (e2) {}
  }
}

/**
 * 清理所有已过期的 API 缓存（超过 60 秒的缓存条目）
 */
function clearExpiredCache() {
  try {
    const res = wx.getStorageInfoSync()
    const now = Date.now()
    res.keys.forEach(key => {
      if (key.startsWith(CACHE_PREFIX)) {
        try {
          const cached = wx.getStorageSync(key)
          if (cached && now - cached.timestamp > 60000) {
            wx.removeStorageSync(key)
          }
        } catch (e) {}
      }
    })
  } catch (e) {}
}

/**
 * 清除所有 API 缓存（用于 401 登录过期时清除过期数据）
 */
function clearAllCache() {
  try {
    const res = wx.getStorageInfoSync()
    res.keys.forEach(key => {
      if (key.startsWith(CACHE_PREFIX)) {
        wx.removeStorageSync(key)
      }
    })
  } catch (e) {}
}

/**
 * 拼接 URL 查询参数，自动过滤 undefined/null/空字符串值
 * @param {string} url - 基础 URL
 * @param {object} [params] - 查询参数对象
 * @returns {string} 完整 URL
 */
function buildUrl(url, params) {
  if (!params) return url
  const parts = Object.keys(params)
    .filter(k => params[k] !== undefined && params[k] !== null && params[k] !== '')
    .map(k => `${encodeURIComponent(k)}=${encodeURIComponent(params[k])}`)
  if (parts.length === 0) return url
  return url + (url.includes('?') ? '&' : '?') + parts.join('&')
}

/**
 * 发送 HTTP 请求（核心方法）
 *
 * 自动处理：Token 注入、缓存读写、401 登录态过期处理（防抖 3 秒）、
 * ngrok 跳过浏览器确认页、统一错误提示。
 *
 * @param {object} options - 请求配置
 * @param {string} options.url - API 路径（不含 baseUrl）
 * @param {string} [options.method='GET'] - HTTP 方法
 * @param {*} [options.data] - 请求体（POST/PUT）
 * @param {object} [options.params] - 查询参数
 * @param {object} [options.header] - 自定义请求头
 * @param {boolean} [options.useCache=true] - 是否使用缓存（仅 GET）
 * @param {number} [options.timeout=30000] - 超时时间（毫秒）
 * @returns {Promise<*>} 解析为 ApiResponse.data
 */
function request(options) {
  const { url, method = 'GET', data, params, header = {}, useCache = true } = options

  // GET 请求检查缓存
  if (method === 'GET' && useCache) {
    const cached = getCache(url, params)
    if (cached) {
      return Promise.resolve(cached)
    }
  }

  const fullUrl = buildUrl(app.globalData.baseUrl + url, params)

  const token = wx.getStorageSync('token')
  if (token) {
    header['Authorization'] = 'Bearer ' + token
  }
  if (method !== 'GET' && !header['Content-Type']) {
    header['Content-Type'] = 'application/json'
  }
  // ngrok 跳过浏览器确认页面（仅 ngrok 地址时生效）
  if (fullUrl.includes('ngrok')) {
    header['ngrok-skip-browser-warning'] = 'true'
  }

  return new Promise((resolve, reject) => {
    wx.request({
      url: fullUrl,
      method,
      data,
      header,
      // 支持自定义超时（如基金诊断接口需要更长超时）
      timeout: options.timeout || 30000,
      success(res) {
        if (res.statusCode === 200) {
          const body = res.data
          if (body.code === 200) {
            // 缓存 GET 请求的响应
            if (method === 'GET' && useCache) {
              setCache(url, params, body.data)
            }
            resolve(body.data)
          } else {
            wx.showToast({ title: body.message || '请求失败', icon: 'none' })
            reject(new Error(body.message || '请求失败'))
          }
        } else if (res.statusCode === 401) {
          // 区分两种场景：
          // 1. 请求携带了 token（登录态失效或过期）→ 清理凭证并引导登录
          // 2. 请求未携带 token（游客访问个人化接口）→ 静默拒绝，由页面在用户
          //    主动触发个人化功能时引导登录，避免打断游客浏览公开页面
          if (token) {
            // 登录态失效：清理本地凭证并引导登录（防抖：3秒内只处理一次）
            if (!isHandling401) {
              isHandling401 = true
              wx.removeStorageSync('token')
              wx.removeStorageSync('userInfo')
              app.globalData.token = ''
              app.globalData.userInfo = null
              // 清除所有 API 缓存，避免登录过期后仍显示旧数据
              clearAllCache()
              wx.showToast({ title: '登录已过期,请重新登录', icon: 'none' })
              // 自动跳转登录页
              setTimeout(() => {
                const pages = getCurrentPages()
                const current = pages.length > 0 ? pages[pages.length - 1].route : ''
                if (current !== 'pages/login/login' && current !== 'pages/register/register') {
                  wx.redirectTo({ url: '/pages/login/login' })
                }
                isHandling401 = false
              }, 600)
            }
          }
          reject(new Error('未授权'))
        } else {
          const msg = res.data && res.data.message ? res.data.message : '服务器错误'
          wx.showToast({ title: msg, icon: 'none' })
          reject(new Error(msg))
        }
      },
      fail(err) {
        wx.showToast({ title: '网络连接失败', icon: 'none' })
        reject(err)
      }
    })
  })
}

/**
 * GET 请求
 * @param {string} url - API 路径
 * @param {object} params - 查询参数
 * @param {boolean} useCache - 是否使用缓存
 * @param {object} options - 额外选项（如 { timeout: 60000 }）
 */
function get(url, params, useCache = true, options = {}) {
  return request({ url, method: 'GET', params, useCache, ...options })
}

/**
 * POST 请求（不使用缓存）
 * @param {string} url - API 路径
 * @param {*} data - 请求体
 * @returns {Promise<*>} 解析为响应数据
 */
function post(url, data) {
  return request({ url, method: 'POST', data, useCache: false })
}

/**
 * PUT 请求（不使用缓存）
 * @param {string} url - API 路径
 * @param {*} data - 请求体
 * @param {object} [params] - 查询参数
 * @returns {Promise<*>} 解析为响应数据
 */
function put(url, data, params) {
  return request({ url, method: 'PUT', data, params, useCache: false })
}

/**
 * DELETE 请求（不使用缓存）
 * @param {string} url - API 路径
 * @param {object} [params] - 查询参数
 * @returns {Promise<*>} 解析为响应数据
 */
function del(url, params) {
  return request({ url, method: 'DELETE', params, useCache: false })
}

/**
 * 清除指定 URL 的缓存
 * 用于采集数据后强制刷新，避免返回旧缓存
 * @param {string} url - API URL
 * @param {object} [params] - 请求参数
 */
function removeCache(url, params) {
  const key = getCacheKey(url, params)
  try { wx.removeStorageSync(key) } catch (e) {}
}

module.exports = { request, get, post, put, del, clearExpiredCache, clearAllCache, removeCache }