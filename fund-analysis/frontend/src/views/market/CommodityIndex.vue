<!--
  CommodityIndex - 大宗商品价格指数页面

  主要功能：
  - 主要大宗商品价格展示（黄金、原油、白银、铜等）
  - 实时/最新价格及涨跌幅
  - 商品价格走势图（支持不同时间周期切换）
  - 商品分类筛选（贵金属、能源、农产品等）
  - 关联基金推荐（投资相关商品的基金）

  路由：/commodities
-->
<template>
  <div class="page-container">
    <!-- Commodity Cards -->
    <div class="card dark-card commodity-card">
      <div class="card-header">
        <div class="header-left">
          <span class="page-title">大宗行情</span>
          <span class="live-dot"></span>
          <span class="live-text">实时行情</span>
        </div>
        <el-button :icon="Refresh" size="small" circle @click="fetchCommodities" :loading="refreshing" class="refresh-btn" />
      </div>

      <!-- 分类标签 -->
      <div class="category-tabs">
        <span
          v-for="cat in categories"
          :key="cat.key"
          class="cat-tab"
          :class="{ active: activeCategory === cat.key }"
          @click="activeCategory = cat.key"
        >{{ cat.name }}</span>
      </div>

      <div class="commodity-grid">
        <div
          v-for="item in filteredCommodities"
          :key="item.secid"
          class="commodity-item"
          :class="Number(item.changePct) >= 0 ? 'rise' : 'fall'"
        >
          <div class="item-top">
            <span class="item-name">{{ item.name }}</span>
            <span class="item-badge" :class="Number(item.changePct) >= 0 ? 'badge-rise' : 'badge-fall'">
              {{ formatChange(item.changePct) }}
            </span>
          </div>
          <div class="item-price" :class="Number(item.changePct) >= 0 ? 'text-rise' : 'text-fall'">
            {{ Number(item.price).toFixed(2) }}
            <span v-if="item.unit" class="item-unit">{{ item.unit }}</span>
          </div>
          <div class="item-bottom">
            <span class="item-label">涨跌额</span>
            <span class="item-amt" :class="Number(item.changeAmt) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatAmt(item.changeAmt) }}
            </span>
          </div>
          <div class="item-bar" :class="Number(item.changePct) >= 0 ? 'bar-rise' : 'bar-fall'"></div>
        </div>
      </div>

      <div v-if="filteredCommodities.length === 0 && !refreshing" class="empty-state">
        <span>暂无数据</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getCommodities } from '@/api/fund'

const commodities = ref([])
const refreshing = ref(false)
const activeCategory = ref('all')
let refreshTimer = null

const categories = [
  { key: 'all', name: '全部' },
  { key: 'precious', name: '贵金属' },
  { key: 'energy', name: '能源' },
  { key: 'metal', name: '有色金属' },
  { key: 'agriculture', name: '农产品' },
  { key: 'other', name: '其他' }
]

const filteredCommodities = computed(() => {
  if (activeCategory.value === 'all') return commodities.value
  return commodities.value.filter(item => item.category === activeCategory.value)
})

function formatChange(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatAmt(val) {
  const num = Number(val)
  if (isNaN(num)) return '-'
  return (num >= 0 ? '+' : '') + num.toFixed(2)
}

async function fetchCommodities() {
  refreshing.value = true
  try {
    const data = await getCommodities()
    commodities.value = data || []
  } catch (e) {
    console.error('Failed to fetch commodities:', e)
  } finally {
    refreshing.value = false
  }
}

onMounted(() => {
  fetchCommodities()
  refreshTimer = setInterval(fetchCommodities, 10000)
})

onUnmounted(() => {
  if (refreshTimer) clearInterval(refreshTimer)
})
</script>

<style scoped lang="scss">
.page-container {
  max-width: 1400px;
  margin: 0 auto;
  padding: 20px 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.card {
  background: var(--bg-card, rgba(16, 16, 24, 0.8));
  border: 1px solid var(--border-primary, rgba(255,255,255,0.06));
  border-radius: 12px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px 20px;
  border-bottom: 1px solid var(--border-primary, rgba(255,255,255,0.06));
}

.header-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.page-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #faad14;
  animation: pulse 2s ease-in-out infinite;
}

@keyframes pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.3; }
}

.live-text {
  font-size: 12px;
  color: #faad14;
  font-weight: 600;
}

.refresh-btn {
  background: rgba(255,255,255,0.04) !important;
  border: 1px solid rgba(255,255,255,0.08) !important;
  color: var(--text-secondary, #8b8b9e) !important;

  &:hover {
    color: #faad14 !important;
    border-color: rgba(250,173,20,0.3) !important;
  }
}

/* Category Tabs */
.category-tabs {
  display: flex;
  gap: 4px;
  padding: 12px 20px;
  border-bottom: 1px solid rgba(255,255,255,0.04);
}

.cat-tab {
  padding: 6px 14px;
  border-radius: 6px;
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
  cursor: pointer;
  transition: all 0.2s ease;

  &:hover {
    background: rgba(255,255,255,0.04);
    color: var(--text-primary, #e8e8f0);
  }

  &.active {
    background: rgba(250,173,20,0.12);
    color: #faad14;
    font-weight: 600;
  }
}

/* Commodity Grid */
.commodity-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
  padding: 16px 20px;
}

.commodity-item {
  background: rgba(255,255,255,0.02);
  border: 1px solid rgba(255,255,255,0.06);
  border-radius: 10px;
  padding: 16px;
  transition: all 0.2s ease;
  position: relative;
  overflow: hidden;

  &:hover {
    background: rgba(255,255,255,0.04);
    border-color: rgba(255,255,255,0.1);
    transform: translateY(-2px);
  }

  .item-bar {
    position: absolute;
    bottom: 0;
    left: 0;
    right: 0;
    height: 3px;

    &.bar-rise { background: linear-gradient(90deg, transparent, #faad14); }
    &.bar-fall { background: linear-gradient(90deg, transparent, #52c41a); }
  }
}

.item-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.item-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
}

.item-badge {
  font-size: 11px;
  font-weight: 600;
  padding: 2px 6px;
  border-radius: 3px;
  font-family: 'SF Mono', 'Fira Code', monospace;

  &.badge-rise {
    background: rgba(250,173,20,0.12);
    color: #faad14;
  }
  &.badge-fall {
    background: rgba(82,196,26,0.12);
    color: #52c41a;
  }
}

.item-price {
  font-size: 22px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  margin-bottom: 10px;
  letter-spacing: -0.02em;
}

.item-unit {
  font-size: 12px;
  font-weight: 400;
  color: var(--text-secondary, #8b8b9e);
  margin-left: 4px;
}

.item-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.item-label {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
}

.item-amt {
  font-size: 12px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.text-rise { color: #f5222d; }
.text-fall { color: #52c41a; }

.empty-state {
  padding: 40px;
  text-align: center;
  color: var(--text-secondary, #8b8b9e);
  font-size: 14px;
}

/* Responsive */
@media (max-width: 1200px) {
  .commodity-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 768px) {
  .commodity-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
