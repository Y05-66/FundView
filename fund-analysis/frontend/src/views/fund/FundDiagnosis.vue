<!--
  FundDiagnosis - 基金综合诊断页面

  主要功能：
  - 基金基本信息展示（名称、代码、类型、规模等）
  - 多维度健康评分（收益、风险、经理、持仓、规模、费率 6 维度）
  - 业绩表现分析（收益率、同类排名、基准对比）
  - 风险指标评估（波动率、最大回撤、夏普比率等）
  - 基金经理评估（任职年限、管理规模、历史业绩）
  - AI 智能诊断建议

  路由：/funds/:code/diagnosis
-->
<template>
  <div class="page-container fund-diagnosis-page">
    <!-- 返回导航 -->
    <div class="nav-header">
      <el-button link @click="router.back()" class="back-btn">
        <el-icon><ArrowLeft /></el-icon>
        <span>返回</span>
      </el-button>
      <span class="page-title">基金诊断</span>
    </div>

    <div v-loading="loading" class="content-wrapper">
      <!-- 头部：基金信息 + 生成按钮 -->
      <div class="card dark-card fund-header-card">
        <div class="fund-header">
          <div class="fund-info">
            <span class="fund-name">{{ fundInfo?.fundName || '-' }}</span>
            <span class="fund-code">{{ code }}</span>
            <el-tag v-if="fundInfo?.fundType" type="info" size="small" effect="dark" class="type-badge">
              {{ fundInfo.fundType }}
            </el-tag>
          </div>
          <el-button type="primary" :loading="generating" @click="generateReport" class="generate-btn">
            <el-icon v-if="!generating"><Document /></el-icon>
            <span>{{ generating ? '诊断中...' : '生成诊断报告' }}</span>
          </el-button>
        </div>
      </div>

      <!-- 无数据占位 -->
      <div v-if="!reportGenerated" class="empty-state">
        <div class="empty-icon">
          <el-icon :size="64"><Document /></el-icon>
        </div>
        <p class="empty-text">点击"生成诊断报告"按钮，基于基金健康度、业绩表现、风险指标等数据生成综合诊断分析</p>
      </div>

      <!-- 诊断报告 -->
      <div v-if="reportGenerated" class="report-content">
        <!-- 综合评分 -->
        <div class="card dark-card overall-score-card" style="animation-delay: 0s">
          <div class="overall-score-layout">
            <div class="score-ring-wrapper">
              <div class="score-ring">
                <svg viewBox="0 0 180 180">
                  <circle cx="90" cy="90" r="78" fill="none"
                    style="stroke: rgba(var(--ink-rgb), 0.04)" stroke-width="12"/>
                  <circle cx="90" cy="90" r="78" fill="none"
                    stroke="url(#diagnosisGradient)" stroke-width="12"
                    stroke-linecap="round"
                    :stroke-dasharray="`${(overallScore / 100) * 490} 490`"
                    transform="rotate(-90 90 90)"
                    class="score-progress"/>
                  <defs>
                    <linearGradient id="diagnosisGradient" x1="0%" y1="0%" x2="100%" y2="0%">
                      <stop offset="0%" style="stop-color: #4f8eff"/>
                      <stop offset="50%" style="stop-color: #a855f7"/>
                      <stop offset="100%" style="stop-color: #ec4899"/>
                    </linearGradient>
                  </defs>
                </svg>
                <div class="score-content">
                  <span class="score-number">{{ overallScore }}</span>
                  <span class="score-unit">综合评分</span>
                </div>
              </div>
            </div>
            <div class="overall-info">
              <div class="grade-badge" :class="getGradeClass(grade)">
                {{ grade }}
              </div>
              <p class="summary-text">{{ summaryText }}</p>
              <div class="meta-row">
                <span class="meta-item">
                  <el-icon><Calendar /></el-icon>
                  诊断时间：{{ diagnosisTime }}
                </span>
              </div>
            </div>
          </div>
        </div>

        <!-- 维度分析 + 雷达图 -->
        <div class="section-row">
          <div class="card dark-card dimensions-card" style="animation-delay: 0.1s">
            <div class="card-header">
              <h3>维度分析</h3>
            </div>
            <div class="dimensions-list">
              <div v-for="(dim, index) in dimensionData" :key="dim.key"
                   class="dimension-item"
                   :style="{ animationDelay: (0.15 + index * 0.05) + 's' }">
                <div class="dim-header">
                  <div class="dim-icon-wrapper" :class="getDimIconClass(dim.key)">
                    <el-icon :size="14"><component :is="dim.icon" /></el-icon>
                  </div>
                  <span class="dim-name">{{ dim.label }}</span>
                  <span class="dim-score" :class="getScoreColorClass(dim.score)">{{ dim.score }}</span>
                </div>
                <div class="dim-progress-track">
                  <div class="dim-progress-fill"
                       :class="getProgressClass(dim.score)"
                       :style="{ width: dim.score + '%' }"></div>
                </div>
                <p class="dim-desc">{{ dim.description }}</p>
              </div>
            </div>
          </div>

          <div class="card dark-card radar-card" style="animation-delay: 0.1s">
            <div class="card-header">
              <h3>能力雷达</h3>
            </div>
            <div ref="radarChartRef" class="radar-chart"></div>
          </div>
        </div>

        <!-- 优势与不足 -->
        <div class="section-row two-col">
          <div class="card dark-card strengths-card" style="animation-delay: 0.2s">
            <div class="card-header">
              <h3><span class="dot green"></span> 优势亮点</h3>
            </div>
            <ul class="insight-list">
              <li v-for="(item, i) in strengths" :key="i" class="insight-item strength-item">
                <el-icon class="insight-icon strength-icon"><CircleCheck /></el-icon>
                <span>{{ item }}</span>
              </li>
              <li v-if="strengths.length === 0" class="insight-empty">暂无明显优势</li>
            </ul>
          </div>

          <div class="card dark-card weaknesses-card" style="animation-delay: 0.25s">
            <div class="card-header">
              <h3><span class="dot red"></span> 风险提示</h3>
            </div>
            <ul class="insight-list">
              <li v-for="(item, i) in weaknesses" :key="i" class="insight-item weakness-item">
                <el-icon class="insight-icon weakness-icon"><WarningFilled /></el-icon>
                <span>{{ item }}</span>
              </li>
              <li v-if="weaknesses.length === 0" class="insight-empty">暂无明显风险</li>
            </ul>
          </div>
        </div>

        <!-- 投资建议 -->
        <div class="card dark-card suggestion-card" style="animation-delay: 0.3s">
          <div class="card-header">
            <h3>投资建议</h3>
          </div>
          <div class="suggestion-content">
            <div class="recommendation-row">
              <div class="recommendation-badge" :class="getRecommendationClass(recommendation)">
                <el-icon :size="24"><component :is="getRecommendationIcon(recommendation)" /></el-icon>
                <span>{{ recommendation }}</span>
              </div>
            </div>
            <div class="suggestion-grid">
              <div class="suggestion-item">
                <span class="suggestion-label">适合投资者</span>
                <span class="suggestion-value">{{ investorType }}</span>
              </div>
              <div class="suggestion-item">
                <span class="suggestion-label">建议持仓周期</span>
                <span class="suggestion-value">{{ holdingPeriod }}</span>
              </div>
              <div class="suggestion-item">
                <span class="suggestion-label">配置建议</span>
                <span class="suggestion-value">{{ allocationAdvice }}</span>
              </div>
            </div>
            <div class="risk-warning">
              <el-icon><Warning /></el-icon>
              <span>{{ riskWarning }}</span>
            </div>
          </div>
        </div>

        <!-- 分享按钮 -->
        <div class="share-section" style="animation-delay: 0.35s">
          <el-button @click="handleShare" class="share-btn">
            <el-icon><Share /></el-icon>
            <span>分享诊断报告</span>
          </el-button>
          <el-button @click="handlePrint" class="share-btn print-btn">
            <el-icon><Printer /></el-icon>
            <span>打印报告</span>
          </el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, nextTick, markRaw } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getFundDetail, getHealthScore, getPerformance, getRiskMetrics, getFundHoldings } from '@/api/fund'
import echarts from '@/utils/echarts'
import {
  ArrowLeft, Document, Calendar, CircleCheck, WarningFilled, Warning,
  TrendCharts, User, PieChart, Coin, Discount, Share, Printer,
  TrophyBase, CircleClose
} from '@element-plus/icons-vue'

/**
 * 基金诊断报告页面
 * 一键生成综合诊断报告，包含健康评分、维度分析、优劣势、投资建议
 */

const route = useRoute()
const router = useRouter()
const code = route.params.code

const loading = ref(false)
const generating = ref(false)
const reportGenerated = ref(false)
const radarChartRef = ref(null)
let radarChart = null

// 原始数据
const fundInfo = ref(null)
const scoreData = ref(null)
const performanceData = ref(null)
const riskData = ref(null)
const holdingsData = ref(null)

// 诊断结果
const overallScore = ref(0)
const grade = ref('')
const summaryText = ref('')
const diagnosisTime = ref('')
const strengths = ref([])
const weaknesses = ref([])
const recommendation = ref('')
const investorType = ref('')
const holdingPeriod = ref('')
const allocationAdvice = ref('')
const riskWarning = ref('')

/** 维度配置 */
const dimensionDefs = [
  { key: 'returnScore', label: '收益能力', weight: 25, icon: markRaw(TrendCharts) },
  { key: 'riskScore', label: '风险控制', weight: 25, icon: markRaw(Warning) },
  { key: 'managerScore', label: '经理能力', weight: 20, icon: markRaw(User) },
  { key: 'holdingScore', label: '持仓质量', weight: 15, icon: markRaw(PieChart) },
  { key: 'scaleScore', label: '规模适配', weight: 10, icon: markRaw(Coin) },
  { key: 'feeScore', label: '费率竞争力', weight: 5, icon: markRaw(Discount) }
]

const dimensionData = ref([])

/**
 * 获取所有数据
 */
async function fetchAllData() {
  loading.value = true
  try {
    const [detail, health, perf, risk, holdings] = await Promise.allSettled([
      getFundDetail(code),
      getHealthScore(code),
      getPerformance(code),
      getRiskMetrics(code),
      getFundHoldings(code)
    ])
    if (detail.status === 'fulfilled') fundInfo.value = detail.value
    if (health.status === 'fulfilled') scoreData.value = health.value
    if (perf.status === 'fulfilled') performanceData.value = perf.value
    if (risk.status === 'fulfilled') riskData.value = risk.value
    if (holdings.status === 'fulfilled') holdingsData.value = holdings.value
  } catch (e) {
    console.error('获取数据失败:', e)
  } finally {
    loading.value = false
  }
}

/**
 * 生成诊断报告
 */
async function generateReport() {
  if (!scoreData.value) {
    await fetchAllData()
  }
  if (!scoreData.value) {
    return
  }

  generating.value = true
  // 模拟生成延迟
  await new Promise(resolve => setTimeout(resolve, 800))

  try {
    computeOverallScore()
    computeDimensions()
    computeStrengthsAndWeaknesses()
    computeRecommendation()
    diagnosisTime.value = new Date().toLocaleString('zh-CN')
    reportGenerated.value = true

    await nextTick()
    renderRadar()
  } finally {
    generating.value = false
  }
}

/**
 * 计算综合评分与等级
 */
function computeOverallScore() {
  const score = scoreData.value
  if (!score) return

  overallScore.value = Math.round(Number(score.totalScore || 0))

  const s = overallScore.value
  if (s >= 90) grade.value = 'AAA'
  else if (s >= 80) grade.value = 'AA'
  else if (s >= 70) grade.value = 'A'
  else if (s >= 60) grade.value = 'BBB'
  else if (s >= 50) grade.value = 'BB'
  else grade.value = 'B'

  summaryText.value = getSummaryText(s, score)
}

/**
 * 获取综合评语
 */
function getSummaryText(score, data) {
  const fundName = fundInfo.value?.fundName || '该基金'
  if (score >= 85) return `${fundName}综合表现卓越，各项指标均衡优秀，适合作为核心配置。`
  if (score >= 70) return `${fundName}整体表现良好，多数维度得分较高，值得关注。`
  if (score >= 55) return `${fundName}表现中等，部分维度有提升空间，需结合自身风险偏好判断。`
  return `${fundName}综合评分偏低，多项指标表现欠佳，建议谨慎投资。`
}

/**
 * 计算各维度数据及描述
 */
function computeDimensions() {
  const score = scoreData.value
  if (!score) return

  dimensionData.value = dimensionDefs.map(dim => {
    const value = Math.round(Number(score[dim.key] || 0))
    return {
      ...dim,
      score: value,
      description: getDimensionDescription(dim.key, value)
    }
  })
}

/**
 * 获取维度描述文本
 */
function getDimensionDescription(key, score) {
  const descs = {
    returnScore: {
      high: '收益能力优秀，长期业绩表现突出，超额收益明显',
      mid: '收益能力中等，业绩表现符合同类平均水平',
      low: '收益能力较弱，历史业绩低于同类平均'
    },
    riskScore: {
      high: '风险控制优秀，回撤管理能力强，波动率低',
      mid: '风险控制一般，波动率和回撤处于合理范围',
      low: '风险控制较弱，波动率偏高，最大回撤较大'
    },
    managerScore: {
      high: '基金经理经验丰富，管理能力较强，历史业绩稳定',
      mid: '基金经理经验适中，具备一定管理能力',
      low: '基金经理经验较少，管理能力有待观察'
    },
    holdingScore: {
      high: '持仓结构合理，行业分散度好，个股质量高',
      mid: '持仓结构一般，集中度适中',
      low: '持仓集中度偏高，风险较为集中'
    },
    scaleScore: {
      high: '基金规模适中，运作效率高，流动性好',
      mid: '基金规模一般，对策略执行影响不大',
      low: '基金规模偏大或偏小，可能影响策略执行效率'
    },
    feeScore: {
      high: '费率竞争力强，管理成本低，有利于提升实际收益',
      mid: '费率处于行业平均水平，成本适中',
      low: '费率偏高，长期持有会侵蚀投资收益'
    }
  }
  const dim = descs[key]
  if (!dim) return ''
  if (score >= 70) return dim.high
  if (score >= 40) return dim.mid
  return dim.low
}

/**
 * 计算优势与不足
 */
function computeStrengthsAndWeaknesses() {
  const s = []
  const w = []

  dimensionData.value.forEach(dim => {
    if (dim.score >= 75) {
      s.push(`${dim.label}得分${dim.score}分：${dim.description}`)
    } else if (dim.score < 45) {
      w.push(`${dim.label}得分${dim.score}分：${dim.description}`)
    }
  })

  // 基于业绩数据补充
  if (performanceData.value) {
    const perf = performanceData.value
    if (perf.sharpeRatio && Number(perf.sharpeRatio) > 1) {
      s.push(`夏普比率达到${perf.sharpeRatio}，风险调整后收益优秀`)
    }
    if (perf.maxDrawdown && Number(perf.maxDrawdown) < -20) {
      w.push(`最大回撤达到${perf.maxDrawdown}%，下行风险较大`)
    }
  }

  // 基于风险数据补充
  if (riskData.value) {
    const risk = riskData.value
    if (risk.volatility && Number(risk.volatility) > 25) {
      w.push(`年化波动率${risk.volatility}%，价格波动偏大`)
    }
  }

  // 基于持仓数据补充
  if (holdingsData.value) {
    const holdings = Array.isArray(holdingsData.value) ? holdingsData.value : []
    if (holdings.length > 0 && holdings.length <= 10) {
      w.push('持仓数量较少，行业集中度可能偏高')
    }
  }

  // 至少保留一条
  if (s.length === 0 && overallScore.value >= 50) {
    s.push('综合评分处于中等水平，无明显短板')
  }
  if (w.length === 0 && overallScore.value < 80) {
    w.push('部分维度仍有提升空间')
  }

  strengths.value = s
  weaknesses.value = w
}

/**
 * 计算投资建议
 */
function computeRecommendation() {
  const s = overallScore.value
  const returnScore = Number(scoreData.value?.returnScore || 0)
  const riskScore = Number(scoreData.value?.riskScore || 0)

  // 推荐操作
  if (s >= 75 && returnScore >= 70) {
    recommendation.value = '建议买入'
  } else if (s >= 60) {
    recommendation.value = '建议持有'
  } else if (s >= 45) {
    recommendation.value = '谨慎持有'
  } else {
    recommendation.value = '建议回避'
  }

  // 适合投资者
  if (riskScore >= 70 && returnScore >= 70) {
    investorType.value = '稳健型、平衡型投资者'
  } else if (riskScore < 40) {
    investorType.value = '激进型投资者（能承受较大波动）'
  } else {
    investorType.value = '平衡型、成长型投资者'
  }

  // 持仓周期
  if (s >= 70) {
    holdingPeriod.value = '中长期（1年以上）'
  } else if (s >= 50) {
    holdingPeriod.value = '中期（6个月-1年）'
  } else {
    holdingPeriod.value = '短期观望（3个月以内）'
  }

  // 配置建议
  if (s >= 80) {
    allocationAdvice.value = '可作为核心持仓，建议占比20%-40%'
  } else if (s >= 60) {
    allocationAdvice.value = '可作为卫星配置，建议占比10%-20%'
  } else {
    allocationAdvice.value = '少量配置或观望，建议占比不超过10%'
  }

  // 风险提示
  const fundName = fundInfo.value?.fundName || '该基金'
  if (riskScore < 40) {
    riskWarning.value = `${fundName}风险控制评分较低，波动率和回撤偏大，投资者需充分评估自身风险承受能力。基金过往业绩不代表未来表现，投资需谨慎。`
  } else if (s < 50) {
    riskWarning.value = `${fundName}综合评分偏低，建议投资者关注基金后续表现变化。基金过往业绩不代表未来表现，投资需谨慎。`
  } else {
    riskWarning.value = `以上分析基于历史数据生成，仅供参考，不构成投资建议。基金过往业绩不代表未来表现，投资需谨慎。`
  }
}

/**
 * 渲染雷达图
 */
function renderRadar() {
  if (!radarChartRef.value || dimensionData.value.length === 0) return
  if (radarChart) radarChart.dispose()
  radarChart = echarts.init(radarChartRef.value)

  const indicator = dimensionData.value.map(d => ({
    name: d.label,
    max: 100
  }))
  const values = dimensionData.value.map(d => d.score)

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
        let html = `<div style="font-weight:600;margin-bottom:8px;">诊断维度</div>`
        dimensionData.value.forEach((d, i) => {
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
        name: '诊断评分',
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
 * 获取等级样式类
 */
function getGradeClass(grade) {
  if (!grade) return ''
  const firstChar = grade.charAt(0)
  if (firstChar === 'A') return 'grade-a'
  if (firstChar === 'B' && grade.length > 1) return 'grade-bb'
  return 'grade-b'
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
 * 获取推荐操作样式类
 */
function getRecommendationClass(rec) {
  if (rec.includes('买入')) return 'rec-buy'
  if (rec.includes('持有')) return 'rec-hold'
  if (rec.includes('回避')) return 'rec-sell'
  return 'rec-caution'
}

/**
 * 获取推荐操作图标
 */
function getRecommendationIcon(rec) {
  if (rec.includes('买入')) return markRaw(TrophyBase)
  if (rec.includes('回避')) return markRaw(CircleClose)
  return markRaw(Warning)
}

/**
 * 分享
 */
function handleShare() {
  ElMessage.info('分享功能开发中，敬请期待')
}

/**
 * 打印
 */
function handlePrint() {
  window.print()
}

function handleResize() {
  radarChart?.resize()
}

// resize 监听器使用命名函数，确保 onUnmounted 能正确移除
onMounted(() => {
  fetchAllData()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  radarChart?.dispose()
  radarChart = null
})
</script>

<style scoped>
.fund-diagnosis-page {
  --rise-color: var(--up-color, #f5484d);
  --fall-color: var(--down-color, #00c978);
  --accent-color: #4f8eff;
  --purple-color: #a855f7;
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

/* 基金头部 */
.fund-header-card {
  padding: 20px 24px;
}

.fund-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
}

.fund-info {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.fund-name {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary);
}

.fund-code {
  font-size: 14px;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.type-badge {
  font-size: 12px;
}

.generate-btn {
  background: linear-gradient(135deg, #4f8eff, #a855f7);
  border: none;
  color: #fff;
  font-weight: 600;
  padding: 10px 24px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  gap: 6px;
  transition: all 0.3s ease;
}

.generate-btn:hover {
  transform: translateY(-1px);
  box-shadow: 0 4px 16px rgba(79, 142, 255, 0.3);
}

/* 空状态 */
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 80px 20px;
  color: var(--text-secondary);
}

.empty-icon {
  margin-bottom: 20px;
  opacity: 0.3;
}

.empty-text {
  font-size: 14px;
  text-align: center;
  max-width: 400px;
  line-height: 1.6;
  margin: 0;
}

/* 报告内容动画 */
.report-content > * {
  animation: fadeInUp 0.5s ease forwards;
  opacity: 0;
}

@keyframes fadeInUp {
  from {
    opacity: 0;
    transform: translateY(12px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

/* 综合评分卡片 */
.overall-score-card {
  padding: 32px;
}

.overall-score-layout {
  display: flex;
  align-items: center;
  gap: 48px;
}

.score-ring-wrapper {
  flex-shrink: 0;
}

.score-ring {
  position: relative;
  width: 180px;
  height: 180px;
}

.score-ring svg {
  width: 100%;
  height: 100%;
}

.score-progress {
  transition: stroke-dasharray 1.2s ease-out;
}

.score-content {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  text-align: center;
}

.score-number {
  font-size: 48px;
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

.overall-info {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.grade-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 56px;
  height: 32px;
  border-radius: 6px;
  font-size: 16px;
  font-weight: 800;
  font-family: 'SF Mono', 'Fira Code', monospace;
  letter-spacing: 1px;
}

.grade-a {
  background: rgba(34, 197, 94, 0.15);
  color: #22c55e;
  border: 1px solid rgba(34, 197, 94, 0.3);
}

.grade-bb {
  background: rgba(234, 179, 8, 0.15);
  color: #eab308;
  border: 1px solid rgba(234, 179, 8, 0.3);
}

.grade-b {
  background: rgba(239, 68, 68, 0.15);
  color: #ef4444;
  border: 1px solid rgba(239, 68, 68, 0.3);
}

.summary-text {
  font-size: 15px;
  color: var(--text-secondary);
  line-height: 1.6;
  margin: 0;
}

.meta-row {
  display: flex;
  gap: 20px;
  flex-wrap: wrap;
}

.meta-item {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-secondary);
  opacity: 0.7;
}

/* 行布局 */
.section-row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.section-row.two-col {
  grid-template-columns: 1fr 1fr;
}

/* 维度分析 */
.dimensions-card {
  padding: 20px;
}

.dimensions-card .card-header {
  margin-bottom: 16px;
}

.dimensions-card .card-header h3 {
  margin: 0;
  font-size: 16px;
  color: var(--text-primary);
}

.dimensions-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.dimension-item {
  animation: fadeInUp 0.5s ease forwards;
  opacity: 0;
}

.dim-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.dim-icon-wrapper {
  width: 28px;
  height: 28px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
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

.dim-name {
  flex: 1;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.dim-score {
  font-size: 18px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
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

.dim-progress-track {
  height: 5px;
  background: rgba(255, 255, 255, 0.04);
  border-radius: 3px;
  overflow: hidden;
  margin-bottom: 6px;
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

/* 雷达图 */
.radar-card {
  padding: 20px;
}

.radar-card .card-header {
  margin-bottom: 8px;
}

.radar-card .card-header h3 {
  margin: 0;
  font-size: 16px;
  color: var(--text-primary);
}

.radar-chart {
  height: 360px;
  width: 100%;
}

/* 优势与不足 */
.strengths-card,
.weaknesses-card {
  padding: 20px;
}

.strengths-card .card-header h3,
.weaknesses-card .card-header h3 {
  margin: 0;
  font-size: 16px;
  color: var(--text-primary);
  display: flex;
  align-items: center;
  gap: 8px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

.dot.green {
  background: #22c55e;
  box-shadow: 0 0 6px rgba(34, 197, 94, 0.4);
}

.dot.red {
  background: #ef4444;
  box-shadow: 0 0 6px rgba(239, 68, 68, 0.4);
}

.insight-list {
  list-style: none;
  padding: 0;
  margin: 16px 0 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.insight-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.5;
  padding: 10px 12px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
  border: 1px solid var(--border-color);
}

.insight-icon {
  flex-shrink: 0;
  margin-top: 2px;
  font-size: 16px;
}

.strength-icon {
  color: #22c55e;
}

.weakness-icon {
  color: #ef4444;
}

.insight-empty {
  font-size: 13px;
  color: var(--text-secondary);
  opacity: 0.5;
  list-style: none;
  padding: 20px 0;
  text-align: center;
}

/* 投资建议 */
.suggestion-card {
  padding: 24px;
}

.suggestion-card .card-header {
  margin-bottom: 20px;
}

.suggestion-card .card-header h3 {
  margin: 0;
  font-size: 16px;
  color: var(--text-primary);
}

.suggestion-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.recommendation-row {
  display: flex;
  justify-content: center;
}

.recommendation-badge {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 32px;
  border-radius: 12px;
  font-size: 20px;
  font-weight: 700;
}

.rec-buy {
  background: rgba(34, 197, 94, 0.12);
  color: #22c55e;
  border: 1px solid rgba(34, 197, 94, 0.25);
}

.rec-hold {
  background: rgba(79, 142, 255, 0.12);
  color: #4f8eff;
  border: 1px solid rgba(79, 142, 255, 0.25);
}

.rec-caution {
  background: rgba(234, 179, 8, 0.12);
  color: #eab308;
  border: 1px solid rgba(234, 179, 8, 0.25);
}

.rec-sell {
  background: rgba(239, 68, 68, 0.12);
  color: #ef4444;
  border: 1px solid rgba(239, 68, 68, 0.25);
}

.suggestion-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

.suggestion-item {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px;
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid var(--border-color);
  border-radius: 10px;
}

.suggestion-label {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
}

.suggestion-value {
  font-size: 14px;
  color: var(--text-primary);
  font-weight: 600;
  line-height: 1.4;
}

.risk-warning {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 14px 16px;
  background: rgba(234, 179, 8, 0.06);
  border: 1px solid rgba(234, 179, 8, 0.15);
  border-radius: 10px;
  font-size: 12px;
  color: #eab308;
  line-height: 1.6;
}

.risk-warning .el-icon {
  flex-shrink: 0;
  margin-top: 2px;
}

/* 分享按钮区域 */
.share-section {
  display: flex;
  justify-content: center;
  gap: 16px;
  padding: 12px 0 20px;
}

.share-btn {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 24px;
  border-radius: 8px;
  font-size: 14px;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--border-color);
  transition: all 0.3s ease;
}

.share-btn:hover {
  color: var(--text-primary);
  background: rgba(255, 255, 255, 0.08);
  border-color: rgba(255, 255, 255, 0.12);
}

.print-btn:hover {
  color: var(--accent-color);
  border-color: rgba(79, 142, 255, 0.3);
}

/* 卡片通用 */
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

/* 响应式 */
@media (max-width: 1200px) {
  .section-row {
    grid-template-columns: 1fr;
  }

  .suggestion-grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .overall-score-layout {
    flex-direction: column;
    align-items: center;
    text-align: center;
    gap: 24px;
  }

  .overall-info {
    align-items: center;
  }

  .fund-header {
    flex-direction: column;
    align-items: flex-start;
  }

  .generate-btn {
    width: 100%;
    justify-content: center;
  }
}

/* 打印样式 */
@media print {
  .nav-header,
  .fund-header-card,
  .share-section {
    display: none !important;
  }

  .fund-diagnosis-page {
    background: #fff !important;
  }

  .card {
    background: #fff !important;
    border: 1px solid #ddd !important;
    break-inside: avoid;
  }

  * {
    color: #333 !important;
    -webkit-text-fill-color: #333 !important;
  }
}
</style>