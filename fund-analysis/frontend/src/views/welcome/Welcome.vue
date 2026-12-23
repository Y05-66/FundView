<!--
  Welcome - 入口选择页

  未登录用户打开系统时，先在此页面选择身份：
  - 登录：进入原有账户体系
  - 注册：创建新账户
  - 以游客身份进入：直接浏览公开数据，无需登录

  路由：/welcome
-->
<template>
  <div class="welcome-container">
    <div class="welcome-bg">
      <div class="bg-orb bg-orb-1"></div>
      <div class="bg-orb bg-orb-2"></div>
    </div>
    <div class="welcome-card">
      <div class="welcome-logo">
        <svg width="56" height="56" viewBox="0 0 28 28" fill="none">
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
      <h1 class="welcome-title">FundView</h1>
      <p class="welcome-subtitle">智能基金分析与投资决策平台</p>
      <p class="welcome-desc">
        欢迎使用 FundView！您可以登录已有账户，注册新账户，或以游客身份浏览公开数据。
      </p>
      <div class="welcome-actions">
        <el-button type="primary" class="welcome-btn" @click="goLogin">
          登 录
        </el-button>
        <el-button class="welcome-btn" @click="goRegister">
          注 册
        </el-button>
        <el-button class="welcome-btn welcome-btn-ghost" @click="enterAsGuest">
          以游客身份进入
        </el-button>
      </div>
      <p class="welcome-tip">游客可浏览基金、排行、行情、分析等公开数据，个性化功能需登录后使用</p>
    </div>
  </div>
</template>

<script setup>
import { useRouter, useRoute } from 'vue-router'

const router = useRouter()
const route = useRoute()

// 游客身份进入：记录选择标识，回到来源页面（无来源则进入首页），后续直接放行不再弹出选择页
function enterAsGuest() {
  localStorage.setItem('guest_entered', '1')
  const redirect = route.query.redirect
  if (redirect && typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')) {
    router.push(redirect)
  } else {
    router.push('/funds')
  }
}

// 登录/注册按钮：携带来源页面地址，登录后回跳原页面
function goLogin() {
  const redirect = route.query.redirect
  router.push({ path: '/login', query: redirect ? { redirect } : {} })
}

function goRegister() {
  const redirect = route.query.redirect
  router.push({ path: '/register', query: redirect ? { redirect } : {} })
}
</script>

<style scoped>
.welcome-container {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  position: relative;
  overflow: hidden;
}

.welcome-bg {
  position: absolute;
  inset: 0;
  overflow: hidden;
}

.bg-orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  opacity: 0.15;
}

.bg-orb-1 {
  width: 500px;
  height: 500px;
  background: var(--accent-blue, #4f8eff);
  top: -150px;
  right: -100px;
  animation: orb-breathe 14s ease-in-out infinite;
}

.bg-orb-2 {
  width: 400px;
  height: 400px;
  background: var(--accent-purple, #a855f7);
  bottom: -100px;
  left: -100px;
  animation: orb-breathe 18s ease-in-out infinite reverse;
}

@keyframes orb-breathe {
  0%, 100% { transform: scale(1); opacity: 0.15; }
  50% { transform: scale(1.12); opacity: 0.24; }
}

.welcome-card {
  width: 460px;
  padding: 48px 40px;
  background: linear-gradient(165deg, var(--bg-surface-hover, rgba(26,26,26,0.8)) 0%, var(--bg-surface, rgba(13,13,13,0.7)) 100%);
  backdrop-filter: blur(30px);
  -webkit-backdrop-filter: blur(30px);
  border-radius: var(--radius-xl, 20px);
  border: 1px solid var(--border-secondary, var(--tint-08));
  box-shadow: 0 24px 64px rgba(0, 0, 0, 0.55), 0 0 0 1px rgba(var(--accent-blue-rgb, 79,142,255), 0.06);
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  overflow: hidden;

  /* 顶部高光线：仿专业面板玻璃光泽 */
  &::before {
    content: '';
    position: absolute;
    top: 0;
    left: 10%;
    right: 10%;
    height: 1px;
    background: var(--card-glow-line);
    z-index: 1;
  }

  /* 顶部内侧柔光 */
  &::after {
    content: '';
    position: absolute;
    top: -90px;
    left: 50%;
    transform: translateX(-50%);
    width: 460px;
    height: 160px;
    background: radial-gradient(closest-side, rgba(var(--accent-blue-rgb, 79,142,255), 0.14), transparent 70%);
    pointer-events: none;
    z-index: 0;
  }
}

.welcome-logo {
  margin-bottom: 16px;
  color: var(--text-on-accent, #e8e8f0);
  display: flex;
  justify-content: center;
  position: relative;
  z-index: 1;
}

.welcome-logo svg {
  filter: drop-shadow(0 8px 24px rgba(var(--accent-blue-rgb, 79,142,255), 0.35));
}

.welcome-title {
  font-size: 32px;
  font-weight: 700;
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
  margin-bottom: 8px;
  text-align: center;
  position: relative;
  z-index: 1;
}

.welcome-subtitle {
  color: var(--text-primary, #e8e8f0);
  font-size: 15px;
  font-weight: 500;
  margin-bottom: 16px;
  text-align: center;
}

.welcome-desc {
  color: var(--text-secondary, #8b8b9e);
  font-size: 13px;
  line-height: 1.7;
  margin-bottom: 28px;
  text-align: center;
}

.welcome-actions {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 100%;
  align-items: stretch;
}

.welcome-btn {
  width: 100%;
  min-width: 100%;
  height: 44px;
  font-size: 15px;
  border-radius: 10px;
  margin: 0;
}

.welcome-btn-ghost {
  color: var(--text-secondary, #8b8b9e);
  border-color: var(--border-secondary, var(--tint-08));
  background: transparent;
}

.welcome-btn-ghost:hover {
  color: var(--accent-blue, #4f8eff);
  border-color: var(--accent-blue, #4f8eff);
  background: rgba(79, 142, 255, 0.08);
}

.welcome-tip {
  margin-top: 20px;
  color: var(--text-secondary, #8b8b9e);
  font-size: 12px;
  line-height: 1.6;
  text-align: center;
}

/* 响应式 */
@media (max-width: 480px) {
  .welcome-card {
    width: min(460px, 90vw);
    padding: 32px 24px;
  }
}
</style>