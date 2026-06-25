const api = require('../../utils/api')
const themeBehavior = require('../../utils/theme-behavior')

/**
 * 预警管理页面
 *
 * 管理用户自定义的基金预警规则，当基金满足条件时触发通知。
 * 支持多种预警类型，包括涨跌幅、收益率、回撤和风格漂移监控。
 *
 * 主要功能：
 * - 预警规则列表展示（启用/禁用切换）
 * - 创建新预警规则（基金代码、预警类型、阈值）
 * - 预警触发日志查看（按时间排序）
 * - 删除预警规则（二次确认）
 * - 5 种预警类型：涨超限/跌超限/收益超限/回撤警告/风格漂移
 */

const ALERT_TYPES = [
  { value: 'price_above', label: '涨超限', icon: '📈' },
  { value: 'price_below', label: '跌超限', icon: '📉' },
  { value: 'return_above', label: '收益超限', icon: '💰' },
  { value: 'drawdown', label: '回撤警告', icon: '⚠️' },
  { value: 'style_drift', label: '风格漂移', icon: '🔄' }
]

Page({
  behaviors: [themeBehavior],

  data: {
    alerts: [],               // 预警规则列表
    alertLogs: [],            // 预警触发日志列表
    loading: false,           // 加载状态
    showCreate: false,        // 是否显示创建预警弹窗
    activeTab: 'alerts',      // 当前激活的标签页（alerts/logs）
    newAlert: {               // 新建预警表单数据
      fundCode: '',           // 基金代码
      alertType: 'price_above', // 预警类型
      thresholdValue: ''      // 阈值
    },
    alertTypes: ALERT_TYPES,  // 预警类型选项列表
    alertTypeIndex: 0         // 当前选中的预警类型索引
  },

  /**
   * 页面加载，获取预警列表
   */
  onLoad() {
    this.fetchAlerts()
  },

  /**
   * 页面显示时刷新预警列表
   */
  onShow() {
    this.fetchAlerts()
  },

  /**
   * 下拉刷新，根据当前标签页获取对应数据
   */
  onPullDownRefresh() {
    this.fetchData().then(() => wx.stopPullDownRefresh())
  },

  /**
   * 根据当前标签页分发数据获取请求
   */
  fetchData() {
    if (this.data.activeTab === 'alerts') {
      return this.fetchAlerts()
    }
    return this.fetchLogs()
  },

  /**
   * 切换标签页（预警列表/触发日志）
   */
  onTabChange(e) {
    const tab = e.currentTarget.dataset.tab
    this.setData({ activeTab: tab })
    if (tab === 'alerts') {
      this.fetchAlerts()
    } else {
      this.fetchLogs()
    }
  },

  /**
   * 获取用户预警规则列表
   */
  fetchAlerts() {
    this.setData({ loading: true })
    return api.getUserAlerts().then(res => {
      const alerts = (res || []).map(item => ({
        id: item.id,
        fundCode: item.fundCode || '',
        fundName: item.fundName || item.fundCode || '',
        alertType: item.alertType || '',
        thresholdValue: item.thresholdValue || 0,
        enabled: item.enabled !== false,
        alertTypeLabel: this.getTypeLabel(item.alertType),
        alertTypeIcon: this.getTypeIcon(item.alertType),
        thresholdText: this.getThresholdText(item.alertType, item.thresholdValue)
      }))
      this.setData({ alerts: alerts, loading: false })
    }).catch(() => {
      this.setData({ alerts: [], loading: false })
    })
  },

  /**
   * 获取预警触发日志列表
   */
  fetchLogs() {
    this.setData({ loading: true })
    return api.getAlertLogs({ page: 1, size: 50 }).then(res => {
      const logs = (res.records || res || []).map(item => ({
        id: item.id,
        fundName: item.fundName || item.fundCode || '',
        alertType: item.alertType || '',
        message: item.message || '',
        triggeredAt: item.triggeredAt || '',
        alertTypeIcon: this.getTypeIcon(item.alertType)
      }))
      this.setData({ alertLogs: logs, loading: false })
    }).catch(() => {
      this.setData({ alertLogs: [], loading: false })
    })
  },

  /**
   * 根据预警类型值获取显示标签
   * @param {string} type - 预警类型值
   * @returns {string} 显示标签
   */
  getTypeLabel(type) {
    const found = ALERT_TYPES.find(t => t.value === type)
    return found ? found.label : type
  },

  /**
   * 根据预警类型值获取图标
   * @param {string} type - 预警类型值
   * @returns {string} 图标字符
   */
  getTypeIcon(type) {
    const found = ALERT_TYPES.find(t => t.value === type)
    return found ? found.icon : '🔔'
  },

  /**
   * 格式化阈值显示文本
   * @param {string} type - 预警类型
   * @param {number} value - 阈值
   * @returns {string} 格式化后的阈值文本
   */
  getThresholdText(type, value) {
    if (!value && value !== 0) return ''
    if (type === 'price_above' || type === 'price_below') {
      return (value > 0 ? '+' : '') + value + '%'
    }
    if (type === 'return_above') {
      return value + '%'
    }
    if (type === 'drawdown') {
      return '-' + value + '%'
    }
    return String(value)
  },

  /**
   * 切换预警启用/停用状态
   */
  onToggleAlert(e) {
    const id = e.currentTarget.dataset.id
    const alert = this.data.alerts.find(a => a.id === id)
    if (!alert) return

    const newEnabled = !alert.enabled
    api.updateAlert(id, { isActive: newEnabled ? 1 : 0 }).then(() => {
      const alerts = this.data.alerts.map(a => {
        if (a.id === id) {
          return { ...a, enabled: newEnabled }
        }
        return a
      })
      this.setData({ alerts })
      wx.showToast({ title: newEnabled ? '已启用' : '已停用', icon: 'none' })
    }).catch(() => {
      wx.showToast({ title: '操作失败', icon: 'none' })
    })
  },

  /**
   * 删除预警规则（需二次确认）
   */
  onDeleteAlert(e) {
    const id = e.currentTarget.dataset.id
    wx.showModal({
      title: '确认删除',
      content: '删除后将不再接收该预警通知',
      success: (res) => {
        if (res.confirm) {
          api.deleteAlert(id).then(() => {
            const alerts = this.data.alerts.filter(a => a.id !== id)
            this.setData({ alerts })
            wx.showToast({ title: '已删除', icon: 'success' })
          }).catch(() => {
            wx.showToast({ title: '删除失败', icon: 'none' })
          })
        }
      }
    })
  },

  /**
   * 显示创建预警弹窗
   */
  onShowCreate() {
    this.setData({ showCreate: true })
  },

  /**
   * 隐藏创建预警弹窗
   */
  onHideCreate() {
    this.setData({ showCreate: false })
  },

  /**
   * 基金代码输入事件
   */
  onFundCodeInput(e) {
    this.setData({ 'newAlert.fundCode': e.detail.value })
  },

  /**
   * 预警类型选择变更
   */
  onAlertTypeChange(e) {
    const index = parseInt(e.detail.value)
    this.setData({
      alertTypeIndex: index,
      'newAlert.alertType': ALERT_TYPES[index].value
    })
  },

  /**
   * 阈值输入事件
   */
  onThresholdInput(e) {
    this.setData({ 'newAlert.thresholdValue': e.detail.value })
  },

  /**
   * 提交创建预警，校验并调用接口
   */
  onSubmitAlert() {
    const { fundCode, alertType, thresholdValue } = this.data.newAlert

    if (!fundCode.trim()) {
      wx.showToast({ title: '请输入基金代码', icon: 'none' })
      return
    }
    if (!thresholdValue) {
      wx.showToast({ title: '请输入阈值', icon: 'none' })
      return
    }

    api.createAlert({
      fundCode: fundCode.trim(),
      alertType: alertType,
      thresholdValue: parseFloat(thresholdValue)
    }).then(() => {
      wx.showToast({ title: '创建成功', icon: 'success' })
      this.setData({
        showCreate: false,
        newAlert: { fundCode: '', alertType: 'price_above', thresholdValue: '' },
        alertTypeIndex: 0
      })
      this.fetchAlerts()
    }).catch(() => {
      wx.showToast({ title: '创建失败', icon: 'none' })
    })
  }
})
