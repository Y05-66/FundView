/**
 * 用户偏好设置工具模块
 *
 * <p>管理用户的搜索历史、收藏基金、快捷键设置等偏好数据。</p>
 */

const STORAGE_KEYS = {
  SEARCH_HISTORY: 'fund_search_history',
  FAVORITE_FUNDS: 'fund_favorites',
  RECENT_FUNDS: 'fund_recent_visited'
}

const MAX_HISTORY = 20
const MAX_RECENT = 10

/**
 * 搜索历史管理
 */
export const searchHistory = {
  /**
   * 获取搜索历史
   * @returns {Array<string>} 搜索历史列表
   */
  get() {
    try {
      const data = localStorage.getItem(STORAGE_KEYS.SEARCH_HISTORY)
      return data ? JSON.parse(data) : []
    } catch {
      return []
    }
  },

  /**
   * 添加搜索记录
   * @param {string} keyword - 搜索关键词
   */
  add(keyword) {
    if (!keyword || !keyword.trim()) return
    const history = this.get()
    const idx = history.indexOf(keyword.trim())
    if (idx > -1) {
      history.splice(idx, 1)
    }
    history.unshift(keyword.trim())
    if (history.length > MAX_HISTORY) {
      history.pop()
    }
    localStorage.setItem(STORAGE_KEYS.SEARCH_HISTORY, JSON.stringify(history))
  },

  /**
   * 删除单条搜索记录
   * @param {string} keyword - 搜索关键词
   */
  remove(keyword) {
    const history = this.get().filter(k => k !== keyword)
    localStorage.setItem(STORAGE_KEYS.SEARCH_HISTORY, JSON.stringify(history))
  },

  /**
   * 清空搜索历史
   */
  clear() {
    localStorage.removeItem(STORAGE_KEYS.SEARCH_HISTORY)
  }
}

/**
 * 收藏基金管理
 */
export const favoriteFunds = {
  /**
   * 获取收藏列表
   * @returns {Array<Object>} 收藏的基金列表
   */
  get() {
    try {
      const data = localStorage.getItem(STORAGE_KEYS.FAVORITE_FUNDS)
      return data ? JSON.parse(data) : []
    } catch {
      return []
    }
  },

  /**
   * 添加收藏
   * @param {Object} fund - 基金对象 { fundCode, fundName }
   */
  add(fund) {
    const favorites = this.get()
    if (favorites.some(f => f.fundCode === fund.fundCode)) return
    favorites.unshift({
      fundCode: fund.fundCode,
      fundName: fund.fundName,
      addedAt: new Date().toISOString()
    })
    localStorage.setItem(STORAGE_KEYS.FAVORITE_FUNDS, JSON.stringify(favorites))
  },

  /**
   * 取消收藏
   * @param {string} fundCode - 基金代码
   */
  remove(fundCode) {
    const favorites = this.get().filter(f => f.fundCode !== fundCode)
    localStorage.setItem(STORAGE_KEYS.FAVORITE_FUNDS, JSON.stringify(favorites))
  },

  /**
   * 检查是否已收藏
   * @param {string} fundCode - 基金代码
   * @returns {boolean}
   */
  has(fundCode) {
    return this.get().some(f => f.fundCode === fundCode)
  },

  /**
   * 切换收藏状态
   * @param {Object} fund - 基金对象
   * @returns {boolean} 切换后是否收藏
   */
  toggle(fund) {
    if (this.has(fund.fundCode)) {
      this.remove(fund.fundCode)
      return false
    } else {
      this.add(fund)
      return true
    }
  }
}

/**
 * 最近访问基金管理
 */
export const recentFunds = {
  /**
   * 获取最近访问列表
   * @returns {Array<Object>} 最近访问的基金列表
   */
  get() {
    try {
      const data = localStorage.getItem(STORAGE_KEYS.RECENT_FUNDS)
      return data ? JSON.parse(data) : []
    } catch {
      return []
    }
  },

  /**
   * 添加访问记录
   * @param {Object} fund - 基金对象 { fundCode, fundName }
   */
  add(fund) {
    const recent = this.get().filter(f => f.fundCode !== fund.fundCode)
    recent.unshift({
      fundCode: fund.fundCode,
      fundName: fund.fundName,
      visitedAt: new Date().toISOString()
    })
    if (recent.length > MAX_RECENT) {
      recent.pop()
    }
    localStorage.setItem(STORAGE_KEYS.RECENT_FUNDS, JSON.stringify(recent))
  },

  /**
   * 清空访问记录
   */
  clear() {
    localStorage.removeItem(STORAGE_KEYS.RECENT_FUNDS)
  }
}

/**
 * 快捷键配置
 */
export const shortcuts = {
  /**
   * 默认快捷键配置
   */
  defaults: {
    'ctrl+k': 'search',        // 打开搜索
    'ctrl+b': 'watchlist',     // 打开自选
    'ctrl+r': 'refresh',       // 刷新数据
    'escape': 'close'          // 关闭弹窗
  },

  /**
   * 获取快捷键配置
   * @returns {Object} 快捷键映射
   */
  get() {
    try {
      const data = localStorage.getItem('fund_shortcuts')
      return data ? { ...this.defaults, ...JSON.parse(data) } : this.defaults
    } catch {
      return this.defaults
    }
  },

  /**
   * 设置快捷键
   * @param {string} key - 按键组合
   * @param {string} action - 动作名称
   */
  set(key, action) {
    const shortcuts = this.get()
    shortcuts[key] = action
    localStorage.setItem('fund_shortcuts', JSON.stringify(shortcuts))
  }
}
