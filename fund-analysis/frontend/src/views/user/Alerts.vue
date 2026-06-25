<!--
  Alerts - 用户预警管理页面

  主要功能：
  - 预警规则列表（展示所有已设置的预警条件）
  - 创建预警（支持净值、涨跌幅、收益率等多种触发条件）
  - 编辑/删除预警规则
  - 预警触发历史记录（查看已触发的预警及触发时间）
  - 预警状态管理（启用/禁用）

  路由：/alerts
  权限：需要登录（requiresAuth: true）
-->
<template>
  <div class="page-container alerts-page">
    <div class="card dark-card">
      <div class="card-header">
        <div class="header-left">
          <h3>我的预警</h3>
          <span class="count-text">{{ alerts.length }} 条预警</span>
        </div>
        <el-button type="primary" size="small" @click="openCreateDialog">
          <el-icon><Plus /></el-icon> 新建预警
        </el-button>
      </div>

      <div v-loading="loading" class="alerts-content">
        <!-- Alert List -->
        <div v-if="alerts.length > 0" class="alert-list">
          <div v-for="alert in alerts" :key="alert.id" class="card dark-card alert-item">
            <div class="alert-main">
              <div class="alert-icon-wrapper" :class="'type-' + alert.alertType">
                <span class="alert-emoji">{{ getAlertEmoji(alert.alertType) }}</span>
              </div>
              <div class="alert-info">
                <div class="alert-title-row">
                  <span class="alert-fund-name">{{ alert.fundName || '-' }}</span>
                  <span class="alert-fund-code">{{ alert.fundCode }}</span>
                  <el-tag size="small" :type="getAlertTagType(alert.alertType)" effect="dark" class="alert-type-tag">
                    {{ getAlertLabel(alert.alertType) }}
                  </el-tag>
                </div>
                <div class="alert-condition">
                  {{ getConditionDesc(alert) }}
                </div>
              </div>
            </div>
            <div class="alert-actions">
              <el-switch
                v-model="alert.active"
                @change="(val) => toggleAlert(alert, val)"
                active-text="启用"
                inactive-text="关闭"
                size="small"
              />
              <el-popconfirm
                title="确定删除该预警？"
                confirm-button-text="删除"
                cancel-button-text="取消"
                @confirm="handleDelete(alert.id)"
              >
                <template #reference>
                  <el-button type="danger" size="small" plain>
                    <el-icon><Delete /></el-icon>
                  </el-button>
                </template>
              </el-popconfirm>
            </div>
          </div>
        </div>

        <!-- Empty State -->
        <el-empty v-if="!loading && alerts.length === 0" description="暂无预警，点击上方按钮创建">
          <el-button type="primary" @click="openCreateDialog">新建预警</el-button>
        </el-empty>

        <!-- Trigger Logs Section -->
        <div class="card dark-card logs-section" v-if="alertLogs.length > 0">
          <div class="card-header">
            <h3>触发记录</h3>
            <span class="count-text">{{ alertLogs.length }} 条</span>
          </div>
          <el-table :data="alertLogs" stripe style="width: 100%" class="logs-table" max-height="400">
            <el-table-column label="时间" width="180">
              <template #default="{ row }">
                <span class="log-time">{{ row.triggerTime }}</span>
              </template>
            </el-table-column>
            <el-table-column label="基金" min-width="160">
              <template #default="{ row }">
                <span class="log-fund">{{ row.fundName || row.fundCode }}</span>
              </template>
            </el-table-column>
            <el-table-column label="触发消息" min-width="240">
              <template #default="{ row }">
                <span class="log-message">{{ row.message }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="80" align="center">
              <template #default="{ row }">
                <el-tag :type="row.read ? 'info' : 'danger'" size="small" effect="dark">
                  {{ row.read ? '已读' : '未读' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </div>
    </div>

    <!-- Create Alert Dialog -->
    <el-dialog
      v-model="showCreateDialog"
      title="新建预警"
      width="480px"
      :close-on-click-modal="false"
      class="alert-dialog"
    >
      <el-form :model="createForm" :rules="createRules" ref="createFormRef" label-width="80px" label-position="left">
        <el-form-item label="基金" prop="fundCode">
          <div class="fund-search-wrapper">
            <el-input
              v-model="fundSearchKeyword"
              placeholder="输入基金代码或名称搜索"
              clearable
              @input="onFundSearchInput"
              @focus="showFundDropdown = true"
              @blur="hideFundDropdown"
              @clear="clearFundSearch"
            >
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <div v-if="showFundDropdown && (fundSuggestions.length > 0 || (!fundSearchKeyword && fundSearchHistory.length > 0))" class="fund-dropdown">
              <!-- 搜索历史 -->
              <div v-if="!fundSearchKeyword && fundSearchHistory.length > 0" class="fund-history">
                <div class="history-header">
                  <span>搜索历史</span>
                  <el-button type="primary" link size="small" @mousedown.prevent="clearFundHistory">清空</el-button>
                </div>
                <div v-for="item in fundSearchHistory" :key="item.fundCode" class="fund-option history-option"
                  @mousedown.prevent="selectFund(item)">
                  <el-icon class="history-icon"><Clock /></el-icon>
                  <span class="option-code">{{ item.fundCode }}</span>
                  <span class="option-name">{{ item.fundName }}</span>
                </div>
              </div>
              <!-- 搜索建议 -->
              <template v-if="fundSuggestions.length > 0">
                <div v-for="item in fundSuggestions" :key="item.fundCode" class="fund-option"
                  @mousedown.prevent="selectFund(item)">
                  <span class="option-name">{{ item.fundName }}</span>
                  <span class="option-code">{{ item.fundCode }}</span>
                </div>
              </template>
            </div>
          </div>
          <div v-if="createForm.fundCode" class="selected-fund">
            <el-tag closable @close="clearFundSelection" type="primary" effect="dark">
              {{ selectedFundName }} ({{ createForm.fundCode }})
            </el-tag>
          </div>
        </el-form-item>
        <el-form-item label="类型" prop="alertType">
          <el-select v-model="createForm.alertType" placeholder="选择预警类型" style="width: 100%">
            <el-option label="涨超限" value="price_above">
              <span>📈 涨超限</span>
            </el-option>
            <el-option label="跌超限" value="price_below">
              <span>📉 跌超限</span>
            </el-option>
            <el-option label="收益超限" value="return_above">
              <span>💰 收益超限</span>
            </el-option>
            <el-option label="回撤警告" value="drawdown">
              <span>⚠️ 回撤警告</span>
            </el-option>
            <el-option label="风格漂移" value="style_drift">
              <span>🔄 风格漂移</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="阈值" prop="threshold">
          <el-input v-model="createForm.threshold" placeholder="请输入阈值，如 3.00">
            <template #append>%</template>
          </el-input>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreateDialog = false">取消</el-button>
        <el-button type="primary" @click="handleCreate" :loading="creating">确认创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { getUserAlerts, createAlert, updateAlert, deleteAlert, getAlertLogs, searchFunds } from '@/api/fund'
import { ElMessage } from 'element-plus'
import { Plus, Delete, Search, Clock } from '@element-plus/icons-vue'
import { searchHistory as searchHistoryUtil } from '@/utils/userPrefs'

/**
 * 我的预警页面
 * 管理用户创建的基金预警规则，支持新建、启用/关闭、删除预警，以及查看预警触发记录
 */
const router = useRouter()

const loading = ref(false)
const creating = ref(false)
const alerts = ref([])
const alertLogs = ref([])

// Create dialog
const showCreateDialog = ref(false)
const createFormRef = ref(null)
const createForm = ref({
  fundCode: '',
  alertType: '',
  threshold: ''
})
const createRules = {
  fundCode: [{ required: true, message: '请选择基金', trigger: 'change' }],
  alertType: [{ required: true, message: '请选择预警类型', trigger: 'change' }],
  threshold: [{ required: true, message: '请输入阈值', trigger: 'blur' }]
}

// Fund search
const fundSearchKeyword = ref('')
const selectedFundName = ref('')
const showFundDropdown = ref(false)
const fundSuggestions = ref([])
const fundSearchHistory = ref(searchHistoryUtil.get())
let searchTimer = null

const alertTypeMap = {
  price_above: { emoji: '\u{1F4C8}', label: '涨超限' },
  price_below: { emoji: '\u{1F4C9}', label: '跌超限' },
  return_above: { emoji: '\u{1F4B0}', label: '收益超限' },
  drawdown: { emoji: '⚠️', label: '回撤警告' },
  style_drift: { emoji: '\u{1F504}', label: '风格漂移' }
}

/**
 * 根据预警类型返回对应的 emoji 图标
 * @param {string} type - 预警类型标识
 * @returns {string} emoji 字符
 */
function getAlertEmoji(type) {
  return alertTypeMap[type]?.emoji || '\u{1F514}'
}

/**
 * 根据预警类型返回中文标签文本
 * @param {string} type - 预警类型标识
 * @returns {string} 预警类型中文名称
 */
function getAlertLabel(type) {
  return alertTypeMap[type]?.label || type
}

/**
 * 根据预警类型返回 Element Plus 标签的样式类型
 * @param {string} type - 预警类型标识
 * @returns {string} Element Plus 标签类型
 */
function getAlertTagType(type) {
  const map = {
    price_above: 'danger',
    price_below: 'success',
    return_above: 'warning',
    drawdown: 'danger',
    style_drift: 'info'
  }
  return map[type] || 'info'
}

/**
 * 生成预警条件的完整描述文本
 * @param {Object} alert - 预警对象
 * @returns {string} 条件描述文本
 */
function getConditionDesc(alert) {
  const label = getAlertLabel(alert.alertType)
  const threshold = alert.threshold != null ? Number(alert.threshold).toFixed(2) + '%' : '-'
  const fundDesc = alert.fundName ? `${alert.fundName} (${alert.fundCode})` : alert.fundCode
  switch (alert.alertType) {
    case 'price_above':
      return `${fundDesc} 日涨幅超过 ${threshold} 时触发`
    case 'price_below':
      return `${fundDesc} 日跌幅超过 ${threshold} 时触发`
    case 'return_above':
      return `${fundDesc} 累计收益超过 ${threshold} 时触发`
    case 'drawdown':
      return `${fundDesc} 回撤超过 ${threshold} 时触发`
    case 'style_drift':
      return `${fundDesc} 风格漂移指数超过 ${threshold} 时触发`
    default:
      return `阈值: ${threshold}`
  }
}

/**
 * 获取用户的预警列表和触发记录日志
 */
async function fetchAlerts() {
  loading.value = true
  try {
    const [alertsRes, logsRes] = await Promise.all([
      getUserAlerts(),
      getAlertLogs({ page: 1, size: 50 })
    ])
    alerts.value = alertsRes || []
    alertLogs.value = logsRes?.records || logsRes || []
  } catch (e) {
    console.error('获取预警数据失败:', e)
  } finally {
    loading.value = false
  }
}

/**
 * 打开新建预警对话框，重置表单和搜索状态
 */
function openCreateDialog() {
  createForm.value = { fundCode: '', alertType: '', threshold: '' }
  fundSearchKeyword.value = ''
  selectedFundName.value = ''
  fundSuggestions.value = []
  showCreateDialog.value = true
}

/**
 * 基金搜索输入事件处理，300ms 防抖后请求搜索建议
 */
function onFundSearchInput() {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(async () => {
    const keyword = fundSearchKeyword.value.trim()
    if (!keyword) {
      fundSuggestions.value = []
      return
    }
    try {
      const res = await searchFunds(keyword, { size: 8 })
      fundSuggestions.value = res?.records || res || []
    } catch (e) {
      fundSuggestions.value = []
    }
  }, 300)
}

/**
 * 清空基金搜索历史
 */
function clearFundHistory() {
  searchHistoryUtil.clear()
  fundSearchHistory.value = []
}

/**
 * 延迟隐藏基金搜索下拉列表，避免点击选项时被提前关闭
 */
function hideFundDropdown() {
  setTimeout(() => {
    showFundDropdown.value = false
  }, 200)
}

/**
 * 清空基金搜索结果列表
 */
function clearFundSearch() {
  fundSuggestions.value = []
}

/**
 * 从下拉列表中选择基金，更新表单中的基金代码和名称
 * @param {Object} item - 选中的基金对象
 */
function selectFund(item) {
  // 添加到搜索历史
  searchHistoryUtil.add(item.fundCode)
  fundSearchHistory.value = searchHistoryUtil.get()
  createForm.value.fundCode = item.fundCode
  selectedFundName.value = item.fundName
  fundSearchKeyword.value = ''
  fundSuggestions.value = []
  showFundDropdown.value = false
}

/**
 * 清空已选择的基金，重置表单中的基金代码和名称
 */
function clearFundSelection() {
  createForm.value.fundCode = ''
  selectedFundName.value = ''
}

/**
 * 提交创建预警表单，校验通过后调用接口创建预警
 */
async function handleCreate() {
  if (!createFormRef.value) return
  try {
    await createFormRef.value.validate()
  } catch {
    return
  }
  creating.value = true
  try {
    await createAlert({
      fundCode: createForm.value.fundCode,
      alertType: createForm.value.alertType,
      thresholdValue: Number(createForm.value.threshold)
    })
    ElMessage.success('预警创建成功')
    showCreateDialog.value = false
    fetchAlerts()
  } catch (e) {
    ElMessage.error('创建失败')
    console.error(e)
  } finally {
    creating.value = false
  }
}

/**
 * 切换预警的启用/关闭状态
 * @param {Object} alert - 预警对象
 * @param {boolean} active - 目标启用状态
 */
async function toggleAlert(alert, active) {
  try {
    await updateAlert(alert.id, { isActive: active ? 1 : 0 })
    ElMessage.success(active ? '预警已启用' : '预警已关闭')
  } catch (e) {
    alert.active = !active
    ElMessage.error('操作失败')
    console.error(e)
  }
}

/**
 * 删除指定预警，成功后从列表中移除
 * @param {number} id - 预警ID
 */
async function handleDelete(id) {
  try {
    await deleteAlert(id)
    ElMessage.success('预警已删除')
    alerts.value = alerts.value.filter(a => a.id !== id)
  } catch (e) {
    ElMessage.error('删除失败')
    console.error(e)
  }
}

onMounted(() => {
  fetchAlerts()
})

// 清理搜索防抖定时器
onUnmounted(() => {
  if (searchTimer) clearTimeout(searchTimer)
})
</script>

<style scoped>
.alerts-page {
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.card-header h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.count-text {
  font-size: 13px;
  color: var(--text-secondary);
}

.alerts-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* Alert List */
.alert-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.alert-item {
  padding: 16px 20px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  transition: all 0.2s;
}

.alert-item:hover {
  background: rgba(255, 255, 255, 0.04);
  border-color: rgba(255, 255, 255, 0.1);
}

.alert-main {
  display: flex;
  align-items: center;
  gap: 16px;
  min-width: 0;
  flex: 1;
}

.alert-icon-wrapper {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid rgba(255, 255, 255, 0.06);
}

.alert-emoji {
  font-size: 20px;
}

.alert-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.alert-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.alert-fund-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.alert-fund-code {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.alert-type-tag {
  font-size: 11px;
}

.alert-condition {
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.4;
}

.alert-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

/* Logs */
.logs-section {
  margin-top: 8px;
}

.logs-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.logs-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.logs-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 6px 0;
}

.log-time {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

.log-fund {
  font-size: 13px;
  color: var(--text-primary);
  font-weight: 500;
}

.log-message {
  font-size: 12px;
  color: var(--text-secondary);
}

/* Create Dialog */
.alert-dialog {
  --el-dialog-border-radius: 12px;
}

.fund-search-wrapper {
  width: 100%;
  position: relative;
}

.fund-dropdown {
  position: absolute;
  top: calc(100% + 4px);
  left: 0;
  right: 0;
  background: rgba(30, 30, 45, 0.98);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 8px;
  z-index: 1000;
  max-height: 240px;
  overflow-y: auto;
  backdrop-filter: blur(12px);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.4);
}

.fund-option {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 14px;
  cursor: pointer;
  transition: background 0.15s;
}

.fund-option:hover {
  background: rgba(79, 142, 255, 0.1);
}

.option-name {
  font-size: 13px;
  color: var(--text-primary);
}

.option-code {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'JetBrains Mono', 'SF Mono', monospace;
}

/* 搜索历史 */
.fund-history {
  border-bottom: 1px solid rgba(255, 255, 255, 0.1);
}

.history-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 14px;
  font-size: 12px;
  color: var(--text-secondary);
}

.history-option {
  display: flex;
  align-items: center;
  gap: 10px;
}

.history-icon {
  font-size: 14px;
  color: var(--text-secondary);
}

.selected-fund {
  margin-top: 8px;
}

/* Responsive */
@media (max-width: 768px) {
  .alert-item {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .alert-actions {
    align-self: flex-end;
  }
}
</style>
