/**
 * 智能数据缓存工具
 *
 * <p>使用 sessionStorage 缓存 API 响应，减少重复请求。</p>
 *
 * <p>优化特性：</p>
 * <ul>
 *   <li>基于 URL 的智能 TTL 配置</li>
 *   <li>LRU 策略：缓存满时优先清除最久未访问的数据</li>
 *   <li>缓存统计：命中率、大小监控</li>
 *   <li>自动清理过期缓存</li>
 * </ul>
 */

const CACHE_PREFIX = 'fund_cache_'
const MAX_CACHE_ITEMS = 200 // 最大缓存条目数

// 缓存 TTL 配置 (毫秒)
const CACHE_TTL = {
  fundList: 30 * 1000,        // 基金列表: 30秒
  fundDetail: 60 * 1000,      // 基金详情: 60秒
  rankings: 30 * 1000,        // 排行榜: 30秒
  sectors: 5 * 60 * 1000,     // 板块数据: 5分钟 (行业轮动等)
  marketIndex: 5 * 1000,      // 市场指数: 5秒 (后端每5秒刷新)
  analysis: 120 * 1000,       // 分析数据: 2分钟
  healthScore: 300 * 1000,    // 健康评分: 5分钟
  sparkline: 60 * 1000,       // 迷你走势图: 1分钟
  benchmark: 120 * 1000,      // 基准对比: 2分钟
  default: 30 * 1000          // 默认: 30秒
}

// 缓存统计
const stats = {
  hits: 0,
  misses: 0,
  sets: 0
}

/**
 * 生成缓存 key
 */
function getCacheKey(url, params = {}) {
  const sortedParams = Object.keys(params)
    .sort()
    .filter(key => params[key] !== undefined && params[key] !== null)
    .map(key => {
      const val = params[key]
      const str = typeof val === 'object' ? JSON.stringify(val) : String(val)
      return `${key}=${str}`
    })
    .join('&')

  return CACHE_PREFIX + url + (sortedParams ? '?' + sortedParams : '')
}

/**
 * 根据 URL 判断缓存类型
 */
function getCacheType(url) {
  if (url.includes('/funds/') && url.includes('/nav')) return 'fundDetail'
  if (url.includes('/funds') && !url.includes('/funds/')) return 'fundList'
  if (url.includes('/rankings')) return 'rankings'
  if (url.includes('/sector-rotation') || url.includes('/sector-flow') || url.includes('/sector-heatmap')) return 'sectors'
  if (url.includes('/sectors')) return 'sectors'
  if (url.includes('/market/indices')) return 'marketIndex'
  if (url.includes('/market/commodities')) return 'marketIndex'
  if (url.includes('/market/top-holdings')) return 'fundList'
  if (url.includes('/market')) return 'marketIndex'
  if (url.includes('/analysis') || url.includes('/performance') || url.includes('/risk')) return 'analysis'
  if (url.includes('/health')) return 'healthScore'
  return 'default'
}

/**
 * 获取缓存 TTL
 */
function getTTL(url) {
  const type = getCacheType(url)
  return CACHE_TTL[type]
}

/**
 * 从缓存获取数据
 * @param {string} url - API URL
 * @param {object} params - 请求参数
 * @returns {object|null} 缓存的数据，如果过期或不存在返回 null
 */
export function getCache(url, params = {}) {
  const ttl = getTTL(url)
  if (ttl === 0) return null // 不缓存

  const key = getCacheKey(url, params)
  const cached = sessionStorage.getItem(key)

  if (!cached) {
    stats.misses++
    return null
  }

  try {
    const { data, timestamp } = JSON.parse(cached)
    const now = Date.now()

    // 检查是否过期
    if (now - timestamp > ttl) {
      sessionStorage.removeItem(key)
      stats.misses++
      return null
    }

    // LRU eviction uses original timestamp (no write-on-read overhead)

    stats.hits++
    return data
  } catch (e) {
    sessionStorage.removeItem(key)
    stats.misses++
    return null
  }
}

/**
 * 设置缓存
 * @param {string} url - API URL
 * @param {object} params - 请求参数
 * @param {object} data - 要缓存的数据
 */
export function setCache(url, params = {}, data) {
  const ttl = getTTL(url)
  if (ttl === 0) return // 不缓存

  const key = getCacheKey(url, params)
  const now = Date.now()
  const cacheEntry = {
    data,
    timestamp: now,
    lastAccess: now
  }

  try {
    // 检查缓存条目数量，实施LRU淘汰
    evictIfNeeded()

    sessionStorage.setItem(key, JSON.stringify(cacheEntry))
    stats.sets++
  } catch (e) {
    // sessionStorage 满了，清除旧缓存后重试
    clearExpiredCache()
    evictLRU()
    try {
      sessionStorage.setItem(key, JSON.stringify(cacheEntry))
      stats.sets++
    } catch (e2) {
      console.warn('Cache storage full, skipping cache')
    }
  }
}

/**
 * LRU淘汰：当缓存条目超过最大数量时，清除最久未访问的
 */
function evictIfNeeded() {
  const cacheKeys = getCacheKeys()
  if (cacheKeys.length < MAX_CACHE_ITEMS) return

  // 按最后访问时间排序，清除最旧的20%
  const entries = cacheKeys.map(key => {
    try {
      const cached = JSON.parse(sessionStorage.getItem(key))
      return { key, lastAccess: cached.lastAccess || cached.timestamp }
    } catch {
      return { key, lastAccess: 0 }
    }
  }).sort((a, b) => a.lastAccess - b.lastAccess)

  const toRemove = Math.floor(MAX_CACHE_ITEMS * 0.2)
  entries.slice(0, toRemove).forEach(e => sessionStorage.removeItem(e.key))
}

/**
 * 获取所有缓存键
 */
function getCacheKeys() {
  const keys = []
  for (let i = 0; i < sessionStorage.length; i++) {
    const key = sessionStorage.key(i)
    if (key.startsWith(CACHE_PREFIX)) {
      keys.push(key)
    }
  }
  return keys
}

/**
 * LRU淘汰：清除最久未访问的缓存
 */
function evictLRU() {
  const cacheKeys = getCacheKeys()
  const entries = cacheKeys.map(key => {
    try {
      const cached = JSON.parse(sessionStorage.getItem(key))
      return { key, lastAccess: cached.lastAccess || cached.timestamp }
    } catch {
      return { key, lastAccess: 0 }
    }
  }).sort((a, b) => a.lastAccess - b.lastAccess)

  // 清除最旧的30%
  const toRemove = Math.max(1, Math.floor(entries.length * 0.3))
  entries.slice(0, toRemove).forEach(e => sessionStorage.removeItem(e.key))
}

/**
 * 清除指定 URL 的缓存
 */
export function invalidateCache(url, params = {}) {
  const key = getCacheKey(url, params)
  sessionStorage.removeItem(key)
}

/**
 * 按 URL 前缀清除所有匹配的缓存
 * @param {string} urlPrefix - URL 前缀，如 '/rankings/hot'
 */
export function invalidateCacheByPrefix(urlPrefix) {
  const keysToRemove = []
  for (let i = 0; i < sessionStorage.length; i++) {
    const key = sessionStorage.key(i)
    if (key.startsWith(CACHE_PREFIX) && key.includes(urlPrefix)) {
      keysToRemove.push(key)
    }
  }
  keysToRemove.forEach(key => sessionStorage.removeItem(key))
}

/**
 * 清除所有过期缓存
 */
export function clearExpiredCache() {
  const now = Date.now()
  const keysToRemove = []

  for (let i = 0; i < sessionStorage.length; i++) {
    const key = sessionStorage.key(i)
    if (key.startsWith(CACHE_PREFIX)) {
      try {
        const cached = JSON.parse(sessionStorage.getItem(key))
        const url = key.replace(CACHE_PREFIX, '').split('?')[0]
        const ttl = getTTL(url)

        if (now - cached.timestamp > ttl) {
          keysToRemove.push(key)
        }
      } catch (e) {
        keysToRemove.push(key)
      }
    }
  }

  keysToRemove.forEach(key => sessionStorage.removeItem(key))
}

/**
 * 清除所有缓存
 */
export function clearAllCache() {
  const keysToRemove = []

  for (let i = 0; i < sessionStorage.length; i++) {
    const key = sessionStorage.key(i)
    if (key.startsWith(CACHE_PREFIX)) {
      keysToRemove.push(key)
    }
  }

  keysToRemove.forEach(key => sessionStorage.removeItem(key))
}

/**
 * 获取缓存统计信息
 * @returns {Object} 统计信息
 */
export function getCacheStats() {
  const total = stats.hits + stats.misses
  return {
    hits: stats.hits,
    misses: stats.misses,
    sets: stats.sets,
    hitRate: total > 0 ? ((stats.hits / total) * 100).toFixed(1) + '%' : '0%',
    itemCount: getCacheKeys().length
  }
}

/**
 * 重置缓存统计
 */
export function resetCacheStats() {
  stats.hits = 0
  stats.misses = 0
  stats.sets = 0
}

export default {
  getCache,
  setCache,
  invalidateCache,
  clearExpiredCache,
  clearAllCache,
  getCacheStats,
  resetCacheStats
}
