<!--
  HealthScore - 基金健康评分页面，六维度综合评估基金质量

  主要功能：
  - 六维度雷达图展示（收益/风险/经理/持仓/规模/费用），加权综合评分
  - 各维度详细指标解读，评分等级可视化（优/良/中/差）
  - 支持基金间健康评分对比
  - 数据来源：GET /api/v1/analysis/health-score/{fundCode}
-->
<template>
  <div class="page-container health-score-page">
    <!-- 返回导航 -->
    <div class="nav-header">
      <el-button link @click="router.back()" class="back-btn">
        <el-icon><ArrowLeft /></el-icon>
        <span>返回</span>
      </el-button>
      <span class="page-title">健康度评分</span>
    </div>

    <div v-loading="loading" class="content-wrapper">
      <!-- 顶部：评分概览 + 雷达图 -->
      <div class="top-section">
        <!-- 左侧：综合评分 -->
        <div class="card dark-card score-card">
          <div class="score-header">
            <span class="score-label">综合评分</span>
            <el-tag v-if="scoreData?.grade" :type="getGradeTagType(scoreData.grade)" size="small" effect="dark">
              {{ scoreData.grade }}
            </el-tag>
          </div>

          <div class="score-ring-wrapper">
            <div class="score-ring">
              <svg viewBox="0 0 160 160">
                <!-- 背景圆环 -->
                <circle cx="80" cy="80" r="68" fill="none"
                  style="stroke: rgba(var(--ink-rgb), 0.04)" stroke-width="10"/>
                <!-- 进度圆环 -->
                <circle cx="80" cy="80" r="68" fill="none"
                  stroke="url(#scoreGradient)" stroke-width="10"
                  stroke-linecap="round"
                  :stroke-dasharray="`${(Number(scoreData?.totalScore || 0) / 100) * 427} 427`"
                  transform="rotate(-90 80 80)"
                  class="score-progress"/>
                <!-- 渐变定义 -->
                <defs>
                  <linearGradient id="scoreGradient" x1="0%" y1="0%" x2="100%" y2="0%">
                    <stop offset="0%" style="stop-color: #4f8eff"/>
                    <stop offset="50%" style="stop-color: #a855f7"/>
                    <stop offset="100%" style="stop-color: #ec4899"/>
                  </linearGradient>
                </defs>
              </svg>
              <div class="score-content">
                <span class="score-number">{{ scoreData?.totalScore || '-' }}</span>
                <span class="score-unit">分</span>
              </div>
            </div>
          </div>

          <div class="score-footer">
            <p class="grade-desc">{{ getGradeDesc(scoreData?.grade) }}</p>
            <div class="score-indicator">
              <span class="indicator-dot" :class="getScoreLevel(scoreData?.totalScore)"></span>
              <span class="indicator-text">{{ getScoreLevelText(scoreData?.totalScore) }}</span>
            </div>
          </div>
        </div>

        <!-- 右侧：雷达图 -->
        <div class="card dark-card radar-card">
          <div class="card-header">
            <h3>维度细分</h3>
            <el-tooltip content="健康度评分从6个维度综合评估基金质量" placement="top">
              <el-icon class="info-icon"><InfoFilled /></el-icon>
            </el-tooltip>
          </div>
          <div ref="radarChartRef" class="radar-chart"></div>
        </div>
      </div>

      <!-- 底部：各维度得分详情 -->
      <div class="card dark-card dimensions-card">
        <div class="card-header">
          <h3>各维度得分</h3>
          <span class="dim-count">{{ dimensions.length }} 个维度</span>
        </div>

        <div class="dimensions-grid">
          <div v-for="(dim, index) in dimensions" :key="dim.key"
               class="dimension-item"
               :style="{ animationDelay: index * 0.1 + 's' }">
            <div class="dim-header">
              <div class="dim-icon-wrapper" :class="getDimIconClass(dim.key)">
                <el-icon :size="16"><component :is="dim.icon" /></el-icon>
              </div>
              <div class="dim-info">
                <span class="dim-name">{{ dim.label }}</span>
                <span class="dim-weight">权重 {{ dim.weight }}%</span>
              </div>
            </div>

            <div class="dim-score-wrapper">
              <span class="dim-score" :class="getScoreColorClass(Number(scoreData?.[dim.key] || 0))">
                {{ Number(scoreData?.[dim.key] || 0) }}
              </span>
              <span class="dim-score-unit">分</span>
            </div>

            <div class="dim-progress-wrapper">
              <div class="dim-progress-track">
                <div class="dim-progress-fill"
                     :class="getProgressClass(Number(scoreData?.[dim.key] || 0))"
                     :style="{ width: Number(scoreData?.[dim.key] || 0) + '%' }">
                </div>
              </div>
            </div>

            <p class="dim-desc">{{ getDimDesc(dim.key, Number(scoreData?.[dim.key] || 0)) }}</p>
          </div>
        </div>
      </div>

      <!-- 评分说明 -->
      <div class="card dark-card methodology-card">
        <div class="card-header" @click="showMethodology = !showMethodology">
          <h3>评分方法论</h3>
          <el-icon class="expand-icon" :class="{ expanded: showMethodology }"><ArrowDown /></el-icon>
        </div>
        <div v-show="showMethodology" class="methodology-content">
          <p>健康度评分从以下6个维度综合评估基金质量，满分100分：</p>
          <ul>
            <li><strong>收益能力（25%）</strong>：考察基金的历史收益表现，包括近1月、近3月、近1年等多周期收益率，以及同类排名百分位。</li>
            <li><strong>风险控制（25%）</strong>：评估基金的波动率、最大回撤、夏普比率等风险指标，衡量基金的风险调整后收益。</li>
            <li><strong>经理能力（20%）</strong>：考察基金经理的任职年限、管理规模、历史业绩等，评估基金经理的管理能力。</li>
            <li><strong>持仓质量（15%）</strong>：分析基金的持仓集中度、行业分布、个股质量等，评估投资组合的健康程度。</li>
            <li><strong>规模适配（10%）</strong>：评估基金规模是否适中，过大或过小的规模都可能影响基金运作效率。</li>
            <li><strong>费率竞争力（5%）</strong>：比较基金管理费率与同类基金的费率水平，低费率有助于提升投资者实际收益。</li>
          </ul>
          <p class="methodology-note">评分每周更新一次，基于最新的市场数据和基金表现。</p>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted, onUnmounted, nextTick, markRaw } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getHealthScore } from '@/api/fund'
import echarts from '@/utils/echarts'
import {
  ArrowLeft, InfoFilled, TrendCharts, Warning, User,
  PieChart, Coin, Discount
} from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const scoreData = ref(null)
const radarChartRef = ref(null)
const showMethodology = ref(false)
let radarChart = null

const code = route.params.code

/** 维度配置 */
const dimensions = [
  { key: 'returnScore', label: '收益能力', weight: 25, icon: markRaw(TrendCharts) },
  { key: 'riskScore', label: '风险控制', weight: 25, icon: markRaw(Warning) },
  { key: 'managerScore', label: '经理能力', weight: 20, icon: markRaw(User) },
  { key: 'holdingScore', label: '持仓质量', weight: 15, icon: markRaw(PieChart) },
  { key: 'scaleScore', label: '规模适配', weight: 10, icon: markRaw(Coin) },
  { key: 'feeScore', label: '费率竞争力', weight: 5, icon: markRaw(Discount) }
]

/**
 * 获取健康度评分数据
 */
async function fetchScore() {
  loading.value = true
  try {
    scoreData.value = await getHealthScore(code)
    await nextTick()
    renderRadar()
  } catch (e) {
    console.error('获取健康度评分失败:', e)
  } finally {
    loading.value = false
  }
}

/**
 * 渲染雷达图
 */
function renderRadar() {
  if (!radarChartRef.value || !scoreData.value) return
  if (radarChart) radarChart.dispose()
  radarChart = echarts.init(radarChartRef.value)

  const indicator = dimensions.map(d => ({
    name: d.label,
    max: 100
  }))
  const values = dimensions.map(d => Number(scoreData.value[d.key] || 0))

  radarChart.setOption({
    tooltip: {
      trigger: 'item',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.08)',
      borderWidth: 1,
      borderRadius: 8,
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      formatter: (params) => {
        const value = params.value
        let html = `<div style="font-weight:600;margin-bottom:8px;">${params.name}</div>`
        dimensions.forEach((d, i) => {
          const score = value[i]
          const color = score >= 80 ? '#22c55e' : score >= 60 ? '#4f8eff' : score >= 40 ? '#eab308' : '#ef4444'
          html += `<div style="display:flex;justify-content:space-between;gap:16px;margin:4px 0;">
            <span style="color:var(--text-secondary);">${d.label}</span>
            <span style="color:${color};font-weight:600;">${score}分</span>
          </div>`
        })
        return html
      }
    },
    radar: {
      indicator,
      radius: '60%',
      center: ['50%', '52%'],
      axisName: {
        fontSize: 12,
        color: '#8b8b9e',
        fontWeight: 500
      },
      splitLine: {
        lineStyle: {
          color: 'rgba(255, 255, 255, 0.04)',
          type: 'dashed'
        }
      },
      splitArea: {
        show: true,
        areaStyle: {
          color: ['rgba(255, 255, 255, 0.01)', 'rgba(255, 255, 255, 0.02)']
        }
      },
      axisLine: {
        lineStyle: { color: 'rgba(255, 255, 255, 0.06)' }
      }
    },
    series: [{
      type: 'radar',
      symbol: 'circle',
      symbolSize: 6,
      data: [{
        value: values,
        name: '健康度',
        areaStyle: {
          color: {
            type: 'radial',
            x: 0.5, y: 0.5, r: 0.5,
            colorStops: [
              { offset: 0, color: 'rgba(79, 142, 255, 0.25)' },
              { offset: 1, color: 'rgba(168, 85, 247, 0.05)' }
            ]
          }
        },
        lineStyle: {
          color: '#4f8eff',
          width: 2
        },
        itemStyle: {
          color: '#4f8eff',
          borderColor: '#fff',
          borderWidth: 1
        }
      }]
    }]
  })
}

/**
 * 获取等级标签类型
 */
function getGradeTagType(grade) {
  if (!grade) return 'info'
  const firstChar = grade.charAt(0)
  if (firstChar === 'A') return 'success'
  if (firstChar === 'B') return 'warning'
  return 'danger'
}

/**
 * 获取等级描述
 */
function getGradeDesc(grade) {
  const map = {
    AAA: '极优基金，长期持有的核心标的，各项指标表现卓越',
    AA: '优秀基金，值得重点关注，综合表现优异',
    A: '良好基金，可纳入候选池，多数指标表现不错',
    BBB: '中等基金，需要结合市场环境判断，部分指标有提升空间',
    BB: '偏弱基金，谨慎选择，存在一定风险或不足',
    B: '较差基金，不建议投资，多项指标表现欠佳'
  }
  return map[grade] || '暂无评级数据'
}

/**
 * 获取分数等级
 */
function getScoreLevel(score) {
  if (!score) return 'level-unknown'
  if (score >= 80) return 'level-excellent'
  if (score >= 60) return 'level-good'
  if (score >= 40) return 'level-medium'
  return 'level-poor'
}

/**
 * 获取分数等级文本
 */
function getScoreLevelText(score) {
  if (!score) return '暂无数据'
  if (score >= 80) return '优秀'
  if (score >= 60) return '良好'
  if (score >= 40) return '中等'
  return '偏弱'
}

/**
 * 获取维度图标样式类
 */
function getDimIconClass(key) {
  const map = {
    returnScore: 'icon-return',
    riskScore: 'icon-risk',
    managerScore: 'icon-manager',
    holdingScore: 'icon-holding',
    scaleScore: 'icon-scale',
    feeScore: 'icon-fee'
  }
  return map[key] || ''
}

/**
 * 获取分数颜色类
 */
function getScoreColorClass(score) {
  if (score >= 80) return 'score-excellent'
  if (score >= 60) return 'score-good'
  if (score >= 40) return 'score-medium'
  return 'score-poor'
}

/**
 * 获取进度条样式类
 */
function getProgressClass(score) {
  if (score >= 80) return 'progress-excellent'
  if (score >= 60) return 'progress-good'
  if (score >= 40) return 'progress-medium'
  return 'progress-poor'
}

/**
 * 获取维度描述
 */
function getDimDesc(key, score) {
  const descs = {
    returnScore: {
      high: '收益表现出色，超额收益明显',
      mid: '收益表现中等，符合预期',
      low: '收益表现欠佳，低于同类平均'
    },
    riskScore: {
      high: '风险控制优秀，回撤较小',
      mid: '风险控制一般，波动适中',
      low: '风险控制较弱，波动较大'
    },
    managerScore: {
      high: '基金经理经验丰富，历史业绩优秀',
      mid: '基金经理经验适中，业绩稳定',
      low: '基金经理经验较少，需观察'
    },
    holdingScore: {
      high: '持仓结构合理，行业分散度好',
      mid: '持仓结构一般，集中度适中',
      low: '持仓集中度高，风险较集中'
    },
    scaleScore: {
      high: '基金规模适中，运作效率高',
      mid: '基金规模一般，不影响策略',
      low: '基金规模偏大或偏小，可能影响收益'
    },
    feeScore: {
      high: '费率竞争力强，成本较低',
      mid: '费率适中，处于行业平均水平',
      low: '费率偏高，侵蚀收益'
    }
  }

  const dimDesc = descs[key]
  if (!dimDesc) return ''

  if (score >= 70) return dimDesc.high
  if (score >= 40) return dimDesc.mid
  return dimDesc.low
}

// 使用命名函数以便 onUnmounted 移除监听器（匿名函数无法移除会导致内存泄漏）
function handleResize() {
  radarChart?.resize()
}

onMounted(() => {
  fetchScore()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  if (radarChart) { radarChart.dispose(); radarChart = null }
})
</script>

<style scoped>
.health-score-page {
  --rise-color: var(--up-color, #f5484d);
  --fall-color: var(--down-color, #00c978);
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

/* 导航头部 */
.nav-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
}

.back-btn {
  color: var(--text-secondary);
  font-size: 14px;
  display: flex;
  align-items: center;
  gap: 4px;
  transition: color 0.2s;
}

.back-btn:hover {
  color: var(--text-primary);
}

.page-title {
  font-size: 20px;
  font-weight: 700;
  color: var(--text-primary);
}

/* 内容区域 */
.content-wrapper {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* 顶部区域 */
.top-section {
  display: grid;
  grid-template-columns: 320px 1fr;
  gap: 16px;
}

/* 评分卡片 */
.score-card {
  padding: 24px;
  display: flex;
  flex-direction: column;
}

.score-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 24px;
}

.score-label {
  font-size: 14px;
  color: var(--text-secondary);
  font-weight: 500;
}

.score-ring-wrapper {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

.score-ring {
  position: relative;
  width: 160px;
  height: 160px;
}

.score-ring svg {
  width: 100%;
  height: 100%;
}

.score-progress {
  transition: stroke-dasharray 1s ease-out;
}

.score-content {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  text-align: center;
}

.score-number {
  font-size: 42px;
  font-weight: 800;
  background: linear-gradient(135deg, #4f8eff 0%, #a855f7 50%, #ec4899 100%);
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
  line-height: 1;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.score-unit {
  display: block;
  font-size: 13px;
  color: var(--text-secondary);
  margin-top: 4px;
}

.score-footer {
  margin-top: 24px;
  text-align: center;
}

.grade-desc {
  color: var(--text-secondary);
  font-size: 13px;
  line-height: 1.5;
  margin: 0;
}

.score-indicator {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin-top: 12px;
}

.indicator-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}

.indicator-dot.level-excellent {
  background: #22c55e;
  box-shadow: 0 0 8px rgba(34, 197, 94, 0.4);
}

.indicator-dot.level-good {
  background: #4f8eff;
  box-shadow: 0 0 8px rgba(79, 142, 255, 0.4);
}

.indicator-dot.level-medium {
  background: #eab308;
  box-shadow: 0 0 8px rgba(234, 179, 8, 0.4);
}

.indicator-dot.level-poor {
  background: #ef4444;
  box-shadow: 0 0 8px rgba(239, 68, 68, 0.4);
}

.indicator-dot.level-unknown {
  background: #6b7280;
}

.indicator-text {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
}

/* 雷达图卡片 */
.radar-card {
  padding: 20px;
}

.radar-card .card-header {
  display: flex;
  align-items: center;
  gap: 8px;
}

.radar-card .card-header h3 {
  margin: 0;
}

.info-icon {
  color: var(--text-secondary);
  cursor: help;
}

.radar-chart {
  height: 380px;
  width: 100%;
}

/* 维度详情卡片 */
.dimensions-card {
  padding: 20px;
}

.dimensions-card .card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.dimensions-card .card-header h3 {
  margin: 0;
}

.dim-count {
  font-size: 13px;
  color: var(--text-secondary);
}

/* 维度网格 */
.dimensions-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-top: 20px;
}

.dimension-item {
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid var(--border-color);
  border-radius: 12px;
  padding: 20px;
  transition: all 0.3s ease;
  animation: fadeInUp 0.5s ease forwards;
  opacity: 0;
}

@keyframes fadeInUp {
  from {
    opacity: 0;
    transform: translateY(10px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.dimension-item:hover {
  background: rgba(255, 255, 255, 0.04);
  border-color: rgba(255, 255, 255, 0.1);
  transform: translateY(-2px);
}

.dim-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.dim-icon-wrapper {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.icon-return {
  background: rgba(34, 197, 94, 0.15);
  color: #22c55e;
}

.icon-risk {
  background: rgba(239, 68, 68, 0.15);
  color: #ef4444;
}

.icon-manager {
  background: rgba(79, 142, 255, 0.15);
  color: #4f8eff;
}

.icon-holding {
  background: rgba(168, 85, 247, 0.15);
  color: #a855f7;
}

.icon-scale {
  background: rgba(234, 179, 8, 0.15);
  color: #eab308;
}

.icon-fee {
  background: rgba(236, 72, 153, 0.15);
  color: #ec4899;
}

.dim-info {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.dim-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.dim-weight {
  font-size: 11px;
  color: var(--text-secondary);
}

.dim-score-wrapper {
  display: flex;
  align-items: baseline;
  gap: 2px;
  margin-bottom: 12px;
}

.dim-score {
  font-size: 28px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.dim-score-unit {
  font-size: 12px;
  color: var(--text-secondary);
}

.score-excellent {
  color: #22c55e;
}

.score-good {
  color: #4f8eff;
}

.score-medium {
  color: #eab308;
}

.score-poor {
  color: #ef4444;
}

.dim-progress-wrapper {
  margin-bottom: 12px;
}

.dim-progress-track {
  height: 6px;
  background: rgba(255, 255, 255, 0.04);
  border-radius: 3px;
  overflow: hidden;
}

.dim-progress-fill {
  height: 100%;
  border-radius: 3px;
  transition: width 1s ease-out;
}

.progress-excellent {
  background: linear-gradient(90deg, #22c55e, #4ade80);
}

.progress-good {
  background: linear-gradient(90deg, #4f8eff, #60a5fa);
}

.progress-medium {
  background: linear-gradient(90deg, #eab308, #facc15);
}

.progress-poor {
  background: linear-gradient(90deg, #ef4444, #f87171);
}

.dim-desc {
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.4;
  margin: 0;
}

/* 评分说明 */
.methodology-card {
  margin-top: 0;
}

.methodology-card .card-header {
  cursor: pointer;
  user-select: none;
}

.expand-icon {
  transition: transform 0.3s ease;
  color: var(--text-secondary);
}

.expand-icon.expanded {
  transform: rotate(180deg);
}

.methodology-content {
  padding: 0 20px 20px;
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.8;
}

.methodology-content p {
  margin: 0 0 12px;
}

.methodology-content ul {
  margin: 0 0 12px;
  padding-left: 20px;
}

.methodology-content li {
  margin-bottom: 8px;
}

.methodology-content strong {
  color: var(--text-primary);
}

.methodology-note {
  font-size: 12px;
  color: var(--text-dim);
  font-style: italic;
}

/* 响应式 */
@media (max-width: 1200px) {
  .top-section {
    grid-template-columns: 1fr;
  }

  .dimensions-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 768px) {
  .dimensions-grid {
    grid-template-columns: 1fr;
  }
}
</style>