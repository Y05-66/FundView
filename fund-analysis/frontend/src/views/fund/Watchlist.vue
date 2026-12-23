<!--
  Watchlist - 自选基金页面，用户收藏基金的管理

  主要功能：
  - 实时估值刷新（5秒间隔）
  - 基金搜索添加、批量操作、多维度排序、分组管理
  - 数据来源：GET /api/v1/users/watchlist, WebSocket估值推送
-->
<template>
  <div class="page-container watchlist-page">
    <div class="main-layout">
      <!-- 搜索添加区域 -->
        <div class="card dark-card search-card">
          <div class="search-row">
            <div class="search-input-wrapper"
                 @mouseenter="onSearchAreaEnter"
                 @mouseleave="onSearchAreaLeave">
              <el-input
                v-model="searchKeyword"
                placeholder="输入基金代码或名称搜索"
                clearable
                @keyup.enter="handleSearch"
                @input="onSearchInput"
                @focus="onSearchFocus"
                @blur="onSearchBlur"
                @clear="clearSearch"
                size="default"
                class="search-input"
              >
                <template #prefix>
                  <el-icon><Search /></el-icon>
                </template>
              </el-input>
              <!-- 搜索建议下拉列表 -->
              <div class="suggestions-dropdown" v-show="showSuggestions && (suggestions.length > 0 || searchHistory.length > 0)">
                <!-- 搜索历史 - 胶囊标签样式 -->
                <div v-if="!searchKeyword && searchHistory.length > 0" class="search-history-section">
                  <div class="section-header">
                    <span class="section-title">搜索历史</span>
                    <el-button type="primary" link size="small" @mousedown.prevent="clearHistory">
                      <el-icon><Delete /></el-icon> 清空
                    </el-button>
                  </div>
                  <div class="history-tags">
                    <span
                      v-for="item in searchHistory"
                      :key="item.fundCode"
                      class="history-tag"
                      @mousedown.prevent="selectSuggestion(item)"
                    >
                      {{ item.fundCode }}
                      <el-icon class="tag-close" @mousedown.prevent.stop="removeHistoryItem(item.fundCode)">
                        <Close />
                      </el-icon>
                    </span>
                  </div>
                </div>
                <!-- 热门基金 -->
                <template v-if="suggestions.length > 0">
                  <div class="hot-funds-section">
                    <div class="section-header">
                      <span class="section-title">
                        <el-icon><TrendCharts /></el-icon> 热门基金
                      </span>
                    </div>
                    <div
                      v-for="(item, index) in suggestions"
                      :key="item.fundCode"
                      class="hot-fund-item"
                      @mousedown.prevent="selectSuggestion(item)"
                    >
                      <span class="fund-rank" :class="{ 'rank-top': index < 3 }">{{ index + 1 }}</span>
                      <div class="fund-info">
                        <span class="fund-name">{{ item.fundName }}</span>
                        <span class="fund-code">{{ item.fundCode }}</span>
                      </div>
                      <span class="fund-type">{{ item.fundTypeName }}</span>
                      <span class="fund-add" @mousedown.prevent.stop="handleAddToWatchlist(item)">
                        + 自选
                      </span>
                    </div>
                  </div>
                </template>
              </div>
            </div>
            <el-button type="primary" @click="handleSearch" size="default" class="search-btn">
              <el-icon><Search /></el-icon> 搜索
            </el-button>
          </div>
        </div>

        <div class="card dark-card">
          <div class="card-header">
            <div class="header-left">
              <h3>自选基金</h3>
              <span class="count-text">{{ filteredWatchlist.length }} 只</span>
            </div>
            <div class="header-right">
              <el-button size="small" @click="showScreenshotDialog = true" class="screenshot-btn">
                <el-icon><Camera /></el-icon> 截图导入
              </el-button>
              <el-button size="small" @click="handleExport" class="export-btn">
                <el-icon><Download /></el-icon> 导出
              </el-button>
              <el-button size="small" @click="showGroupDialog = true" class="group-btn">
                <el-icon><Folder /></el-icon> 分组
              </el-button>
              <el-button type="primary" size="small" @click="refreshEstimates(true)" :loading="refreshing" class="refresh-btn">
                <el-icon><Refresh /></el-icon> 刷新涨幅
              </el-button>
            </div>
          </div>

          <!-- 分组标签 -->
          <div v-if="groups.length > 0" class="group-tabs">
            <el-tabs v-model="activeGroupId" @tab-change="onGroupChange">
              <el-tab-pane label="全部" name="all" />
              <el-tab-pane label="未分组" name="ungrouped" />
              <el-tab-pane v-for="group in groups" :key="group.id" :label="group.groupName" :name="String(group.id)" />
            </el-tabs>
          </div>

          <el-table :data="pagedWatchlist" ref="watchlistTable" stripe v-loading="loading" style="width: 100%" class="fund-table">
            <el-table-column prop="fundCode" label="代码" width="100">
              <template #default="{ row }">
                <span class="fund-code">{{ row.fundCode }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="fundName" label="名称" min-width="280">
              <template #default="{ row }">
                <div class="fund-name-cell">
                  <el-link type="primary" @click="router.push(`/funds/${row.fundCode}`)" class="fund-name-link">
                    {{ row.fundName }}
                  </el-link>
                  <span v-if="row.autoInvestEnabled === 1" class="auto-invest-badge">定</span>
                  <div :ref="el => setSparklineRef(row.fundCode, el)" class="sparkline-container"></div>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="最新净值" width="110" align="right">
              <template #default="{ row }">
                <span class="number-value">{{ getNav(row.fundCode) }}</span>
              </template>
            </el-table-column>
            <el-table-column width="130">
              <template #header>
                <div class="sort-header" @click.stop.prevent="toggleSort">
                  <span>日涨幅</span>
                  <span class="sort-icon" :class="sortOrderClass">
                    <span v-if="sortOrder === 'desc'">↓</span>
                    <span v-else-if="sortOrder === 'asc'">↑</span>
                    <span v-else>↕</span>
                  </span>
                </div>
              </template>
              <template #default="{ row }">
                <div class="return-cell">
                  <span :class="getEstimateClass(row.fundCode)" class="return-value">
                    {{ getEstimateReturn(row.fundCode) }}
                  </span>
                  <span v-if="getDataDate(row.fundCode) && getDataDate(row.fundCode) !== today" class="status-tag date">{{ formatDate(getDataDate(row.fundCode)) }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="近1周" width="110" align="right">
              <template #default="{ row }">
                <span :class="getPeriodClass(row.fundCode, 'return1w')" class="period-value">
                  {{ getPeriodReturn(row.fundCode, 'return1w') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="近1月" width="110" align="right">
              <template #default="{ row }">
                <span :class="getPeriodClass(row.fundCode, 'return1m')" class="period-value">
                  {{ getPeriodReturn(row.fundCode, 'return1m') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="近1年" width="110" align="right">
              <template #default="{ row }">
                <span :class="getPeriodClass(row.fundCode, 'return1y')" class="period-value">
                  {{ getPeriodReturn(row.fundCode, 'return1y') }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="140">
              <template #default="{ row }">
                <div class="action-btns">
                  <el-button class="action-btn" @click="router.push(`/funds/${row.fundCode}`)" size="small">详情</el-button>
                  <el-dropdown trigger="click" @command="(cmd) => handleMoreAction(cmd, row)">
                    <el-button class="action-btn" size="small">更多</el-button>
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item command="move">移动到分组</el-dropdown-item>
                        <el-dropdown-item command="remove" divided>移除自选</el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </div>
              </template>
            </el-table-column>
          </el-table>

          <div v-if="!loading && filteredWatchlist.length > 0" class="watchlist-pagination">
            <el-pagination
              v-model:current-page="watchlistPage"
              :page-size="watchlistPageSize"
              :total="filteredWatchlist.length"
              layout="total, prev, pager, next"
              small
            />
          </div>

          <el-empty v-if="!loading && watchlist.length === 0" description="暂无自选基金">
            <el-button type="primary" @click="router.push('/funds')">去添加基金</el-button>
          </el-empty>
        </div>
    </div>

    <!-- 分组管理对话框 -->
    <el-dialog v-model="showGroupDialog" title="分组管理" width="500px">
      <div class="group-dialog-content">
        <div class="group-create">
          <el-input v-model="newGroupName" placeholder="新分组名称" clearable @keyup.enter="createGroup">
            <template #append>
              <el-button @click="createGroup">创建</el-button>
            </template>
          </el-input>
        </div>
        <div class="group-list">
          <div v-for="group in groups" :key="group.id" class="group-item">
            <span class="group-name">{{ group.groupName }}</span>
            <el-button type="danger" link size="small" @click="removeGroup(group.id)">删除</el-button>
          </div>
          <el-empty v-if="groups.length === 0" description="暂无分组" :image-size="60" />
        </div>
      </div>
    </el-dialog>

    <!-- 移动到分组对话框 -->
    <el-dialog v-model="moveDialogVisible" title="移动到分组" width="400px">
      <div class="move-dialog-content">
        <p class="move-hint">选择目标分组：</p>
        <el-radio-group v-model="moveTargetGroup" class="move-options">
          <el-radio :value="null">未分组</el-radio>
          <el-radio v-for="group in groups" :key="group.id" :value="group.id">{{ group.groupName }}</el-radio>
        </el-radio-group>
      </div>
      <template #footer>
        <el-button @click="moveDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmMove">确认移动</el-button>
      </template>
    </el-dialog>

    <!-- 截图导入对话框 -->
    <el-dialog v-model="showScreenshotDialog" title="截图导入" width="500px" @close="resetScreenshotDialog">
      <div class="screenshot-dialog">
        <!-- 上传区域 -->
        <div v-if="!screenshotResult" class="upload-area">
          <div
            class="upload-dropzone"
            :class="{ 'is-dragover': isDragover }"
            @dragover.prevent="isDragover = true"
            @dragleave="isDragover = false"
            @drop.prevent="handleDrop"
            @click="triggerFileInput"
          >
            <el-icon class="upload-icon"><Upload /></el-icon>
            <p class="upload-text">拖拽截图到此处，或点击上传</p>
            <p class="upload-hint">支持支付宝、天天基金、微信理财通、蛋卷等基金App截图</p>
          </div>
          <input
            ref="fileInput"
            type="file"
            accept="image/*"
            style="display: none"
            @change="handleFileSelect"
          />
          <div v-if="screenshotPreview" class="preview-area">
            <img :src="screenshotPreview" class="preview-image" />
            <el-button type="primary" @click="recognizeScreenshotAction" :loading="recognizing" class="recognize-btn">
              开始识别
            </el-button>
          </div>
        </div>

        <!-- 识别结果 -->
        <div v-else class="result-area">
          <div class="result-header">
            <span class="result-title">识别结果</span>
            <el-button text @click="resetScreenshotDialog">重新上传</el-button>
          </div>
          <div v-if="screenshotResult.funds.length === 0" class="empty-result">
            <p>未识别到基金信息</p>
            <p class="empty-hint">请确保截图来自支付宝、天天基金等基金App的持仓或交易页面</p>
          </div>
          <div v-else class="fund-list">
            <div v-for="fund in screenshotResult.funds" :key="fund.code" class="fund-item" :class="{ 'is-invalid': !fund.valid }">
              <el-checkbox v-model="fund.selected" :disabled="!fund.valid" />
              <div class="fund-info">
                <span class="fund-code">{{ fund.code }}</span>
                <span class="fund-name">{{ fund.fundName || fund.name }}</span>
                <span v-if="fund.fundTypeName" class="fund-type">{{ fund.fundTypeName }}</span>
              </div>
              <div v-if="fund.amount" class="fund-amount">
                ¥{{ fund.amount }}
              </div>
              <div v-if="!fund.valid" class="fund-invalid">
                {{ fund.validMessage || '不存在' }}
              </div>
            </div>
          </div>
          <div v-if="screenshotResult.validCount > 0" class="result-footer">
            <span class="selected-count">已选 {{ selectedFundCount }} 只基金</span>
            <el-button type="primary" @click="batchAddFunds" :loading="batchAdding" :disabled="selectedFundCount === 0">
              添加到自选
            </el-button>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, watch, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { getWatchlist, removeFromWatchlist, getWatchlistEstimates, getFundList, addToWatchlist, getSuggestions, recognizeScreenshot, batchAddToWatchlist } from '@/api/fund'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search, Folder, Download, Delete, Close, TrendCharts, Camera, Upload } from '@element-plus/icons-vue'
import echarts from '@/utils/echarts'
import dataUpdateWs from '@/utils/websocket'
import { getFundTypeName as sharedGetFundTypeName, loadFundTypes } from '@/utils/fundTypes'

const router = useRouter()
const route = useRoute()
const loading = ref(false)
const refreshing = ref(false)
const watchlist = ref([])
const estimates = ref({})
let refreshTimer = null
let lastPath = ''

// ========== 截图导入 ==========
const showScreenshotDialog = ref(false)
const isDragover = ref(false)
const screenshotPreview = ref(null)
const screenshotBase64 = ref(null)
const recognizing = ref(false)
const screenshotResult = ref(null)
const batchAdding = ref(false)
const fileInput = ref(null)

const selectedFundCount = computed(() => {
  if (!screenshotResult.value) return 0
  return screenshotResult.value.funds.filter(f => f.selected && f.valid).length
})

function triggerFileInput() {
  fileInput.value?.click()
}

function handleFileSelect(e) {
  const file = e.target.files[0]
  if (file) processFile(file)
}

function handleDrop(e) {
  isDragover.value = false
  const file = e.dataTransfer.files[0]
  if (file) processFile(file)
}

function processFile(file) {
  if (!file.type.startsWith('image/')) {
    ElMessage.error('请上传图片文件')
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('图片大小不能超过5MB')
    return
  }

  const reader = new FileReader()
  reader.onload = (e) => {
    screenshotPreview.value = e.target.result
    screenshotBase64.value = e.target.result
  }
  reader.readAsDataURL(file)
}

async function recognizeScreenshotAction() {
  if (!screenshotBase64.value) return
  recognizing.value = true
  try {
    const result = await recognizeScreenshot(screenshotBase64.value)
    // 为每个基金添加 selected 属性
    if (result && result.funds) {
      result.funds = result.funds.map(f => ({ ...f, selected: f.valid }))
    }
    screenshotResult.value = result
  } catch (e) {
    console.error('截图识别失败:', e)
    // 显示后端返回的错误信息（如"不是支付宝截图"）
    const msg = e.response?.data?.message || e.message || '截图识别失败，请稍后重试'
    ElMessage.error(msg)
  } finally {
    recognizing.value = false
  }
}

async function batchAddFunds() {
  if (!screenshotResult.value) return
  const fundsToAdd = screenshotResult.value.funds.filter(f => f.selected && f.valid)
  if (fundsToAdd.length === 0) {
    ElMessage.warning('请选择要添加的基金')
    return
  }

  batchAdding.value = true
  try {
    const result = await batchAddToWatchlist(fundsToAdd.map(f => ({
      code: f.code,
      amount: f.amount || 0
    })))
    if (result.successCount > 0) {
      ElMessage.success(`成功添加 ${result.successCount} 只基金`)
      showScreenshotDialog.value = false
      resetScreenshotDialog()
      fetchWatchlist()
    }
    if (result.failCount > 0) {
      ElMessage.warning(`${result.failCount} 只基金添加失败`)
    }
  } catch (e) {
    console.error('批量添加失败:', e)
    ElMessage.error('批量添加失败，请稍后重试')
  } finally {
    batchAdding.value = false
  }
}

function resetScreenshotDialog() {
  screenshotPreview.value = null
  screenshotBase64.value = null
  screenshotResult.value = null
  recognizing.value = false
  batchAdding.value = false
  isDragover.value = false
}

// ========== 迷你走势图 ==========
const sparklineRefs = {}
const sparklineCharts = {}

function setSparklineRef(code, el) {
  if (el) {
    sparklineRefs[code] = el
  }
}

let lastRenderedKey = ''

async function renderSparklines(force = false) {
  const { getSparklineData } = await import('@/api/fund')
  const paged = pagedWatchlist.value
  const codes = paged.map(f => f.fundCode)
  const key = codes.join('|')
  // 同一页已全部绘制完成则跳过，避免估值刷新/WebSocket 通知重复触发导致重复请求
  if (!force && key === lastRenderedKey && codes.every(c => {
    const ch = sparklineCharts[c]
    return ch && !ch.isDisposed()
  })) return
  lastRenderedKey = key
  // 先销毁离开当前页的图表实例并清理引用，避免实例/DOM 残留堆积
  const currentCodes = new Set(codes)
  for (const code of Object.keys(sparklineCharts)) {
    if (!currentCodes.has(code)) {
      sparklineCharts[code].dispose()
      delete sparklineCharts[code]
      delete sparklineRefs[code]
    }
  }
  // 只请求并渲染当前页的迷你走势图
  if (codes.length === 0) return
  const results = await Promise.allSettled(codes.map(code => getSparklineData(code)))
  const dataMap = {}
  codes.forEach((code, i) => {
    if (results[i].status === 'fulfilled' && results[i].value?.length > 0) {
      dataMap[code] = results[i].value
    }
  })

  for (const fund of paged) {
    const code = fund.fundCode
    const container = sparklineRefs[code]
    if (!container || !dataMap[code]) continue

    try {
      const data = dataMap[code]
      const navValues = data.map(d => Number(d.unitNav))
      const isUp = navValues[navValues.length - 1] >= navValues[0]

      // 销毁旧图表
      if (sparklineCharts[code]) {
        sparklineCharts[code].dispose()
      }

      const chart = echarts.init(container, null, { renderer: 'canvas' })
      sparklineCharts[code] = chart

      chart.setOption({
        grid: { top: 2, right: 2, bottom: 2, left: 2 },
        xAxis: { type: 'category', show: false, data: data.map(d => d.navDate) },
        yAxis: { type: 'value', show: false, min: 'dataMin', max: 'dataMax' },
        series: [{
          type: 'line',
          data: navValues,
          smooth: true,
          symbol: 'none',
          lineStyle: {
            width: 1.5,
            color: isUp ? '#f5484d' : '#00c978'
          },
          areaStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: isUp ? 'rgba(245,72,77,0.2)' : 'rgba(0,201,120,0.2)' },
              { offset: 1, color: isUp ? 'rgba(245,72,77,0.01)' : 'rgba(0,201,120,0.01)' }
            ])
          }
        }],
        animation: false
      })
    } catch (e) {
      // 静默失败
    }
  }
}

// ========== 分组功能 ==========
const groups = ref([])
const activeGroupId = ref('all')
const showGroupDialog = ref(false)
const newGroupName = ref('')
const moveDialogVisible = ref(false)
const moveTargetGroup = ref(null)
const moveFundCode = ref('')

// 根据分组筛选后的自选列表
const filteredWatchlist = computed(() => {
  if (activeGroupId.value === 'all') return watchlist.value
  if (activeGroupId.value === 'ungrouped') return watchlist.value.filter(f => !f.groupId)
  const groupId = Number(activeGroupId.value)
  return watchlist.value.filter(f => f.groupId === groupId)
})

// 排序后的列表（基于筛选后的列表）
const sortedWatchlist = computed(() => {
  const list = filteredWatchlist.value
  if (!sortOrder.value) return list
  return [...list].sort((a, b) => {
    const valA = Number(estimates.value[a.fundCode]?.dailyReturn) || 0
    const valB = Number(estimates.value[b.fundCode]?.dailyReturn) || 0
    return sortOrder.value === 'desc' ? valB - valA : valA - valB
  })
})

// 自选列表前端分页：避免大量自选全量渲染 + 每行迷你图 echarts 实例堆积导致的卡顿
const watchlistPage = ref(1)
const watchlistPageSize = 100
const watchlistTable = ref(null)
const pagedWatchlist = computed(() => {
  const start = (watchlistPage.value - 1) * watchlistPageSize
  return sortedWatchlist.value.slice(start, start + watchlistPageSize)
})

async function fetchGroups() {
  try {
    const { getWatchlistGroups } = await import('@/api/fund')
    groups.value = await getWatchlistGroups() || []
  } catch (e) { /* ignore */ }
}

function onGroupChange() {
  // 分组切换时不需要重新获取数据，computed会自动更新
  watchlistPage.value = 1
}

async function createGroup() {
  if (!newGroupName.value.trim()) return
  try {
    const { createWatchlistGroup } = await import('@/api/fund')
    await createWatchlistGroup(newGroupName.value.trim())
    ElMessage.success('分组创建成功')
    newGroupName.value = ''
    fetchGroups()
  } catch (e) {
    ElMessage.error('创建失败')
  }
}

async function removeGroup(groupId) {
  try {
    await ElMessageBox.confirm('删除分组后，组内基金将移回默认分组', '确认删除', { type: 'warning' })
    const { deleteWatchlistGroup } = await import('@/api/fund')
    await deleteWatchlistGroup(groupId)
    ElMessage.success('分组已删除')
    if (activeGroupId.value === String(groupId)) activeGroupId.value = 'all'
    fetchGroups()
    fetchWatchlist()
  } catch (e) { /* cancelled */ }
}

function openMoveDialog(code) {
  moveFundCode.value = code
  moveTargetGroup.value = null
  moveDialogVisible.value = true
}

async function confirmMove() {
  try {
    const { moveFundToGroup } = await import('@/api/fund')
    await moveFundToGroup(moveFundCode.value, moveTargetGroup.value)
    ElMessage.success('移动成功')
    moveDialogVisible.value = false
    fetchWatchlist()
  } catch (e) {
    ElMessage.error('移动失败')
  }
}

// ========== 排序功能 ==========
// 排序状态：''=默认顺序, 'desc'=涨幅降序, 'asc'=涨幅升序
const sortOrder = ref('')

/**
 * 切换排序方式：默认 → 降序 → 升序 → 默认（三态循环）
 * 点击"涨幅"列头的排序按钮触发
 */
function toggleSort() {
  if (sortOrder.value === '') sortOrder.value = 'desc'
  else if (sortOrder.value === 'desc') sortOrder.value = 'asc'
  else sortOrder.value = ''
  watchlistPage.value = 1
}

// 排序箭头激活样式
const sortOrderClass = computed(() => {
  return sortOrder.value ? 'active' : ''
})

// 翻页或排序变化时重绘当前页迷你走势图
watch(() => pagedWatchlist.value, async () => {
  await nextTick()
  renderSparklines()
})

// 翻页后回到表格顶部，避免停留在上一页的浏览位置
watch(watchlistPage, () => {
  nextTick(() => {
    watchlistTable.value?.$el?.scrollIntoView({ block: 'start' })
  })
})

// 监听路由变化，当返回自选页面时刷新数据
watch(() => route.path, (newPath, oldPath) => {
  lastPath = oldPath || ''
  if (newPath === '/watchlist' && lastPath !== '/watchlist') {
    // 从其他页面返回自选页面时，只清除自选相关缓存并刷新数据
    import('@/utils/cache').then(({ invalidateCacheByPrefix }) => {
      invalidateCacheByPrefix('/users/watchlist')
      fetchWatchlist()
    })
  }
})

// ========== 搜索功能 ==========
const searchKeyword = ref('')
const showSuggestions = ref(false)
const suggestions = ref([])
// 搜索历史存储对象格式：{ fundCode, fundName }
const SEARCH_HISTORY_KEY = 'fund_search_history'
const MAX_HISTORY = 10
// 防御性解析：localStorage 数据可能损坏
let parsedSearchHistory = []
try { parsedSearchHistory = JSON.parse(localStorage.getItem(SEARCH_HISTORY_KEY) || '[]') } catch (e) { localStorage.removeItem(SEARCH_HISTORY_KEY) }
const searchHistory = ref(parsedSearchHistory)
let searchTimer = null
let blurTimer = null
let isMouseInSearchArea = false

/**
 * 添加到搜索历史
 */
function addToSearchHistory(item) {
  const history = searchHistory.value
  const idx = history.findIndex(h => h.fundCode === item.fundCode)
  if (idx >= 0) history.splice(idx, 1)
  history.unshift({ fundCode: item.fundCode, fundName: item.fundName })
  if (history.length > MAX_HISTORY) history.pop()
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(history))
}

/**
 * 删除单条搜索历史
 */
function removeHistoryItem(fundCode) {
  searchHistory.value = searchHistory.value.filter(h => h.fundCode !== fundCode)
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(searchHistory.value))
}

/**
 * 清空搜索历史
 */
function clearHistory() {
  searchHistory.value = []
  localStorage.removeItem(SEARCH_HISTORY_KEY)
  fetchPopularSuggestions()
}

// 热门基金缓存（5分钟有效期）
let hotFundsCache = null
let hotFundsCacheTime = 0
const HOT_FUNDS_CACHE_TTL = 5 * 60 * 1000

/**
 * 预加载热门基金（页面加载时调用）
 */
async function preloadHotFunds() {
  if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
    return
  }
  try {
    const res = await getSuggestions(8)
    hotFundsCache = (res || []).map(item => ({
      ...item,
      fundTypeName: getFundTypeName(item.fundType)
    }))
    hotFundsCacheTime = Date.now()
  } catch (e) {
    // 静默失败
  }
}

/**
 * 输入框获得焦点时：立即显示缓存的热门基金
 */
function onSearchFocus() {
  if (suggestions.value.length > 0) {
    showSuggestions.value = true
  } else if (!searchKeyword.value || searchKeyword.value.trim() === '') {
    // 立即显示搜索历史
    showSuggestions.value = searchHistory.value.length > 0
    // 立即显示缓存的热门基金
    if (hotFundsCache && hotFundsCache.length > 0) {
      suggestions.value = hotFundsCache
      showSuggestions.value = true
    }
    // 后台刷新热门基金（如果缓存过期）
    fetchPopularSuggestions()
  }
}

/**
 * 鼠标进入搜索区域
 */
function onSearchAreaEnter() {
  isMouseInSearchArea = true
  clearTimeout(blurTimer)
}

/**
 * 鼠标离开搜索区域
 */
function onSearchAreaLeave() {
  isMouseInSearchArea = false
  // 延迟隐藏，允许点击事件先触发
  blurTimer = setTimeout(() => {
    if (!isMouseInSearchArea) {
      showSuggestions.value = false
    }
  }, 150)
}

/**
 * 请求热门搜索建议（搜索框为空时展示）
 */
async function fetchPopularSuggestions() {
  // 如果缓存有效，直接使用缓存
  if (hotFundsCache && Date.now() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL) {
    suggestions.value = hotFundsCache
    showSuggestions.value = suggestions.value.length > 0
    return
  }
  try {
    const res = await getSuggestions(8)
    const data = (res || []).map(item => ({
      ...item,
      fundTypeName: getFundTypeName(item.fundType)
    }))
    // 更新缓存
    hotFundsCache = data
    hotFundsCacheTime = Date.now()
    suggestions.value = data
    showSuggestions.value = suggestions.value.length > 0
  } catch (e) {
    suggestions.value = []
  }
}

/**
 * 输入框失去焦点时，延迟隐藏（确保 mousedown 事件先触发）
 */
function onSearchBlur() {
  blurTimer = setTimeout(() => {
    if (!isMouseInSearchArea) {
      showSuggestions.value = false
    }
  }, 200)
}

/**
 * 输入时实时搜索建议
 */
function onSearchInput() {
  const keyword = searchKeyword.value.trim()
  if (!keyword || keyword.length < 1) {
    // 清空输入时显示搜索历史和热门基金
    suggestions.value = []
    showSuggestions.value = searchHistory.value.length > 0
    fetchPopularSuggestions()
    return
  }
  // 防抖：300ms后执行搜索
  clearTimeout(searchTimer)
  searchTimer = setTimeout(async () => {
    try {
      const res = await getFundList({ page: 1, size: 8, keyword })
      suggestions.value = (res.records || []).map(item => ({
        ...item,
        fundTypeName: getFundTypeName(item.fundType)
      }))
      showSuggestions.value = suggestions.value.length > 0
    } catch (e) {
      suggestions.value = []
      showSuggestions.value = false
    }
  }, 300)
}

/**
 * 选择建议项：跳转到基金详情
 */
function selectSuggestion(item) {
  clearTimeout(blurTimer)
  // 添加到搜索历史
  addToSearchHistory(item)
  showSuggestions.value = false
  searchKeyword.value = ''
  // 使用 router.push 进行 SPA 跳转
  router.push(`/funds/${item.fundCode}`)
}

/**
 * 搜索基金：跳转到基金列表页面并显示搜索结果
 */
function handleSearch() {
  const keyword = searchKeyword.value.trim()
  if (!keyword) {
    ElMessage.warning('请输入基金代码或名称')
    return
  }

  showSuggestions.value = false
  // 跳转到基金列表页面，并传递搜索关键词
  router.push({ path: '/funds', query: { keyword } })
}

/**
 * 清空搜索
 */
function clearSearch() {
  searchKeyword.value = ''
}

/**
 * 获取基金类型名称（自后端 /admin/categories 动态加载，代码不写死）
 */
function getFundTypeName(type) {
  return sharedGetFundTypeName(type) || '未知'
}

/**
 * 添加到自选
 */
async function handleAddToWatchlist(item) {
  try {
    await addToWatchlist(item.fundCode)
    ElMessage.success(`已添加 ${item.fundName} 到自选`)
    // 清空搜索并刷新列表
    clearSearch()
    fetchWatchlist()
  } catch {
    // 用户取消
  }
}

// 今天的日期，使用 computed 保证跨午夜自动更新
const today = computed(() => {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
})

// ========== 辅助函数 ==========
function getNav(code) {
  return estimates.value[code]?.currentNav || estimates.value[code]?.nav || '-'
}

function getEstimateReturn(code) {
  const val = estimates.value[code]?.dailyReturn
  if (val == null || val === '') return '-'
  return (Number(val) >= 0 ? '+' : '') + Number(val).toFixed(2) + '%'
}

function getEstimateClass(code) {
  const val = estimates.value[code]?.dailyReturn
  if (val == null || val === '') return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

function isEstimate(code) {
  return estimates.value[code]?.isEstimate === 'true'
}

function getDataDate(code) {
  return estimates.value[code]?.dataDate || ''
}

function formatDate(dateStr) {
  if (!dateStr) return ''
  const date = new Date(dateStr)
  const month = date.getMonth() + 1
  const day = date.getDate()
  return `${month}/${day}`
}

// 多周期涨幅
function getPeriodReturn(code, period) {
  const val = estimates.value[code]?.[period]
  if (!val && val !== 0) return '-'
  return (Number(val) >= 0 ? '+' : '') + Number(val).toFixed(2) + '%'
}

function getPeriodClass(code, period) {
  const val = estimates.value[code]?.[period]
  if (!val && val !== 0) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

// ========== 数据获取 ==========
async function fetchWatchlist() {
  loading.value = true
  watchlistPage.value = 1
  try {
    const res = await getWatchlist()
    watchlist.value = res || []
    // 并行获取估值数据，不等待
    refreshEstimates()
  } catch (e) {
    console.error(e)
    ElMessage.error('加载自选列表失败')
  }
  finally { loading.value = false }
}

async function refreshEstimates(forceRender = false) {
  refreshing.value = true
  try {
    const data = await getWatchlistEstimates()
    if (data) {
      estimates.value = data
    }
  } catch (e) {
    console.error('获取估值失败:', e)
  } finally {
    refreshing.value = false
    // 迷你走势图渲染由 watch(pagedWatchlist) 自动触发；手动刷新时强制重绘
    renderSparklines(forceRender)
  }
}

async function handleRemove(code) {
  try {
    await ElMessageBox.confirm('确定要从自选中移除该基金吗？', '确认', { type: 'warning' })
    await removeFromWatchlist(code)
    ElMessage.success('已移除')
    fetchWatchlist()
  } catch (e) { /* cancelled */ }
}

function handleMoreAction(command, row) {
  if (command === 'move') {
    openMoveDialog(row.fundCode)
  } else if (command === 'remove') {
    handleRemove(row.fundCode)
  }
}

async function handleExport() {
  try {
    const { exportWatchlist } = await import('@/utils/export')
    exportWatchlist(watchlist.value, estimates.value)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败')
  }
}

let unsubscribeFundList = null
let unsubscribeFundDetail = null

onMounted(() => {
  loadFundTypes()
  fetchWatchlist()
  fetchGroups()
  // 预加载热门基金，点击搜索框时立即显示
  preloadHotFunds()

  // 监听WebSocket基金列表更新（自选基金变化时刷新）
  let refreshDebounceTimer = null
  unsubscribeFundList = dataUpdateWs.on('fund_list', (data) => {
    console.log('[Watchlist] 收到基金列表更新通知', data)
    if (refreshDebounceTimer) clearTimeout(refreshDebounceTimer)
    refreshDebounceTimer = setTimeout(() => {
      refreshEstimates()
    }, 1000)
  })

  // 监听WebSocket基金详情更新（净值变化时刷新估值）
  unsubscribeFundDetail = dataUpdateWs.on('fund_detail', (data) => {
    console.log('[Watchlist] 收到基金详情更新通知', data)
    refreshEstimates()
  })
})

// 清理所有定时器和订阅，防止卸载后回调执行
onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
  if (searchTimer) clearTimeout(searchTimer)
  if (blurTimer) clearTimeout(blurTimer)
  // 取消WebSocket监听
  if (unsubscribeFundList) unsubscribeFundList()
  if (unsubscribeFundDetail) unsubscribeFundDetail()
  // 清理迷你走势图
  Object.values(sparklineCharts).forEach(chart => {
    if (chart) chart.dispose()
  })
})
</script>

<style scoped>
/* 东方财富/同花顺专业金融风格 */
.watchlist-page {
  --rise-color: var(--up-color, #f5484d);
  --fall-color: var(--down-color, #00c978);
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

/* 布局 */
.main-layout {
  width: 100%;
  max-width: 1400px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* ========== 搜索区域 ========== */
.search-card {
  padding: 14px 18px;
  position: relative;
  z-index: 100;
  overflow: visible !important;
}

.search-row {
  display: flex;
  gap: 10px;
  align-items: center;
}

.search-input-wrapper {
  flex: 1;
  position: relative;
}

.search-input {
  flex: 1;
}

.search-btn {
  min-width: 80px;
}

/* 搜索建议下拉框 */
.suggestions-dropdown {
  position: absolute;
  top: calc(100% + 4px);
  left: 0;
  right: 0;
  background: var(--card-bg, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a3a);
  border-radius: 10px;
  z-index: 9999;
  max-height: 400px;
  overflow-y: auto;
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.3);
}

.suggestion-item {
  display: flex;
  align-items: center;
  padding: 10px 16px;
  cursor: pointer;
  transition: background 0.15s;
  gap: 12px;
}

.suggestion-item:hover {
  background: rgba(79, 142, 255, 0.08);
}

.suggestion-item + .suggestion-item {
  border-top: 1px solid var(--border-color, rgba(255, 255, 255, 0.06));
}

.suggestion-main {
  display: flex;
  flex-direction: column;
  gap: 4px;
  flex: 1;
  min-width: 0;
}

.suggestion-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: 1;
  min-width: 0;
}

.suggestion-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.suggestion-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 2px 8px;
  border-radius: 4px;
  min-width: 60px;
  text-align: center;
}

.suggestion-right {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
}

.suggestion-type {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  padding: 3px 8px;
  border-radius: 4px;
  white-space: nowrap;
}

.suggestion-add {
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 4px 10px;
  border-radius: 6px;
  white-space: nowrap;
  font-weight: 500;
  transition: all 0.15s;
}

.suggestion-add:hover {
  background: rgba(79, 142, 255, 0.2);
}

/* ========== 搜索历史区域（胶囊标签样式） ========== */
.search-history-section {
  padding: 12px 16px;
  border-bottom: 1px solid var(--border-color, rgba(255, 255, 255, 0.06));
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.section-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-secondary, #8b8b9e);
  display: flex;
  align-items: center;
  gap: 6px;
}

.history-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.history-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  border: 1px solid var(--border-color, rgba(255, 255, 255, 0.08));
  border-radius: 20px;
  font-size: 12px;
  color: var(--text-primary, #e8e8f0);
  cursor: pointer;
  transition: all 0.15s;
}

.history-tag:hover {
  background: var(--tint-10, rgba(255, 255, 255, 0.1));
  border-color: var(--accent-blue, #4f8eff);
}

.tag-close {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  cursor: pointer;
}

.tag-close:hover {
  color: var(--text-primary, #e8e8f0);
}

/* ========== 热门基金区域 ========== */
.hot-funds-section {
  padding: 12px 16px;
}

.hot-fund-item {
  display: flex;
  align-items: center;
  padding: 10px 0;
  cursor: pointer;
  transition: background 0.15s;
  border-radius: 8px;
  padding-left: 8px;
  padding-right: 8px;
}

.hot-fund-item:hover {
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
}

.hot-fund-item + .hot-fund-item {
  border-top: 1px solid var(--border-color, rgba(255, 255, 255, 0.04));
}

.fund-rank {
  width: 24px;
  height: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  border-radius: 6px;
  margin-right: 12px;
  flex-shrink: 0;
}

.fund-rank.rank-top {
  background: linear-gradient(135deg, #4f8eff, #6366f1);
  color: #fff;
}

.fund-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.fund-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fund-code {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  font-family: 'SF Mono', monospace;
}

.fund-type {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  padding: 3px 8px;
  border-radius: 4px;
  margin-left: 12px;
  white-space: nowrap;
}

.fund-add {
  font-size: 12px;
  font-weight: 500;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 5px 12px;
  border-radius: 6px;
  margin-left: 12px;
  white-space: nowrap;
  transition: all 0.15s;
}

.fund-add:hover {
  background: rgba(79, 142, 255, 0.2);
}

.search-empty {
  text-align: center;
  padding: 16px;
  color: var(--text-secondary);
  font-size: 13px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--border-color, rgba(255,255,255,0.06));
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.header-left h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.count-text {
  font-size: 12px;
  color: var(--text-secondary);
  background: var(--tint-06, rgba(255,255,255,0.04));
  padding: 2px 10px;
  border-radius: 12px;
  font-weight: 500;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.refresh-btn {
  font-size: 12px;
}

/* Fund Table */
.watchlist-pagination {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}

.fund-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: var(--tint-03, rgba(255,255,255,0.02));
  --el-table-row-hover-bg-color: var(--tint-04, rgba(255,255,255,0.04));
  max-height: none !important;
  border-radius: 8px;
  overflow: hidden;
}

/* 表格容器 */
.watchlist-page .el-table {
  max-height: none !important;
}

.watchlist-page .el-table__body-wrapper {
  max-height: none !important;
}

/* 表格外层容器横向滚动（排除搜索卡片） */
.watchlist-page .card.dark-card:not(.search-card) {
  overflow-x: auto !important;
  overflow-y: visible !important;
}

.watchlist-page .card.dark-card:not(.search-card)::-webkit-scrollbar {
  height: 10px;
}

.watchlist-page .card.dark-card:not(.search-card)::-webkit-scrollbar-thumb {
  background: rgba(var(--ink-rgb), 0.25);
  border-radius: 5px;
  border: 2px solid transparent;
  background-clip: content-box;
}

.watchlist-page .card.dark-card:not(.search-card)::-webkit-scrollbar-thumb:hover {
  background: rgba(var(--ink-rgb), 0.4);
  background-clip: content-box;
}

.watchlist-page .card.dark-card:not(.search-card)::-webkit-scrollbar-track {
  background: rgba(var(--ink-rgb), 0.05);
  border-radius: 5px;
}

.fund-table :deep(.el-table__header th) {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-secondary, #8b8b9e);
  padding: 12px 8px;
  background: var(--tint-03, rgba(255,255,255,0.02));
  border-bottom: 1px solid var(--border-color, rgba(255,255,255,0.06));
}

.fund-table :deep(.el-table__body td) {
  font-size: 14px;
  padding: 14px 8px;
  border-bottom: 1px solid var(--tint-03, rgba(255,255,255,0.03));
}

.fund-table :deep(.el-table__row) {
  transition: background 0.15s ease;
}

.fund-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  color: var(--accent-blue, #4f8eff);
}

.fund-name-link {
  font-weight: 500;
  font-size: 14px;
  white-space: nowrap;
}

.auto-invest-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 4px;
  background: linear-gradient(135deg, #a855f7, #ec4899);
  color: #fff;
  font-size: 10px;
  font-weight: 700;
  flex-shrink: 0;
}

.fund-table :deep(.el-table__body td .cell) {
  overflow: visible;
}

.type-badge {
  display: inline-block;
  padding: 2px 6px;
  border-radius: 3px;
  font-size: 11px;
  font-weight: 500;
  background: rgba(255, 255, 255, 0.06);
  color: var(--text-secondary);
}

.type-1 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.type-3 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.type-4 { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }
.type-5 { background: rgba(168, 85, 247, 0.1); color: #a855f7; }
.type-6 { background: rgba(236, 72, 153, 0.1); color: #ec4899; }
.type-7 { background: rgba(20, 184, 166, 0.1); color: #14b8a6; }

.sector-tag {
  display: inline-block;
  padding: 1px 5px;
  border-radius: 2px;
  font-size: 11px;
  background: rgba(250, 173, 20, 0.1);
  color: #faad14;
  margin-right: 4px;
  margin-bottom: 2px;
}

.empty-value {
  color: var(--text-secondary);
  font-size: 12px;
}

.return-cell {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
}

.return-value {
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 14px;
}

.status-tag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 600;
  margin-left: 4px;
}

.status-tag.estimate {
  background: rgba(250, 173, 20, 0.15);
  color: #faad14;
}

.status-tag.updated {
  background: rgba(var(--down-rgb, 0,201,120), 0.15);
  color: var(--down-color, #00c978);
}

.status-tag.date {
  background: rgba(79, 142, 255, 0.15);
  color: #4f8eff;
  width: auto;
  padding: 0 4px;
  font-size: 9px;
}

.number-value {
  font-weight: 600;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 14px;
}

.col-header {
  font-size: 12px;
  color: var(--text-secondary);
}

/* 排序按钮容器（涨幅列头） */
.sort-header {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  cursor: pointer;
  user-select: none;
  transition: color 0.2s;
  font-size: 12px;
  color: var(--text-secondary);
  padding: 4px 0;
}

.sort-header:hover {
  color: #4f8eff;
}

/* 排序箭头图标（默认半透明） */
.sort-icon {
  font-size: 12px;
  opacity: 0.4;
  transition: opacity 0.2s, color 0.2s;
}

/* 排序箭头激活状态（高亮蓝色） */
.sort-icon.active {
  opacity: 1;
  color: #4f8eff;
}

.action-btns {
  display: flex;
  gap: 4px;
  justify-content: center;
}

.action-btns .el-button {
  font-size: 12px;
  padding: 2px 4px;
}

/* action-btn styles are now in main.scss */

.action-btn.danger {
  background: rgba(var(--up-rgb, 245,72,77), 0.15) !important;
  border: 1px solid rgba(var(--up-rgb, 245,72,77), 0.3) !important;
  color: var(--up-color, #f5484d) !important;
}

.action-btn.danger:hover {
  background: rgba(var(--up-rgb, 245,72,77), 0.25) !important;
  border-color: rgba(var(--up-rgb, 245,72,77), 0.5) !important;
}

/* 多周期涨幅 */
.period-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 14px;
  font-weight: 700;
}

/* 基金名称单元格 */
.fund-name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 4px;
}

.fund-name-link {
  white-space: nowrap;
  font-size: 13px;
}

/* 迷你走势图 */
.sparkline-container {
  width: 60px;
  height: 24px;
  flex-shrink: 0;
}

.text-rise {
  color: var(--up-color, #f5484d);
}

.text-fall {
  color: var(--down-color, #00c978);
}

/* 导出按钮 */
.export-btn {
  background: rgba(var(--down-rgb, 0,201,120), 0.15) !important;
  border: 1px solid rgba(var(--down-rgb, 0,201,120), 0.3) !important;
  color: var(--down-color, #00c978) !important;
}

.export-btn:hover {
  background: rgba(var(--down-rgb, 0,201,120), 0.25) !important;
}

/* 分组相关 */
.group-btn {
  background: rgba(168, 85, 247, 0.15) !important;
  border: 1px solid rgba(168, 85, 247, 0.3) !important;
  color: #a855f7 !important;
}

.group-btn:hover {
  background: rgba(168, 85, 247, 0.25) !important;
}

.group-tabs {
  padding: 0 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}

.group-tabs :deep(.el-tabs__header) {
  margin: 0;
}

.group-tabs :deep(.el-tabs__nav-wrap::after) {
  display: none;
}

.group-tabs :deep(.el-tabs__item) {
  font-size: 13px;
  height: 36px;
  line-height: 36px;
}

.group-dialog-content {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.group-create {
  display: flex;
  gap: 8px;
}

.group-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 300px;
  overflow-y: auto;
}

.group-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 6px;
}

.group-name {
  font-size: 14px;
  color: var(--text-primary);
}

.move-dialog-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.move-hint {
  font-size: 14px;
  color: var(--text-secondary);
  margin: 0;
}

.move-options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

/* 截图导入按钮 */
.screenshot-btn {
  background: rgba(168, 85, 247, 0.15) !important;
  border: 1px solid rgba(168, 85, 247, 0.3) !important;
  color: #a855f7 !important;
}

.screenshot-btn:hover {
  background: rgba(168, 85, 247, 0.25) !important;
}

/* 截图导入对话框 */
.screenshot-dialog {
  min-height: 200px;
}

.upload-area {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.upload-dropzone {
  border: 2px dashed var(--border-color);
  border-radius: 12px;
  padding: 40px 20px;
  text-align: center;
  cursor: pointer;
  transition: all 0.2s ease;
}

.upload-dropzone:hover,
.upload-dropzone.is-dragover {
  border-color: #a855f7;
  background: rgba(168, 85, 247, 0.05);
}

.upload-icon {
  font-size: 48px;
  color: var(--text-secondary);
  margin-bottom: 12px;
}

.upload-text {
  font-size: 16px;
  color: var(--text-primary);
  margin: 0 0 8px 0;
}

.upload-hint {
  font-size: 13px;
  color: var(--text-secondary);
  margin: 0;
}

.preview-area {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
}

.preview-image {
  max-width: 100%;
  max-height: 300px;
  border-radius: 8px;
  object-fit: contain;
}

.recognize-btn {
  width: 200px;
}

/* 识别结果 */
.result-area {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.result-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.result-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}

.empty-result {
  text-align: center;
  padding: 40px 20px;
}

.empty-result p {
  color: var(--text-primary);
  margin: 0 0 8px 0;
}

.empty-hint {
  font-size: 13px;
  color: var(--text-secondary);
}

.fund-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 300px;
  overflow-y: auto;
}

.fund-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px;
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid var(--border-color);
}

.fund-item.is-invalid {
  opacity: 0.6;
}

.fund-info {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.fund-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  color: var(--text-secondary);
}

.fund-name {
  font-size: 14px;
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fund-type {
  font-size: 11px;
  color: var(--text-secondary);
  background: var(--tint-04);
  padding: 2px 6px;
  border-radius: 4px;
}

.fund-amount {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.fund-invalid {
  font-size: 12px;
  color: var(--danger-color);
}

.result-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 12px;
  border-top: 1px solid var(--border-color);
}

.selected-count {
  font-size: 14px;
  color: var(--text-secondary);
}

</style>