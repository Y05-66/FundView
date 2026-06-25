/**
 * 交易日判断工具
 * 用于判断是否为交易日、是否在涨幅数据展示时间段内
 */

// 2025年中国法定节假日
const HOLIDAYS_2025 = new Set([
  '2025-01-01', // 元旦
  '2025-01-28', '2025-01-29', '2025-01-30', '2025-01-31', // 春节
  '2025-02-01', '2025-02-02', '2025-02-03', '2025-02-04',
  '2025-04-04', '2025-04-05', '2025-04-06', // 清明节
  '2025-05-01', '2025-05-02', '2025-05-03', '2025-05-04', '2025-05-05', // 劳动节
  '2025-05-31', '2025-06-01', '2025-06-02', // 端午节
  '2025-10-01', '2025-10-02', '2025-10-03', '2025-10-04', // 中秋+国庆
  '2025-10-05', '2025-10-06', '2025-10-07', '2025-10-08',
])

// 2025年调休工作日（周末但股市开市）
const SPECIAL_WORKDAYS_2025 = new Set([
  '2025-01-26', '2025-02-08', // 春节调休
  '2025-04-07', // 清明调休
  '2025-04-27', // 劳动节调休
  '2025-05-25', // 端午调休
  '2025-09-28', '2025-10-11', // 国庆调休
])

// 2026年中国法定节假日
const HOLIDAYS_2026 = new Set([
  '2026-01-01', '2026-01-02', '2026-01-03', // 元旦
  '2026-02-17', '2026-02-18', '2026-02-19', '2026-02-20', // 春节
  '2026-02-21', '2026-02-22', '2026-02-23', '2026-02-24', '2026-02-25',
  '2026-04-04', '2026-04-05', '2026-04-06', // 清明节
  '2026-05-01', '2026-05-02', '2026-05-03', '2026-05-04', '2026-05-05', // 劳动节
  '2026-05-31', '2026-06-01', '2026-06-02', // 端午节
  '2026-10-01', '2026-10-02', '2026-10-03', '2026-10-04', // 中秋+国庆
  '2026-10-05', '2026-10-06', '2026-10-07', '2026-10-08',
])

// 2026年调休工作日
const SPECIAL_WORKDAYS_2026 = new Set([
  '2026-02-14', '2026-02-28', // 春节调休
  '2026-04-11', // 清明调休
  '2026-04-26', // 劳动节调休
  '2026-05-24', // 端午调休
  '2026-09-27', '2026-10-10', // 国庆调休
])

/**
 * 获取当前北京时间
 */
export function getBeijingTime() {
  return new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Shanghai' }))
}

/**
 * 判断是否为交易日
 * @param {Date} date - 可选，默认当前时间
 * @returns {boolean}
 */
export function isTradingDay(date) {
  const d = date || getBeijingTime()
  // 使用本地时间格式化日期，避免时区问题
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const dateStr = `${year}-${month}-${day}`
  const dayOfWeek = d.getDay() // 0=周日, 6=周六

  // 检查是否为法定节假日
  if (HOLIDAYS_2025.has(dateStr) || HOLIDAYS_2026.has(dateStr)) {
    return false
  }

  // 检查是否为调休工作日（周末但开市）
  if (SPECIAL_WORKDAYS_2025.has(dateStr) || SPECIAL_WORKDAYS_2026.has(dateStr)) {
    return true
  }

  // 普通工作日判断
  if (year > 2026) {
    console.warn(`[tradingDay] No holiday data for ${year}, using basic weekday check`)
  }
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
 * <ul>
 *   <li>有实际涨幅数据时：显示今天的排行</li>
 *   <li>无实际涨幅数据时：显示上一个交易日的排行</li>
 * </ul>
 *
 * @param {Date} date - 可选，默认当前时间
 * @returns {{ available: boolean, message: string }}
 */
export function getDailyReturnStatus(date) {
  // 排行榜始终可用
  return { available: true, message: '' }
}
