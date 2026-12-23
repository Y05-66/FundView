<!--
  AiFundPicks - AI 智能选基

  主要功能：
  - 量化初筛（收益动量、均线趋势、板块热点）+ 大模型结合当前大盘行情与热点板块二次分析
  - 挖掘未来上涨潜力大的基金，而非仅看基金是否处于低位
  - 展示每只基金的量化潜力分、所属热点板块、区间收益及 AI 上涨潜力研判与理由
  - 支持手动刷新（跳过缓存重新调用 AI）
  - 点击卡片跳转基金详情

  路由：/ai-fund-picks
-->
<template>
  <div class="ai-picks-page">
    <!-- 页头 -->
    <div class="page-header">
      <div class="header-left">
        <h1 class="page-title">🤖 AI 智能选基</h1>
        <p class="page-subtitle">AI 结合当前大盘行情、热点板块与趋势动量，挖掘未来上涨潜力大的基金，仅供参考，不构成投资建议</p>
      </div>
      <div class="header-actions">
        <span v-if="updatedAt" class="update-time">分析时间：{{ updatedAt }}</span>
        <el-button
          type="primary"
          :icon="Refresh"
          :loading="loading"
          circle
          class="refresh-btn"
          aria-label="刷新分析"
          @click="handleRefresh"
        />
      </div>
    </div>

    <!-- AI 总结 -->
    <div v-if="summary" class="summary-card">
      <span class="summary-label">AI 分析结论</span>
      <span class="summary-text">{{ summary }}</span>
    </div>

    <!-- 加载中 -->
    <div v-if="loading && picks.length === 0" class="loading-wrap" v-loading="true"></div>

    <!-- 空状态 -->
    <el-empty
      v-else-if="!loading && picks.length === 0"
      description="暂无符合条件的上涨潜力候选基金，请稍后重试或点击右上角刷新"
    />

    <!-- 结果列表 -->
    <div v-else class="picks-list">
      <div
        v-for="(pick, index) in picks"
        :key="pick.fundCode"
        class="pick-card"
        @click="goDetail(pick.fundCode)"
      >
        <!-- 排名 -->
        <div class="rank-col">
          <span class="rank-num" :class="{ top: index < 3 }">{{ index + 1 }}</span>
        </div>

        <!-- 潜力指标 -->
        <div class="metric-col">
          <div class="metric-title">量化潜力分</div>
          <div class="position-bar-wrap">
            <div class="position-bar">
              <div
                class="position-fill"
                :class="{ strong: pick.quantScore >= 70, mid: pick.quantScore >= 40 && pick.quantScore < 70 }"
                :style="{ width: Math.min(100, pick.quantScore || 0) + '%' }"
              ></div>
            </div>
            <span class="position-value" :class="{ strong: pick.quantScore >= 70 }">
              {{ pick.quantScore != null ? pick.quantScore : '--' }}
            </span>
          </div>
          <div v-if="pick.sectors && pick.sectors.length" class="metric-note sectors-row">
            <el-tag
              v-for="s in pick.sectors.slice(0, 2)"
              :key="s"
              size="small"
              type="success"
              class="sector-tag"
            >{{ s }}</el-tag>
            <span v-if="pick.sectors.length > 2" class="sector-more">+{{ pick.sectors.length - 2 }}</span>
          </div>
          <div v-else class="metric-note">无明显板块归属</div>
        </div>

        <!-- 基金信息 + AI 理由 -->
        <div class="info-col">
          <div class="fund-header">
            <span class="fund-name" :title="pick.fundName">{{ pick.fundName }}</span>
            <el-tag v-if="pick.fundTypeName" size="small" class="type-tag">{{ pick.fundTypeName }}</el-tag>
            <span class="fund-code">{{ pick.fundCode }}</span>
          </div>
          <div class="nav-info">
            最新净值 <span class="nav-value">{{ pick.latestNav }}</span>
            <span v-if="pick.navDate" class="nav-date">({{ pick.navDate }})</span>
          </div>
          <div v-if="pick.reason" class="ai-reason">💡 {{ pick.reason }}</div>
          <div v-if="pick.riskTip" class="ai-risk">⚠️ {{ pick.riskTip }}</div>
          <div class="return-row">
            <span class="return-item">近1月 <span :class="returnClass(pick.return1m)">{{ formatNum(pick.return1m) }}%</span></span>
            <span class="return-item">近3月 <span :class="returnClass(pick.return3m)">{{ formatNum(pick.return3m) }}%</span></span>
            <span class="return-item">近6月 <span :class="returnClass(pick.return6m)">{{ formatNum(pick.return6m) }}%</span></span>
          </div>
        </div>

        <!-- AI 评分 -->
        <div class="score-col" v-if="pick.buyScore != null">
          <el-progress
            type="dashboard"
            :percentage="pick.buyScore"
            :width="72"
            :stroke-width="8"
            :color="scoreColor(pick.buyScore)"
          >
            <template #default>
              <span class="score-value">{{ pick.buyScore }}</span>
            </template>
          </el-progress>
          <el-tag
            size="small"
            effect="dark"
            class="level-tag"
            :type="levelTagType(pick.level)"
          >
            {{ pick.level || '谨慎关注' }}
          </el-tag>
        </div>
        <div v-else class="score-col no-score">暂无评分</div>
      </div>

      <div class="disclaimer">⚠️ 本页面分析仅供学习参考，不构成任何投资建议。基金有风险，投资需谨慎。</div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getAiFundPicks } from '@/api/ai'
import { Refresh } from '@element-plus/icons-vue'

const router = useRouter()

const loading = ref(false)
const summary = ref('')
const updatedAt = ref('')
const picks = ref([])

/** 加载数据 */
async function loadData(refresh = false) {
  loading.value = true
  try {
    const res = await getAiFundPicks(refresh)
    summary.value = res?.summary || ''
    updatedAt.value = formatTime(res?.updatedAt)
    picks.value = res?.picks || []
  } catch (e) {
    picks.value = []
    summary.value = 'AI 服务暂时不可用，加载失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

/** 强制刷新（重新调用 AI） */
function handleRefresh() {
  loadData(true)
}

/** 跳转基金详情 */
function goDetail(code) {
  router.push({ path: '/funds/' + code })
}

/** 数字格式化 */
function formatNum(v) {
  if (v == null || isNaN(Number(v))) return '--'
  return Number(v).toFixed(2)
}

/** 时间格式化 */
function formatTime(v) {
  if (!v) return ''
  return String(v).replace('T', ' ').slice(0, 16)
}

/** 收益样式 */
function returnClass(v) {
  if (v == null || isNaN(Number(v))) return ''
  return Number(v) >= 0 ? 'return-text up' : 'return-text down'
}

/** 评分颜色 */
function scoreColor(v) {
  if (v >= 80) return '#67C23A'
  if (v >= 60) return '#E6A23C'
  return '#F56C6C'
}

/** 级别颜色 */
function levelTagType(level) {
  if (level === '强烈推荐') return 'success'
  if (level === '推荐') return 'warning'
  return 'info'
}

onMounted(() => loadData(false))
</script>

<style scoped>
.ai-picks-page {
  max-width: 1100px;
  margin: 0 auto;
  padding: 24px 16px;
}

.page-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.page-title {
  margin: 0 0 6px;
  font-size: 24px;
  font-weight: 700;
  background: linear-gradient(135deg, var(--accent-blue, #4f8eff), var(--accent-purple, #a855f7));
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
}

.page-subtitle {
  margin: 0;
  font-size: 13px;
  color: var(--text-secondary, #909399);
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 12px;
}

.update-time {
  font-size: 12px;
  color: var(--text-secondary, #909399);
}

.refresh-btn {
  flex-shrink: 0;
}

.summary-card {
  background: linear-gradient(135deg, rgba(79, 142, 255, 0.08), rgba(168, 85, 247, 0.08));
  border: 1px solid rgba(79, 142, 255, 0.25);
  border-radius: 10px;
  padding: 14px 16px;
  margin-bottom: 16px;
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.summary-label {
  flex-shrink: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--accent-blue, #4f8eff);
  border: 1px solid var(--accent-blue, #4f8eff);
  border-radius: 4px;
  padding: 1px 6px;
}

.summary-text {
  font-size: 13px;
  line-height: 1.6;
  color: var(--text-primary, #303133);
}

.loading-wrap {
  min-height: 300px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.picks-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.pick-card {
  display: flex;
  align-items: center;
  gap: 20px;
  background: var(--card-bg, #fff);
  border: 1px solid var(--border-color, #ebeef5);
  border-radius: 12px;
  padding: 16px 20px;
  cursor: pointer;
  transition: all 0.25s;
}

.pick-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 6px 20px rgba(0, 0, 0, 0.08);
  border-color: var(--accent-blue, #4f8eff);
}

.rank-col {
  width: 32px;
  flex-shrink: 0;
  text-align: center;
}

.rank-num {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-secondary, #909399);
}

.rank-num.top {
  color: #ff7a45;
}

.metric-col {
  width: 150px;
  flex-shrink: 0;
}

.metric-title {
  font-size: 12px;
  color: var(--text-secondary, #909399);
  margin-bottom: 6px;
}

.position-bar-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
}

.position-bar {
  flex: 1;
  height: 8px;
  border-radius: 4px;
  background: rgba(245, 108, 108, 0.15);
  overflow: hidden;
}

.position-fill {
  height: 100%;
  border-radius: 4px;
  background: linear-gradient(90deg, #67c23a, #4f8eff);
  transition: width 0.4s;
}

.position-fill.mid {
  background: linear-gradient(90deg, #e6a23c, #67c23a);
}

.position-fill.strong {
  background: linear-gradient(90deg, #4f8eff, #a855f7);
}

.position-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #303133);
  min-width: 28px;
  text-align: right;
}

.position-value.strong {
  color: #4f8eff;
}

.metric-note {
  margin-top: 6px;
  font-size: 12px;
  color: var(--text-secondary, #909399);
}

.sectors-row {
  display: flex;
  align-items: center;
  gap: 4px;
}

.sector-tag {
  margin-right: 0;
}

.sector-more {
  font-size: 12px;
  color: var(--text-secondary, #909399);
}

.info-col {
  flex: 1;
  min-width: 0;
}

.fund-header {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.fund-name {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary, #303133);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 280px;
}

.fund-code {
  font-size: 12px;
  color: var(--text-secondary, #909399);
}

.nav-info {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-secondary, #909399);
}

.nav-value {
  font-weight: 600;
  color: var(--text-primary, #303133);
}

.nav-date {
  font-size: 12px;
}

.ai-reason {
  margin-top: 10px;
  font-size: 13px;
  color: var(--text-primary, #303133);
  line-height: 1.6;
  background: rgba(79, 142, 255, 0.06);
  border-radius: 6px;
  padding: 6px 10px;
}

.ai-risk {
  margin-top: 6px;
  font-size: 12px;
  color: #e6a23c;
  line-height: 1.5;
}

.return-row {
  margin-top: 8px;
  display: flex;
  gap: 16px;
  font-size: 12px;
  color: var(--text-secondary, #909399);
}

.score-col {
  width: 96px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.score-value {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary, #303133);
}

.score-col.no-score {
  color: var(--text-secondary, #909399);
  font-size: 12px;
}

.return-text.up {
  color: #f56c6c;
}

.return-text.down {
  color: #67c23a;
}

.disclaimer {
  margin-top: 20px;
  text-align: center;
  font-size: 12px;
  color: var(--text-secondary, #909399);
}

@media (max-width: 768px) {
  .pick-card {
    flex-wrap: wrap;
    gap: 12px;
  }

  .score-col {
    flex-direction: row;
    width: 100%;
    justify-content: flex-start;
    gap: 12px;
  }
}
</style>