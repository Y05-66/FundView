const api = require('../../utils/api')
const { getFundTypeName } = require('../../utils/format')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 基金筛选器页面
 *
 * <p>提供多维度基金筛选功能，帮助用户发现符合特定条件的基金。</p>
 *
 * <p>支持的筛选维度：</p>
 * <ul>
 *   <li>基金类型（股票型/混合型/债券型/货币型/QDII）</li>
 *   <li>基金规模范围（亿元）</li>
 *   <li>管理费率范围（%）</li>
 *   <li>排序方式（收益/规模/费率/热度）</li>
 * </ul>
 *
 * <p>功能特性：</p>
 * <ul>
 *   <li>多选基金类型筛选</li>
 *   <li>支持加载更多分页</li>
 *   <li>快速添加到自选列表</li>
 * </ul>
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

  onMinAssetInput(e) {
    this.setData({ minAsset: e.detail.value })
  },

  onMaxAssetInput(e) {
    this.setData({ maxAsset: e.detail.value })
  },

  onMinFeeInput(e) {
    this.setData({ minFee: e.detail.value })
  },

  onMaxFeeInput(e) {
    this.setData({ maxFee: e.detail.value })
  },

  onSortChange(e) {
    this.setData({ sortIndex: parseInt(e.detail.value) })
  },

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

  search() {
    this.setData({ page: 1, hasMore: true, searched: true })
    this.fetchFunds(false)
  },

  loadMore() {
    if (this.data.loadingMore || !this.data.hasMore) return
    this.setData({ page: this.data.page + 1 })
    this.fetchFunds(true)
  },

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
    if (selectedTypes.length === 1) {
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

  goDetail(e) {
    const code = e.currentTarget.dataset.code
    wx.navigateTo({ url: '/pages/fund-detail/fund-detail?code=' + code })
  },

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
