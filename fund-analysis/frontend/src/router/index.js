import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '@/layouts/MainLayout.vue'

const routes = [
  {
    path: '/',
    component: MainLayout,
    redirect: '/watchlist',
    children: [
      {
        path: 'funds',
        name: 'FundList',
        component: () => import('@/views/fund/FundList.vue'),
        meta: { title: '基金列表' }
      },
      {
        path: 'watchlist',
        name: 'Watchlist',
        component: () => import('@/views/fund/Watchlist.vue'),
        meta: { title: '自选基金' }
      },
      {
        path: 'funds/:code',
        name: 'FundDetail',
        component: () => import('@/views/fund/FundDetail.vue'),
        meta: { title: '基金详情' }
      },
      {
        path: 'funds/compare',
        name: 'FundCompare',
        component: () => import('@/views/fund/FundCompare.vue'),
        meta: { title: '基金对比' }
      },
      {
        path: 'dca-calculator/:code?',
        name: 'DCACalculator',
        component: () => import('@/views/fund/DCACalculator.vue'),
        meta: { title: '定投计算器' }
      },
      {
        path: 'screener',
        name: 'FundScreener',
        component: () => import('@/views/fund/FundScreener.vue'),
        meta: { title: '基金筛选' }
      },
      {
        path: 'trading-calendar',
        name: 'TradingCalendar',
        component: () => import('@/views/fund/TradingCalendar.vue'),
        meta: { title: '交易日历' }
      },
      {
        path: 'rankings/:type',
        name: 'Rankings',
        component: () => import('@/views/rankings/FundRankings.vue'),
        meta: { title: '基金排行' }
      },
      {
        path: 'daily-leaderboard',
        name: 'DailyLeaderboard',
        component: () => import('@/views/rankings/DailyLeaderboard.vue'),
        meta: { title: '今日涨幅榜' }
      },
      {
        path: 'sector-rankings',
        name: 'SectorRankings',
        component: () => import('@/views/rankings/SectorRankings.vue'),
        meta: { title: '板块排名' }
      },
      {
        path: 'health-score/:code',
        name: 'HealthScore',
        component: () => import('@/views/analysis/HealthScore.vue'),
        meta: { title: '健康度评分', parent: 'FundDetail' }
      },
      {
        path: 'funds/:code/diagnosis',
        name: 'FundDiagnosis',
        component: () => import('@/views/fund/FundDiagnosis.vue'),
        meta: { title: '基金诊断', parent: 'FundDetail' }
      },
      {
        path: 'market-hub',
        name: 'MarketHub',
        component: () => import('@/views/market/MarketHub.vue'),
        meta: { title: '行情' }
      },
      {
        path: 'thermometer',
        name: 'MarketThermometer',
        component: () => import('@/views/market/MarketThermometer.vue'),
        meta: { title: '市场温度计' }
      },
      {
        path: 'commodities',
        name: 'Commodities',
        component: () => import('@/views/market/CommodityIndex.vue'),
        meta: { title: '大宗行情' }
      },
      {
        path: 'us-market',
        name: 'USMarket',
        component: () => import('@/views/market/USMarket.vue'),
        meta: { title: '美股行情' }
      },
      {
        path: 'profile',
        name: 'Profile',
        component: () => import('@/views/user/Profile.vue'),
        meta: { title: '个人中心' }
      },
      {
        path: 'funds/:code/style-drift',
        name: 'StyleDrift',
        component: () => import('@/views/fund/StyleDrift.vue'),
        meta: { title: '风格漂移', parent: 'FundDetail' }
      },
      {
        path: 'managers/:id',
        name: 'ManagerProfile',
        component: () => import('@/views/fund/ManagerProfile.vue'),
        meta: { title: '基金经理' }
      },
      {
        path: 'managers/compare',
        name: 'ManagerCompare',
        component: () => import('@/views/fund/ManagerCompare.vue'),
        meta: { title: '经理对比' }
      },
      {
        path: 'funds/:code/attribution',
        name: 'Attribution',
        component: () => import('@/views/fund/Attribution.vue'),
        meta: { title: '业绩归因', parent: 'FundDetail' }
      },
      {
        path: 'funds/:code/holdings/penetration',
        name: 'PositionPenetration',
        component: () => import('@/views/fund/PositionPenetration.vue'),
        meta: { title: '持仓穿透', parent: 'FundDetail' }
      },
      {
        path: 'alerts',
        name: 'Alerts',
        component: () => import('@/views/user/Alerts.vue'),
        meta: { title: '我的预警' }
      },
      {
        path: 'portfolios',
        name: 'Portfolios',
        component: () => import('@/views/fund/Portfolio.vue'),
        meta: { title: '我的组合', requiresAuth: true }
      },
      {
        path: 'simulation',
        name: 'Simulation',
        component: () => import('@/views/fund/Simulation.vue'),
        meta: { title: '模拟交易', requiresAuth: true }
      },
      {
        path: 'sector-rotation',
        name: 'SectorRotation',
        component: () => import('@/views/market/SectorRotation.vue'),
        meta: { title: '行业轮动' }
      }
    ]
  },
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/user/Login.vue'),
    meta: { title: '登录' }
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/user/Register.vue'),
    meta: { title: '注册' }
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    redirect: '/watchlist'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  // 返回时恢复滚动位置，前进时滚动到顶部
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    return { top: 0 }
  }
})

router.beforeEach((to, from, next) => {
  document.title = `${to.meta.title || '基金分析系统'} - 基金分析系统`
  const token = localStorage.getItem('token')

  // 登录/注册页：已登录用户跳转首页
  const isAuthPage = ['/login', '/register'].includes(to.path)
  if (isAuthPage && token) {
    next('/')
    return
  }

  // 需要登录的页面：未登录跳转登录页
  if (to.meta.requiresAuth && !token) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }

  // 游客模式：其他页面都可以访问
  next()
})

export default router
