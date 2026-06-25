/**
 * 行业轮动分析页面
 *
 * 基于板块动量和资金流向的行业轮动分析工具，通过四象限信号模型
 * 识别领涨、走弱、改善、滞后板块，辅助行业配置决策。
 *
 * 主要功能：
 * - 四象限信号展示（领涨/走弱/改善/滞后）
 * - 板块动量排名（5日/10日/20日收益、动量得分）
 * - 资金流向判断（加速流入/减速流入/转强/转弱）
 * - 概念板块/行业板块切换
 * - 多维度排序（动量/5日收益/20日收益）
 * - 跳转筛选该板块相关基金
 */
const { getSectorRotation } = require('../../utils/api')

Page({
  data: {
    sectorType: 'concept',  // 板块类型: concept=概念板块, industry=行业板块
    sectors: [],             // 板块列表（含动量、收益、流向等指标）
    signals: null,           // 四象限信号: leading/weakening/improving/lagging
    loading: true,           // 加载状态
    sortBy: 'momentum'       // 排序方式: momentum=动量, return5d=5日收益, return20d=20日收益
  },

  onLoad() {
    this.fetchData()
  },

  /**
   * 获取轮动数据
   * 调用 GET /api/v1/market/sector-rotation
   * @param {string} type - 板块类型 (concept/industry)
   * @param {number} days - 分析天数
   */
  async fetchData() {
    this.setData({ loading: true })
    try {
      const data = await getSectorRotation({ type: this.data.sectorType, days: 20 })
      // 格式化板块数据用于展示
      const sectors = (data.sectors || []).map((s, i) => ({
        ...s,
        rank: i + 1,
        return5dText: (s.return5d >= 0 ? '+' : '') + (s.return5d || 0).toFixed(2) + '%',
        return10dText: (s.return10d >= 0 ? '+' : '') + (s.return10d || 0).toFixed(2) + '%',
        return20dText: (s.return20d >= 0 ? '+' : '') + (s.return20d || 0).toFixed(2) + '%',
        return5dClass: (s.return5d || 0) >= 0 ? 'text-rise' : 'text-fall',
        return10dClass: (s.return10d || 0) >= 0 ? 'text-rise' : 'text-fall',
        return20dClass: (s.return20d || 0) >= 0 ? 'text-rise' : 'text-fall',
        momentumText: (s.momentum || 0).toFixed(2),
        flowText: this.getFlowLabel(s.flowDirection),
        flowClass: this.getFlowClass(s.flowDirection)
      }))

      this.setData({
        sectors,
        signals: data.signals || null,
        loading: false
      })
    } catch (e) {
      console.error('获取轮动数据失败', e)
      wx.showToast({ title: '数据加载失败，请重试', icon: 'none' })
      this.setData({ loading: false })
    }
  },

  /**
   * 获取资金流向中文标签
   * @param {string} flow - 流向标识
   * @returns {string} 中文标签
   */
  getFlowLabel(flow) {
    const map = {
      accelerating: '加速流入',   // 短期收益 > 长期收益
      decelerating: '减速流入',   // 短期收益 < 长期收益
      turning_up: '转强',         // 短期正收益，长期负收益
      turning_down: '转弱',       // 短期负收益，长期正收益
      stable: '稳定',             // 短期≈长期
      weak: '弱势'                // 短期和长期均为负
    }
    return map[flow] || flow || '-'
  },

  /**
   * 获取资金流向对应的CSS类名
   * @param {string} flow - 流向标识
   * @returns {string} CSS类名
   */
  getFlowClass(flow) {
    const map = {
      accelerating: 'flow-hot',
      turning_up: 'flow-up',
      decelerating: 'flow-warn',
      turning_down: 'flow-down',
      stable: 'flow-stable',
      weak: 'flow-weak'
    }
    return map[flow] || ''
  },

  /**
   * 切换板块类型（概念/行业）
   */
  switchType(e) {
    const type = e.currentTarget.dataset.type
    this.setData({ sectorType: type })
    this.fetchData()
  },

  /**
   * 切换排序方式
   */
  switchSort(e) {
    const sort = e.currentTarget.dataset.sort
    this.setData({ sortBy: sort })
    this.sortSectors()
  },

  /**
   * 对板块列表排序
   */
  sortSectors() {
    const { sectors, sortBy } = this.data
    const sorted = [...sectors].sort((a, b) => (b[sortBy] || 0) - (a[sortBy] || 0))
    this.setData({ sectors: sorted.map((s, i) => ({ ...s, rank: i + 1 })) })
  },

  /**
   * 点击板块跳转到筛选页（筛选该板块相关基金）
   */
  goToSectorFunds(e) {
    const name = e.currentTarget.dataset.name
    wx.navigateTo({ url: `/pages/screener/screener?keyword=${name}` })
  },

  /** 分享 */
  onShareAppMessage() {
    return {
      title: '行业轮动分析 - 板块资金流向',
      path: '/pages/sector-rotation/sector-rotation'
    }
  }
})
