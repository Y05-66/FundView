const { get, post, put, del, removeCache, request } = require('./request')

/**
 * 小程序 API 模块
 *
 * <p>封装所有后端 API 接口调用，提供统一的函数命名和参数处理。</p>
 *
 * <p>所有 GET 请求都支持缓存，缓存策略在 request.js 中配置。</p>
 */

// ========== 基金数据 API ==========

/**
 * 获取基金列表
 *
 * @param {Object} params - 查询参数（page、size、fundType、keyword 等）
 * @returns {Promise<Object>} 分页结果
 */
function getFundList(params) {
  return get('/funds', params)
}

/**
 * 获取基金详情
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 基金详情
 */
function getFundDetail(code) {
  return get('/funds/' + code)
}

/**
 * 获取基金净值历史
 *
 * @param {string} code - 基金代码
 * @param {Object} params - 查询参数（size、startDate 等）
 * @returns {Promise<Object>} 净值数据列表
 */
function getFundNav(code, params) {
  return get('/funds/' + code + '/nav', params)
}

/**
 * 获取迷你走势图数据
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Array>} 最近7个交易日的净值数据
 */
function getSparklineData(code) {
  return get('/funds/' + code + '/sparkline')
}

/**
 * 获取基金回撤数据
 *
 * @param {string} code - 基金代码
 * @param {number} days - 统计天数
 * @returns {Promise<Array>} 回撤数据列表
 */
function getDrawdownData(code, days) {
  return get('/funds/' + code + '/drawdown', { days: days || 365 })
}

/**
 * 搜索基金
 *
 * @param {string} keyword - 搜索关键词
 * @param {Object} [params] - 分页参数
 * @returns {Promise<Object>} 搜索结果
 */
function searchFunds(keyword, params) {
  return get('/funds/search', { keyword, ...params })
}

/**
 * 获取搜索建议（热门基金）
 *
 * <p>返回东方财富当前热门基金，用于搜索框为空时显示推荐。</p>
 * <p>后端有 5 分钟缓存，首次加载可能稍慢，之后秒加载。</p>
 *
 * @param {number} limit - 返回数量，默认 8 条
 * @returns {Promise<Array>} 热门基金列表，每项包含 fundCode、fundName、fundType 等字段
 */
function getSuggestions(limit) {
  return get('/funds/suggestions', { limit: limit || 8 })
}

// ========== 分析数据 API ==========

/**
 * 获取基金收益分析
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 收益分析数据
 */
function getPerformance(code) {
  return get('/analysis/' + code + '/performance')
}

/**
 * 获取基金风险指标
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 风险指标数据
 */
function getRiskMetrics(code) {
  return get('/analysis/' + code + '/risk')
}

/**
 * 获取基金健康度评分
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 健康度评分数据
 */
function getHealthScore(code) {
  return get('/analysis/' + code + '/health-score')
}

/**
 * 批量获取分析数据（一次请求获取收益、风险、健康度）
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 包含 performance、risk、healthScore 的对象
 */
function getBatchAnalysis(code) {
  return get('/analysis/' + code + '/batch')
}

function compareFunds(fundCodes) {
  return post('/analysis/compare', { fundCodes })
}

function getRankings(type, params) {
  return get('/rankings/' + type, params)
}

function getFundHoldings(code) {
  return get('/funds/' + code + '/holding')
}

function getFundHoldingsWithQuotes(code) {
  return get('/funds/' + code + '/holding-quotes')
}

function getFundEstimate(code) {
  return get('/funds/' + code + '/estimate')
}

/**
 * 获取基金盘前/集合竞价估值
 * @param {string} code - 基金代码
 * @returns {Promise} 盘前估值数据
 */
function getFundPreMarketEstimate(code) {
  return get('/funds/' + code + '/pre-market-estimate')
}

/**
 * 采集基金持仓数据
 * 采集成功后自动清除持仓缓存，确保下次 fetchHoldings 获取最新数据
 * @param {string} code - 基金代码
 * @returns {Promise} 采集结果
 */
function collectHoldings(code) {
  return post('/funds/' + code + '/collect-holding').then(res => {
    removeCache('/funds/' + code + '/holding-quotes')
    removeCache('/funds/' + code + '/holding')
    return res
  })
}

// Watchlist endpoints
function getWatchlist() {
  return get('/users/watchlist')
}

function addToWatchlist(code, purchaseAmount, purchaseTimeType) {
  const params = {}
  if (purchaseAmount != null && purchaseAmount > 0) {
    params.purchaseAmount = purchaseAmount
    params.purchaseTimeType = purchaseTimeType || 'before_15'
  }
  return request({ url: '/users/watchlist/' + code, method: 'POST', params })
}

function removeFromWatchlist(code) {
  return del('/users/watchlist/' + code)
}

function checkWatchlist(code) {
  return get('/users/watchlist/' + code + '/check')
}

function getWatchlistEstimates() {
  return get('/users/watchlist/estimates')
}

/**
 * 获取收益日历数据
 *
 * @param {number} year - 年份
 * @param {number} month - 月份
 * @returns {Promise<Object>} 日历数据
 */
function getWatchlistProfitCalendar(year, month) {
  return get('/users/watchlist/profit-calendar', { year, month })
}

/**
 * 设置定投计划
 *
 * @param {string} code - 基金代码
 * @param {number} amount - 定投金额（元）
 * @param {string} frequency - 定投频率（daily=每天, mon/tue/wed/thu/fri=每周几）
 * @returns {Promise<Object>} 结果
 */
function setAutoInvest(code, amount, frequency) {
  return post('/users/watchlist/' + code + '/auto-invest?amount=' + amount + '&frequency=' + frequency)
}

/**
 * 取消定投计划
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 结果
 */
function cancelAutoInvest(code) {
  return del('/users/watchlist/' + code + '/auto-invest')
}

/**
 * 暂停/恢复定投
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 结果
 */
function toggleAutoInvest(code) {
  return put('/users/watchlist/' + code + '/auto-invest/toggle')
}

// ========== 买入确认功能 API ==========

/**
 * 买入基金（需要等待确认）
 *
 * @param {string} code - 基金代码
 * @param {number} amount - 买入金额（元）
 * @param {string} purchaseTimeType - 买入时间类型（before_15=15:00前，after_15=15:00后）
 * @returns {Promise<Object>} 买入结果
 */
function buyFund(code, amount, purchaseTimeType) {
  return post('/users/watchlist/' + code + '/buy?amount=' + amount + '&purchaseTimeType=' + (purchaseTimeType || 'before_15'))
}

/**
 * 撤销买入（撤销待确认的买入操作）
 *
 * @param {number} id - 买入记录ID
 * @returns {Promise<Object>} 撤销结果
 */
function cancelPurchase(id) {
  return post('/users/watchlist/' + id + '/cancel')
}

/**
 * 获取待确认的买入记录
 *
 * @returns {Promise<Array>} 待确认的买入列表
 */
function getPendingPurchases() {
  return get('/users/watchlist/pending')
}

/**
 * 修改持仓（直接生效，无需等待确认）
 *
 * @param {string} code - 基金代码
 * @param {number} amount - 持仓金额（元）
 * @returns {Promise<Object>} 修改结果
 */
function updateHolding(code, amount) {
  return put('/users/watchlist/' + code + '/holding?amount=' + amount)
}

// Market endpoints
function getCommodities() {
  return get('/market/commodities')
}

// US Market endpoints
function getUSSession() {
  return get('/market/us/session')
}

function getUSIndices() {
  return get('/market/us/indices')
}

function getUSFunds(limit) {
  return get('/market/us/funds', { limit: limit || 50 })
}

function getUSIndexTrend(secid) {
  return get('/market/us/indices/' + secid + '/trend')
}

function getUSIndexKline(secid, params) {
  return get('/market/us/indices/' + secid + '/kline', params)
}

function getMarketIndices() {
  return get('/market/indices')
}

function getMarketIndexKline(secid, params) {
  return get('/market/indices/' + secid + '/kline', params)
}

function getMarketIndexTrend(secid) {
  return get('/market/indices/' + secid + '/trend')
}

function getMarketIndexMinute(secid) {
  return get('/market/indices/' + secid + '/minute')
}

// Avatar upload (uses wx.uploadFile, not regular request)
function uploadAvatar(filePath) {
  const app = getApp()
  const baseUrl = app.globalData.baseUrl
  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: baseUrl + '/users/avatar/upload',
      filePath: filePath,
      name: 'file',
      header: {
        'Authorization': 'Bearer ' + (app.globalData.token || '')
      },
      success: (res) => {
        try {
          const data = JSON.parse(res.data)
          if (data.code === 200) {
            resolve(data.data)
          } else {
            reject(new Error(data.message || '上传失败'))
          }
        } catch (e) {
          reject(new Error('上传失败'))
        }
      },
      fail: reject
    })
  })
}

// Admin endpoints
function getClassification() {
  return get('/admin/classification')
}

function getSectorPerformance(type) {
  return get('/admin/sectors/performance', { type: type || 'concept' })
}

// Auth endpoints
function login(data) {
  return post('/auth/login', data)
}

function register(data) {
  return post('/auth/register', data)
}

function getProfile() {
  return get('/users/profile')
}

function updateProfile(params) {
  return put('/users/profile', null, params)
}

// AI 聊天接口
function aiChat(data) {
  return post('/ai/chat', data)
}

function getAiHistory(params) {
  return get('/ai/history', params)
}

function clearAiHistory(params) {
  return del('/ai/history', params)
}

// AI 低位选基
function getAiFundPicks(refresh) {
  return get('/ai/fund-picks', { refresh: !!refresh })
}

// ========== 风格漂移 ==========

/**
 * 获取风格漂移历史
 *
 * @param {string} code - 基金代码
 * @param {number} limit - 返回数量，默认 10 条
 * @returns {Promise<Array>} 风格漂移记录列表
 */
function getStyleDriftHistory(code, limit) {
  return get('/funds/' + code + '/style-drift', { limit: limit || 10 })
}

/**
 * 检测风格漂移
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 风格漂移检测结果
 */
function detectStyleDrift(code) {
  return post('/funds/' + code + '/style-drift/detect')
}

// ========== 基金经理 ==========

/**
 * 获取基金经理详情
 *
 * @param {number|string} managerId - 基金经理 ID
 * @returns {Promise<Object>} 基金经理详情
 */
function getManagerProfile(managerId) {
  return get('/managers/' + managerId)
}

/**
 * 获取基金经理业绩
 *
 * @param {number|string} managerId - 基金经理 ID
 * @returns {Promise<Object>} 基金经理业绩数据
 */
function getManagerPerformance(managerId) {
  return get('/managers/' + managerId + '/performance')
}

/**
 * 对比基金经理
 *
 * @param {Array} ids - 基金经理 ID 列表
 * @returns {Promise<Object>} 对比结果
 */
function compareManagers(ids) {
  return get('/managers/compare', { ids: ids })
}

// ========== 智能定投 ==========

/**
 * 智能定投回测
 *
 * @param {string} code - 基金代码
 * @param {string} strategy - 策略类型
 * @param {Object} params - 回测参数
 * @returns {Promise<Object>} 回测结果
 */
function smartDcaBacktest(code, strategy, params) {
  return post('/funds/' + code + '/smart-dca/backtest', { strategy: strategy, params: params })
}

// ========== 业绩归因 ==========

/**
 * 获取基金业绩归因
 *
 * @param {string} code - 基金代码
 * @param {string} period - 归因周期，默认 1 年
 * @returns {Promise<Object>} 业绩归因数据
 */
function getAttribution(code, period) {
  return get('/funds/' + code + '/attribution', { period: period || '1y' })
}

// ========== 持仓穿透 ==========

/**
 * 获取单只基金持仓穿透
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 持仓穿透数据
 */
function getHoldingsPenetration(code) {
  return get('/funds/' + code + '/holdings/penetration')
}

/**
 * 获取自选基金组合持仓穿透
 *
 * @returns {Promise<Object>} 组合持仓穿透数据
 */
function getPortfolioPenetration() {
  return get('/users/watchlist/holdings/penetration')
}

/**
 * 获取市场热门持仓
 *
 * @param {number} limit - 返回数量，默认 30
 * @returns {Promise<Array>} 热门持仓列表
 */
function getTopHoldings(limit) {
  return get('/market/top-holdings', { limit: limit || 30 })
}

// ========== 基金诊断 ==========

/**
 * 获取基金诊断数据（批量分析，超时较长）
 *
 * @param {string} code - 基金代码
 * @returns {Promise<Object>} 诊断结果
 */
function getFundDiagnosis(code) {
  return get('/analysis/' + code + '/batch', {}, true, { timeout: 60000 })
}

// ========== 市场温度计 ==========

/**
 * 获取市场温度计数据
 *
 * @returns {Promise<Object>} 市场温度计指标
 */
function getMarketThermometer() {
  return get('/market/thermometer')
}

// ========== 预警系统 ==========

/**
 * 获取用户预警列表
 *
 * @returns {Promise<Array>} 预警规则列表
 */
function getUserAlerts() {
  return get('/users/alerts')
}

/**
 * 创建预警规则
 *
 * @param {Object} alert - 预警规则
 * @returns {Promise<Object>} 创建结果
 */
function createAlert(alert) {
  return post('/users/alerts', alert)
}

/**
 * 更新预警规则
 *
 * @param {number} id - 预警 ID
 * @param {Object} alert - 更新内容
 * @returns {Promise<Object>} 更新结果
 */
function updateAlert(id, alert) {
  return put('/users/alerts/' + id, alert)
}

/**
 * 删除预警规则
 *
 * @param {number} id - 预警 ID
 * @returns {Promise<Object>} 删除结果
 */
function deleteAlert(id) {
  return del('/users/alerts/' + id)
}

/**
 * 获取预警日志
 *
 * @param {Object} params - 查询参数
 * @returns {Promise<Object>} 预警日志列表
 */
function getAlertLogs(params) {
  return get('/users/alerts/logs', params)
}

// ========== 增强功能 ==========

/**
 * 获取基金百分位排名
 *
 * @param {string} code - 基金代码
 * @param {number} days - 统计天数，默认 1095（3 年）
 * @returns {Promise<Object>} 百分位数据
 */
function getPercentile(code, days) {
  return get('/funds/' + code + '/percentile', { days: days || 1095 })
}

/**
 * 获取相似基金推荐
 *
 * @param {string} code - 基金代码
 * @param {number} limit - 返回数量，默认 5
 * @returns {Promise<Array>} 相似基金列表
 */
function getSimilarFunds(code, limit) {
  return get('/funds/' + code + '/similar', { limit: limit || 5 })
}

/**
 * 获取基金与基准对比
 *
 * @param {string} code - 基金代码
 * @param {string} period - 对比周期，默认 1 个月
 * @returns {Promise<Object>} 基准对比数据
 */
function getBenchmarkComparison(code, period) {
  return get('/funds/' + code + '/benchmark', { period: period || '1m' })
}

/**
 * 获取自选组合风险分析
 *
 * @returns {Promise<Object>} 组合风险数据
 */
function getPortfolioRisk() {
  return get('/users/watchlist/portfolio/risk')
}

/**
 * 获取自选组合重叠度分析
 *
 * @returns {Promise<Object>} 组合重叠度数据
 */
function getPortfolioOverlap() {
  return get('/users/watchlist/portfolio/overlap')
}

/**
 * 获取自选分组列表
 *
 * @returns {Promise<Array>} 分组列表
 */
function getWatchlistGroups() {
  return get('/users/watchlist/groups')
}

/**
 * 创建自选分组
 *
 * @param {string} groupName - 分组名称
 * @returns {Promise<Object>} 创建结果
 */
function createWatchlistGroup(groupName) {
  return post('/users/watchlist/groups', { groupName: groupName })
}

/**
 * 删除自选分组
 *
 * @param {number} groupId - 分组 ID
 * @returns {Promise<Object>} 删除结果
 */
function deleteWatchlistGroup(groupId) {
  return del('/users/watchlist/groups/' + groupId)
}

/**
 * 移动基金到指定分组
 *
 * @param {string} code - 基金代码
 * @param {number} groupId - 目标分组 ID
 * @returns {Promise<Object>} 移动结果
 */
function moveFundToGroup(code, groupId) {
  return put('/users/watchlist/' + code + '/group', null, { groupId: groupId })
}

// ========== 模拟交易 ==========

function getSimAccount() {
  return get('/simulation/account')
}

function createSimAccount() {
  return post('/simulation/account')
}

function simBuy(fundCode, amount) {
  return post('/simulation/buy', { fundCode, amount })
}

function simSell(fundCode, shares) {
  return post('/simulation/sell', { fundCode, shares })
}

function getSimTrades(params) {
  return get('/simulation/trades', params)
}

function getSimPositions() {
  return get('/simulation/positions')
}

function getSimEquityCurve(days) {
  return get('/simulation/equity-curve', { days: days || 180 })
}

function getSimReport() {
  return get('/simulation/report')
}

function resetSimAccount() {
  return post('/simulation/reset')
}

/**
 * 获取模拟交易收益日历
 *
 * @param {number} year - 年份
 * @param {number} month - 月份
 * @returns {Promise<Object>} 日历数据
 */
function getSimProfitCalendar(year, month) {
  return get('/simulation/profit-calendar', { year, month })
}

// ========== 行业轮动 ==========

function getSectorRotation(params) {
  return get('/market/sector-rotation', params)
}

function getSectorFlow(params) {
  return get('/market/sector-flow', params)
}

function getSectorHeatmap(params) {
  return get('/market/sector-heatmap', params)
}

// ========== 用户自选美股基金 ==========

function getMyUSFunds() {
  return get('/market/us/my-funds')
}

function addMyUSFund(fundCode, fundName) {
  return post('/market/us/my-funds?fundCode=' + fundCode + '&fundName=' + encodeURIComponent(fundName || ''))
}

function removeMyUSFund(fundCode) {
  return del('/market/us/my-funds/' + fundCode)
}

module.exports = {
  getFundList, getFundDetail, getFundNav, getSparklineData, getDrawdownData, searchFunds, getSuggestions,
  getPerformance, getRiskMetrics, getHealthScore, getBatchAnalysis, compareFunds,
  getRankings,
  getFundHoldings, getFundHoldingsWithQuotes, getFundEstimate, getFundPreMarketEstimate, collectHoldings,
  getWatchlist, addToWatchlist, removeFromWatchlist, checkWatchlist, getWatchlistEstimates, getWatchlistProfitCalendar,
  setAutoInvest, cancelAutoInvest, toggleAutoInvest,
  buyFund, cancelPurchase, getPendingPurchases, updateHolding,
  getCommodities, getMarketIndices, getMarketIndexKline, getMarketIndexTrend, getMarketIndexMinute,
  getUSSession, getUSIndices, getUSFunds, getUSIndexTrend, getUSIndexKline,
  getMyUSFunds, addMyUSFund, removeMyUSFund,
  getClassification, getSectorPerformance,
  login, register, getProfile, updateProfile,
  uploadAvatar,
  aiChat, getAiHistory, clearAiHistory, getAiFundPicks,
  getStyleDriftHistory, detectStyleDrift,
  getManagerProfile, getManagerPerformance, compareManagers,
  smartDcaBacktest,
  getAttribution,
  getHoldingsPenetration, getPortfolioPenetration, getTopHoldings,
  getFundDiagnosis,
  getMarketThermometer,
  getUserAlerts, createAlert, updateAlert, deleteAlert, getAlertLogs,
  getPercentile, getSimilarFunds, getBenchmarkComparison,
  getPortfolioRisk, getPortfolioOverlap,
  getWatchlistGroups, createWatchlistGroup, deleteWatchlistGroup, moveFundToGroup,
  getSimAccount, createSimAccount, simBuy, simSell, getSimTrades, getSimPositions, getSimEquityCurve, getSimProfitCalendar, getSimReport, resetSimAccount,
  getSectorRotation, getSectorFlow, getSectorHeatmap
}