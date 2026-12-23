<!--
  主布局组件（全局唯一布局）

  功能：
  - 顶部导航栏：Logo、横向菜单、搜索按钮、快捷键帮助、通知中心、主题切换、用户菜单
  - 主体内容区：router-view 带页面切换过渡动画
  - 底部移动端导航（自选 / 行情 / 我的）
  - 全局悬浮：AI 助手、回到顶部按钮
  - 全局能力：WebSocket 连接、全局快捷键、主题背景切换
  - 移动端「行情」tab 高亮匹配多个行情相关路径

  使用方式：
  由 router 根级路由引用，作为页面容器包裹所有业务页面
-->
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
          <el-menu-item v-if="userStore.token" index="/watchlist">自选</el-menu-item>
          <el-menu-item index="/funds">基金</el-menu-item>
          <el-menu-item index="/rankings/hot">排行</el-menu-item>
          <el-menu-item index="/daily-leaderboard">涨幅榜</el-menu-item>
          <el-menu-item index="/sector-rankings">板块</el-menu-item>
          <el-menu-item index="/us-market">美股</el-menu-item>
          <el-menu-item index="/screener">筛选</el-menu-item>
          <el-menu-item v-if="userStore.token" index="/ai-fund-picks"><span>✨</span>AI选基</el-menu-item>
        </el-menu>
        <div class="header-right">
          <el-tooltip content="搜索 (Ctrl+K)" placement="bottom">
            <el-button size="small" circle class="shortcut-help-btn" @click="globalSearchRef?.open()" aria-label="搜索">
              <el-icon><Search /></el-icon>
            </el-button>
          </el-tooltip>
          <el-tooltip content="快捷键帮助" placement="bottom">
            <el-button size="small" circle class="shortcut-help-btn" @click="showShortcutHelp = true" aria-label="快捷键帮助">
              <span style="font-size:14px;font-weight:600">?</span>
            </el-button>
          </el-tooltip>
          <NotificationCenter />
          <el-popover placement="bottom-end" :width="300" trigger="click">
            <template #reference>
              <el-button size="small" circle class="bg-switch-btn" aria-label="切换主题模式">
                <el-icon><Brush /></el-icon>
              </el-button>
            </template>
            <div class="theme-panel">
              <div class="theme-panel-title">主题模式</div>
              <div class="theme-modes">
                <div
                  v-for="mode in themeModes"
                  :key="mode.id"
                  class="theme-mode"
                  :class="{ active: bgStore.currentTheme === mode.id }"
                  @click="bgStore.setTheme(mode.id)"
                >
                  <div class="theme-mode-icon">
                    <el-icon :size="18"><component :is="modeIcon(mode.id)" /></el-icon>
                  </div>
                  <div class="theme-mode-info">
                    <span class="theme-mode-name">{{ mode.name }}</span>
                    <span class="theme-mode-desc">{{ mode.desc }}</span>
                  </div>
                  <el-icon v-if="bgStore.currentTheme === mode.id" class="theme-mode-check" :size="16"><Check /></el-icon>
                </div>
              </div>
            </div>
          </el-popover>
          <template v-if="userStore.token">
            <el-dropdown @command="handleCommand">
              <span class="user-info">
                <div class="user-avatar">
                  <img v-if="userStore.userInfo?.avatarUrl" :src="resolveUrl(userStore.userInfo.avatarUrl)" class="user-avatar-img" />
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
        <transition name="slide-fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </el-main>

    <!-- AI 小精灵（仅登录用户可见） -->
    <AiAssistant v-if="userStore.token" />

    <!-- 回到顶部 -->
    <transition name="fade">
      <div v-show="showBackTop" class="back-to-top" @click="scrollToTop" title="回到顶部">
        <el-icon :size="20"><Top /></el-icon>
      </div>
    </transition>

    <!-- 快捷键帮助弹窗 -->
    <el-dialog v-model="showShortcutHelp" title="快捷键" width="360px" :append-to-body="true">
      <div class="shortcut-list">
        <div class="shortcut-item" v-for="s in SHORTCUT_HELP" :key="s.shortcut">
          <span class="shortcut-desc">{{ s.description }}</span>
          <kbd class="shortcut-key">{{ getShortcutHint(s.shortcut) }}</kbd>
        </div>
      </div>
    </el-dialog>

    <!-- 移动端底部导航 -->
    <div class="mobile-nav">
      <div v-if="userStore.token" class="mobile-nav-item" :class="{ active: isMobileActive('/watchlist') }" @click="router.push('/watchlist')">
        <el-icon><Star /></el-icon>
        <span>自选</span>
      </div>
      <div class="mobile-nav-item" :class="{ active: isMobileActive('/market-hub') || isMobileActive('/us-market') || isMobileActive('/funds') || isMobileActive('/rankings') || isMobileActive('/daily-leaderboard') || isMobileActive('/sector-rankings') || isMobileActive('/screener') }" @click="router.push('/market-hub')">
        <el-icon><DataLine /></el-icon>
        <span>行情</span>
      </div>
      <div class="mobile-nav-item" :class="{ active: isMobileActive('/profile') || isMobileActive('/login') }" @click="router.push(userStore.token ? '/profile' : '/login')">
        <el-icon><User /></el-icon>
        <span>我的</span>
      </div>
    </div>

    <!-- 全局搜索组件 -->
    <GlobalSearch ref="globalSearchRef" />
  </el-container>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useBackgroundStore, THEME_MODES } from '@/stores/background'
import { ElMessage } from 'element-plus'
import { Top, Search, Star, DataLine, User, Brush, Moon, Sunny, Monitor, Check } from '@element-plus/icons-vue'
import AiAssistant from '@/components/AiAssistant.vue'
import NotificationCenter from '@/components/NotificationCenter.vue'
import GlobalSearch from '@/components/GlobalSearch.vue'
import dataUpdateWs from '@/utils/websocket'
import { initShortcuts, SHORTCUT_HELP, getShortcutHint } from '@/utils/shortcuts'
import { resolveUrl } from '@/utils/server'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const bgStore = useBackgroundStore()
const themeModes = THEME_MODES
// 主题模式图标映射（dark → Moon / light → Sunny / system → Monitor）
const themeIconMap = { dark: Moon, light: Sunny, system: Monitor }
function modeIcon(id) {
  return themeIconMap[id] || Moon
}
// 全局搜索组件 ref（供快捷键与顶部搜索按钮调用）
const globalSearchRef = ref(null)
const showBackTop = ref(false)
const showShortcutHelp = ref(false)

// 页面滚动大于 400px 时显示回到顶部按钮
function handleScroll() {
  showBackTop.value = window.scrollY > 400
}
// 平滑滚动回页面顶部
function scrollToTop() {
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

// 顶部菜单高亮：排行相关路径统一映射到 /rankings/hot
const activeMenu = computed(() => {
  const path = route.path
  if (path.startsWith('/rankings')) return '/rankings/hot'
  return path
})

// 移动端导航高亮：精确匹配路径或以其开头的子路径
function isMobileActive(path) {
  return route.path === path || route.path.startsWith(path + '/')
}

// 用户下拉菜单命令处理：个人中心 / 退出登录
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
// 保存快捷键清理函数引用，卸载时恢复默认行为
let cleanupShortcuts = null

onMounted(() => {
  // 建立全局数据更新 WebSocket 连接
  dataUpdateWs.connect()
  // 监听页面滚动以控制回到顶部按钮显隐（passive 提升滚动性能）
  window.addEventListener('scroll', handleScroll, { passive: true })

  // 初始化全局快捷键（搜索 / 自选 / 刷新 / 后退）
  cleanupShortcuts = initShortcuts({
    onSearch: () => {
      globalSearchRef.value?.open()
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
  // 断开 WebSocket 连接并移除事件监听，避免内存泄漏
  dataUpdateWs.disconnect()
  window.removeEventListener('scroll', handleScroll)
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

.slide-fade-enter-active {
  transition: all 0.25s ease-out;
}
.slide-fade-leave-active {
  transition: all 0.15s ease-in;
}
.slide-fade-enter-from {
  opacity: 0;
  transform: translateY(12px);
}
.slide-fade-leave-to {
  opacity: 0;
  transform: translateY(-8px);
}

.back-to-top {
  position: fixed;
  right: 24px;
  bottom: 90px;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--card-bg, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a3a);
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  z-index: 999;
  transition: all 0.2s;
  color: var(--text-secondary, #999);
  box-shadow: 0 2px 12px rgba(0,0,0,0.3);
  &:hover {
    background: var(--primary-color, #4f8eff);
    color: #fff;
    border-color: var(--primary-color, #4f8eff);
    transform: translateY(-2px);
  }
}

@media (max-width: 768px) {
  .back-to-top {
    right: 16px;
    bottom: 76px;
    width: 36px;
    height: 36px;
  }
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
  padding: 0 16px;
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
  overflow-x: hidden;
  overflow-y: hidden;

  .el-menu-item {
    font-size: 14px !important;
    font-weight: 500;
    height: 100%;
    line-height: 64px;
    padding: 0 26px;
    white-space: nowrap;
    flex-shrink: 0;
    border-radius: 0;
    margin: 0;
    transition: color 0.2s;
    color: var(--text-secondary, #8b8b9e);
    position: relative;
    letter-spacing: 0.3px;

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

.shortcut-help-btn {
  background: var(--tint-04, rgba(255,255,255,0.04));
  border: 1px solid var(--border-color, #2a2a3a);
  color: var(--text-secondary, #8b8b9e);
  transition: all 0.2s ease;
  width: 32px;
  height: 32px;

  &:hover {
    background: var(--tint-08, rgba(255,255,255,0.08));
    color: var(--accent-blue, #4f8eff);
    border-color: rgba(var(--accent-blue-rgb, 79,142,255), 0.3);
  }
}

.shortcut-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.shortcut-item {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.shortcut-desc {
  color: var(--text-primary, #e8e8f0);
  font-size: 14px;
}
.shortcut-key {
  background: var(--card-bg, #1a1a2e);
  border: 1px solid var(--border-color, #2a2a3a);
  border-radius: 4px;
  padding: 2px 8px;
  font-size: 12px;
  font-family: monospace;
  color: var(--text-secondary, #8b8b9e);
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
  position: relative;
  z-index: 1;
  background: transparent;
  min-height: calc(100vh - 64px);
  padding: 0;
  overflow-x: hidden;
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

.theme-panel {
  padding: 4px 0;
}

.theme-panel-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  margin-bottom: 12px;
  letter-spacing: 0.5px;
}

.theme-modes {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.theme-mode {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  padding: 10px 12px;
  border-radius: 10px;
  border: 1.5px solid transparent;
  background: var(--tint-03, rgba(255,255,255,0.02));
  transition: all 0.2s ease;
}

.theme-mode:hover {
  background: var(--tint-06, rgba(255,255,255,0.05));
  border-color: var(--border-secondary, var(--tint-08));
}

.theme-mode.active {
  border-color: var(--accent-blue, #4f8eff);
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.08);
}

.theme-mode-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  color: var(--text-secondary, #8b8b9e);
  background: var(--tint-05, rgba(255,255,255,0.04));
  transition: all 0.2s ease;
}

.theme-mode.active .theme-mode-icon {
  color: var(--accent-blue, #4f8eff);
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.12);
}

.theme-mode-info {
  display: flex;
  flex-direction: column;
  gap: 1px;
  flex: 1;
}

.theme-mode-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary, #e8e8f0);
  line-height: 1.3;
}

.theme-mode-desc {
  font-size: 11px;
  color: var(--text-secondary, #8b8b9e);
  line-height: 1.3;
}

.theme-mode.active .theme-mode-name {
  color: var(--accent-blue, #4f8eff);
}

.theme-mode.active .theme-mode-desc {
  color: rgba(var(--accent-blue-rgb, 79,142,255), 0.7);
}

.theme-mode-check {
  color: var(--accent-blue, #4f8eff);
  flex-shrink: 0;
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

  /* 隐藏顶部右侧工具栏（保留登录按钮和搜索） */
  .header-right .bg-switch-btn,
  .header-right .notification-center,
  .header-right .shortcut-help-btn {
    display: none;
  }
}
</style>