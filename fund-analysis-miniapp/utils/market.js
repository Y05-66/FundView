function isCnMarketOpen() {
  const now = new Date()
  const day = now.getDay()
  if (day === 0 || day === 6) return false

  const hours = now.getHours()
  const minutes = now.getMinutes()
  const time = hours * 60 + minutes

  return (time >= 570 && time <= 900) // 9:30 - 15:00
}

function isUsMarketOpen() {
  const now = new Date()
  const day = now.getDay()
  if (day === 0 || day === 6) return false

  const hours = now.getHours()
  const minutes = now.getMinutes()
  const time = hours * 60 + minutes

  // US market: 21:30 - 04:00 next day (CST)
  return (time >= 1290 || time <= 240) // 21:30+ or <= 4:00
}

function isUsStockFund(fundName) {
  if (!fundName) return false
  const keywords = ['美股', '美国', '纳斯达克', '标普', '道琼斯']
  return keywords.some(kw => fundName.includes(kw))
}

function shouldRefresh(fundName) {
  if (isCnMarketOpen()) return true
  if (isUsStockFund(fundName) && isUsMarketOpen()) return true
  return false
}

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
