<!--
  MarketHub - 行情聚合页面（移动端入口）

  主要功能：
  - 聚合所有行情相关功能入口
  - 基金列表、排行、涨幅榜、板块、筛选、温度计、大宗、轮动
  - 市场指数实时概览
-->
<template>
  <div class="page-container market-hub-page">
    <!-- 市场指数概览 -->
    <div class="indices-section dark-card">
      <div class="section-header">
        <h3>市场指数</h3>
        <span class="refresh-time" v-if="indices.length > 0">实时</span>
      </div>
      <div class="indices-grid" v-if="indices.length > 0">
        <div v-for="idx in indices" :key="idx.code" class="index-item">
          <span class="index-name">{{ idx.name }}</span>
          <span class="index-price" :class="idx.changePct >= 0 ? 'text-rise' : 'text-fall'">
            {{ Number(idx.price || idx.currentPrice || 0).toFixed(2) }}
          </span>
          <span class="index-change" :class="idx.changePct >= 0 ? 'text-rise' : 'text-fall'">
            {{ idx.changePct >= 0 ? '+' : '' }}{{ Number(idx.changePct || 0).toFixed(2) }}%
          </span>
        </div>
      </div>
      <div v-else class="indices-loading">加载中...</div>
    </div>

    <!-- 今日涨幅榜预览 -->
    <div class="top-movers dark-card" v-if="topMovers.length > 0">
      <div class="section-header">
        <h3>今日涨幅榜</h3>
        <el-button :link="true" type="primary" size="small" @click="router.push('/daily-leaderboard')">查看更多 ›</el-button>
      </div>
      <div class="mover-list">
        <div v-for="(fund, idx) in topMovers" :key="fund.fundCode" class="mover-item" @click="router.push(`/funds/${fund.fundCode}`)">
          <span class="mover-rank" :class="idx < 3 ? 'rank-top' : ''">{{ idx + 1 }}</span>
          <div class="mover-info">
            <span class="mover-name">{{ fund.fundName }}</span>
            <span class="mover-code">{{ fund.fundCode }}</span>
          </div>
          <span class="mover-return text-rise">+{{ Number(fund.metricValue || fund.dailyReturn || 0).toFixed(2) }}%</span>
        </div>
      </div>
    </div>

    <!-- 功能入口网格 -->
    <div class="features-grid">
      <div class="feature-card dark-card" @click="router.push('/funds')">
        <div class="feature-icon">📊</div>
        <div class="feature-info">
          <div class="feature-name">基金列表</div>
          <div class="feature-desc">全部基金、分类浏览</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/rankings/hot')">
        <div class="feature-icon">🔥</div>
        <div class="feature-info">
          <div class="feature-name">热门排行</div>
          <div class="feature-desc">日涨幅、多周期排行</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/daily-leaderboard')">
        <div class="feature-icon">📈</div>
        <div class="feature-info">
          <div class="feature-name">涨幅榜</div>
          <div class="feature-desc">今日涨跌幅排名</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/sector-rankings')">
        <div class="feature-icon">🏢</div>
        <div class="feature-info">
          <div class="feature-name">板块排名</div>
          <div class="feature-desc">行业板块涨跌</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/screener')">
        <div class="feature-icon">🔍</div>
        <div class="feature-info">
          <div class="feature-name">基金筛选</div>
          <div class="feature-desc">多条件智能筛选</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/thermometer')">
        <div class="feature-icon">🌡️</div>
        <div class="feature-info">
          <div class="feature-name">市场温度</div>
          <div class="feature-desc">估值百分位、情绪</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/commodities')">
        <div class="feature-icon">🛢️</div>
        <div class="feature-info">
          <div class="feature-name">大宗行情</div>
          <div class="feature-desc">黄金、原油等商品</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/sector-rotation')">
        <div class="feature-icon">🔄</div>
        <div class="feature-info">
          <div class="feature-name">行业轮动</div>
          <div class="feature-desc">四象限信号、动量</div>
        </div>
      </div>
      <div class="feature-card dark-card" @click="router.push('/us-market')">
        <div class="feature-icon">🇺🇸</div>
        <div class="feature-info">
          <div class="feature-name">美股行情</div>
          <div class="feature-desc">盘前、盘中、盘后</div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getMarketIndices, getRankings } from '@/api/fund'

const router = useRouter()
/** 市场指数数据（最多6个） */
const indices = ref([])
/** 今日涨幅榜前5名 */
const topMovers = ref([])

/**
 * 获取主要市场指数实时数据
 * 截取前6个指数展示
 */
const fetchIndices = async () => {
  try {
    const data = await getMarketIndices()
    indices.value = (data || []).slice(0, 6)
  } catch (e) {
    console.error('获取指数失败', e)
  }
}

/**
 * 获取今日热门涨幅榜前5名基金
 * 数据来源：热门排行接口（按降序取前5条）
 */
const fetchTopMovers = async () => {
  try {
    const data = await getRankings('hot', { page: 1, size: 5, sortOrder: 'desc' })
    topMovers.value = data?.records || []
  } catch (e) {
    console.error('获取涨幅榜失败', e)
  }
}

onMounted(() => {
  fetchIndices()
  fetchTopMovers()
})
</script>

<style scoped>
.market-hub-page {
  max-width: 600px;
  margin: 0 auto;
}

.indices-section {
  padding: 16px;
  margin-bottom: 16px;
}

.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.section-header h3 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  margin: 0;
}

.refresh-time {
  font-size: 11px;
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
  padding: 2px 8px;
  border-radius: 10px;
}

.indices-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}

.index-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 8px;
  border-radius: 8px;
  background: var(--tint-03, rgba(255,255,255,0.02));
}

.index-name {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
}

.index-price {
  font-size: 14px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.index-change {
  font-size: 12px;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.indices-loading {
  text-align: center;
  color: var(--text-secondary, #8b8b9e);
  padding: 20px;
  font-size: 13px;
}

.features-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.feature-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px;
  cursor: pointer;
  transition: all 0.2s ease;
  border: 1px solid transparent;
}

.feature-card:hover {
  border-color: var(--border-secondary, var(--tint-08));
  transform: translateY(-1px);
}

.feature-card:active {
  transform: translateY(0);
}

.feature-icon {
  font-size: 28px;
  flex-shrink: 0;
}

.feature-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.feature-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.feature-desc {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 涨幅榜预览 */
.top-movers {
  padding: 16px;
  margin-bottom: 16px;
}

.mover-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.mover-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s;
}

.mover-item:hover {
  background: var(--tint-04, rgba(255,255,255,0.03));
}

.mover-rank {
  width: 24px;
  height: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-04, rgba(255,255,255,0.03));
  flex-shrink: 0;
}

.mover-rank.rank-top {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff, #a855f7));
  color: #fff;
}

.mover-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.mover-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-primary, #e8e8f0);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mover-code {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
}

.mover-return {
  font-size: 14px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
  flex-shrink: 0;
}

@media (max-width: 360px) {
  .indices-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
