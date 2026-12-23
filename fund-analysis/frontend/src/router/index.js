/**
 * 前端路由配置文件
 *
 * 功能：
 * - 定义应用全部路由：主布局内的业务页面 + 欢迎/登录/注册独立页面 + 404 兜底
 * - 页面 meta：title（浏览器标签标题）、requiresAuth（需登录访问）、parent（面包屑父级路由名）
 * - scrollBehavior：返回时恢复滚动位置，前进时回到顶部
 * - 全局守卫 beforeEach：设置标题、登录 / 游客 / 首次访问分流与鉴权跳转
 */
import { createRouter, createWebHistory } from 'vue-router'
import MainLayout from '@/layouts/MainLayout.vue'

const routes = [
  {
    path: '/',
    component: MainLayout,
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
        meta: { title: '自选基金', requiresAuth: true }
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
        path: 'ai-fund-picks',
        name: 'AiFundPicks',
        component: () => import('@/views/fund/AiFundPicks.vue'),
        meta: { title: 'AI 智能选基', requiresAuth: true }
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
        path: 'sector-funds',
        name: 'SectorFunds',
        component: () => import('@/views/fund/SectorFunds.vue'),
        meta: { title: '板块基金' }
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
        path: 'us-market',
        name: 'USMarket',
        component: () => import('@/views/market/USMarket.vue'),
        meta: { title: '美股行情' }
      },
      {
        path: 'profile',
        name: 'Profile',
        component: () => import('@/views/user/Profile.vue'),
        meta: { title: '个人中心', requiresAuth: true }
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
        meta: { title: '我的预警', requiresAuth: true }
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
      }
    ]
  },
  {
    path: '/welcome',
    name: 'Welcome',
    component: () => import('@/views/welcome/Welcome.vue'),
    meta: { title: '欢迎' }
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
    redirect: '/'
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
  const guestEntered = localStorage.getItem('guest_entered') === '1'

  // 登录/注册页：已登录用户跳转首页，未登录用户直接放行
  if (to.path === '/login' || to.path === '/register') {
    if (token) {
      next('/funds')
    } else {
      next()
    }
    return
  }

  // 欢迎页：已登录用户不再看到入口选择页
  if (to.path === '/welcome') {
    if (token) {
      next('/funds')
    } else {
      next()
    }
    return
  }

  // 根路径分流：已登录/已选游客身份进入首页，否则先到入口选择页
  if (to.path === '/') {
    if (token || guestEntered) {
      next('/funds')
    } else {
      next({ path: '/welcome', query: { redirect: '/funds' } })
    }
    return
  }

  // 游客模式：仅需要登录的个人化页面（自选、AI选基、个人中心、预警、组合、模拟交易等）
  // 未登录时跳转登录页（携带 redirect 以便登录后回跳原页面）
  // 其余公开浏览页面（基金、排行、行情、分析等）游客可直接访问
  if (to.meta.requiresAuth && !token) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }

  // 首次访问入口：未登录且尚未选择过身份的用户，直接打开任意公开页面时
  // 先进入入口选择页（登录/注册/游客），选择后记住标识不再打扰
  if (!token && !guestEntered) {
    next({ path: '/welcome', query: { redirect: to.fullPath } })
    return
  }

  next()
})

export default router