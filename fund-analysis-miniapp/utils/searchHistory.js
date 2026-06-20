/**
 * 搜索历史管理工具
 *
 * <p>管理用户的搜索历史记录，使用小程序本地存储（wx.setStorageSync/wx.getStorageSync）。</p>
 *
 * <p>功能：</p>
 * <ul>
 *   <li>添加搜索记录（自动去重，最近搜索排在最前）</li>
 *   <li>获取搜索历史列表</li>
 *   <li>删除单条记录</li>
 *   <li>清空所有历史</li>
 * </ul>
 */

const STORAGE_KEY = 'fund_search_history'
const MAX_HISTORY = 10

/**
 * 获取搜索历史
 * @returns {Array<{fundCode: string, fundName: string}>} 搜索历史列表
 */
function getHistory() {
  try {
    const data = wx.getStorageSync(STORAGE_KEY)
    return data ? JSON.parse(data) : []
  } catch (e) {
    return []
  }
}

/**
 * 添加搜索记录到历史
 * <p>如果已存在相同基金代码，会移到最前面</p>
 *
 * @param {Object} item - 基金对象 { fundCode, fundName }
 */
function addToHistory(item) {
  if (!item || !item.fundCode) return

  const history = getHistory()
  const existing = history.findIndex(h => h.fundCode === item.fundCode)

  // 如果已存在，先删除
  if (existing >= 0) {
    history.splice(existing, 1)
  }

  // 添加到最前面
  history.unshift({
    fundCode: item.fundCode,
    fundName: item.fundName
  })

  // 限制最大数量
  if (history.length > MAX_HISTORY) {
    history.pop()
  }

  try {
    wx.setStorageSync(STORAGE_KEY, JSON.stringify(history))
  } catch (e) {
    console.error('保存搜索历史失败:', e)
  }
}

/**
 * 删除单条搜索记录
 * @param {string} fundCode - 基金代码
 */
function removeFromHistory(fundCode) {
  const history = getHistory().filter(h => h.fundCode !== fundCode)
  try {
    wx.setStorageSync(STORAGE_KEY, JSON.stringify(history))
  } catch (e) {
    console.error('删除搜索历史失败:', e)
  }
}

/**
 * 清空所有搜索历史
 */
function clearHistory() {
  try {
    wx.removeStorageSync(STORAGE_KEY)
  } catch (e) {
    console.error('清空搜索历史失败:', e)
  }
}

module.exports = {
  getHistory,
  addToHistory,
  removeFromHistory,
  clearHistory
}
