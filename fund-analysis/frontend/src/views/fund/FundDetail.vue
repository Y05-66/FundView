<!--
  FundDetail - 基金详情页面，展示基金全方位信息与交易操作

  主要功能：
  - NAV净值走势图（支持多周期切换），收益率/风险指标/夏普比率等分析
  - 持仓明细、基金经理信息、实时估值与买入/卖出操作
  - 关联功能入口：健康评分、风格漂移、诊断、定投回测
  - 数据来源：GET /api/v1/funds/{code}, /api/v1/funds/{code}/nav, /analysis/**
-->
<template>
  <div class="page-container fund-detail-page">
    <!-- 面包屑 -->
    <PageBreadcrumb />

    <!-- Header -->
    <div class="detail-header">
      <div class="header-left">
        <el-button link @click="router.back()" class="back-btn">
          <el-icon><ArrowLeft /></el-icon> 返回
        </el-button>
        <div class="fund-title-info">
          <h2 class="fund-title">{{ fundInfo?.fundName || '基金详情' }}</h2>
          <div class="fund-tags" v-if="fundInfo">
            <span class="type-badge" :class="'type-' + fundInfo.fundType">{{ fundInfo.fundTypeName }}</span>
            <span class="sub-type-badge" v-if="fundInfo.fundSubType">{{ fundInfo.fundSubType }}</span>
          </div>
        </div>
      </div>
      <div class="header-right">
        <el-button v-if="!isWatchlisted" type="primary" size="small" @click="toggleWatchlist">
          <el-icon><Star /></el-icon> 加自选
        </el-button>
      </div>
    </div>

    <!-- Tab Navigation -->
    <div class="detail-tabs">
      <div v-for="tab in tabs" :key="tab.key"
           class="tab-item" :class="{ active: activeTab === tab.key }"
           @click="activeTab = tab.key">
        {{ tab.label }}
      </div>
    </div>

    <div v-loading="loading" class="detail-content">
      <!-- 概览 Tab -->
      <div v-show="activeTab === 'overview'">

      <!-- Real-time Estimate Banner
           提示：自动更新数据已隐藏（仅后台运行），保留 fetchEstimate 供买入/定投等业务逻辑使用。
      <div class="estimate-banner" v-if="estimate && estimate.dailyReturn">
        <div class="estimate-status">
          <span v-if="preMarketEstimate && preMarketEstimate.sessionType === 'PRE_MARKET'" class="status-badge pre-market">美股盘前估值</span>
          <span v-else-if="preMarketEstimate && preMarketEstimate.sessionType === 'AFTER_HOURS'" class="status-badge after-hours">美股盘后估值</span>
          <span v-else-if="preMarketEstimate && preMarketEstimate.sessionType === 'AUCTION'" class="status-badge auction">A股集合竞价估值</span>
          <span v-else-if="preMarketEstimate && preMarketEstimate.sessionType === 'TRADING'" class="status-badge estimate">A股盘中估值</span>
          <span v-else-if="estimate.isEstimate === 'true'" class="status-badge estimate">实时估值</span>
          <span v-else-if="estimate.dataDate && estimate.dataDate !== today" class="status-badge date">{{ formatDate(estimate.dataDate) }} 净值</span>
          <span v-else class="status-badge actual">实际净值</span>
        </div>
        <div class="estimate-grid">
          <div class="estimate-item">
            <div class="estimate-label">{{ preMarketEstimate ? (preMarketEstimate.sessionLabel || '盘前') + '涨幅' : (estimate.isEstimate === 'true' ? '估值涨幅' : '涨幅') }}</div>
            <div class="estimate-value" :class="Number(preMarketEstimate ? preMarketEstimate.estimateReturn : estimate.dailyReturn) >= 0 ? 'text-rise' : 'text-fall'">
              {{ formatEstimateReturn(preMarketEstimate ? preMarketEstimate.estimateReturn : estimate.dailyReturn) }}
            </div>
          </div>
          <div class="estimate-item">
            <div class="estimate-label">最新净值</div>
            <div class="estimate-value nav-value">{{ estimate.nav || '-' }}</div>
          </div>
          <div class="estimate-item">
            <div class="estimate-label">更新时间</div>
            <div class="estimate-value time-value">{{ preMarketEstimate ? preMarketEstimate.updateTime : estimate.updateTime || '-' }}</div>
          </div>
        </div>
      </div>
      -->

      <!-- 基本信息骨架屏 -->
      <SkeletonLoader v-if="!infoLoaded" type="card" :rows="4" :line-widths="['40%', '60%', '50%', '70%']" />

      <!-- Basic Info Card -->
      <!-- 基本信息卡片 -->
      <div class="card dark-card info-card" v-if="fundInfo">
        <div class="info-grid">
          <div class="info-main">
            <!-- 核心信息行 -->
            <div class="info-section">
              <div class="info-highlight-row">
                <div class="info-highlight-item">
                  <span class="highlight-label">基金代码</span>
                  <span class="highlight-value code">{{ fundInfo.fundCode }}</span>
                </div>
                <div class="info-highlight-item">
                  <span class="highlight-label">成立日期</span>
                  <span class="highlight-value date">{{ fundInfo.setupDate || '-' }}</span>
                </div>
                <div class="info-highlight-item">
                  <span class="highlight-label">净资产</span>
                  <span class="highlight-value asset">{{ fundInfo.netAsset ? Number(fundInfo.netAsset).toFixed(2) + ' 亿' : '-' }}</span>
                </div>
                <div class="info-highlight-item">
                  <span class="highlight-label">总份额</span>
                  <span class="highlight-value shares">{{ fundInfo.totalShares ? Number(fundInfo.totalShares).toFixed(2) + ' 亿' : '-' }}</span>
                </div>
              </div>
            </div>

            <!-- 分割线 -->
            <div class="info-divider"></div>

            <!-- 详细信息网格 -->
            <div class="info-detail-grid">
              <div class="info-detail-item">
                <div class="detail-icon-wrapper icon-company">
                  <el-icon><OfficeBuilding /></el-icon>
                </div>
                <div class="detail-content">
                  <span class="detail-label">管理公司</span>
                  <span class="detail-value">{{ fundInfo.manageCompany || '-' }}</span>
                </div>
              </div>

              <div class="info-detail-item">
                <div class="detail-icon-wrapper icon-bank">
                  <el-icon><CreditCard /></el-icon>
                </div>
                <div class="detail-content">
                  <span class="detail-label">托管银行</span>
                  <span class="detail-value">{{ fundInfo.custodian || '-' }}</span>
                </div>
              </div>

              <div class="info-detail-item">
                <div class="detail-icon-wrapper icon-fee">
                  <el-icon><Tickets /></el-icon>
                </div>
                <div class="detail-content">
                  <span class="detail-label">管理费率</span>
                  <span class="detail-value fee">{{ formatFee(fundInfo.manageFeeRate) }}</span>
                </div>
              </div>

              <div class="info-detail-item">
                <div class="detail-icon-wrapper icon-fee">
                  <el-icon><Document /></el-icon>
                </div>
                <div class="detail-content">
                  <span class="detail-label">托管费率</span>
                  <span class="detail-value fee">{{ formatFee(fundInfo.custodianFeeRate) }}</span>
                </div>
              </div>

              <div class="info-detail-item">
                <div class="detail-icon-wrapper icon-purchase">
                  <el-icon><ShoppingCart /></el-icon>
                </div>
                <div class="detail-content">
                  <span class="detail-label">申购费率</span>
                  <span class="detail-value fee">{{ formatFee(fundInfo.purchaseFeeRate) }}</span>
                </div>
              </div>
            </div>
          </div>

          <!-- 健康度评分卡片 -->
          <div class="info-score" v-if="healthScore" @click="goHealth">
            <div class="score-header">
              <span class="score-label">健康度</span>
              <el-tag :type="getGradeTagType(healthScore.grade)" size="small" effect="dark" class="grade-tag">
                {{ healthScore.grade }}
              </el-tag>
            </div>
            <div class="score-ring-wrapper">
              <div class="score-ring">
                <svg viewBox="0 0 120 120">
                  <!-- 背景圆环 -->
                  <circle cx="60" cy="60" r="50" fill="none" style="stroke: rgba(var(--ink-rgb), 0.04)" stroke-width="8"/>
                  <!-- 进度圆环 -->
                  <circle cx="60" cy="60" r="50" fill="none" stroke="url(#scoreGrad)" stroke-width="8"
                    stroke-linecap="round"
                    :stroke-dasharray="`${(healthScore.totalScore / 100) * 314} 314`"
                    transform="rotate(-90 60 60)"
                    class="score-progress"/>
                  <defs>
                    <linearGradient id="scoreGrad" x1="0%" y1="0%" x2="100%" y2="0%">
                      <stop offset="0%" style="stop-color: #4f8eff"/>
                      <stop offset="50%" style="stop-color: #a855f7"/>
                      <stop offset="100%" style="stop-color: #ec4899"/>
                    </linearGradient>
                  </defs>
                </svg>
                <div class="score-content">
                  <span class="score-number">{{ healthScore.totalScore }}</span>
                  <span class="score-unit">分</span>
                </div>
              </div>
            </div>
            <div class="score-footer">
              <span class="score-hint">点击查看详情 →</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 基金经理卡片 -->
      <div class="card dark-card manager-card" v-if="fundInfo?.managers && fundInfo.managers.length > 0">
        <div class="card-header">
          <h3>基金经理</h3>
          <span class="manager-count">{{ fundInfo.managers.length }} 位</span>
        </div>
        <div class="manager-list">
          <div v-for="manager in fundInfo.managers" :key="manager.managerId" class="manager-item"
               @click="manager.managerId && router.push(`/managers/${manager.managerId}`)">
            <div class="manager-avatar">
              <el-icon :size="24"><User /></el-icon>
            </div>
            <div class="manager-info">
              <div class="manager-name-row">
                <span class="manager-name">{{ manager.managerName }}</span>
                <el-tag v-if="manager.workYears" size="small" type="info">{{ manager.workYears }}年经验</el-tag>
              </div>
              <div class="manager-meta">
                <span v-if="manager.company" class="manager-company">{{ manager.company }}</span>
                <span v-if="manager.education" class="manager-education">{{ manager.education }}</span>
                <span v-if="manager.totalScale" class="manager-scale">管理规模 {{ Number(manager.totalScale).toFixed(2) }}亿</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 持仓管理卡片 -->
      <div class="card dark-card holding-manage-card" v-if="isWatchlisted">
        <div class="holding-manage-header">
          <div class="holding-manage-title">
            <el-icon><Wallet /></el-icon>
            <span>持仓管理</span>
          </div>
          <el-tag v-if="holdingStatus" :type="holdingStatusType" size="small" effect="dark">
            {{ holdingStatusText }}
          </el-tag>
        </div>

        <div class="holding-manage-content">
          <!-- 当前持仓信息 -->
          <div class="holding-info-row">
            <div class="holding-info-item">
              <span class="holding-info-label">持仓金额</span>
              <span class="holding-info-value">{{ currentHoldingAmount }}</span>
            </div>
            <div class="holding-info-item">
              <span class="holding-info-label">买入净值</span>
              <span class="holding-info-value">{{ currentHoldingNav }}</span>
            </div>
            <div class="holding-info-item">
              <span class="holding-info-label">当前市值</span>
              <span class="holding-info-value" :class="profitClass">{{ currentMarketValue }}</span>
            </div>
            <div class="holding-info-item">
              <span class="holding-info-label">持仓盈亏</span>
              <span class="holding-info-value" :class="profitClass">{{ holdingProfit }}</span>
            </div>
          </div>

          <!-- 操作按钮 -->
          <div class="holding-actions">
            <el-button type="primary" @click="showModifyHoldingDialog" class="action-btn">
              <el-icon><Edit /></el-icon>
              修改持仓
            </el-button>
            <el-button @click="showBuyDialog" class="action-btn buy-btn">
              <el-icon><ShoppingCart /></el-icon>
              买入
            </el-button>
            <el-button @click="handleAutoInvest" class="action-btn invest-btn">
              <el-icon><Timer /></el-icon>
              定投
            </el-button>
          </div>
        </div>

        <!-- 待确认记录 -->
        <div v-if="pendingPurchases.length > 0" class="pending-section">
          <div class="pending-header">
            <span class="pending-title">待确认买入</span>
            <el-tag type="warning" size="small">{{ pendingPurchases.length }} 笔</el-tag>
          </div>
          <div class="pending-list">
            <div v-for="item in pendingPurchases" :key="item.id" class="pending-item">
              <div class="pending-info">
                <span class="pending-amount">¥{{ Number(item.purchaseAmount).toLocaleString() }}</span>
                <span class="pending-date">{{ item.confirmDate }} 确认</span>
              </div>
              <el-button type="danger" link size="small" @click="handleCancelPurchase(item.id)">
                撤销
              </el-button>
            </div>
          </div>
        </div>

        <!-- 定投计划 -->
        <div v-if="autoInvestInfo" class="auto-invest-section">
          <div class="auto-invest-header">
            <span class="auto-invest-title">定投计划</span>
            <el-tag :type="autoInvestInfo.enabled ? 'success' : 'info'" size="small">
              {{ autoInvestInfo.enabled ? '运行中' : '已暂停' }}
            </el-tag>
          </div>
          <div class="auto-invest-content">
            <div class="auto-invest-info-row">
              <div class="auto-invest-item">
                <span class="auto-invest-label">定投金额</span>
                <span class="auto-invest-value">¥{{ Number(autoInvestInfo.amount).toLocaleString() }}</span>
              </div>
              <div class="auto-invest-item">
                <span class="auto-invest-label">定投频率</span>
                <span class="auto-invest-value">{{ getFrequencyText(autoInvestInfo.frequency) }}</span>
              </div>
              <div class="auto-invest-item" v-if="autoInvestInfo.lastDate">
                <span class="auto-invest-label">上次定投</span>
                <span class="auto-invest-value">{{ autoInvestInfo.lastDate }}</span>
              </div>
            </div>
            <div class="auto-invest-actions">
              <el-button size="small" @click="toggleAutoInvestStatus">
                {{ autoInvestInfo.enabled ? '暂停' : '恢复' }}
              </el-button>
              <el-button type="danger" size="small" @click="cancelAutoInvestPlan">
                删除计划
              </el-button>
            </div>
          </div>
        </div>
      </div>

      </div><!-- /overview -->

      <!-- 分析 Tab -->
      <div v-show="activeTab === 'analysis'">

      <!-- NAV Chart -->
      <div class="card dark-card chart-card">
        <div class="card-header">
          <h3>净值走势</h3>
          <div class="period-tabs">
            <span v-for="p in periods" :key="p.value" :class="['period-tab', { active: navPeriod === p.value }]" @click="navPeriod = p.value; fetchNav()">
              {{ p.label }}
            </span>
          </div>
        </div>
        <div v-show="navLoading || navFetching" class="chart-loading">
          <el-icon class="is-loading" :size="24"><Loading /></el-icon>
          <span class="loading-text">{{ navFetching ? '正在获取历史数据...' : '加载中...' }}</span>
        </div>
        <div v-show="!navLoading && !navFetching" ref="navChartRef" class="chart-container"></div>
      </div>

      <!-- Daily Return Table -->
      <div class="card dark-card">
        <div class="card-header">
          <h3>每日涨跌幅</h3>
          <div class="period-tabs">
            <span v-for="p in periods" :key="p.value" :class="['period-tab', { active: dailyPeriod === p.value }]" @click="dailyPeriod = p.value; fetchDailyReturns()">
              {{ p.label }}
            </span>
          </div>
        </div>
        <div v-if="dailyLoading || dailyFetching" class="table-loading">
          <el-icon class="is-loading" :size="20"><Loading /></el-icon>
          <span class="loading-text">{{ dailyFetching ? '正在获取历史数据...' : '加载中...' }}</span>
        </div>
        <el-table v-else ref="dailyTable" :data="dailyPaged" stripe style="width: 100%" max-height="400" class="daily-table">
          <el-table-column label="日期" width="100" align="center">
            <template #default="{ row }">
              <span class="date-cell">{{ row.navDate }}</span>
            </template>
          </el-table-column>
          <el-table-column label="单位净值" width="90">
            <template #default="{ row }">
              <span class="nav-cell">{{ row.unitNav }}</span>
            </template>
          </el-table-column>
          <el-table-column label="累计净值" width="90">
            <template #default="{ row }">
              <span class="nav-cell">{{ row.cumNav }}</span>
            </template>
          </el-table-column>
          <el-table-column label="日涨幅" width="90">
            <template #default="{ row }">
              <span :class="['return-cell', getColorClass(row.dailyReturn)]">{{ formatReturn(row.dailyReturn) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="涨幅" min-width="160">
            <template #default="{ row }">
              <div class="return-bar-wrapper">
                <div class="return-bar" :class="Number(row.dailyReturn) >= 0 ? 'bar-rise' : 'bar-fall'" :style="{ width: Math.min(Math.abs(Number(row.dailyReturn) || 0) * 8, 100) + '%' }"></div>
              </div>
            </template>
          </el-table-column>
        </el-table>
        <div v-if="!dailyLoading && !dailyFetching && dailyReturns.length > 0" class="daily-pagination">
          <el-pagination
            v-model:current-page="dailyPage"
            :page-size="dailyPageSize"
            :total="dailyReturns.length"
            layout="total, prev, pager, next"
            small
          />
        </div>
        <el-empty v-if="!dailyLoading && !dailyFetching && dailyReturns.length === 0" description="暂无涨跌数据" />
      </div>

      <!-- 收益/风险指标骨架屏 -->
      <div v-if="!analysisLoaded" class="metrics-grid">
        <SkeletonLoader type="card" :rows="6" :line-widths="['60%', '80%', '70%', '90%', '50%', '85%']" />
        <SkeletonLoader type="card" :rows="6" :line-widths="['60%', '80%', '70%', '90%', '50%', '85%']" />
      </div>

      <!-- Performance & Risk Metrics -->
      <div class="metrics-grid" v-if="analysisLoaded">
        <div class="card dark-card">
          <div class="card-header"><h3>收益分析</h3></div>
          <div v-if="analysisLoading" class="metrics-loading">
            <el-icon class="is-loading" :size="20"><Loading /></el-icon>
            <span class="loading-text">计算中...</span>
          </div>
          <div v-else-if="performance" class="metrics-content">
            <div class="metric-row" v-for="item in performanceItems" :key="item.key">
              <span class="metric-label">{{ item.label }}</span>
              <span :class="['metric-value', getColorClass(performance[item.key])]">{{ formatReturn(performance[item.key]) }}</span>
            </div>
          </div>
        </div>
        <div class="card dark-card">
          <div class="card-header"><h3>风险指标</h3></div>
          <div v-if="riskMetrics" class="metrics-content">
            <div class="metric-row">
              <span class="metric-label">年化波动率</span>
              <span class="metric-value">{{ riskMetrics.volatility }}%</span>
            </div>
            <div class="metric-row">
              <span class="metric-label">最大回撤</span>
              <span class="metric-value text-fall">{{ riskMetrics.maxDrawdown }}%</span>
            </div>
            <div class="metric-row">
              <span class="metric-label">夏普比率</span>
              <span class="metric-value">{{ riskMetrics.sharpeRatio }}</span>
            </div>
            <div class="metric-row">
              <span class="metric-label">Beta</span>
              <span class="metric-value">{{ riskMetrics.beta }}</span>
            </div>
            <div class="metric-row">
              <span class="metric-label">Alpha</span>
              <span :class="['metric-value', getColorClass(riskMetrics.alpha)]">{{ riskMetrics.alpha }}%</span>
            </div>
            <div class="metric-row">
              <span class="metric-label">风险评级</span>
              <span class="metric-value">
                <span :class="['risk-badge', 'risk-' + riskMetrics.riskRating?.toLowerCase()]">{{ riskMetrics.riskRating }}</span>
                <span class="risk-desc">{{ riskMetrics.riskRatingDesc }}</span>
              </span>
            </div>
          </div>
        </div>
      </div>

      </div><!-- /analysis -->

      <!-- 持仓 Tab -->
      <div v-show="activeTab === 'holdings'">

      <!-- 持仓骨架屏 -->
      <SkeletonLoader v-if="!holdingsLoaded" type="list" :rows="5" />

      <!-- Holdings -->
      <div class="card dark-card" v-if="holdingsLoaded">
        <div class="card-header">
          <h3>持仓股票 <span class="holdings-count">Top 10</span></h3>
          <el-button size="small" @click="fetchHoldings" :loading="holdingsLoading" class="refresh-btn">
            <el-icon><Refresh /></el-icon> 刷新
          </el-button>
        </div>
        <div v-loading="holdingsLoading" class="holdings-grid">
          <div v-for="(row, index) in topHoldings" :key="row.stockCode"
               :class="['holding-card', index < 3 ? 'holding-top' : '']">
            <div class="holding-header-row">
              <span :class="['holding-rank', index < 3 ? 'rank-top' : '']">{{ index + 1 }}</span>
              <img :src="getStockLogoUrl(row.stockCode, row.stockName)" class="stock-logo" loading="lazy" @error="e => { e.target.onerror=null; e.target.src=getStockFallbackLogo(row.stockName) }" />
              <span class="holding-name">{{ row.stockName }}</span>
              <span class="holding-code">{{ row.stockCode }}</span>
              <span :class="['holding-market', 'market-' + row.stockMarket?.toLowerCase()]">{{ row.stockMarket }}</span>
            </div>
            <div class="holding-body-row">
              <div class="holding-stat">
                <span class="stat-label">现价</span>
                <span class="stat-value">{{ row.price || '-' }}</span>
              </div>
              <div class="holding-stat">
                <span class="stat-label">涨跌幅</span>
                <span :class="['stat-value', getColorClass(row.changePct)]">{{ formatStockChange(row.changePct) }}</span>
              </div>
              <div class="holding-stat">
                <span class="stat-label">涨跌额</span>
                <span :class="['stat-value', getColorClass(row.changeAmt)]">{{ row.changeAmt && row.changeAmt !== '-' ? (Number(row.changeAmt) >= 0 ? '+' : '') + Number(row.changeAmt).toFixed(2) : '-' }}</span>
              </div>
              <div class="holding-stat holding-ratio-stat">
                <span class="stat-label">占比</span>
                <span class="stat-value ratio-value">{{ row.holdingRatio ? Number(row.holdingRatio).toFixed(2) + '%' : '-' }}</span>
                <div class="ratio-bar-wrapper">
                  <div class="ratio-bar" :style="{ width: (Number(row.holdingRatio) || 0) + '%' }"></div>
                </div>
              </div>
            </div>
          </div>
        </div>
        <el-empty v-if="!holdingsLoading && holdings.length === 0" description="暂无持仓数据">
          <el-button type="primary" size="small" @click="collectFundHoldings">采集持仓数据</el-button>
        </el-empty>
      </div>

      <!-- 持仓行业分布 -->
      <div class="card dark-card" v-if="holdings.length > 0">
        <div class="card-header">
          <h3>持仓分布</h3>
          <span class="holding-count">Top {{ Math.min(holdings.length, 10) }} 持仓</span>
        </div>
        <div class="allocation-content">
          <div ref="allocationChartRef" class="allocation-chart"></div>
          <div class="allocation-legend">
            <div v-for="(item, index) in topHoldings" :key="item.stockCode" class="legend-item">
              <span class="legend-dot" :style="{ background: COLORS[index % COLORS.length] }"></span>
              <span class="legend-name">{{ item.stockName }}</span>
              <span class="legend-value">{{ Number(item.holdingRatio).toFixed(2) }}%</span>
            </div>
          </div>
        </div>
      </div>

      </div><!-- /holdings -->

      <!-- 分析 Tab (续) -->
      <div v-show="activeTab === 'analysis'">

      <!-- Historical Percentile -->
      <div class="card dark-card" v-if="percentileData">
        <div class="card-header">
          <h3>历史分位数</h3>
          <span class="percentile-period">近{{ percentileData.days }}天</span>
        </div>
        <div class="percentile-content">
          <div class="percentile-main">
            <div class="percentile-ring">
              <svg viewBox="0 0 120 120" class="percentile-svg">
                <circle cx="60" cy="60" r="50" fill="none" style="stroke: rgba(var(--ink-rgb), 0.06)" stroke-width="10"/>
                <circle cx="60" cy="60" r="50" fill="none" :stroke="percentileColor" stroke-width="10"
                  :stroke-dasharray="percentileDasharray" stroke-dashoffset="0"
                  transform="rotate(-90 60 60)" stroke-linecap="round"/>
              </svg>
              <div class="percentile-center">
                <span class="percentile-value">{{ percentileData.percentile }}%</span>
                <span class="percentile-label">分位</span>
              </div>
            </div>
            <div class="percentile-desc">
              <p>当前净值位于近{{ percentileData.days }}天的 <strong>{{ percentileData.percentile }}%</strong> 分位</p>
              <p class="percentile-hint">
                {{ percentileData.percentile < 30 ? '处于历史低位，可能是较好的买入时机' :
                   percentileData.percentile > 70 ? '处于历史高位，注意风险' :
                   '处于历史中位水平' }}
              </p>
            </div>
          </div>
          <div class="percentile-stats">
            <div class="stat-item">
              <span class="stat-label">当前净值</span>
              <span class="stat-value">{{ percentileData.currentNav }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-label">历史最低</span>
              <span class="stat-value text-fall">{{ percentileData.minNav }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-label">历史均值</span>
              <span class="stat-value">{{ percentileData.avgNav }}</span>
            </div>
            <div class="stat-item">
              <span class="stat-label">历史最高</span>
              <span class="stat-value text-rise">{{ percentileData.maxNav }}</span>
            </div>
          </div>
        </div>
      </div>

      <!-- Drawdown Chart -->
      <div class="card dark-card chart-card">
        <div class="card-header">
          <h3>回撤走势</h3>
          <div class="period-tabs">
            <span v-for="p in drawdownPeriods" :key="p.value" :class="['period-tab', { active: drawdownPeriod === p.value }]" @click="drawdownPeriod = p.value; fetchDrawdown()">
              {{ p.label }}
            </span>
          </div>
        </div>
        <div ref="drawdownChartRef" class="chart-container"></div>
      </div>

      </div><!-- /analysis -->

      <!-- 工具 Tab -->
      <div v-show="activeTab === 'tools'">

      <!-- 风格漂移 + 业绩归因 + 持仓穿透 + 基金诊断 快捷入口 -->
      <div class="quick-entry-grid">
        <div class="card dark-card dca-entry" @click="router.push(`/funds/${code}/diagnosis`)">
          <div class="dca-entry-content">
            <div class="dca-entry-icon" style="background: rgba(250,173,20,0.15); color: #faad14;">
              <span style="font-size: 20px;">📋</span>
            </div>
            <div class="dca-entry-info">
              <h4>基金诊断</h4>
              <p>一键生成诊断报告</p>
            </div>
            <el-icon class="dca-entry-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
        <div class="card dark-card dca-entry" @click="router.push(`/funds/${code}/style-drift`)">
          <div class="dca-entry-content">
            <div class="dca-entry-icon" style="background: rgba(168,85,247,0.15); color: #a855f7;">
              <span style="font-size: 20px;">🔄</span>
            </div>
            <div class="dca-entry-info">
              <h4>风格漂移</h4>
              <p>检测基金投资风格变化</p>
            </div>
            <el-icon class="dca-entry-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
        <div class="card dark-card dca-entry" @click="router.push(`/funds/${code}/attribution`)">
          <div class="dca-entry-content">
            <div class="dca-entry-icon" style="background: rgba(79,142,255,0.15); color: #4f8eff;">
              <span style="font-size: 20px;">📊</span>
            </div>
            <div class="dca-entry-info">
              <h4>业绩归因</h4>
              <p>分析超额收益来源</p>
            </div>
            <el-icon class="dca-entry-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
        <div class="card dark-card dca-entry" @click="router.push(`/funds/${code}/holdings/penetration`)">
          <div class="dca-entry-content">
            <div class="dca-entry-icon" style="background: rgba(20,184,166,0.15); color: #14b8a6;">
              <span style="font-size: 20px;">🔍</span>
            </div>
            <div class="dca-entry-info">
              <h4>持仓穿透</h4>
              <p>底层持仓深度分析</p>
            </div>
            <el-icon class="dca-entry-arrow"><ArrowRight /></el-icon>
          </div>
        </div>
      </div>

      <!-- 定投计算器入口 -->
      <div class="card dark-card dca-entry" @click="router.push(`/dca-calculator/${code}`)">
        <div class="dca-entry-content">
          <div class="dca-entry-icon">
            <el-icon :size="24"><Timer /></el-icon>
          </div>
          <div class="dca-entry-info">
            <h4>定投计算器</h4>
            <p>模拟定投收益，测算历史回报</p>
          </div>
          <el-icon class="dca-entry-arrow"><ArrowRight /></el-icon>
        </div>
      </div>

      <!-- Similar Funds -->
      <div class="card dark-card" v-if="similarFunds.length > 0">
        <div class="card-header">
          <h3>同类基金推荐</h3>
        </div>
        <div class="similar-funds-grid">
          <div v-for="fund in similarFunds" :key="fund.fundCode" class="similar-fund-card"
               @click="router.push(`/funds/${fund.fundCode}`)">
            <div class="similar-fund-header">
              <span class="similar-fund-code">{{ fund.fundCode }}</span>
              <span :class="['similar-fund-return', getColorClass(fund.dailyReturn)]">
                {{ formatReturn(fund.dailyReturn) }}
              </span>
            </div>
            <div class="similar-fund-name">{{ fund.fundName }}</div>
            <div class="similar-fund-meta">
              <span class="similar-fund-asset">{{ fund.netAsset ? Number(fund.netAsset).toFixed(2) + '亿' : '-' }}</span>
            </div>
          </div>
        </div>
      </div>

      </div><!-- /tools -->

    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onUnmounted, nextTick, h } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  getFundDetail, getFundNav, getPerformance, getRiskMetrics, getHealthScore, getBatchAnalysis,
  getFundHoldingsWithQuotes, getFundEstimate, getFundPreMarketEstimate, addToWatchlist, removeFromWatchlist, checkWatchlist,
  collectHoldings, getWatchlist, buyFund, cancelPurchase, getPendingPurchases, updateHolding,
  setAutoInvest, cancelAutoInvest, toggleAutoInvest,
  getPercentile, getSimilarFunds, getDrawdownData, getBenchmarkComparison
} from '@/api/fund'
import SkeletonLoader from '@/components/SkeletonLoader.vue'
import PageBreadcrumb from '@/components/PageBreadcrumb.vue'
import { invalidateCache } from '@/utils/cache'
import echarts from '@/utils/echarts'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowLeft, ArrowRight, Refresh, Star, Edit, Loading, Search,
  OfficeBuilding, CreditCard, Tickets, Document, ShoppingCart,
  Wallet, Timer
} from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const navLoading = ref(false)
const navFetching = ref(false)
const fundInfo = ref(null)
const performance = ref(null)
const riskMetrics = ref(null)
const healthScore = ref(null)
const navPeriod = ref('1m')
const navChartRef = ref(null)
let navChart = null

const holdings = ref([])
const holdingsLoading = ref(false)
const analysisLoading = ref(false)

// 骨架屏加载状态
const infoLoaded = ref(false)
const analysisLoaded = ref(false)
const holdingsLoaded = ref(false)
const percentileLoaded = ref(false)
const drawdownLoaded = ref(false)
const estimate = ref(null)
const preMarketEstimate = ref(null)
const isWatchlisted = ref(false)
/** 是否已登录（游客模式：公开浏览无需登录，个人化功能需登录） */
const isLoggedIn = computed(() => !!localStorage.getItem('token'))
let estimateTimer = null

// 持仓分布图
const COLORS = ['#f5484d', '#faad14', '#00c978', '#4f8eff', '#a855f7', '#ec4899', '#14b8a6', '#f97316', '#06b6d4', '#8b5cf6']
const allocationChartRef = ref(null)
let allocationChart = null

// Top 10 持仓
const topHoldings = computed(() => {
  return holdings.value.slice(0, 10)
})

// 持仓管理相关数据
const watchlistItem = ref(null)
const pendingPurchases = ref([])
const autoInvestInfo = ref(null)
const currentHoldingAmount = ref('-')
const currentHoldingNav = ref('-')
const currentMarketValue = ref('-')
const holdingProfit = ref('-')
const profitClass = ref('')
const holdingStatus = ref('')
const holdingStatusType = ref('info')
const holdingStatusText = ref('')

// 今天的日期，使用 computed 保证跨午夜自动更新
const today = computed(() => {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
})

const dailyPeriod = ref('1m')
const dailyReturns = ref([])
const dailyLoading = ref(false)
const dailyFetching = ref(false)
// 每日涨跌表前端分页：避免全量渲染 1825 行历史记录导致的卡顿
const dailyPage = ref(1)
const dailyPageSize = 100
const dailyPaged = computed(() => {
  const start = (dailyPage.value - 1) * dailyPageSize
  return dailyReturns.value.slice(start, start + dailyPageSize)
})
const dailyTable = ref(null)
// 翻页后回到表格顶部，避免停留在上一页的滚动位置
watch(dailyPage, () => {
  nextTick(() => {
    const wrapper = dailyTable.value?.$refs?.bodyWrapper
    if (wrapper) wrapper.scrollTop = 0
  })
})

// 新增功能数据
const percentileData = ref(null)
const similarFunds = ref([])
const drawdownPeriod = ref('1y')
const drawdownChartRef = ref(null)
let drawdownChart = null

const drawdownPeriods = [
  { value: '3m', label: '近3月' },
  { value: '6m', label: '近6月' },
  { value: '1y', label: '近1年' },
  { value: '3y', label: '近3年' }
]

const code = ref(route.params.code)

// Tab navigation
const activeTab = ref('overview')
const tabs = [
  { key: 'overview', label: '概览' },
  { key: 'analysis', label: '分析' },
  { key: 'holdings', label: '持仓' },
  { key: 'tools', label: '工具' }
]

// Resize charts when switching tabs to fix hidden container rendering
watch(activeTab, async () => {
  await nextTick()
  if (activeTab.value === 'analysis') {
    navChart?.resize()
    drawdownChart?.resize()
  } else if (activeTab.value === 'holdings') {
    allocationChart?.resize()
  }
})

// 监听路由参数变化，切换基金时重新加载数据
watch(() => route.params.code, (newCode) => {
  if (newCode && newCode !== code.value) {
    code.value = newCode
    // 重置状态
    infoLoaded.value = false
    analysisLoaded.value = false
    holdingsLoaded.value = false
    percentileLoaded.value = false
    drawdownLoaded.value = false

    // Tier 1: 立即加载核心数据
    fetchDetail()
    fetchEstimate()
    fetchAnalysis()

    // Tier 2: 延迟加载非关键数据
    setTimeout(() => {
      fetchNav()
      fetchDailyReturns()
      fetchHoldings()
      fetchPercentile()
      fetchSimilarFunds()
      fetchDrawdown()
      checkWatchlistStatus()
      fetchHoldingInfo()
    }, 100)
  }
})

const periods = [
  { value: '1m', label: '近1月' },
  { value: '3m', label: '近3月' },
  { value: '6m', label: '近6月' },
  { value: '1y', label: '近1年' },
  { value: 'all', label: '全部' }
]

const performanceItems = [
  { key: 'return1w', label: '近1周' },
  { key: 'return1m', label: '近1月' },
  { key: 'return3m', label: '近3月' },
  { key: 'return6m', label: '近6月' },
  { key: 'return1y', label: '近1年' },
  { key: 'annualizedReturn', label: '年化收益' }
]

const daysMap = { '1m': 30, '3m': 90, '6m': 180, '1y': 365, 'all': 1825 }

function getCssVar(name) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

function getStartDate() {
  const days = daysMap[navPeriod.value]
  const d = new Date()
  d.setDate(d.getDate() - days)
  return d.toISOString().split('T')[0]
}

function getDailyStartDate() {
  const days = daysMap[dailyPeriod.value]
  const d = new Date()
  d.setDate(d.getDate() - days)
  return d.toISOString().split('T')[0]
}

async function fetchDetail() {
  loading.value = true
  try {
    fundInfo.value = await getFundDetail(code.value)
    infoLoaded.value = true
  } catch (e) {
    console.error(e)
    ElMessage.error('加载基金详情失败，请检查基金代码是否正确')
  }
  finally { loading.value = false }
}

async function fetchNav(retryCount = 0) {
  navLoading.value = true
  navFetching.value = retryCount > 0
  let navList = []
  let benchmarkData = null
  try {
    const params = { size: daysMap[navPeriod.value] || 5000, page: 1, startDate: getStartDate() }
    const [navRes, benchmarkRes] = await Promise.all([
      getFundNav(code.value, params),
      getBenchmarkComparison(code.value, navPeriod.value).catch(() => null)
    ])
    navList = (navRes.records || []).reverse()
    benchmarkData = benchmarkRes?.fundNav || null

    if (navList.length === 0 && retryCount === 0) {
      navFetching.value = true
      await new Promise(r => setTimeout(r, 3000))
      return fetchNav(1)
    }
  } catch (e) { console.error(e) }
  finally {
    navLoading.value = false
    navFetching.value = false
    await nextTick()
    if (navList.length > 0) {
      renderNavChart(navList, benchmarkData)
      // v-show 切换后需要重新调整图表大小
      if (navChart) navChart.resize()
    }
  }
}

async function fetchDailyReturns(retryCount = 0) {
  dailyLoading.value = true
  dailyFetching.value = retryCount > 0
  dailyPage.value = 1
  try {
    const days = daysMap[dailyPeriod.value]
    const params = { size: days || 5000, page: 1, startDate: getDailyStartDate() }
    const res = await getFundNav(code.value, params)
    dailyReturns.value = res.records || []

    if (dailyReturns.value.length === 0 && retryCount === 0) {
      dailyLoading.value = false
      dailyFetching.value = true
      await new Promise(r => setTimeout(r, 3000))
      return fetchDailyReturns(1)
    }
  } catch (e) { console.error(e) }
  finally {
    dailyLoading.value = false
    dailyFetching.value = false
  }
}

async function fetchAnalysis() {
  analysisLoading.value = true
  try {
    // 使用批量接口一次获取所有分析数据，避免多次API调用
    const batch = await getBatchAnalysis(code.value)
    performance.value = batch.performance
    riskMetrics.value = batch.risk
    healthScore.value = batch.healthScore
  } catch (e) {
    console.error('Batch analysis failed, falling back to sequential calls:', e)
    // 降级：串行请求
    try {
      const perf = await getPerformance(code.value)
      performance.value = perf
      const risk = await getRiskMetrics(code.value)
      riskMetrics.value = risk
      const health = await getHealthScore(code.value)
      healthScore.value = health
    } catch (e2) { console.error(e2) }
  }
  finally {
    analysisLoading.value = false
    analysisLoaded.value = true
  }
}

// 自动采集标记前缀（会话级：每只基金仅自动尝试一次，避免无持仓基金反复请求数据源）
const AUTO_COLLECT_KEY_PREFIX = 'fund_auto_collect_'
// 自动采集标记过期时间：24 小时内不重复自动采集，过期后允许再次尝试（数据源可能已更新）
const AUTO_COLLECT_TTL_MS = 24 * 60 * 60 * 1000

// 判断自动采集标记是否过期
function isAutoCollectExpired(code) {
  const ts = sessionStorage.getItem(AUTO_COLLECT_KEY_PREFIX + code)
  if (!ts) return true
  return (Date.now() - Number(ts)) > AUTO_COLLECT_TTL_MS
}

async function fetchHoldings() {
  holdingsLoading.value = true
  try {
    const res = await getFundHoldingsWithQuotes(code.value)
    // 未采集到持仓时自动采集，无需用户手动点击
    if ((!res || res.length === 0) && isAutoCollectExpired(code.value)) {
      try {
        const count = await collectHoldings(code.value)
        sessionStorage.setItem(AUTO_COLLECT_KEY_PREFIX + code.value, String(Date.now()))
        if (count > 0) {
          // 清除持仓缓存，获取最新数据
          invalidateCache(`/funds/${code.value}/holding-quotes`)
          invalidateCache(`/funds/${code.value}/holding`)
          const latest = await getFundHoldingsWithQuotes(code.value)
          if (latest && latest.length > 0) {
            holdings.value = latest
            await nextTick()
            renderAllocationChart()
            return
          }
        }
      } catch (e) {
        console.error('自动采集持仓失败', e)
      }
    }
    holdings.value = res || []
    // 渲染持仓分布图
    await nextTick()
    renderAllocationChart()
  } catch (e) { console.error(e) }
  finally {
    holdingsLoading.value = false
    holdingsLoaded.value = true
  }
}

function renderAllocationChart() {
  if (!allocationChartRef.value || holdings.value.length === 0) return
  if (allocationChart) allocationChart.dispose()
  allocationChart = echarts.init(allocationChartRef.value)

  const data = topHoldings.value.map((h, i) => ({
    name: h.stockName,
    value: Number(h.holdingRatio) || 0,
    itemStyle: { color: COLORS[i % COLORS.length] }
  }))

  // 计算其他持仓比例
  const topRatio = data.reduce((sum, d) => sum + d.value, 0)
  if (topRatio < 100) {
    data.push({
      name: '其他',
      value: 100 - topRatio,
      itemStyle: { color: 'rgba(255,255,255,0.1)' }
    })
  }

  allocationChart.setOption({
    tooltip: {
      trigger: 'item',
      formatter: '{b}: {d}%',
      backgroundColor: 'rgba(20,20,30,0.95)',
      textStyle: { color: '#e8e8f0' }
    },
    series: [{
      type: 'pie',
      radius: ['40%', '70%'],
      center: ['50%', '50%'],
      data,
      label: { show: false },
      emphasis: {
        label: { show: true, fontSize: 14, fontWeight: 'bold', color: '#e8e8f0' }
      }
    }]
  })
}

async function fetchEstimate() {
  try {
    const res = await getFundEstimate(code.value)
    if (res && res.fundCode) {
      estimate.value = res
    }
  } catch (e) { console.error(e) }

  // 同时获取盘前估值数据
  try {
    const preMarketRes = await getFundPreMarketEstimate(code.value)
    if (preMarketRes && preMarketRes.estimateReturn !== null && preMarketRes.sessionType !== 'CLOSED') {
      preMarketEstimate.value = preMarketRes
    } else {
      preMarketEstimate.value = null
    }
  } catch (e) {
    preMarketEstimate.value = null
  }
}

async function fetchPercentile() {
  try {
    const res = await getPercentile(code.value)
    percentileData.value = res
    percentileLoaded.value = true
  } catch (e) { console.error(e) }
}

async function fetchSimilarFunds() {
  try {
    const res = await getSimilarFunds(code.value)
    similarFunds.value = res || []
  } catch (e) { console.error(e) }
}

async function fetchDrawdown() {
  try {
    const daysMap = { '3m': 90, '6m': 180, '1y': 365, '3y': 1095 }
    const days = daysMap[drawdownPeriod.value] || 365
    const res = await getDrawdownData(code.value, days)
    renderDrawdownChart(res || [])
    drawdownLoaded.value = true
  } catch (e) { console.error(e) }
}

function renderDrawdownChart(data) {
  if (!drawdownChartRef.value || data.length === 0) return
  if (drawdownChart) {
    drawdownChart.dispose()
    drawdownChart = null
  }
  drawdownChart = echarts.init(drawdownChartRef.value)

  const dates = data.map(d => d.navDate)
  const values = data.map(d => Number(d.drawdown))

  drawdownChart.setOption({
    tooltip: {
      trigger: 'axis',
      formatter: '{b}<br/>回撤: {c}%',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.1)',
      textStyle: { color: '#e8e8f0', fontSize: 12 }
    },
    grid: { left: 50, right: 20, top: 20, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } }
    },
    yAxis: {
      type: 'value',
      axisLabel: { fontSize: 11, color: '#8b8b9e', formatter: '{value}%' },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } }
    },
    series: [{
      type: 'line',
      data: values,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: '#faad14', width: 1.5 },
      areaStyle: {
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: 'rgba(250,173,20,0.2)' },
          { offset: 1, color: 'rgba(250,173,20,0.01)' }
        ])
      }
    }]
  })
}

async function checkWatchlistStatus() {
  // 游客模式：未登录时跳过自选状态查询（公开浏览不应触发个人接口）
  if (!isLoggedIn.value) return
  try {
    const res = await checkWatchlist(code.value)
    isWatchlisted.value = res?.inWatchlist || false
  } catch (e) { /* ignore */ }
}

/** 游客模式下引导登录 */
function requireLogin() {
  router.push({ path: '/login', query: { redirect: route.fullPath } })
}

async function toggleWatchlist() {
  // 游客模式：自选属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    ElMessage.info('请先登录后添加自选')
    requireLogin()
    return
  }
  try {
    if (isWatchlisted.value) {
      await removeFromWatchlist(code.value)
      isWatchlisted.value = false
      ElMessage.success('已从自选中移除')
    } else {
      // 弹框输入模拟买入金额和选择买入时间
      let purchaseAmount = null
      let purchaseTimeType = 'before_15'
      try {
        await ElMessageBox({
          title: '添加到自选',
          message: h('div', [
            h('p', { style: 'margin:0 0 16px;color:var(--text-secondary);font-size:13px' }, '填写模拟买入金额，用于查看盈亏情况'),
            h('div', { style: 'margin-bottom:16px' }, [
              h('span', { style: 'color:var(--text-primary);font-size:13px;display:block;margin-bottom:8px' }, '买入金额（元）'),
              h('input', {
                id: 'purchase-amount-input',
                style: 'width:100%;padding:8px 12px;background:var(--bg-surface);border:1px solid var(--border-primary);border-radius:6px;color:var(--text-primary);font-size:14px;outline:none',
                placeholder: '例如：10000'
              })
            ]),
            h('div', { style: 'margin-bottom:8px' }, [
              h('span', { style: 'color:var(--text-primary);font-size:13px;display:block;margin-bottom:8px' }, '买入时间'),
              h('div', { style: 'display:flex;gap:12px' }, [
                h('label', {
                  id: 'time-before',
                  style: 'flex:1;padding:10px;border:2px solid #4f8eff;border-radius:8px;text-align:center;cursor:pointer;background:rgba(79,142,255,0.1)',
                  onclick: function() {
                    purchaseTimeType = 'before_15'
                    document.getElementById('time-before').style.borderColor = '#4f8eff'
                    document.getElementById('time-before').style.background = 'rgba(79,142,255,0.1)'
                    document.getElementById('time-after').style.borderColor = 'var(--border-secondary)'
                    document.getElementById('time-after').style.background = 'transparent'
                  }
                }, [
                  h('div', { style: 'color:#4f8eff;font-size:14px;font-weight:600' }, '15:00 前'),
                  h('div', { style: 'color:var(--text-secondary);font-size:12px;margin-top:4px' }, '按当天净值')
                ]),
                h('label', {
                  id: 'time-after',
                  style: 'flex:1;padding:10px;border:2px solid var(--border-secondary);border-radius:8px;text-align:center;cursor:pointer;background:transparent',
                  onclick: function() {
                    purchaseTimeType = 'after_15'
                    document.getElementById('time-after').style.borderColor = '#4f8eff'
                    document.getElementById('time-after').style.background = 'rgba(79,142,255,0.1)'
                    document.getElementById('time-before').style.borderColor = 'var(--border-secondary)'
                    document.getElementById('time-before').style.background = 'transparent'
                  }
                }, [
                  h('div', { style: 'color:var(--text-primary);font-size:14px;font-weight:600' }, '15:00 后'),
                  h('div', { style: 'color:var(--text-secondary);font-size:12px;margin-top:4px' }, '按下个交易日净值')
                ])
              ])
            ])
          ]),
          confirmButtonText: '确定添加',
          cancelButtonText: '取消',
          beforeClose: (action, instance, done) => {
            if (action === 'confirm') {
              const input = document.getElementById('purchase-amount-input')
              const val = input ? input.value.trim() : ''
              if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
                ElMessage.warning('请输入有效的金额（大于0）')
                return
              }
              purchaseAmount = Number(val)
            }
            done()
          }
        })
      } catch {
        return // 用户取消
      }
      if (purchaseAmount == null) return
      const result = await addToWatchlist(code.value, purchaseAmount, purchaseTimeType)
      isWatchlisted.value = true
      const timeDesc = purchaseTimeType === 'before_15' ? '当天净值' : '下个交易日净值'

      // 构建成功提示信息
      let msg = `已添加到自选，模拟买入 ${purchaseAmount} 元，按${timeDesc}计算`
      if (result) {
        // 显示确认规则（T+1 或 T+2）
        if (result.confirmRule) {
          msg += `，${result.confirmRule}确认份额`
          if (result.fundTypeName) {
            msg += `（${result.fundTypeName}）`
          }
        }
        // 显示申购费
        if (result.fee > 0) {
          msg += `，申购费 ${result.fee} 元，实际投入 ${result.netAmount} 元`
        }
      }
      ElMessage.success(msg)
    }
  } catch (e) { ElMessage.error('操作失败') }
}

/**
 * 获取持仓管理信息
 */
async function fetchHoldingInfo() {
  // 游客模式：未登录时跳过持仓信息获取（个人化数据）
  if (!isLoggedIn.value) return
  try {
    // 清除缓存，确保获取最新数据
    invalidateCache('/users/watchlist')
    invalidateCache('/users/watchlist/estimates')

    const list = await getWatchlist()
    const item = list.find(f => f.fundCode === code.value)
    if (item) {
      watchlistItem.value = item
      currentHoldingAmount.value = item.purchaseAmount ? `¥${Number(item.purchaseAmount).toLocaleString()}` : '-'
      currentHoldingNav.value = item.purchaseNav || '-'

      // 计算当前市值和盈亏
      if (item.purchaseAmount && item.purchaseNav && estimate.value?.nav) {
        const currentNav = Number(estimate.value.nav)
        const purchaseNav = Number(item.purchaseNav)
        const purchaseAmount = Number(item.purchaseAmount)

        if (purchaseNav > 0 && currentNav > 0) {
          const marketValue = purchaseAmount * (currentNav / purchaseNav)
          const profit = marketValue - purchaseAmount
          const profitRate = (profit / purchaseAmount * 100).toFixed(2)

          currentMarketValue.value = `¥${marketValue.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
          holdingProfit.value = `${profit >= 0 ? '+' : ''}¥${profit.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })} (${profitRate}%)`
          profitClass.value = profit >= 0 ? 'text-rise' : 'text-fall'
        }
      }
    }

    // 始终获取待确认记录（无论 item 是否存在）
    await fetchPendingPurchases()

    // 获取定投信息（包括暂停状态的定投计划）
    if (item && item.autoInvestEnabled != null && item.autoInvestEnabled >= 0 && item.autoInvestAmount > 0) {
      autoInvestInfo.value = {
        enabled: item.autoInvestEnabled === 1,
        amount: item.autoInvestAmount,
        frequency: item.autoInvestFrequency || 'daily',
        lastDate: item.autoInvestLastDate
      }
    } else {
      autoInvestInfo.value = null
    }
  } catch (e) {
    console.error('获取持仓信息失败:', e)
  }
}

/**
 * 获取待确认的买入记录
 */
async function fetchPendingPurchases() {
  try {
    // 清除缓存，确保获取最新数据
    invalidateCache('/users/watchlist/pending')

    const list = await getPendingPurchases()
    pendingPurchases.value = list || []
  } catch (e) {
    console.error('获取待确认记录失败:', e)
  }
}

/**
 * 显示修改持仓对话框（直接生效）
 */
async function showModifyHoldingDialog() {
  // 游客模式：持仓修改属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  const currentAmount = watchlistItem.value?.purchaseAmount || ''

  const dialog = ElMessageBox({
    title: '修改持仓',
    showCancelButton: true,
    confirmButtonText: '确认',
    cancelButtonText: '取消',
    customClass: 'custom-dialog',
    message: h('div', { class: 'dialog-content' }, [
      h('div', { class: 'dialog-input-group' }, [
        h('label', { class: 'dialog-label' }, '持仓金额（元）'),
        h('input', {
          id: 'modifyAmount',
          type: 'number',
          value: currentAmount ? String(currentAmount) : '',
          placeholder: '请输入金额',
          class: 'dialog-input',
          oninput: function() {
            this.value = this.value.replace(/[^0-9.]/g, '').replace(/(\..*)\./g, '$1')
          }
        })
      ])
    ]),
    beforeClose: (action, instance, done) => {
      if (action === 'confirm') {
        const input = document.getElementById('modifyAmount')
        const val = input?.value || ''
        if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
          ElMessage.warning('请输入有效的金额')
          return
        }
        instance.confirmButtonLoading = true
        updateHolding(code.value, Number(val)).then(() => {
          ElMessage.success('持仓已更新')
          done()
          fetchHoldingInfo()
          fetchEstimate()
        }).catch(() => {
          ElMessage.error('更新失败')
          instance.confirmButtonLoading = false
        })
      } else {
        done()
      }
    }
  }).catch(() => {})
}

/**
 * 显示买入对话框（需要等待确认）
 */
async function showBuyDialog() {
  // 游客模式：模拟买入属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  let buyTimeType = 'before_15'

  const dialog = ElMessageBox({
    title: '买入基金',
    showCancelButton: true,
    confirmButtonText: '确认买入',
    cancelButtonText: '取消',
    customClass: 'custom-dialog',
    message: h('div', { class: 'dialog-content' }, [
      h('div', { class: 'dialog-input-group' }, [
        h('label', { class: 'dialog-label' }, '买入金额（元）'),
        h('input', {
          id: 'buyAmount',
          type: 'number',
          placeholder: '请输入金额',
          class: 'dialog-input',
          oninput: function() {
            this.value = this.value.replace(/[^0-9.]/g, '').replace(/(\..*)\./g, '$1')
          }
        })
      ]),
      h('div', { class: 'dialog-input-group' }, [
        h('label', { class: 'dialog-label' }, '买入时间'),
        h('select', {
          id: 'buyTimeType',
          class: 'dialog-select',
          onchange: function() {
            buyTimeType = this.value
          }
        }, [
          h('option', { value: 'before_15' }, '15:00 前（下个交易日确认）'),
          h('option', { value: 'after_15' }, '15:00 后（下下个交易日确认）')
        ])
      ])
    ]),
    beforeClose: (action, instance, done) => {
      if (action === 'confirm') {
        const input = document.getElementById('buyAmount')
        const val = input?.value || ''
        if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
          ElMessage.warning('请输入有效的金额')
          return
        }
        instance.confirmButtonLoading = true
        buyFund(code.value, Number(val), buyTimeType).then(result => {
          ElMessage.success(`买入成功，预计 ${result.confirmDate} 确认`)
          done()
          fetchHoldingInfo()
        }).catch(() => {
          ElMessage.error('买入失败')
          instance.confirmButtonLoading = false
        })
      } else {
        done()
      }
    }
  }).catch(() => {})
}

/**
 * 处理定投按钮点击
 */
async function handleAutoInvest() {
  // 游客模式：定投属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  showAutoInvestDialog()
}

/**
 * 显示定投设置对话框
 */
async function showAutoInvestDialog() {
  let frequency = 'daily'

  const dialog = ElMessageBox({
    title: '设置定投',
    showCancelButton: true,
    confirmButtonText: '开始定投',
    cancelButtonText: '取消',
    customClass: 'custom-dialog',
    message: h('div', { class: 'dialog-content' }, [
      h('div', { class: 'dialog-input-group' }, [
        h('label', { class: 'dialog-label' }, '定投金额（元）'),
        h('input', {
          id: 'investAmount',
          type: 'number',
          placeholder: '请输入每期定投金额',
          class: 'dialog-input',
          oninput: function() {
            this.value = this.value.replace(/[^0-9.]/g, '').replace(/(\..*)\./g, '$1')
          }
        })
      ]),
      h('div', { class: 'dialog-input-group' }, [
        h('label', { class: 'dialog-label' }, '定投频率'),
        h('select', {
          id: 'investFrequency',
          class: 'dialog-select',
          onchange: function() {
            frequency = this.value
          }
        }, [
          h('option', { value: 'daily' }, '每天'),
          h('option', { value: 'mon' }, '每周一'),
          h('option', { value: 'tue' }, '每周二'),
          h('option', { value: 'wed' }, '每周三'),
          h('option', { value: 'thu' }, '每周四'),
          h('option', { value: 'fri' }, '每周五')
        ])
      ]),
      h('div', { class: 'dialog-tip' }, '定投将在下一个交易日自动扣款（15:00前）')
    ]),
    beforeClose: (action, instance, done) => {
      if (action === 'confirm') {
        const input = document.getElementById('investAmount')
        const val = input?.value || ''
        if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
          ElMessage.warning('请输入有效的金额')
          return
        }
        instance.confirmButtonLoading = true
        setAutoInvest(code.value, Number(val), frequency).then(() => {
          ElMessage.success('定投计划已设置')
          done()
          fetchHoldingInfo()
        }).catch(() => {
          ElMessage.error('设置失败')
          instance.confirmButtonLoading = false
        })
      } else {
        done()
      }
    }
  }).catch(() => {})
}

/**
 * 撤销买入
 */
async function handleCancelPurchase(id) {
  // 游客模式：撤销买入属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  try {
    await ElMessageBox.confirm('确定要撤销这笔买入吗？撤销后资金将不计入账户资产。', '确认撤销', {
      confirmButtonText: '确认撤销',
      cancelButtonText: '取消',
      type: 'warning'
    })

    await cancelPurchase(id)
    ElMessage.success('已撤销')
    // 刷新持仓信息
    await fetchHoldingInfo()
  } catch (e) {
    if (e !== 'cancel' && e?.message !== 'cancel') {
      ElMessage.error(e?.response?.data?.message || '撤销失败，只能撤销待确认的买入')
    }
  }
}

/**
 * 获取定投频率文本
 */
function getFrequencyText(frequency) {
  const map = {
    'daily': '每天',
    'mon': '每周一',
    'tue': '每周二',
    'wed': '每周三',
    'thu': '每周四',
    'fri': '每周五'
  }
  return map[frequency] || frequency
}

/**
 * 切换定投状态（暂停/恢复）
 */
async function toggleAutoInvestStatus() {
  // 游客模式：定投属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  try {
    const wasEnabled = autoInvestInfo.value.enabled
    await toggleAutoInvest(code.value)
    ElMessage.success(wasEnabled ? '定投已暂停' : '定投已恢复')
    await fetchHoldingInfo()
  } catch (e) {
    ElMessage.error('操作失败')
  }
}

/**
 * 取消定投计划
 */
async function cancelAutoInvestPlan() {
  // 游客模式：定投属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  try {
    await ElMessageBox.confirm('确定要删除定投计划吗？删除后将不再自动扣款。', '确认删除', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning'
    })

    await cancelAutoInvest(code.value)
    ElMessage.success('定投计划已删除')
    await fetchHoldingInfo()
  } catch (e) {
    if (e !== 'cancel' && e?.message !== 'cancel') {
      ElMessage.error('删除失败')
    }
  }
}

/**
 * 持仓管理入口
 *
 * <p>显示操作菜单，用户可选择：</p>
 * <ul>
 *   <li>修改买入金额</li>
 *   <li>设置/修改定投计划</li>
 *   <li>暂停/恢复定投</li>
 *   <li>取消定投</li>
 * </ul>
 */
async function editPurchaseAmount() {
  // 游客模式：持仓管理属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  let currentAmount = ''
  let hasAutoInvest = false
  let autoInvestAmount = ''
  let autoInvestFreq = 'daily'

  // 获取当前自选信息
  try {
    const list = await getWatchlist()
    const item = list.find(f => f.fundCode === code.value)
    if (item?.purchaseAmount) currentAmount = String(item.purchaseAmount)
    if (item?.autoInvestEnabled === 1) {
      hasAutoInvest = true
      autoInvestAmount = item.autoInvestAmount ? String(item.autoInvestAmount) : ''
      autoInvestFreq = item.autoInvestFrequency || 'daily'
    }
  } catch { /* ignore */ }

  // 构建操作选项
  const options = ['修改买入金额', hasAutoInvest ? '修改定投计划' : '设置定投']
  if (hasAutoInvest) {
    options.push('暂停定投')
    options.push('取消定投')
  }
  options.push('关闭')

  // 显示操作菜单
  try {
    const { value } = await ElMessageBox({
      title: '持仓管理',
      message: h('div', { style: 'padding:8px 0' }, [
        h('p', { style: 'margin:0 0 16px;color:var(--text-secondary);font-size:13px' }, '请选择操作'),
        h('div', { style: 'display:flex;flex-direction:column;gap:8px' },
          options.map((opt, idx) =>
            h('div', {
              style: `padding:12px 16px;background:rgba(var(--ink-rgb),0.04);border:1px solid rgba(var(--ink-rgb),0.08);border-radius:8px;cursor:pointer;color:${idx === options.length - 1 ? 'var(--text-secondary)' : 'var(--text-primary)'};font-size:14px;text-align:center`,
              onclick: function() { this.setAttribute('data-selected', opt); document.querySelector('.el-message-box__close').click() }
            }, opt)
          )
        )
      ]),
      showCancelButton: false,
      showConfirmButton: false,
      customClass: 'edit-amount-dialog',
      distinguishCancelAndClose: true
    })
  } catch { /* 用户关闭 */ }

  // 获取用户选择的操作
  const selected = document.querySelector('[data-selected]')?.getAttribute('data-selected')
  if (!selected) return

  // 根据选择执行对应操作
  if (selected === '修改买入金额') {
    showEditAmountDialog(currentAmount)
  } else if (selected.includes('定投') && selected !== '暂停定投' && selected !== '取消定投') {
    showAutoInvestDialog(autoInvestAmount, autoInvestFreq)
  } else if (selected === '暂停定投') {
    toggleAutoInvestAction()
  } else if (selected === '取消定投') {
    cancelAutoInvestAction()
  }
}

/**
 * 显示修改买入金额对话框
 *
 * @param {string} currentAmount - 当前买入金额
 */
async function showEditAmountDialog(currentAmount) {
  let purchaseTimeType = 'before_15'
  try {
    await ElMessageBox({
      title: '修改持仓',
      message: h('div', [
        h('p', { style: 'margin:0 0 16px;color:var(--text-secondary);font-size:13px' }, '修改模拟买入金额，用于计算盈亏'),
        h('div', { style: 'margin-bottom:16px' }, [
          h('span', { style: 'color:var(--text-primary);font-size:13px;display:block;margin-bottom:8px' }, '买入金额（元）'),
          h('input', {
            id: 'editPurchaseAmount',
            type: 'text',
            value: currentAmount,
            placeholder: '例如：10000',
            style: 'width:100%;padding:8px 12px;background:var(--bg-surface);border:1px solid var(--border-primary);border-radius:6px;color:var(--text-primary);font-size:14px;outline:none',
            oninput: function() {
              this.value = this.value.replace(/[^0-9.]/g, '').replace(/(\..*)\./g, '$1')
            }
          })
        ]),
        h('div', { style: 'margin-bottom:8px' }, [
          h('span', { style: 'color:var(--text-primary);font-size:13px;display:block;margin-bottom:8px' }, '买入时间'),
          h('div', { style: 'display:flex;gap:12px' }, [
            h('label', {
              id: 'edit-time-before',
              style: 'flex:1;padding:10px;border:2px solid #4f8eff;border-radius:8px;text-align:center;cursor:pointer;background:rgba(79,142,255,0.1)',
              onclick: function() {
                purchaseTimeType = 'before_15'
                document.getElementById('edit-time-before').style.borderColor = '#4f8eff'
                document.getElementById('edit-time-before').style.background = 'rgba(79,142,255,0.1)'
                document.getElementById('edit-time-after').style.borderColor = 'var(--border-secondary)'
                document.getElementById('edit-time-after').style.background = 'transparent'
              }
            }, [
              h('div', { style: 'color:#4f8eff;font-size:14px;font-weight:600' }, '15:00 前'),
              h('div', { style: 'color:var(--text-secondary);font-size:12px;margin-top:4px' }, '按当天净值')
            ]),
            h('label', {
              id: 'edit-time-after',
              style: 'flex:1;padding:10px;border:2px solid var(--border-secondary);border-radius:8px;text-align:center;cursor:pointer;background:transparent',
              onclick: function() {
                purchaseTimeType = 'after_15'
                document.getElementById('edit-time-after').style.borderColor = '#4f8eff'
                document.getElementById('edit-time-after').style.background = 'rgba(79,142,255,0.1)'
                document.getElementById('edit-time-before').style.borderColor = 'var(--border-secondary)'
                document.getElementById('edit-time-before').style.background = 'transparent'
              }
            }, [
              h('div', { style: 'color:var(--text-primary);font-size:14px;font-weight:600' }, '15:00 后'),
              h('div', { style: 'color:var(--text-secondary);font-size:12px;margin-top:4px' }, '按下个交易日净值')
            ])
          ])
        ]),
        h('div', { id: 'editAmountError', style: 'color:#f56c6c;font-size:12px;display:none' }, '请输入有效的金额（大于0）')
      ]),
      showCancelButton: true,
      confirmButtonText: '保存',
      cancelButtonText: '取消',
      customClass: 'edit-amount-dialog',
      distinguishCancelAndClose: true,
      beforeClose: (action, instance, done) => {
        if (action === 'confirm') {
          const input = document.getElementById('editPurchaseAmount')
          const errEl = document.getElementById('editAmountError')
          const val = input?.value || ''
          if (!/^[1-9]\d*(\.\d{1,2})?$/.test(val)) {
            if (errEl) errEl.style.display = 'block'
            instance.confirmButtonLoading = false
            return
          }
          if (errEl) errEl.style.display = 'none'
          addToWatchlist(code.value, Number(val), purchaseTimeType).then(() => {
            const timeDesc = purchaseTimeType === 'before_15' ? '当天净值' : '下个交易日净值'
            ElMessage.success(`买入金额已更新为 ${Number(val)} 元，按${timeDesc}计算`)
            done()
          }).catch(() => {
            ElMessage.error('更新失败')
            instance.confirmButtonLoading = false
          })
        } else {
          done()
        }
      }
    })
    fetchEstimate()
  } catch { /* 用户取消 */ }
}

/**
 * 取消定投（需用户确认）
 */
async function cancelAutoInvestAction() {
  // 游客模式：定投属于个人化功能，需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  try {
    await ElMessageBox.confirm('确定要取消定投计划吗？', '取消定投', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
    await cancelAutoInvest(code.value)
    ElMessage.success('定投已取消')
  } catch { /* 用户取消 */ }
}

async function collectFundHoldings() {
  // 游客模式：持仓采集依赖自选持仓（个人化数据），需登录后使用
  if (!isLoggedIn.value) {
    requireLogin()
    return
  }
  try {
    const count = await collectHoldings(code.value)
    // 清除持仓缓存，确保获取最新数据
    invalidateCache(`/funds/${code.value}/holding-quotes`)
    invalidateCache(`/funds/${code.value}/holding`)
    // 立即刷新持仓数据
    await fetchHoldings()
    if (count > 0) {
      ElMessage.success(`已采集 ${count} 条持仓数据`)
    } else {
      ElMessage.warning('未采集到持仓数据：该基金可能无股票持仓（如货币/债券基金），或数据源暂无披露')
    }
  } catch (e) { ElMessage.error('采集失败') }
}

function renderNavChart(navList, benchmarkData) {
  if (!navChartRef.value || navList.length === 0) return
  // 如果图表实例已存在，先销毁再重新初始化，避免容器引用失效
  if (navChart) {
    navChart.dispose()
    navChart = null
  }
  navChart = echarts.init(navChartRef.value)
  const dates = navList.map(n => n.navDate)
  const values = navList.map(n => Number(n.unitNav))

  const isUp = values.length > 1 && values[values.length - 1] >= values[0]
  const lineColor = isUp ? '#f5484d' : '#00c978'

  const series = [{
    name: fundInfo.value?.fundName || '基金',
    type: 'line',
    data: values,
    smooth: true,
    symbol: 'none',
    lineStyle: { color: lineColor, width: 1.5 },
    areaStyle: {
      color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
        { offset: 0, color: isUp ? 'rgba(245,72,77,0.15)' : 'rgba(0,201,120,0.15)' },
        { offset: 1, color: isUp ? 'rgba(245,72,77,0.01)' : 'rgba(0,201,120,0.01)' }
      ])
    }
  }]

  // 添加基准对比线
  if (benchmarkData && benchmarkData.length > 0) {
    const benchmarkValues = benchmarkData.map(b => Number(b.value))
    series.push({
      name: '沪深300',
      type: 'line',
      data: benchmarkValues,
      smooth: true,
      symbol: 'none',
      lineStyle: { color: '#faad14', width: 1.5, type: 'dashed' }
    })
  }

  navChart.setOption({
    tooltip: {
      trigger: 'axis',
      backgroundColor: 'rgba(20, 20, 30, 0.95)',
      borderColor: 'rgba(255, 255, 255, 0.1)',
      textStyle: { color: '#e8e8f0', fontSize: 12 },
      borderWidth: 1,
      borderRadius: 4,
      padding: [8, 12]
    },
    legend: {
      data: series.map(s => s.name),
      textStyle: { color: '#8b8b9e', fontSize: 11 },
      top: 0,
      right: 0
    },
    grid: { left: 50, right: 20, top: 30, bottom: 30 },
    xAxis: {
      type: 'category',
      data: dates,
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      axisLine: { lineStyle: { color: 'rgba(255,255,255,0.06)' } },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'value',
      scale: true,
      axisLabel: { fontSize: 11, color: '#8b8b9e' },
      splitLine: { lineStyle: { color: 'rgba(255,255,255,0.04)' } },
      axisLine: { show: false },
      axisTick: { show: false }
    },
    series
  })
}

function formatReturn(val) {
  if (val == null) return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatFee(val) {
  if (val == null) return '-'
  return (Number(val) * 100).toFixed(2) + '%'
}

function formatStockChange(val) {
  if (!val || val === '-') return '-'
  const num = Number(val)
  return (num >= 0 ? '+' : '') + num.toFixed(2) + '%'
}

function formatEstimateReturn(val) {
  if (!val) return '-'
  return (Number(val) >= 0 ? '+' : '') + Number(val).toFixed(2) + '%'
}

function formatDate(dateStr) {
  if (!dateStr) return ''
  const date = new Date(dateStr)
  const month = date.getMonth() + 1
  const day = date.getDate()
  return `${month}/${day}`
}

function getColorClass(val) {
  if (val == null) return ''
  return Number(val) >= 0 ? 'text-rise' : 'text-fall'
}

// 股票Logo缓存（响应式）
const logoCache = ref({})
// Logo URL 版本号：后端图标修复/缓存策略变更后自增，强制浏览器绕过旧缓存重新拉取
const LOGO_URL_VERSION = 2

// 获取股票Logo URL（后端直接返回图片，成功或兜底SVG都有效）
function getStockLogoUrl(stockCode, stockName) {
  if (!stockCode) return ''
  // 缓存key带上名称，保证不同名称的兜底首字不同
  const cacheKey = stockName ? `${stockCode}_${stockName}` : stockCode
  // 如果已缓存，直接返回
  if (logoCache.value[cacheKey]) return logoCache.value[cacheKey]
  // 后端接口直接返回图片（成功=公司favicon，失败=首字SVG）
  const params = stockName ? `?name=${encodeURIComponent(stockName)}&v=${LOGO_URL_VERSION}` : `?v=${LOGO_URL_VERSION}`
  const url = `/api/v1/admin/stock-logo/${stockCode}${params}`
  logoCache.value = { ...logoCache.value, [cacheKey]: url }
  return url
}

// 生成公司名首字的彩色兜底Logo（纯前端备用）
function getStockFallbackLogo(name) {
  const colors = [
    '#f5484d', '#faad14', '#00c978', '#4f8eff', '#a855f7',
    '#ec4899', '#14b8a6', '#fa8c16', '#1890ff', '#722ed1'
  ]
  const ch = (name && name.length > 0) ? name.charAt(0) : '?'
  // 用字符的charCode来选颜色，保证同一只股票颜色固定
  const colorIdx = ch.charCodeAt(0) % colors.length
  const bg = colors[colorIdx]
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="32" height="32">
    <rect width="32" height="32" rx="6" fill="${bg}"/>
    <text x="16" y="22" text-anchor="middle" fill="#fff" font-size="16" font-weight="700" font-family="Arial,Helvetica,sans-serif">${ch}</text>
  </svg>`
  return 'data:image/svg+xml;base64,' + btoa(unescape(encodeURIComponent(svg)))
}

function getGradeClass(grade) {
  return 'grade-' + (grade || 'b').toLowerCase()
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

function goHealth() {
  router.push(`/health-score/${code.value}`)
}

function isUsStockFund() {
  if (!fundInfo.value?.fundName) return false
  const name = fundInfo.value.fundName
  return name.includes('美股') || name.includes('美国') || name.includes('纳斯达克') || name.includes('标普')
}

function isUsMarketOpen() {
  const now = new Date(new Date().toLocaleString('en-US', { timeZone: 'Asia/Shanghai' }))
  const hour = now.getHours()
  const minute = now.getMinutes()
  const day = now.getDay()
  if (day === 0 || day === 6) return false
  const timeNum = hour * 100 + minute
  return timeNum >= 2130 || timeNum <= 400
}

function startEstimateRefresh() {
  // 数据刷新由后台调度器处理，前端不主动轮询
  // 用户切换页面或手动操作时会自动获取最新数据
}

// 百分位计算属性
const percentileColor = computed(() => {
  if (!percentileData.value) return '#4f8eff'
  const p = percentileData.value.percentile
  if (p < 30) return '#00c978' // 低位绿色（机会）
  if (p > 70) return '#f5484d' // 高位红色（风险）
  return '#4f8eff' // 中位蓝色
})

const percentileDasharray = computed(() => {
  if (!percentileData.value) return '0 314'
  const p = percentileData.value.percentile
  const circumference = 2 * Math.PI * 50
  const filled = (p / 100) * circumference
  return `${filled} ${circumference}`
})

onMounted(() => {
  // Tier 1: 立即加载核心数据
  fetchDetail()
  fetchEstimate()
  fetchAnalysis()

  // Tier 2: 延迟加载非关键数据（下一个事件循环 tick）
  setTimeout(() => {
    fetchNav()
    fetchDailyReturns()
    fetchHoldings()
    fetchPercentile()
    fetchSimilarFunds()
    fetchDrawdown()
    checkWatchlistStatus()
    fetchHoldingInfo()
  }, 100)

  startEstimateRefresh()
  window.addEventListener('resize', handleResize)
})

/**
 * 窗口大小变化时重绘所有图表
 */
function handleResize() {
  navChart?.resize()
  drawdownChart?.resize()
  allocationChart?.resize()
}

onUnmounted(() => {
  if (estimateTimer) clearInterval(estimateTimer)
  window.removeEventListener('resize', handleResize)
  if (navChart) { navChart.dispose(); navChart = null }
  if (drawdownChart) { drawdownChart.dispose(); drawdownChart = null }
  if (allocationChart) { allocationChart.dispose(); allocationChart = null }
})
</script>

<style scoped>
/* 东方财富/同花顺专业金融风格 */
.fund-detail-page {
  --rise-color: var(--up-color, #f5484d);
  --fall-color: var(--down-color, #00c978);
  --text-primary: #e8e8f0;
  --text-secondary: #8b8b9e;
  --border-color: rgba(255, 255, 255, 0.06);
}

/* Header */
.detail-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
  padding: 12px 0;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.back-btn {
  font-size: 13px;
  color: var(--text-secondary);
}

.back-btn:hover {
  color: var(--text-primary);
}

.fund-title-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.fund-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0;
}

.fund-tags {
  display: flex;
  gap: 6px;
}

.type-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 3px;
  font-size: 11px;
  font-weight: 500;
}

.type-1 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
.type-2 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.type-3 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.type-4 { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }
.type-5 { background: rgba(168, 85, 247, 0.1); color: #a855f7; }
.type-6 { background: rgba(236, 72, 153, 0.1); color: #ec4899; }
.type-7 { background: rgba(20, 184, 166, 0.1); color: #14b8a6; }

.sub-type-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 3px;
  font-size: 11px;
  background: rgba(255, 255, 255, 0.06);
  color: var(--text-secondary);
}

/* Tab Navigation */
.detail-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 12px;
  padding: 4px;
  background: rgba(255, 255, 255, 0.03);
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.06);
}

.detail-tabs .tab-item {
  flex: 1;
  padding: 8px 16px;
  border-radius: 8px;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-secondary);
  text-align: center;
  cursor: pointer;
  transition: all 0.2s ease;
  user-select: none;
}

.detail-tabs .tab-item:hover {
  color: var(--text-primary);
  background: rgba(255, 255, 255, 0.04);
}

.detail-tabs .tab-item.active {
  color: var(--text-primary);
  background: rgba(79, 142, 255, 0.15);
  font-weight: 600;
  box-shadow: 0 1px 4px rgba(79, 142, 255, 0.1);
}

.detail-content {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

/* Estimate Banner */
.estimate-banner {
  background: rgba(79, 142, 255, 0.06);
  border: 1px solid rgba(79, 142, 255, 0.12);
  border-radius: 6px;
  padding: 16px 20px;
}

.estimate-status {
  text-align: center;
  margin-bottom: 12px;
}

.status-badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 3px;
  font-size: 11px;
  font-weight: 600;
}

.status-badge.estimate {
  background: rgba(250, 173, 20, 0.12);
  color: #faad14;
  border: 1px solid rgba(250, 173, 20, 0.2);
}

.status-badge.actual {
  background: rgba(var(--down-rgb, 0,201,120), 0.12);
  color: var(--down-color, #00c978);
  border: 1px solid rgba(var(--down-rgb, 0,201,120), 0.2);
}

.status-badge.date {
  background: rgba(79, 142, 255, 0.12);
  color: #4f8eff;
  border: 1px solid rgba(79, 142, 255, 0.2);
}

.status-badge.pre-market {
  background: rgba(168, 85, 247, 0.12);
  color: #a855f7;
  border: 1px solid rgba(168, 85, 247, 0.2);
}

.status-badge.after-hours {
  background: rgba(236, 72, 153, 0.12);
  color: #ec4899;
  border: 1px solid rgba(236, 72, 153, 0.2);
}

.status-badge.auction {
  background: rgba(245, 158, 11, 0.12);
  color: #f59e0b;
  border: 1px solid rgba(245, 158, 11, 0.2);
}

.estimate-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
}

.estimate-item {
  text-align: center;
}

.estimate-label {
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 4px;
}

.estimate-value {
  font-size: 20px;
  font-weight: 700;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.estimate-value.nav-value {
  color: var(--text-primary);
}

.estimate-value.time-value {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-secondary);
}

/* Info Card */
/* 基本信息卡片 */
.info-card {
  padding: 24px;
}

.info-grid {
  display: flex;
  gap: 24px;
}

.info-main {
  flex: 1;
}

/* 核心信息行 */
.info-section {
  margin-bottom: 0;
}

.info-highlight-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.info-highlight-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 12px 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.04);
}

.highlight-label {
  font-size: 11px;
  color: var(--text-secondary);
  font-weight: 500;
  text-transform: uppercase;
  letter-spacing: 0.5px;
}

.highlight-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.highlight-value.code {
  color: var(--accent-blue, #4f8eff);
}

.highlight-value.date {
  color: var(--text-primary);
}

.highlight-value.asset {
  color: var(--success-color);
}

.highlight-value.shares {
  color: var(--warning-color);
}

/* 分割线 */
.info-divider {
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.08), transparent);
  margin: 20px 0;
}

/* 详细信息网格 */
.info-detail-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
}

.info-detail-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  background: rgba(255, 255, 255, 0.01);
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.03);
  transition: all 0.2s ease;
}

.info-detail-item:hover {
  background: rgba(255, 255, 255, 0.03);
  border-color: rgba(255, 255, 255, 0.06);
}

.detail-icon-wrapper {
  width: 36px;
  height: 36px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.icon-company {
  background: rgba(79, 142, 255, 0.12);
  color: #4f8eff;
}

.icon-bank {
  background: rgba(34, 197, 94, 0.12);
  color: #22c55e;
}

.icon-fee {
  background: rgba(245, 158, 11, 0.12);
  color: #f59e0b;
}

.icon-purchase {
  background: rgba(168, 85, 247, 0.12);
  color: #a855f7;
}

.detail-content {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.detail-label {
  font-size: 11px;
  color: var(--text-secondary);
  font-weight: 500;
}

.detail-value {
  font-size: 13px;
  color: var(--text-primary);
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.detail-value.fee {
  color: var(--accent-blue, #4f8eff);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* 健康度评分卡片 */
.info-score {
  width: 180px;
  padding: 20px;
  background: linear-gradient(135deg, rgba(79, 142, 255, 0.08) 0%, rgba(168, 85, 247, 0.08) 100%);
  border-radius: 16px;
  border: 1px solid rgba(79, 142, 255, 0.2);
  cursor: pointer;
  transition: all 0.3s ease;
  display: flex;
  flex-direction: column;
  align-items: center;
}

.info-score:hover {
  background: linear-gradient(135deg, rgba(79, 142, 255, 0.12) 0%, rgba(168, 85, 247, 0.12) 100%);
  border-color: rgba(79, 142, 255, 0.4);
  transform: translateY(-2px);
  box-shadow: 0 8px 24px rgba(79, 142, 255, 0.15);
}

.score-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  margin-bottom: 16px;
}

.score-label {
  font-size: 13px;
  color: var(--text-secondary);
  font-weight: 500;
}

.grade-tag {
  font-weight: 700;
  letter-spacing: 0.5px;
}

.score-ring-wrapper {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

.score-ring {
  position: relative;
  width: 120px;
  height: 120px;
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
  font-size: 32px;
  font-weight: 800;
  background: linear-gradient(135deg, #4f8eff 0%, #a855f7 50%, #ec4899 100%);
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
  font-family: 'SF Mono', 'Fira Code', monospace;
  line-height: 1;
}

.score-unit {
  display: block;
  font-size: 11px;
  color: var(--text-secondary);
  margin-top: 4px;
}

.score-footer {
  margin-top: 12px;
  width: 100%;
  text-align: center;
}

.score-hint {
  font-size: 11px;
  color: var(--accent-blue, #4f8eff);
  opacity: 0.7;
  transition: opacity 0.2s;
}

.info-score:hover .score-hint {
  opacity: 1;
}

/* 持仓管理卡片 */
.holding-manage-card {
  padding: 24px;
}

.holding-manage-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20px;
}

.holding-manage-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}

.holding-manage-title .el-icon {
  color: var(--accent-blue, #4f8eff);
}

.holding-manage-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.holding-info-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.holding-info-item {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 12px;
  border: 1px solid rgba(255, 255, 255, 0.04);
}

.holding-info-label {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
}

.holding-info-value {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.holding-actions {
  display: flex;
  gap: 12px;
}

.holding-actions .action-btn {
  flex: 1;
  height: 44px;
  font-size: 14px;
  font-weight: 600;
  border-radius: 10px;
}

.holding-actions .buy-btn {
  background: rgba(34, 197, 94, 0.15) !important;
  border-color: rgba(34, 197, 94, 0.3) !important;
  color: #22c55e !important;
}

.holding-actions .buy-btn:hover {
  background: rgba(34, 197, 94, 0.25) !important;
}

.holding-actions .invest-btn {
  background: rgba(168, 85, 247, 0.15) !important;
  border-color: rgba(168, 85, 247, 0.3) !important;
  color: #a855f7 !important;
}

.holding-actions .invest-btn:hover {
  background: rgba(168, 85, 247, 0.25) !important;
}

/* 待确认记录 */
.pending-section {
  margin-top: 20px;
  padding-top: 20px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
}

.pending-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.pending-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.pending-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pending-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  background: rgba(245, 158, 11, 0.06);
  border-radius: 8px;
  border: 1px solid rgba(245, 158, 11, 0.15);
}

.pending-info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.pending-amount {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.pending-date {
  font-size: 12px;
  color: var(--text-secondary);
}

/* 定投计划 */
.auto-invest-section {
  margin-top: 20px;
  padding-top: 20px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
}

.auto-invest-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}

.auto-invest-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.auto-invest-content {
  background: rgba(168, 85, 247, 0.06);
  border-radius: 10px;
  border: 1px solid rgba(168, 85, 247, 0.15);
  padding: 16px;
}

.auto-invest-info-row {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-bottom: 16px;
}

.auto-invest-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.auto-invest-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.auto-invest-value {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.auto-invest-actions {
  display: flex;
  gap: 8px;
  justify-content: flex-end;
}

/* Chart Card */
.chart-card {
  padding: 16px;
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

.period-tabs {
  display: flex;
  gap: 4px;
}

.period-tab {
  padding: 4px 10px;
  border-radius: 3px;
  font-size: 12px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.2s;
}

.period-tab:hover {
  color: var(--text-primary);
  background: rgba(255, 255, 255, 0.04);
}

.period-tab.active {
  color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.1);
}

.chart-container {
  height: 300px;
}

.chart-loading {
  height: 300px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.loading-text {
  font-size: 12px;
  color: var(--text-secondary);
}

/* Daily Table */
.daily-table {
  --el-table-border-color: var(--border-color);
  --el-table-header-bg-color: rgba(255, 255, 255, 0.02);
}

.daily-pagination {
  margin-top: 8px;
  display: flex;
  justify-content: flex-end;
}

.daily-table :deep(.el-table__header th) {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  padding: 8px 0;
}

.daily-table :deep(.el-table__body td) {
  font-size: 12px;
  padding: 6px 0;
}

.date-cell {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.nav-cell {
  font-size: 12px;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.return-cell {
  font-size: 12px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.return-bar-wrapper {
  height: 8px;
  background: rgba(255, 255, 255, 0.04);
  border-radius: 4px;
  overflow: hidden;
}

.return-bar {
  height: 100%;
  border-radius: 4px;
  transition: width 0.3s;
}

.bar-rise {
  background: linear-gradient(90deg, rgba(var(--up-rgb, 245,72,77), 0.3), rgba(var(--up-rgb, 245,72,77), 0.6));
}

.bar-fall {
  background: linear-gradient(90deg, rgba(var(--down-rgb, 0,201,120), 0.3), rgba(var(--down-rgb, 0,201,120), 0.6));
}

.table-loading {
  height: 200px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

/* Metrics Grid */
.metrics-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.metrics-content {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.metric-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 0;
  border-bottom: 1px solid var(--border-color);
}

.metric-row:last-child {
  border-bottom: none;
}

.metric-label {
  font-size: 12px;
  color: var(--text-secondary);
}

.metric-value {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.risk-badge {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 2px;
  font-size: 11px;
  font-weight: 600;
  margin-right: 4px;
}

.risk-r1, .risk-r2 { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.risk-r3 { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.risk-r4, .risk-r5 { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }

.risk-desc {
  font-size: 11px;
  color: var(--text-secondary);
  font-weight: 400;
}

.metrics-loading {
  height: 120px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

/* Holdings Grid */
.holdings-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
  margin-top: 16px;
}

.holding-card {
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid var(--border-color, rgba(255, 255, 255, 0.06));
  border-radius: 10px;
  padding: 14px 16px;
  transition: all 0.2s;
}

.holding-card:hover {
  background: rgba(255, 255, 255, 0.04);
  border-color: rgba(79, 142, 255, 0.2);
}

.holding-card.holding-top {
  border-left: 3px solid;
}

.holding-card.holding-top:nth-child(1) { border-left-color: #ff6b6b; }
.holding-card.holding-top:nth-child(2) { border-left-color: #ffa502; }
.holding-card.holding-top:nth-child(3) { border-left-color: #4f8eff; }

.holding-header-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.holding-rank {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 5px;
  font-size: 12px;
  font-weight: 700;
  color: var(--text-secondary);
  background: rgba(255, 255, 255, 0.04);
  flex-shrink: 0;
}

.holding-rank.rank-top {
  color: #fff;
}

.holding-card.holding-top:nth-child(1) .holding-rank.rank-top { background: #ff6b6b; }
.holding-card.holding-top:nth-child(2) .holding-rank.rank-top { background: #ffa502; }
.holding-card.holding-top:nth-child(3) .holding-rank.rank-top { background: #4f8eff; }

.stock-logo {
  width: 24px;
  height: 24px;
  border-radius: 4px;
  object-fit: contain;
  background: rgba(255, 255, 255, 0.08);
  flex-shrink: 0;
}

.holding-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.holding-code {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
  color: var(--accent-blue, #4f8eff);
  flex-shrink: 0;
}

.holding-market {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 600;
  flex-shrink: 0;
}

.market-sh { background: rgba(var(--up-rgb, 245,72,77), 0.1); color: var(--up-color, #f5484d); }
.market-sz { background: rgba(250, 173, 20, 0.1); color: #faad14; }
.market-hk { background: rgba(var(--down-rgb, 0,201,120), 0.1); color: var(--down-color, #00c978); }
.market-us { background: rgba(79, 142, 255, 0.1); color: #4f8eff; }

.holding-body-row {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr 1.5fr;
  gap: 12px;
}

.holding-stat {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.stat-label {
  font-size: 11px;
  color: var(--text-secondary, #555);
}

.stat-value {
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
}

.holding-ratio-stat {
  position: relative;
}

.ratio-value {
  color: var(--accent-blue, #4f8eff);
}

.ratio-bar-wrapper {
  height: 4px;
  background: rgba(255, 255, 255, 0.04);
  border-radius: 2px;
  overflow: hidden;
  margin-top: 4px;
}

.ratio-bar {
  height: 100%;
  background: linear-gradient(90deg, var(--accent-blue, #4f8eff), var(--accent-purple, #a855f7));
  border-radius: 2px;
  transition: width 0.3s;
}

.holdings-count {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 400;
  margin-left: 4px;
}

.refresh-btn {
  font-size: 12px;
}

/* Responsive */
@media (max-width: 1200px) {
  .info-highlight-row {
    grid-template-columns: repeat(2, 1fr);
  }

  .info-detail-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .metrics-grid {
    grid-template-columns: 1fr;
  }

  .holding-info-row {
    grid-template-columns: repeat(2, 1fr);
  }
}

.edit-amount-btn {
  color: var(--text-secondary);
  border-color: var(--border-color);
}

.edit-amount-btn:hover {
  color: var(--accent-blue, #4f8eff);
  border-color: var(--accent-blue, #4f8eff);
}

/* Edit amount dialog */
:global(.edit-amount-dialog .el-message-box__btns) {
  display: flex !important;
  justify-content: space-between !important;
}


@media (max-width: 768px) {
  .detail-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
  }

  .fund-title-info {
    flex-direction: column;
    align-items: flex-start;
    gap: 8px;
  }

  .estimate-grid {
    grid-template-columns: 1fr;
    gap: 12px;
  }

  .info-grid {
    flex-direction: column;
  }

  .info-score {
    width: 100%;
  }

  .holding-info-row {
    grid-template-columns: 1fr 1fr;
  }

  .holding-actions {
    flex-direction: column;
  }

  .holding-actions .action-btn {
    width: 100%;
  }

  .info-highlight-row {
    grid-template-columns: 1fr;
  }

  .info-detail-grid {
    grid-template-columns: 1fr;
  }

  .auto-invest-info-row {
    grid-template-columns: 1fr;
  }
}

/* 自定义对话框样式 */
.dialog-content {
  padding: 8px 0;
}

.dialog-input-group {
  margin-bottom: 16px;
}

.dialog-label {
  display: block;
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 8px;
}

.dialog-input {
  width: 100%;
  padding: 10px 12px;
  background: var(--tint-06, rgba(255, 255, 255, 0.06));
  border: 1px solid var(--border-color, rgba(255, 255, 255, 0.1));
  border-radius: 8px;
  color: var(--text-primary, #e8e8f0);
  font-size: 14px;
  outline: none;
  transition: border-color 0.2s;
}

.dialog-input:focus {
  border-color: var(--primary-color, #4f8eff);
}

.dialog-input::placeholder {
  color: var(--text-tertiary, #555);
}

.dialog-select {
  width: 100%;
  padding: 10px 12px;
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 8px;
  color: var(--text-primary);
  font-size: 14px;
  outline: none;
  cursor: pointer;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='%238b8b9e' d='M6 8L1 3h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 12px center;
}

.dialog-select:focus {
  border-color: #4f8eff;
}

.dialog-select option {
  background: var(--card-bg);
  color: var(--text-primary);
}

.dialog-tip {
  font-size: 12px;
  color: #8b8b9e;
  margin-top: 8px;
  padding: 8px 12px;
  background: rgba(79, 142, 255, 0.06);
  border-radius: 6px;
}

/* ========== 历史分位数 ========== */
.percentile-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.percentile-main {
  display: flex;
  align-items: center;
  gap: 24px;
}

.percentile-ring {
  position: relative;
  width: 120px;
  height: 120px;
  flex-shrink: 0;
}

.percentile-svg {
  width: 100%;
  height: 100%;
}

.percentile-center {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  text-align: center;
}

.percentile-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--text-primary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.percentile-label {
  display: block;
  font-size: 12px;
  color: var(--text-secondary);
}

.percentile-desc {
  flex: 1;
}

.percentile-desc p {
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--text-primary);
}

.percentile-desc strong {
  color: #4f8eff;
  font-size: 18px;
}

.percentile-hint {
  font-size: 13px !important;
  color: var(--text-secondary) !important;
}

.percentile-period {
  font-size: 12px;
  color: var(--text-secondary);
}

.percentile-stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
  padding: 16px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
}

.percentile-stats .stat-item {
  text-align: center;
}

.percentile-stats .stat-label {
  display: block;
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 4px;
}

.percentile-stats .stat-value {
  font-size: 14px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

/* ========== 同类基金推荐 ========== */
.similar-funds-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 12px;
}

.similar-fund-card {
  padding: 12px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.similar-fund-card:hover {
  background: rgba(255, 255, 255, 0.06);
  border-color: rgba(79, 142, 255, 0.3);
  transform: translateY(-2px);
}

.similar-fund-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
}

.similar-fund-code {
  font-size: 12px;
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.similar-fund-return {
  font-size: 14px;
  font-weight: 600;
  font-family: 'SF Mono', 'Fira Code', monospace;
}

.similar-fund-name {
  font-size: 13px;
  color: var(--text-primary);
  margin-bottom: 8px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.similar-fund-meta {
  font-size: 12px;
  color: var(--text-secondary);
}
</style>

<style>
/* 响应式：小屏幕单列显示 */
@media (max-width: 768px) {
  .holdings-grid {
    grid-template-columns: 1fr;
  }

  .holding-body-row {
    grid-template-columns: 1fr 1fr;
    gap: 8px;
  }
}

/* 基金经理 */
.manager-card {
  margin-bottom: 16px;
}

.manager-count {
  font-size: 12px;
  color: var(--text-secondary);
}

.manager-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.manager-item {
  display: flex;
  gap: 12px;
  padding: 12px;
  background: rgba(255, 255, 255, 0.02);
  border-radius: 8px;
  cursor: pointer;
  transition: background 0.2s;
}

.manager-item:hover {
  background: rgba(255, 255, 255, 0.05);
}

.manager-avatar {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  background: rgba(79, 142, 255, 0.1);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #4f8eff;
  flex-shrink: 0;
}

.manager-info {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.manager-name-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.manager-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
}

.manager-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 12px;
  color: var(--text-secondary);
}

.manager-company,
.manager-education,
.manager-scale {
  display: flex;
  align-items: center;
  gap: 4px;
}

/* 持仓分布图 */
.allocation-content {
  display: flex;
  gap: 24px;
  align-items: center;
}

.allocation-chart {
  width: 250px;
  height: 250px;
  flex-shrink: 0;
}

.allocation-legend {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.legend-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  flex-shrink: 0;
}

.legend-name {
  flex: 1;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.legend-value {
  color: var(--text-secondary);
  font-family: 'SF Mono', 'Fira Code', monospace;
  font-size: 12px;
}

.holding-count {
  font-size: 12px;
  color: var(--text-secondary);
}

/* 快捷入口网格 */
.quick-entry-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
}

@media (max-width: 768px) {
  .quick-entry-grid {
    grid-template-columns: 1fr;
  }
}

/* 定投计算器入口 */
.dca-entry {
  cursor: pointer;
  transition: all 0.2s ease;
}

.dca-entry:hover {
  background: rgba(255, 255, 255, 0.04);
  transform: translateY(-2px);
}

.dca-entry-content {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 4px 0;
}

.dca-entry-icon {
  width: 48px;
  height: 48px;
  border-radius: 12px;
  background: rgba(79, 142, 255, 0.15);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #4f8eff;
}

.dca-entry-info {
  flex: 1;
}

.dca-entry-info h4 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin: 0 0 4px;
}

.dca-entry-info p {
  font-size: 12px;
  color: var(--text-secondary);
  margin: 0;
}

.dca-entry-arrow {
  color: var(--text-secondary);
}
</style>