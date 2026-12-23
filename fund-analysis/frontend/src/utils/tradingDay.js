/**
 * 交易日判断工具
 *
 * <p>用于判断是否为交易日、是否在涨幅数据展示时间段内。
 * 节假日与调休工作日数据从后端公开接口 /admin/config/holidays 动态获取，
 * 代码中不写死任何节假日安排。</p>
 */
import { ref } from 'vue'
import api from '@/api'

/** 节假日数据就绪标志（数据加载完成后置 true，用于触发页面重新计算） */
export const holidayDataReady = ref(false)

/** 动态节假日数据缓存：{ year: { holidays:Set, specialWorkingDays:Set } } */
const holidayMap = {}

/** 加载标志，避免并发重复请求 */
let loadingPromise = null

/**
 * 加载节假日与调休工作日数据（幂等，多次调用仅发起一次请求）
 *
 * <p>请求后端公开接口获取当年及次年数据；后端在远程 API 不可用时
 * 会以内置静态数据兜底合并返回，保证前端始终能获得完整数据。
 * 加载失败时回退到基础工作日判断（周一到周五）。</p>
 */
export function initTradingDay() {
  if (Object.keys(holidayMap).length) return Promise.resolve()
  if (loadingPromise) return loadingPromise
  loadingPromise = api.get('/admin/config/holidays')
    .then(list => {
      for (const item of (list || [])) {
        if (!item || item.year == null) continue
        holidayMap[item.year] = {
          holidays: new Set(item.holidays || []),
          specialWorkingDays: new Set(item.specialWorkingDays || [])
        }
      }
      holidayDataReady.value = true
    })
    .catch(err => {
      console.warn('[tradingDay] 节假日数据加载失败，回退到基础工作日判断', err)
    })
    .finally(() => {
      loadingPromise = null
    })
  return loadingPromise
}

// 模块加载时自动初始化节假日数据
initTradingDay()

/**
 * 获取当前北京时间
 */
export function getBeijingTime() {
  return new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Shanghai' }))
}

/**
 * 判断是否为交易日
 *
 * <p>优先使用后端动态获取的节假日与调休数据判断；
 * 数据未加载或对应年份缺失时，仅按基础工作日（周一到周五）判断，
 * 不内置任何节假日名单。</p>
 *
 * @param {Date} date - 可选，默认当前时间
 * @returns {boolean}
 */
export function isTradingDay(date) {
  const d = date || getBeijingTime()
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const dateStr = `${year}-${month}-${day}`
  const dayOfWeek = d.getDay() // 0=周日, 6=周六

  const data = holidayMap[year]
  if (data) {
    // 法定节假日：休市
    if (data.holidays.has(dateStr)) {
      return false
    }
    // 调休工作日（周末补班）：开市
    if (data.specialWorkingDays.has(dateStr)) {
      return true
    }
  }

  // 基础工作日判断（周一到周五）
  return dayOfWeek >= 1 && dayOfWeek <= 5
}

/**
 * 获取上一个交易日日期
 *
 * <p>从指定日期往前查找，跳过所有非交易日（节假日、周末），
 * 找到最近的一个交易日并返回格式化的日期字符串。</p>
 *
 * @param {Date} date - 可选，默认当前时间
 * @returns {string} 格式化的日期，如 "6月12日"
 */
export function getLastTradingDay(date) {
  const d = date || getBeijingTime()
  const prev = new Date(d)
  prev.setDate(prev.getDate() - 1)

  // 往前逐日查找，直到找到交易日
  while (!isTradingDay(prev)) {
    prev.setDate(prev.getDate() - 1)
  }

  const month = prev.getMonth() + 1
  const day = prev.getDate()
  return `${month}月${day}日`
}

/**
 * 判断是否在涨幅数据展示时间段内
 *
 * <p>展示规则：排行榜始终可用，后端会自动判断显示今天还是上一个交易日的数据。</p>
 */
export function getDailyReturnStatus() {
  return { available: true, message: '' }
}