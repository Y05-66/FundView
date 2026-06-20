/**
 * 性能监控工具模块
 *
 * <p>监控页面加载性能、API响应时间、资源加载等指标。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>页面加载性能监控（FCP, LCP, FID, CLS）</li>
 *   <li>API请求耗时统计</li>
 *   <li>资源加载监控</li>
 *   <li>性能数据上报</li>
 * </ul>
 */

// 性能数据存储
const metrics = {
  // 页面加载指标
  pageLoad: {
    fcp: null,      // First Contentful Paint
    lcp: null,      // Largest Contentful Paint
    fid: null,      // First Input Delay
    cls: null,      // Cumulative Layout Shift
    ttfb: null,     // Time to First Byte
    loadTime: null  // 页面完全加载时间
  },
  // API请求统计
  api: {
    totalRequests: 0,
    totalTime: 0,
    slowRequests: [],  // 超过1秒的请求
    failedRequests: 0
  },
  // 资源加载
  resources: {
    slowResources: []  // 超过2秒的资源
  }
}

// 慢请求阈值（毫秒）
const SLOW_REQUEST_THRESHOLD = 1000
const SLOW_RESOURCE_THRESHOLD = 2000

/**
 * 初始化性能监控
 */
export function initPerformanceMonitoring() {
  if (typeof window === 'undefined') return

  // 监控 First Contentful Paint (FCP)
  if ('PerformanceObserver' in window) {
    try {
      const fcpObserver = new PerformanceObserver((entryList) => {
        const entries = entryList.getEntries()
        if (entries.length > 0) {
          metrics.pageLoad.fcp = entries[0].startTime
        }
      })
      fcpObserver.observe({ entryTypes: ['paint'] })
    } catch (e) {
      console.warn('FCP observer not supported')
    }

    // 监控 Largest Contentful Paint (LCP)
    try {
      const lcpObserver = new PerformanceObserver((entryList) => {
        const entries = entryList.getEntries()
        if (entries.length > 0) {
          metrics.pageLoad.lcp = entries[entries.length - 1].startTime
        }
      })
      lcpObserver.observe({ entryTypes: ['largest-contentful-paint'] })
    } catch (e) {
      console.warn('LCP observer not supported')
    }

    // 监控 First Input Delay (FID)
    try {
      const fidObserver = new PerformanceObserver((entryList) => {
        const entries = entryList.getEntries()
        if (entries.length > 0) {
          metrics.pageLoad.fid = entries[0].processingStart - entries[0].startTime
        }
      })
      fidObserver.observe({ entryTypes: ['first-input'] })
    } catch (e) {
      console.warn('FID observer not supported')
    }

    // 监控 Cumulative Layout Shift (CLS)
    try {
      let clsValue = 0
      const clsObserver = new PerformanceObserver((entryList) => {
        for (const entry of entryList.getEntries()) {
          if (!entry.hadRecentInput) {
            clsValue += entry.value
          }
        }
        metrics.pageLoad.cls = clsValue
      })
      clsObserver.observe({ entryTypes: ['layout-shift'] })
    } catch (e) {
      console.warn('CLS observer not supported')
    }
  }

  // 页面加载完成后计算TTFB和加载时间
  window.addEventListener('load', () => {
    const navigation = performance.getEntriesByType('navigation')[0]
    if (navigation) {
      metrics.pageLoad.ttfb = navigation.responseStart - navigation.requestStart
      metrics.pageLoad.loadTime = navigation.loadEventEnd - navigation.startTime
    }

    // 检查慢资源
    const resources = performance.getEntriesByType('resource')
    resources.forEach(resource => {
      if (resource.duration > SLOW_RESOURCE_THRESHOLD) {
        metrics.resources.slowResources.push({
          name: resource.name,
          duration: resource.duration,
          type: resource.initiatorType
        })
      }
    })
  })
}

/**
 * 记录API请求性能
 * @param {string} url - 请求URL
 * @param {number} duration - 请求耗时（毫秒）
 * @param {boolean} success - 是否成功
 */
export function recordApiPerformance(url, duration, success = true) {
  metrics.api.totalRequests++
  metrics.api.totalTime += duration

  if (!success) {
    metrics.api.failedRequests++
  }

  if (duration > SLOW_REQUEST_THRESHOLD) {
    metrics.api.slowRequests.push({
      url,
      duration,
      timestamp: Date.now()
    })

    // 只保留最近20条慢请求
    if (metrics.api.slowRequests.length > 20) {
      metrics.api.slowRequests.shift()
    }
  }
}

/**
 * 获取性能指标
 * @returns {Object} 性能指标数据
 */
export function getPerformanceMetrics() {
  return {
    ...metrics,
    api: {
      ...metrics.api,
      avgResponseTime: metrics.api.totalRequests > 0
        ? Math.round(metrics.api.totalTime / metrics.api.totalRequests)
        : 0
    }
  }
}

/**
 * 获取页面加载性能评分
 * @returns {Object} 评分结果
 */
export function getPerformanceScore() {
  const scores = {
    fcp: scoreMetric(metrics.pageLoad.fcp, [1800, 3000]),
    lcp: scoreMetric(metrics.pageLoad.lcp, [2500, 4000]),
    fid: scoreMetric(metrics.pageLoad.fid, [100, 300]),
    cls: scoreMetric(metrics.pageLoad.cls, [0.1, 0.25], true)
  }

  const totalScore = Object.values(scores).reduce((sum, s) => sum + s, 0) / 4

  return {
    total: Math.round(totalScore),
    metrics: scores,
    grade: totalScore >= 90 ? 'A' : totalScore >= 75 ? 'B' : totalScore >= 50 ? 'C' : 'D'
  }
}

/**
 * 指标评分
 * @param {number} value - 指标值
 * @param {Array} thresholds - 阈值 [good, poor]
 * @param {boolean} lower - 是否越低越好
 * @returns {number} 0-100分
 */
function scoreMetric(value, thresholds, lower = false) {
  if (value == null) return 50

  if (lower) {
    if (value <= thresholds[0]) return 100
    if (value >= thresholds[1]) return 0
    return Math.round(100 - ((value - thresholds[0]) / (thresholds[1] - thresholds[0])) * 100)
  } else {
    if (value <= thresholds[0]) return 100
    if (value >= thresholds[1]) return 0
    return Math.round(100 - ((value - thresholds[0]) / (thresholds[1] - thresholds[0])) * 100)
  }
}

/**
 * 上报性能数据
 * @param {string} endpoint - 上报接口地址
 */
export function reportPerformance(endpoint) {
  const data = getPerformanceMetrics()
  const score = getPerformanceScore()

  // 使用 sendBeacon 上报，不阻塞页面卸载
  if ('sendBeacon' in navigator) {
    navigator.sendBeacon(endpoint, JSON.stringify({
      metrics: data,
      score,
      url: window.location.href,
      userAgent: navigator.userAgent,
      timestamp: Date.now()
    }))
  }
}

/**
 * 清除性能数据
 */
export function clearPerformanceData() {
  metrics.api.totalRequests = 0
  metrics.api.totalTime = 0
  metrics.api.slowRequests = []
  metrics.api.failedRequests = 0
  metrics.resources.slowResources = []
}

export default {
  initPerformanceMonitoring,
  recordApiPerformance,
  getPerformanceMetrics,
  getPerformanceScore,
  reportPerformance,
  clearPerformanceData
}
