<template>
  <el-container class="layout-container">
    <!-- Header -->
    <el-header class="header">
      <div class="header-content">
        <div class="header-left">
          <div class="logo" @click="router.push('/')">
            <div class="logo-icon">
              <svg width="28" height="28" viewBox="0 0 28 28" fill="none">
                <defs>
                  <linearGradient id="logoGrad" x1="0" y1="0" x2="28" y2="28">
                    <stop offset="0%" style="stop-color: var(--accent-blue, #4f8eff)"/>
                    <stop offset="100%" style="stop-color: var(--accent-purple, #a855f7)"/>
                  </linearGradient>
                </defs>
                <rect width="28" height="28" rx="8" fill="url(#logoGrad)"/>
                <path d="M8 20L12 10L16 16L20 8" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"/>
              </svg>
            </div>
            <span class="logo-text">FundView</span>
          </div>
        </div>
        <el-menu
          :default-active="activeMenu"
          mode="horizontal"
          :ellipsis="false"
          router
          class="nav-menu"
        >
          <el-menu-item index="/watchlist">
            <el-icon><Star /></el-icon>
            <span>自选</span>
          </el-menu-item>
          <el-menu-item index="/funds">
            <el-icon><DataLine /></el-icon>
            <span>基金</span>
          </el-menu-item>
          <el-menu-item index="/rankings/hot">
            <el-icon><Histogram /></el-icon>
            <span>排行</span>
          </el-menu-item>
          <el-menu-item index="/daily-leaderboard">
            <el-icon><TrendCharts /></el-icon>
            <span>涨幅榜</span>
          </el-menu-item>
          <el-menu-item index="/sector-rankings">
            <el-icon><PieChart /></el-icon>
            <span>板块</span>
          </el-menu-item>
          <el-menu-item index="/screener">
            <el-icon><Filter /></el-icon>
            <span>筛选</span>
          </el-menu-item>
          <el-menu-item index="/thermometer">
            <el-icon><Odometer /></el-icon>
            <span>温度</span>
          </el-menu-item>
          <el-menu-item index="/commodities">
            <el-icon><Goods /></el-icon>
            <span>大宗</span>
          </el-menu-item>
        </el-menu>
        <div class="header-right">
          <NotificationCenter />
          <el-popover placement="bottom-end" :width="280" trigger="click">
            <template #reference>
              <el-button size="small" circle class="bg-switch-btn">
                <el-icon><Brush /></el-icon>
              </el-button>
            </template>
            <div class="bg-panel">
              <div class="bg-panel-title">背景主题</div>
              <div class="bg-grid">
                <div
                  v-for="theme in themes"
                  :key="theme.id"
                  class="bg-item"
                  :class="{ active: bgStore.currentTheme === theme.id }"
                  @click="bgStore.setTheme(theme.id)"
                >
                  <div class="bg-preview" :style="theme.style"></div>
                  <span class="bg-name">{{ theme.name }}</span>
                </div>
              </div>
            </div>
          </el-popover>
          <template v-if="userStore.token">
            <el-dropdown @command="handleCommand">
              <span class="user-info">
                <div class="user-avatar">
                  <img v-if="userStore.userInfo?.avatarUrl" :src="userStore.userInfo.avatarUrl" class="user-avatar-img" />
                  <el-icon v-else :size="16"><User /></el-icon>
                </div>
                <span class="username">{{ userStore.userInfo?.nickname || '用户' }}</span>
              </span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="profile">个人中心</el-dropdown-item>
                  <el-dropdown-item @click="router.push('/alerts')">我的预警</el-dropdown-item>
                  <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
          <template v-else>
            <el-button type="primary" size="small" @click="router.push('/login')">登录</el-button>
            <el-button size="small" @click="router.push('/register')">注册</el-button>
          </template>
        </div>
      </div>
    </el-header>

    <!-- Main Content -->
    <el-main class="main-content">
      <router-view v-slot="{ Component }">
        <transition name="fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </el-main>

    <!-- AI 小精灵 -->
    <AiAssistant />

    <!-- 移动端底部导航 -->
    <div class="mobile-nav">
      <div class="mobile-nav-item" :class="{ active: activeMenu === '/watchlist' }" @click="router.push('/watchlist')">
        <el-icon><Star /></el-icon>
        <span>自选</span>
      </div>
      <div class="mobile-nav-item" :class="{ active: activeMenu === '/funds' }" @click="router.push('/funds')">
        <el-icon><DataLine /></el-icon>
        <span>基金</span>
      </div>
      <div class="mobile-nav-item" :class="{ active: activeMenu === '/rankings/hot' }" @click="router.push('/rankings/hot')">
        <el-icon><Histogram /></el-icon>
        <span>排行</span>
      </div>
      <div class="mobile-nav-item" :class="{ active: activeMenu === '/user' }" @click="router.push(userStore.token ? '/profile' : '/login')">
        <el-icon><User /></el-icon>
        <span>我的</span>
      </div>
    </div>
  </el-container>
</template>

<script setup>
import { computed, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useBackgroundStore, BACKGROUND_THEMES } from '@/stores/background'
import { ElMessage } from 'element-plus'
import { ChatDotRound } from '@element-plus/icons-vue'
import AiAssistant from '@/components/AiAssistant.vue'
import NotificationCenter from '@/components/NotificationCenter.vue'
import dataUpdateWs from '@/utils/websocket'
import { initShortcuts, SHORTCUT_HELP } from '@/utils/shortcuts'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const bgStore = useBackgroundStore()
const themes = BACKGROUND_THEMES

const activeMenu = computed(() => {
  const path = route.path
  if (path.startsWith('/rankings')) return '/rankings/hot'
  return path
})

function handleCommand(command) {
  if (command === 'profile') {
    router.push('/profile')
  } else if (command === 'logout') {
    userStore.logout()
    ElMessage.success('已退出登录')
    router.push('/')
  }
}

// 初始化WebSocket连接和快捷键
let cleanupShortcuts = null

onMounted(() => {
  dataUpdateWs.connect()

  // 初始化全局快捷键
  cleanupShortcuts = initShortcuts({
    onSearch: () => {
      router.push('/funds')
      ElMessage.info('快捷键: Ctrl+K 打开搜索')
    },
    onWatchlist: () => {
      router.push('/watchlist')
    },
    onRefresh: () => {
      window.location.reload()
    },
    onBack: () => {
      router.back()
    }
  })
})

onUnmounted(() => {
  dataUpdateWs.disconnect()
  if (cleanupShortcuts) cleanupShortcuts()
})
</script>

<style scoped lang="scss">
.fade-enter-active, .fade-leave-active {
  transition: opacity 0.2s ease;
}
.fade-enter-from, .fade-leave-to {
  opacity: 0;
}

.layout-container {
  min-height: 100vh;
}

.header {
  background: var(--bg-header, rgba(8, 8, 8, 0.85));
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  box-shadow: 0 1px 0 var(--border-primary, var(--tint-05));
  padding: 0;
  z-index: 100;
  position: sticky;
  top: 0;
  border-bottom: 1px solid var(--border-primary, var(--tint-05));
}

.header-content {
  max-width: 1400px;
  margin: 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 64px;
  padding: 0 24px;
}

.header-left {
  flex-shrink: 0;
}

.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  text-decoration: none;

  .logo-icon {
    display: flex;
    align-items: center;
    justify-content: center;
    transition: transform 0.3s ease;
    color: var(--text-on-accent, #e8e8f0);
  }

  &:hover .logo-icon {
    transform: scale(1.05);
  }

  .logo-text {
    font-size: 19px;
    font-weight: 700;
    background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
    -webkit-background-clip: text;
    -webkit-text-fill-color: transparent;
    background-clip: text;
    letter-spacing: -0.02em;
  }
}

.nav-menu {
  border-bottom: none !important;
  gap: 0;
  height: 100%;
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  overflow-x: auto;

  .el-menu-item {
    font-size: 15px !important;
    font-weight: 500;
    height: 100%;
    line-height: 64px;
    padding: 0 18px;
    white-space: nowrap;
    flex-shrink: 0;
    border-radius: 0;
    margin: 0;
    transition: color 0.2s;
    color: var(--text-secondary, #8b8b9e);
    position: relative;
    letter-spacing: 0.5px;

    .el-icon {
      margin-right: 5px;
      font-size: 15px;
    }

    &:hover {
      color: var(--text-primary, #e8e8f0);
      background: rgba(255,255,255,0.05);
    }

    &.is-active {
      color: #fff;
      font-weight: 700;
      background: rgba(255,255,255,0.08);
      border-bottom: 2px solid #4f8eff;

      &::after {
        content: '';
        position: absolute;
        bottom: 0;
        left: 50%;
        transform: translateX(-50%);
        width: 36px;
        height: 3px;
        border-radius: 3px;
        background: linear-gradient(90deg, var(--accent-blue, #4f8eff), var(--accent-purple, #a855f7));
        box-shadow: 0 0 12px rgba(79,142,255,0.5);
      }
    }
  }
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 8px;
  transition: background 0.2s ease;

  &:hover {
    background: var(--border-primary, var(--tint-05));
  }

  .user-avatar {
    width: 30px;
    height: 30px;
    border-radius: 8px;
    background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
    display: flex;
    align-items: center;
    justify-content: center;
    color: var(--text-on-accent, #e8e8f0);
    overflow: hidden;
  }

  .user-avatar-img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }

  .username {
    font-size: 13px;
    color: var(--text-primary, #e8e8f0);
    font-weight: 500;
  }
}

.main-content {
  background: transparent;
  min-height: calc(100vh - 64px);
  padding: 0;
}

.bg-switch-btn {
  background: var(--border-primary, var(--tint-06)) !important;
  border: 1px solid var(--border-secondary, var(--tint-10)) !important;
  color: var(--text-secondary, #8b8b9e) !important;
  width: 32px;
  height: 32px;

  &:hover {
    color: var(--accent-blue, #4f8eff) !important;
    border-color: rgba(var(--accent-blue-rgb, 79,142,255), 0.3) !important;
  }
}
</style>

<style>
/* Element Plus 水平菜单默认样式覆盖 */
.nav-menu.el-menu--horizontal {
  border-bottom: none !important;
}
.nav-menu.el-menu--horizontal > .el-menu-item {
  border-bottom: none !important;
  border-radius: 10px;
}
.nav-menu.el-menu--horizontal > .el-menu-item.is-active {
  border-bottom: none !important;
}

.bg-panel {
  padding: 4px 0;
}

.bg-panel-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  margin-bottom: 12px;
}

.bg-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-bottom: 14px;
}

.bg-item {
  text-align: center;
  cursor: pointer;
  padding: 6px;
  border-radius: 8px;
  border: 2px solid transparent;
  transition: all 0.2s ease;
}

.bg-item:hover {
  background: var(--border-primary, var(--tint-04));
}

.bg-item.active {
  border-color: var(--accent-blue, #4f8eff);
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.08);
}

.bg-preview {
  width: 100%;
  height: 32px;
  border-radius: 6px;
  border: 1px solid var(--border-secondary, var(--tint-08));
  margin-bottom: 4px;
}

.bg-name {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
}

.bg-item.active .bg-name {
  color: var(--accent-blue, #4f8eff);
  font-weight: 600;
}

/* 移动端底部导航 - 默认隐藏 */
.mobile-nav {
  display: none;
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  background: var(--bg-header, rgba(8, 8, 8, 0.95));
  backdrop-filter: blur(20px);
  -webkit-backdrop-filter: blur(20px);
  border-top: 1px solid var(--border-primary, rgba(255, 255, 255, 0.06));
  z-index: 1000;
  padding: 6px 0 env(safe-area-inset-bottom, 0);
  justify-content: space-around;
}

.mobile-nav-item {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 8px 12px;
  cursor: pointer;
  color: var(--text-secondary, #8b8b9e);
  transition: color 0.2s;
  font-size: 11px;
}

.mobile-nav-item:hover,
.mobile-nav-item.active {
  color: var(--accent-blue, #4f8eff);
}

.mobile-nav-item .el-icon {
  font-size: 20px;
}

/* 响应式：桌面端显示顶部菜单，移动端显示底部导航 */
@media (max-width: 768px) {
  /* 隐藏顶部菜单 */
  .nav-menu {
    display: none !important;
  }

  /* 显示底部导航 */
  .mobile-nav {
    display: flex;
  }

  /* 主内容区底部留白 */
  .main-content {
    padding-bottom: 70px;
  }

  /* 隐藏顶部右侧工具栏（保留登录按钮） */
  .header-right .bg-switch-btn,
  .header-right .notification-center {
    display: none;
  }
}
</style>
