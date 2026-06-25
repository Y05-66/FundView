/**
 * 市场交易时间判断模块
 *
 * 根据北京时间判断 A 股和美股的交易时段，用于控制实时数据刷新。
 * A 股交易时间：工作日 9:30-15:00（北京时间）
 * 美股交易时间：工作日 21:30-次日 04:00（北京时间，即纽约 9:30-16:00）
 */
const { getBeijingTime } = require('./tradingDay')

/**
 * 判断 A 股市场是否在交易时段内
 *
 * 时间以分钟计算：570 = 9:30，900 = 15:00
 * 周末（周六=6、周日=0）直接返回 false
 *
 * @returns {boolean} 当前是否为 A 股交易时段
 */
function isCnMarketOpen() {
  const now = getBeijingTime()
  const day = now.getDay()
  if (day === 0 || day === 6) return false

  const hours = now.getHours()
  const minutes = now.getMinutes()
  const time = hours * 60 + minutes

  return (time >= 570 && time <= 900) // 9:30 - 15:00
}

/**
 * 判断美股市场是否在交易时段内（北京时间）
 *
 * 纽约 9:30-16:00 对应北京时间 21:30-次日 04:00（夏令时），
 * 因此需要判断两个区间：>= 1290（21:30）或 <= 240（04:00）。
 * 1290 = 21*60+30，240 = 4*60
 *
 * @returns {boolean} 当前是否为美股交易时段
 */
function isUsMarketOpen() {
  const now = getBeijingTime()
  const day = now.getDay()
  if (day === 0 || day === 6) return false

  const hours = now.getHours()
  const minutes = now.getMinutes()
  const time = hours * 60 + minutes

  // US market: 21:30 - 04:00 next day (CST)
  return (time >= 1290 || time <= 240) // 21:30+ or <= 4:00
}

/**
 * 根据基金名称判断是否为美股相关基金
 * @param {string} fundName - 基金名称
 * @returns {boolean} 名称包含美股相关关键词返回 true
 */
function isUsStockFund(fundName) {
  if (!fundName) return false
  const keywords = ['美股', '美国', '纳斯达克', '标普', '道琼斯']
  return keywords.some(kw => fundName.includes(kw))
}

/**
 * 判断指定基金是否需要刷新行情数据
 * A 股交易时段内所有基金都需要刷新；美股交易时段内仅美股基金需要刷新
 * @param {string} [fundName] - 基金名称（用于判断是否为美股基金）
 * @returns {boolean} 是否需要刷新
 */
function shouldRefresh(fundName) {
  if (isCnMarketOpen()) return true
  if (isUsStockFund(fundName) && isUsMarketOpen()) return true
  return false
}

/**
 * 创建行情自动刷新定时器
 * 定时器会根据市场交易时间自动判断是否执行回调，非交易时段不触发
 * @param {Function} callback - 刷新回调函数
 * @param {number} [intervalMs=5000] - 刷新间隔（毫秒），默认 5 秒
 * @param {string} [fundName] - 基金名称，用于判断美股基金的刷新时机
 * @returns {number} 定时器 ID，可通过 clearInterval 清除
 */
function createRefreshTimer(callback, intervalMs, fundName) {
  return setInterval(() => {
    if (shouldRefresh(fundName)) {
      callback()
    }
  }, intervalMs || 5000)
}

module.exports = {
  isCnMarketOpen, isUsMarketOpen, isUsStockFund,
  shouldRefresh, createRefreshTimer
}
