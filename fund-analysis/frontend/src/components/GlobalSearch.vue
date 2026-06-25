<!--
  全局搜索组件 (Cmd+K / Ctrl+K)

  功能：
  - 全局快捷键打开（Cmd+K / Ctrl+K）
  - 热门基金推荐（无输入时显示）
  - 搜索历史记录（最多10条，localStorage持久化）
  - 实时搜索建议（300ms防抖）
  - 键盘导航（↑↓选择，Enter跳转，ESC关闭）
  - 匹配文字高亮
  - 移动端全屏适配

  使用方式：
  <GlobalSearch ref="globalSearchRef" />
  globalSearchRef.value.open()  // 手动打开
-->
<template>
  <teleport to="body">
    <transition name="fade">
      <div v-if="visible" class="search-overlay" @click.self="close">
        <div class="search-dialog" @click.stop>
          <!-- 搜索输入框 -->
          <div class="search-input-wrapper">
            <el-icon class="search-icon"><Search /></el-icon>
            <input
              ref="inputRef"
              v-model="keyword"
              class="search-input"
              placeholder="搜索基金名称或代码..."
              @input="onInput"
              @keydown.esc="close"
              @keydown.down.prevent="moveDown"
              @keydown.up.prevent="moveUp"
              @keydown.enter.prevent="selectCurrent"
            />
            <div class="search-shortcut">
              <kbd>ESC</kbd>
            </div>
          </div>

          <!-- 搜索结果 -->
          <div class="search-body">
            <!-- 热门搜索（无输入时） -->
            <div v-if="!keyword && hotFunds.length > 0" class="search-section">
              <div class="section-title">热门基金</div>
              <div
                v-for="(item, index) in hotFunds"
                :key="item.fundCode"
                class="search-item"
                :class="{ active: selectedIndex === index }"
                @click="goToFund(item)"
                @mouseenter="selectedIndex = index"
              >
                <div class="item-info">
                  <span class="item-name">{{ item.fundName }}</span>
                  <span class="item-code">{{ item.fundCode }}</span>
                </div>
                <span class="item-type">{{ item.fundTypeName }}</span>
              </div>
            </div>

            <!-- 搜索历史（无输入时） -->
            <div v-if="!keyword && searchHistory.length > 0" class="search-section">
              <div class="section-title">
                搜索历史
                <span class="clear-history" @click="clearHistory">清空</span>
              </div>
              <div
                v-for="(item, index) in searchHistory"
                :key="item.fundCode"
                class="search-item"
                :class="{ active: selectedIndex === hotFunds.length + index }"
                @click="goToFund(item)"
                @mouseenter="selectedIndex = hotFunds.length + index"
              >
                <div class="item-info">
                  <span class="item-name">{{ item.fundName }}</span>
                  <span class="item-code">{{ item.fundCode }}</span>
                </div>
                <el-icon class="item-delete" @click.stop="removeHistory(index)"><Close /></el-icon>
              </div>
            </div>

            <!-- 搜索结果（有输入时） -->
            <div v-if="keyword && suggestions.length > 0" class="search-section">
              <div class="section-title">搜索结果</div>
              <div
                v-for="(item, index) in suggestions"
                :key="item.fundCode"
                class="search-item"
                :class="{ active: selectedIndex === index }"
                @click="goToFund(item)"
                @mouseenter="selectedIndex = index"
              >
                <div class="item-info">
                  <span class="item-name" v-html="highlightMatch(item.fundName, keyword)"></span>
                  <span class="item-code">{{ item.fundCode }}</span>
                </div>
                <span class="item-type">{{ item.fundTypeName }}</span>
              </div>
            </div>

            <!-- 无结果 -->
            <div v-if="keyword && !loading && suggestions.length === 0" class="search-empty">
              <el-icon><Search /></el-icon>
              <span>未找到匹配的基金</span>
            </div>

            <!-- 加载中 -->
            <div v-if="loading" class="search-loading">
              <el-icon class="loading-icon"><Loading /></el-icon>
              <span>搜索中...</span>
            </div>
          </div>

          <!-- 底部提示 -->
          <div class="search-footer">
            <span><kbd>↑</kbd> <kbd>↓</kbd> 导航</span>
            <span><kbd>Enter</kbd> 选择</span>
            <span><kbd>ESC</kbd> 关闭</span>
          </div>
        </div>
      </div>
    </transition>
  </teleport>
</template>

<script setup>
import { ref, watch, nextTick, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search, Close, Loading } from '@element-plus/icons-vue'
import { quickSearch, getSuggestions } from '@/api/fund'

const router = useRouter()
const visible = ref(false)
const keyword = ref('')
const suggestions = ref([])
const hotFunds = ref([])
const searchHistory = ref([])
const loading = ref(false)
const selectedIndex = ref(-1)
const inputRef = ref(null)

let debounceTimer = null

// 打开搜索
function open() {
  visible.value = true
  keyword.value = ''
  suggestions.value = []
  selectedIndex.value = -1
  loadHistory()
  loadHotFunds()
  nextTick(() => {
    inputRef.value?.focus()
  })
}

// 关闭搜索
function close() {
  visible.value = false
  keyword.value = ''
  suggestions.value = []
  selectedIndex.value = -1
}

// 加载热门基金
async function loadHotFunds() {
  try {
    const data = await getSuggestions(8)
    hotFunds.value = data || []
  } catch (e) {
    hotFunds.value = []
  }
}

// 加载搜索历史
function loadHistory() {
  try {
    const history = localStorage.getItem('fund_search_history')
    searchHistory.value = history ? JSON.parse(history) : []
  } catch (e) {
    searchHistory.value = []
  }
}

// 保存搜索历史
function saveHistory(item) {
  let history = [...searchHistory.value]
  // 去重
  history = history.filter(h => h.fundCode !== item.fundCode)
  // 添加到开头
  history.unshift({ fundCode: item.fundCode, fundName: item.fundName })
  // 最多保留10条
  if (history.length > 10) {
    history = history.slice(0, 10)
  }
  searchHistory.value = history
  localStorage.setItem('fund_search_history', JSON.stringify(history))
}

// 清空历史
function clearHistory() {
  searchHistory.value = []
  localStorage.removeItem('fund_search_history')
}

// 删除单条历史
function removeHistory(index) {
  searchHistory.value.splice(index, 1)
  localStorage.setItem('fund_search_history', JSON.stringify(searchHistory.value))
}

// 输入变化
function onInput() {
  clearTimeout(debounceTimer)
  selectedIndex.value = -1

  if (!keyword.value.trim()) {
    suggestions.value = []
    return
  }

  debounceTimer = setTimeout(async () => {
    loading.value = true
    try {
      const data = await quickSearch(keyword.value.trim(), 10)
      suggestions.value = data || []
    } catch (e) {
      suggestions.value = []
    } finally {
      loading.value = false
    }
  }, 300)
}

// 高亮匹配文字
function highlightMatch(text, keyword) {
  if (!keyword || !text) return text
  const regex = new RegExp(`(${keyword.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')})`, 'gi')
  return text.replace(regex, '<span class="highlight">$1</span>')
}

// 跳转到基金详情
function goToFund(item) {
  saveHistory(item)
  close()
  router.push(`/funds/${item.fundCode}`)
}

// 键盘导航
function moveDown() {
  const list = keyword.value ? suggestions.value : [...hotFunds.value, ...searchHistory.value]
  if (list.length === 0) return
  selectedIndex.value = (selectedIndex.value + 1) % list.length
}

function moveUp() {
  const list = keyword.value ? suggestions.value : [...hotFunds.value, ...searchHistory.value]
  if (list.length === 0) return
  selectedIndex.value = selectedIndex.value <= 0 ? list.length - 1 : selectedIndex.value - 1
}

function selectCurrent() {
  const list = keyword.value ? suggestions.value : [...hotFunds.value, ...searchHistory.value]
  if (selectedIndex.value >= 0 && selectedIndex.value < list.length) {
    goToFund(list[selectedIndex.value])
  }
}

// 全局快捷键监听
function handleKeydown(e) {
  // Cmd+K 或 Ctrl+K 打开搜索
  if ((e.metaKey || e.ctrlKey) && e.key === 'k') {
    e.preventDefault()
    if (visible.value) {
      close()
    } else {
      open()
    }
  }
}

onMounted(() => {
  document.addEventListener('keydown', handleKeydown)
})

onUnmounted(() => {
  document.removeEventListener('keydown', handleKeydown)
  clearTimeout(debounceTimer)
})

// 暴露给父组件
defineExpose({ open, close })
</script>

<style scoped>
.search-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.6);
  backdrop-filter: blur(4px);
  z-index: 9999;
  display: flex;
  justify-content: center;
  padding-top: 15vh;
}

.search-dialog {
  width: 100%;
  max-width: 640px;
  background: var(--card-bg, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a4a);
  border-radius: 16px;
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.5);
  display: flex;
  flex-direction: column;
  max-height: 70vh;
  overflow: hidden;
}

.search-input-wrapper {
  display: flex;
  align-items: center;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-color, #2a2a4a);
}

.search-icon {
  font-size: 20px;
  color: var(--text-secondary, #999);
  margin-right: 12px;
}

.search-input {
  flex: 1;
  background: none;
  border: none;
  outline: none;
  font-size: 16px;
  color: var(--text-primary, #fff);
}

.search-input::placeholder {
  color: var(--text-tertiary, #666);
}

.search-shortcut kbd {
  background: var(--border-color, #2a2a4a);
  border: 1px solid var(--border-color, #2a2a4a);
  border-radius: 4px;
  padding: 2px 6px;
  font-size: 11px;
  color: var(--text-secondary, #999);
  font-family: monospace;
}

.search-body {
  flex: 1;
  overflow-y: auto;
  padding: 8px 0;
}

.search-section {
  padding: 4px 0;
}

.section-title {
  padding: 8px 20px 4px;
  font-size: 12px;
  color: var(--text-secondary, #999);
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.clear-history {
  cursor: pointer;
  color: var(--text-tertiary, #666);
  font-size: 12px;
}

.clear-history:hover {
  color: var(--primary-color, #4f8eff);
}

.search-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 20px;
  cursor: pointer;
  transition: background 0.15s;
}

.search-item:hover,
.search-item.active {
  background: var(--border-color, #2a2a4a);
}

.item-info {
  display: flex;
  align-items: center;
  gap: 12px;
  flex: 1;
  min-width: 0;
}

.item-name {
  font-size: 14px;
  color: var(--text-primary, #fff);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.item-name :deep(.highlight) {
  color: var(--primary-color, #4f8eff);
  font-weight: 600;
}

.item-code {
  font-size: 12px;
  color: var(--text-secondary, #999);
  font-family: 'SF Mono', monospace;
}

.item-type {
  font-size: 12px;
  color: var(--text-tertiary, #666);
  background: var(--border-color, #2a2a4a);
  padding: 2px 8px;
  border-radius: 4px;
}

.item-delete {
  color: var(--text-tertiary, #666);
  cursor: pointer;
  padding: 4px;
}

.item-delete:hover {
  color: var(--text-primary, #fff);
}

.search-empty,
.search-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  padding: 40px 20px;
  color: var(--text-secondary, #999);
  font-size: 14px;
}

.loading-icon {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  from { transform: rotate(0deg); }
  to { transform: rotate(360deg); }
}

.search-footer {
  display: flex;
  justify-content: center;
  gap: 20px;
  padding: 10px 20px;
  border-top: 1px solid var(--border-color, #2a2a4a);
  font-size: 12px;
  color: var(--text-tertiary, #666);
}

.search-footer kbd {
  background: var(--border-color, #2a2a4a);
  border: 1px solid var(--border-color, #2a2a4a);
  border-radius: 3px;
  padding: 1px 4px;
  font-size: 11px;
  font-family: monospace;
}

/* 动画 */
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

/* 移动端适配 */
@media (max-width: 768px) {
  .search-overlay {
    padding-top: 0;
    align-items: flex-start;
  }

  .search-dialog {
    max-width: 100%;
    max-height: 100vh;
    border-radius: 0;
    margin-top: 0;
  }
}
</style>
