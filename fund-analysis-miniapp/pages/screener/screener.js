const api = require('../../utils/api')
const { getFundTypeName } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 基金筛选器页面
 *
 * 提供多维度基金筛选功能，帮助用户发现符合特定条件的基金。
 * 支持类型、规模、费率等多条件组合筛选，结果可快速添加到自选列表。
 *
 * 主要功能：
 * - 基金类型多选筛选（股票型/混合型/债券型/货币型/QDII）
 * - 基金规模范围筛选（亿元）
 * - 管理费率范围筛选（%）
 * - 多种排序方式（收益/规模/费率/热度）
 * - 筛选结果分页加载更多
 * - 快速添加基金到自选列表（含模拟买入金额输入）
 */
Page({
  behaviors: [themeBehavior],
  data: {
    // ========== 筛选条件 ==========
    /** 已选基金类型（支持多选） */
    selectedTypes: [],
    /** 最小规模（亿元） */
    minAsset: '',
    /** 最大规模（亿元） */
    maxAsset: '',
    /** 最小费率（%） */
    minFee: '',
    /** 最大费率（%） */
    maxFee: '',
    /** 排序方式索引 */
    sortIndex: 0,

    // ========== 筛选选项 ==========
    /** 基金类型选项 */
    fundTypes: [
      { value: 1, label: '股票型' },
      { value: 2, label: '混合型' },
      { value: 3, label: '债券型' },
      { value: 4, label: '货币型' },
      { value: 7, label: 'QDII' }
    ],
    /** 排序方式选项 */
    sortOptions: [
      { value: 'return1y', label: '近1年收益' },
      { value: 'return1m', label: '近1月收益' },
      { value: 'netAsset', label: '基金规模' },
      { value: 'manageFeeRate', label: '管理费率' },
      { value: 'searchCount', label: '搜索热度' }
    ],

    // ========== 筛选结果 ==========
    /** 筛选结果列表 */
    fundList: [],
    /** 符合条件的基金总数 */
    resultCount: 0,
    /** 当前页码 */
    page: 1,
    /** 每页数量 */
    size: 20,
    /** 加载状态 */
    loading: false,
    /** 加载更多状态 */
    loadingMore: false,
    /** 是否有更多数据 */
    hasMore: true,
    /** 是否已执行过搜索 */
    searched: false
  },

  /**
   * 切换基金类型筛选条件（支持多选）
   * 已选中的取消，未选中的添加
   * @param {object} e - 点击事件，dataset.value 为基金类型编号
   */
  toggleType(e) {
    const value = e.currentTarget.dataset.value
    const selectedTypes = [...this.data.selectedTypes]
    const index = selectedTypes.indexOf(value)

    if (index >= 0) {
      selectedTypes.splice(index, 1)
    } else {
      selectedTypes.push(value)
    }

    this.setData({ selectedTypes })
  },

  /** 最小规模输入事件 */
  onMinAssetInput(e) {
    this.setData({ minAsset: e.detail.value })
  },

  /** 最大规模输入事件 */
  onMaxAssetInput(e) {
    this.setData({ maxAsset: e.detail.value })
  },

  /** 最小费率输入事件 */
  onMinFeeInput(e) {
    this.setData({ minFee: e.detail.value })
  },

  /** 最大费率输入事件 */
  onMaxFeeInput(e) {
    this.setData({ maxFee: e.detail.value })
  },

  /**
   * 切换排序方式
   * @param {object} e - Picker 变更事件，detail.value 为选项索引
   */
  onSortChange(e) {
    this.setData({ sortIndex: parseInt(e.detail.value) })
  },

  /** 重置所有筛选条件和结果列表 */
  resetFilters() {
    this.setData({
      selectedTypes: [],
      minAsset: '',
      maxAsset: '',
      minFee: '',
      maxFee: '',
      sortIndex: 0,
      fundList: [],
      resultCount: 0,
      page: 1,
      hasMore: true,
      searched: false
    })
  },

  /** 执行搜索，重置分页后请求第一页数据 */
  search() {
    this.setData({ page: 1, hasMore: true, searched: true })
    this.fetchFunds(false)
  },

  /** 加载下一页数据（触底分页加载） */
  loadMore() {
    if (this.data.loadingMore || !this.data.hasMore) return
    this.setData({ page: this.data.page + 1 })
    this.fetchFunds(true)
  },

  /**
   * 请求筛选结果列表
   * @param {boolean} append - true 追加到现有列表（加载更多），false 替换列表（新搜索）
   */
  fetchFunds(append) {
    const { selectedTypes, minAsset, maxAsset, minFee, maxFee, sortOptions, sortIndex, page, size } = this.data

    this.setData({ loading: !append, loadingMore: append })

    const params = {
      page,
      size,
      sortBy: sortOptions[sortIndex].value,
      sortOrder: 'desc'
    }

    // 基金类型筛选
    if (selectedTypes.length > 0) {
      params.fundType = selectedTypes[0]
    }

    // 规模筛选
    if (minAsset) params.minAsset = Number(minAsset)
    if (maxAsset) params.maxAsset = Number(maxAsset)

    // 费率筛选
    if (minFee) params.minFee = Number(minFee) / 100
    if (maxFee) params.maxFee = Number(maxFee) / 100

    api.getFundList(params).then(res => {
      const list = (res.records || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))

      this.setData({
        fundList: append ? this.data.fundList.concat(list) : list,
        resultCount: res.total || 0,
        hasMore: list.length >= size,
        loading: false,
        loadingMore: false
      })
    }).catch(() => {
      this.setData({ loading: false, loadingMore: false })
    })
  },

  /**
   * 跳转到基金详情页
   * @param {object} e - 点击事件，dataset.code 为基金代码
   */
  goDetail(e) {
    const code = e.currentTarget.dataset.code
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
  },

  /**
   * 快速添加基金到自选列表
   * 弹出对话框让用户输入模拟买入金额，校验通过后调用添加接口
   * @param {object} e - 点击事件，dataset 中包含 code 和 name
   */
  addToWatchlist(e) {
    const code = e.currentTarget.dataset.code
    const name = e.currentTarget.dataset.name

    wx.showModal({
      title: '添加到自选',
      content: '输入模拟买入金额',
      editable: true,
      placeholderText: '例如：10000',
      confirmText: '添加',
      success: (res) => {
        if (!res.confirm) return
        const val = (res.content || '').trim()
        if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
          wx.showToast({ title: '请输入有效金额', icon: 'none' })
          return
        }
        api.addToWatchlist(code, Number(val)).then(() => {
          wx.showToast({ title: '已添加 ' + name, icon: 'success' })
        }).catch(err => {
          if (err.message && err.message.includes('已存在')) {
            wx.showToast({ title: '已在自选中', icon: 'none' })
          } else {
            wx.showToast({ title: '添加失败', icon: 'none' })
          }
        })
      }
    })
  }
})
