import api from './index'

/**
 * 基金数据 API 模块
 *
 * <p>提供基金相关数据的 API 调用函数，包括基金列表、详情、净值、分析、排行等功能。</p>
 */

// ========== 基金数据 ==========

/**
 * 获取基金列表（支持筛选、排序、分页）
 *
 * @param {Object} params - 查询参数
 * @param {number} [params.page] - 页码
 * @param {number} [params.size] - 每页数量
 * @param {number} [params.fundType] - 基金类型
 * @param {string} [params.keyword] - 搜索关键词
 * @param {string} [params.sortBy] - 排序字段
 * @param {string} [params.sortOrder] - 排序方向
 * @returns {Promise<Object>} 分页结果
 */
export function getFundList(params) {
  return api.get('/funds', { params })
}

/**
 * 获取新发基金列表
 *
 * @param {Object} params - 查询参数
 * @param {number} [params.days] - 最近天数
 * @param {number} [params.page] - 页码
 * @param {number} [params.size] - 每页数量
 * @returns {Promise<Object>} 分页结果
 */
export function getNewFunds(params) {
  return api.get('/funds/new', { params })
}

/**
 * 获取热门基金列表
 *
 * @param {number} [limit=20] - 返回数量
 * @returns {Promise<Array>} 热门基金列表
 */
export function getHotFunds(limit) {
  return api.get('/funds/hot', { params: { limit } })
}

/**
 * 获取基金详情
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 基金详情信息
 */
export function getFundDetail(code) {
  return api.get(`/funds/${code}`)
}

/**
 * 获取基金净值历史数据
 *
 * @param {string} code - 基金代码
 * @param {Object} params - 查询参数
 * @param {number} [params.size] - 每页数量
 * @param {string} [params.startDate] - 开始日期
 * @returns {Promise<Object>} 净值数据列表
 */
export function getFundNav(code, params) {
  return api.get(`/funds/${code}/nav`, { params })
}

/**
 * 搜索基金
 *
 * @param {string} keyword - 搜索关键词
 * @param {Object} [params] - 分页参数
 * @returns {Promise<Object>} 搜索结果
 */
export function searchFunds(keyword, params) {
  return api.get('/funds/search', { params: { keyword, ...params } })
}

/**
 * 快速搜索（轻量级，只返回代码、名称、类型）
 *
 * @param {string} keyword - 搜索关键词
 * @param {number} [size=10] - 返回数量
 * @returns {Promise<Array>} 搜索结果
 */
export function quickSearch(keyword, size = 10) {
  return api.get('/funds/search/quick', { params: { keyword, size } })
}

/**
 * 获取搜索建议（热门基金）
 *
 * @param {number} [limit=8] - 返回数量
 * @returns {Promise<Array>} 热门基金列表
 */
export function getSuggestions(limit = 8) {
  return api.get('/funds/suggestions', { params: { limit } })
}

// ========== 分析数据 ==========

/**
 * 获取基金收益分析
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 收益分析数据
 */
export function getPerformance(code) {
  return api.get(`/analysis/${code}/performance`, { timeout: 60000 })
}

/**
 * 获取基金风险指标
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 风险指标数据
 */
export function getRiskMetrics(code) {
  return api.get(`/analysis/${code}/risk`, { timeout: 60000 })
}

/**
 * 获取基金健康度评分
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 健康度评分数据
 */
export function getHealthScore(code) {
  return api.get(`/analysis/${code}/health-score`, { timeout: 60000 })
}

/**
 * 批量获取分析数据（一次请求获取收益、风险、健康度）
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 包含 performance、risk、healthScore 的对象
 */
export function getBatchAnalysis(code) {
  return api.get(`/analysis/${code}/batch`, { timeout: 60000 })
}

// ========== 排行榜 ==========

/**
 * 获取基金排行榜
 *
 * @param {string} type - 排行类型（hot/return1w/return1m/return1y/scale/fee）
 * @param {Object} [params] - 查询参数
 * @returns {Promise<Object>} 排行数据
 */
export function getRankings(type, params) {
  return api.get(`/rankings/${type}`, { params })
}

// Holdings
export function getFundHoldings(code) {
  return api.get(`/funds/${code}/holding`)
}

export function getFundHoldingsWithQuotes(code) {
  return api.get(`/funds/${code}/holding-quotes`)
}

// Real-time estimate
export function getFundEstimate(code) {
  return api.get(`/funds/${code}/estimate`)
}

// Pre-market estimate (based on holdings pre-market/auction prices)
export function getFundPreMarketEstimate(code) {
  return api.get(`/funds/${code}/pre-market-estimate`)
}

// Sparkline data (7-day NAV trend)
export function getSparklineData(code) {
  return api.get(`/funds/${code}/sparkline`)
}

// Historical percentile
export function getPercentile(code, days = 1095) {
  return api.get(`/funds/${code}/percentile`, { params: { days } })
}

// Similar funds
export function getSimilarFunds(code, limit = 5) {
  return api.get(`/funds/${code}/similar`, { params: { limit } })
}

// Drawdown data
export function getDrawdownData(code, days = 365) {
  return api.get(`/funds/${code}/drawdown`, { params: { days } })
}

// Benchmark comparison data
export function getBenchmarkComparison(code, period = '1m') {
  return api.get(`/funds/${code}/benchmark`, { params: { period } })
}

// Watchlist
export function getWatchlist() {
  return api.get('/users/watchlist')
}

export function addToWatchlist(code, purchaseAmount, purchaseTimeType = 'before_15') {
  const params = {}
  if (purchaseAmount != null && purchaseAmount > 0) {
    params.purchaseAmount = purchaseAmount
    params.purchaseTimeType = purchaseTimeType
  }
  return api.post(`/users/watchlist/${code}`, null, { params })
}

export function removeFromWatchlist(code) {
  return api.delete(`/users/watchlist/${code}`)
}

export function checkWatchlist(code) {
  return api.get(`/users/watchlist/${code}/check`)
}

export function getWatchlistEstimates() {
  return api.get('/users/watchlist/estimates')
}

/**
 * 截图识别基金
 * @param {string} imageBase64 - 图片的 base64 编码
 * @returns {Promise<Object>} 识别结果
 */
export function recognizeScreenshot(imageBase64) {
  return api.post('/users/watchlist/screenshot-recognize', { imageBase64 })
}

/**
 * 批量添加自选基金
 * @param {Array} funds - 基金列表，每项包含 code 和可选的 amount
 * @returns {Promise<Object>} 添加结果
 */
export function batchAddToWatchlist(funds) {
  return api.post('/users/watchlist/batch', funds)
}

/**
 * 获取收益日历数据
 *
 * @param {number} year - 年份
 * @param {number} month - 月份
 * @returns {Promise<Object>} 日历数据
 */
export function getWatchlistProfitCalendar(year, month) {
  return api.get('/users/watchlist/profit-calendar', { params: { year, month } })
}

/**
 * 设置定投计划
 *
 * @param {string} code - 基金代码
 * @param {number} amount - 定投金额（元）
 * @param {string} frequency - 定投频率（daily=每天, mon/tue/wed/thu/fri=每周几）
 * @returns {Promise<Object>} 结果
 */
export function setAutoInvest(code, amount, frequency) {
  return api.post(`/users/watchlist/${code}/auto-invest`, null, { params: { amount, frequency } })
}

/**
 * 取消定投计划
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 结果
 */
export function cancelAutoInvest(code) {
  return api.delete(`/users/watchlist/${code}/auto-invest`)
}

/**
 * 暂停/恢复定投
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 结果
 */
export function toggleAutoInvest(code) {
  return api.put(`/users/watchlist/${code}/auto-invest/toggle`)
}

// Holdings collection
export function collectHoldings(code) {
  return api.post(`/funds/${code}/collect-holding`)
}

/**
 * 买入基金（需要等待确认）
 *
 * @param {string} code - 基金代码
 * @param {number} amount - 买入金额（元）
 * @param {string} purchaseTimeType - 买入时间类型（before_15=15:00前，after_15=15:00后）
 * @returns {Promise<Object>} 买入结果
 */
export function buyFund(code, amount, purchaseTimeType = 'before_15') {
  return api.post(`/users/watchlist/${code}/buy`, null, { params: { amount, purchaseTimeType } })
}

/**
 * 撤销买入（撤销待确认的买入操作）
 *
 * @param {number} id - 买入记录ID
 * @returns {Promise<Object>} 撤销结果
 */
export function cancelPurchase(id) {
  return api.post(`/users/watchlist/${id}/cancel`)
}

/**
 * 获取待确认的买入记录
 *
 * @returns {Promise<Array>} 待确认的买入列表
 */
export function getPendingPurchases() {
  return api.get('/users/watchlist/pending')
}

/**
 * 修改持仓（直接生效，无需等待确认）
 *
 * @param {string} code - 基金代码
 * @param {number} amount - 持仓金额（元）
 * @returns {Promise<Object>} 修改结果
 */
export function updateHolding(code, amount) {
  return api.put(`/users/watchlist/${code}/holding`, null, { params: { amount } })
}

// ========== 自选分组 ==========

/**
 * 获取用户所有分组
 * @returns {Promise<Array>} 分组列表
 */
export function getWatchlistGroups() {
  return api.get('/users/watchlist/groups')
}

/**
 * 创建分组
 * @param {string} groupName - 分组名称
 * @returns {Promise<Object>} 创建的分组
 */
export function createWatchlistGroup(groupName) {
  return api.post('/users/watchlist/groups', null, { params: { groupName } })
}

/**
 * 删除分组
 * @param {number} groupId - 分组ID
 * @returns {Promise<void>}
 */
export function deleteWatchlistGroup(groupId) {
  return api.delete(`/users/watchlist/groups/${groupId}`)
}

/**
 * 移动基金到分组
 * @param {string} code - 基金代码
 * @param {number|null} groupId - 分组ID，null表示移出分组
 * @returns {Promise<void>}
 */
export function moveFundToGroup(code, groupId) {
  return api.put(`/users/watchlist/${code}/group`, null, { params: { groupId } })
}

// Market Indices
export function getMarketIndices() {
  return api.get('/market/indices')
}

export function getMarketIndexKline(secid, params) {
  return api.get(`/market/indices/${secid}/kline`, { params })
}

export function getMarketIndexTrend(secid) {
  return api.get(`/market/indices/${secid}/trend`)
}

export function getMarketIndexMinute(secid) {
  return api.get(`/market/indices/${secid}/minute`)
}

export function getPreviousDayAmount() {
  return api.get('/market/indices/prev-amount')
}

export function getPreviousDaySameTimeAmount() {
  return api.get('/market/indices/prev-same-time')
}

// 同花顺风格成交额汇总：预测全天 + 5日均额 + 60日均额（单位万元）
export function getTurnoverSummary() {
  return api.get('/market/indices/turnover-summary')
}

// US Market
export function getUSSession() {
  return api.get('/market/us/session')
}

export function getUSIndices() {
  return api.get('/market/us/indices')
}

// 美股三大指数期货行情（标普500/纳斯达克100/道琼斯期货）
export function getUSIndexFutures() {
  return api.get('/market/us/futures')
}

export function getUSFunds(limit = 50) {
  return api.get('/market/us/funds', { params: { limit } })
}

/** 批量获取自选美股基金当前估算（一次请求计算全部，避免逐只请求的多次网络往返） */
export function getUSFundsEstimates(fundCodes) {
  return api.get('/market/us/funds/estimates', { params: { fundCodes: (fundCodes || []).join(',') } })
}

export function getUSIndexTrend(secid) {
  return api.get(`/market/us/indices/${secid}/trend`)
}

export function getUSIndexKline(secid, params) {
  return api.get(`/market/us/indices/${secid}/kline`, { params })
}

export function getUSIndexIntraday(secid) {
  return api.get(`/market/us/indices/${secid}/intraday`)
}

// 美股热门题材板块涨幅（v=8 版本参数用于规避旧缓存，避免前端 sessionStorage 中旧的板块成分被命中）
export function getUSSectors() {
  return api.get('/market/us/sectors', { params: { v: 8 } })
}

// 美股个股涨幅榜单
export function getUSStockRank(sort = 'desc', limit = 30) {
  return api.get('/market/us/stocks', { params: { sort, limit } })
}

// 用户自选美股基金
export function getMyUSFunds() {
  return api.get('/market/us/my-funds')
}

export function addMyUSFund(fundCode, fundName) {
  return api.post('/market/us/my-funds', null, { params: { fundCode, fundName } })
}

export function removeMyUSFund(fundCode) {
  return api.delete(`/market/us/my-funds/${fundCode}`)
}

// ========== 风格漂移 ==========

/**
 * 获取基金风格漂移历史
 * @param {string} code - 基金代码
 * @param {number} [limit=10] - 返回数量
 * @returns {Promise<Array>} 风格漂移记录
 */
export function getStyleDriftHistory(code, limit = 10) {
  return api.get(`/funds/${code}/style-drift`, { params: { limit } })
}

/**
 * 触发风格漂移检测
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 检测结果
 */
export function detectStyleDrift(code) {
  return api.post(`/funds/${code}/style-drift/detect`)
}

// ========== 基金经理 ==========

/**
 * 获取基金经理详情
 * @param {number} managerId - 经理ID
 * @returns {Promise<Object>} 经理详情
 */
export function getManagerProfile(managerId) {
  return api.get(`/managers/${managerId}`)
}

/**
 * 获取基金经理业绩曲线
 * @param {number} managerId - 经理ID
 * @returns {Promise<Object>} 业绩数据
 */
export function getManagerPerformance(managerId) {
  return api.get(`/managers/${managerId}/performance`)
}

/**
 * 基金经理对比
 * @param {string} ids - 经理ID列表(逗号分隔)
 * @returns {Promise<Array>} 对比数据
 */
export function compareManagers(ids) {
  return api.get('/managers/compare', { params: { ids } })
}

// ========== 智能定投 ==========

/**
 * 智能定投回测
 * @param {string} code - 基金代码
 * @param {string} strategy - 策略类型
 * @param {Object} params - 策略参数
 * @returns {Promise<Object>} 回测结果
 */
export function smartDcaBacktest(code, strategy, params) {
  return api.post(`/funds/${code}/smart-dca/backtest`, { strategy, params }, { timeout: 60000 })
}

// ========== 持仓穿透 ==========

/**
 * 获取基金持仓穿透分析
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 穿透分析
 */
export function getHoldingsPenetration(code) {
  return api.get(`/funds/${code}/holdings/penetration`)
}

/**
 * 获取组合持仓穿透
 * @returns {Promise<Object>} 组合穿透分析
 */
export function getPortfolioPenetration() {
  return api.get('/users/watchlist/holdings/penetration')
}

/**
 * 获取重仓股排行
 * @param {number} [limit=30] - 返回数量
 * @returns {Promise<Array>} 重仓股列表
 */
export function getTopHoldings(limit = 30) {
  return api.get('/market/top-holdings', { params: { limit } })
}

// ========== 组合分析 ==========

/**
 * 获取组合风险指标
 * @returns {Promise<Object>} 风险指标
 */
export function getPortfolioRisk() {
  return api.get('/users/watchlist/portfolio/risk')
}

/**
 * 获取持仓重叠分析
 * @returns {Promise<Array>} 重叠股票列表
 */
export function getPortfolioOverlap() {
  return api.get('/users/watchlist/portfolio/overlap')
}

// ========== 业绩归因 ==========

/**
 * 获取基金业绩归因分析
 * @param {string} code - 基金代码
 * @param {string} [period='1y'] - 分析周期
 * @returns {Promise<Object>} 归因结果
 */
export function getAttribution(code, period = '1y') {
  return api.get(`/funds/${code}/attribution`, { params: { period }, timeout: 60000 })
}

// ========== 预警系统 ==========

/**
 * 获取用户预警列表
 * @returns {Promise<Array>} 预警列表
 */
export function getUserAlerts() {
  return api.get('/users/alerts')
}

/**
 * 创建预警
 * @param {Object} alert - 预警信息
 * @returns {Promise<Object>} 创建结果
 */
export function createAlert(alert) {
  return api.post('/users/alerts', alert)
}

/**
 * 更新预警
 * @param {number} id - 预警ID
 * @param {Object} alert - 更新内容
 * @returns {Promise<Object>} 更新结果
 */
export function updateAlert(id, alert) {
  return api.put(`/users/alerts/${id}`, alert)
}

/**
 * 删除预警
 * @param {number} id - 预警ID
 * @returns {Promise<void>}
 */
export function deleteAlert(id) {
  return api.delete(`/users/alerts/${id}`)
}

/**
 * 获取预警触发记录
 * @param {Object} params - 分页参数
 * @returns {Promise<Object>} 触发记录
 */
export function getAlertLogs(params) {
  return api.get('/users/alerts/logs', { params })
}

// ========== 基金组合 ==========

/**
 * 获取用户组合列表
 * @returns {Promise<Array>} 组合列表
 */
export function getPortfolios() {
  return api.get('/portfolios')
}

/**
 * 获取组合详情
 * @param {number} id - 组合ID
 * @returns {Promise<Object>} 组合详情
 */
export function getPortfolioDetail(id) {
  return api.get(`/portfolios/${id}`)
}

/**
 * 创建组合
 * @param {Object} data - 组合数据
 * @returns {Promise<number>} 组合ID
 */
export function createPortfolio(data) {
  return api.post('/portfolios', data)
}

/**
 * 更新组合
 * @param {number} id - 组合ID
 * @param {Object} data - 更新数据
 * @returns {Promise<void>}
 */
export function updatePortfolio(id, data) {
  return api.put(`/portfolios/${id}`, data)
}

/**
 * 删除组合
 * @param {number} id - 组合ID
 * @returns {Promise<void>}
 */
export function deletePortfolio(id) {
  return api.delete(`/portfolios/${id}`)
}

/**
 * 添加基金到组合
 * @param {number} portfolioId - 组合ID
 * @param {Object} data - 基金数据
 * @returns {Promise<void>}
 */
export function addFundToPortfolio(portfolioId, data) {
  return api.post(`/portfolios/${portfolioId}/funds`, data)
}

/**
 * 从组合移除基金
 * @param {number} portfolioId - 组合ID
 * @param {string} fundCode - 基金代码
 * @returns {Promise<void>}
 */
export function removeFundFromPortfolio(portfolioId, fundCode) {
  return api.delete(`/portfolios/${portfolioId}/funds/${fundCode}`)
}

/**
 * 获取组合 vs 基准对比
 * @param {number} portfolioId - 组合ID
 * @param {number} days - 天数
 * @returns {Promise<Object>} 对比数据
 */
export function getPortfolioBenchmark(portfolioId, days = 90) {
  return api.get(`/portfolios/${portfolioId}/benchmark`, { params: { days } })
}

// ========== 模拟交易 ==========

/** 获取模拟账户 */
export function getSimAccount() {
  return api.get('/simulation/account')
}

/** 创建模拟账户 */
export function createSimAccount(initialBalance) {
  return api.post('/simulation/account', null, { params: { initialBalance } })
}

/** 模拟买入基金 */
export function simBuy(fundCode, amount) {
  return api.post('/simulation/buy', null, { params: { fundCode, amount } })
}

/** 模拟卖出基金 */
export function simSell(fundCode, shares) {
  return api.post('/simulation/sell', null, { params: { fundCode, shares } })
}

/** 获取模拟交易历史 */
export function getSimTrades(params) {
  return api.get('/simulation/trades', { params })
}

/** 获取模拟持仓 */
export function getSimPositions() {
  return api.get('/simulation/positions')
}

/** 获取模拟收益曲线 */
export function getSimEquityCurve(days = 180) {
  return api.get('/simulation/equity-curve', { params: { days } })
}

/** 获取模拟绩效报告 */
export function getSimReport() {
  return api.get('/simulation/report')
}

/** 重置模拟账户 */
export function resetSimAccount() {
  return api.post('/simulation/reset')
}

/** 获取模拟交易收益日历 */
export function getSimProfitCalendar(year, month) {
  return api.get('/simulation/profit-calendar', { params: { year, month } })
}