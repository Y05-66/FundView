<!--
  Login - 用户登录页面

  主要功能：
  - 用户名/密码登录表单
  - 表单验证（用户名和密码非空校验）
  - 登录成功后自动跳转到首页
  - 登录失败错误提示
  - 跳转注册页面链接

  路由：/login
-->
<template>
  <div class="login-container">
    <div class="login-bg">
      <div class="bg-orb bg-orb-1"></div>
      <div class="bg-orb bg-orb-2"></div>
    </div>
    <div class="login-card">
      <div class="login-logo">
        <svg width="48" height="48" viewBox="0 0 28 28" fill="none">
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
      <h2 class="login-title">FundView</h2>
      <p class="login-subtitle">登录您的账户</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="0" size="large">
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="用户名" :prefix-icon="User" />
        </el-form-item>
        <el-form-item prop="password">
          <el-input v-model="form.password" type="password" placeholder="密码" :prefix-icon="Lock" show-password
            @keyup.enter="handleLogin" />
        </el-form-item>
        <div class="login-options">
          <el-checkbox v-model="rememberMe">记住我</el-checkbox>
          <el-link type="primary" class="forgot-link">忘记密码?</el-link>
        </div>
        <el-form-item>
          <el-button type="primary" style="width:100%; height: 44px; font-size: 15px; border-radius: 10px;" @click="handleLogin" :loading="loading">
            登录
          </el-button>
        </el-form-item>
      </el-form>
      <div class="login-footer">
        还没有账号？ <el-link type="primary" @click="router.push('/register')">立即注册</el-link>
      </div>
      <div class="login-back">
        <el-link type="info" @click="router.push('/welcome')">返回身份选择</el-link>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const formRef = ref(null)
const loading = ref(false)
const rememberMe = ref(false)
const form = ref({ username: '', password: '' })
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

onMounted(() => {
  // 恢复保存的用户名
  const savedUsername = localStorage.getItem('remembered_username')
  if (savedUsername) {
    form.value.username = savedUsername
    rememberMe.value = true
  }
})

async function handleLogin() {
  await formRef.value.validate()
  loading.value = true
  try {
    await userStore.login(form.value)
    // 保存或清除用户名
    if (rememberMe.value) {
      localStorage.setItem('remembered_username', form.value.username)
    } else {
      localStorage.removeItem('remembered_username')
    }
    ElMessage.success('登录成功')
    const redirect = route.query.redirect
    // 防止开放重定向攻击：只允许站内路径跳转
    if (redirect && typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')) {
      router.push(redirect)
    } else {
      router.push('/')
    }
  } catch (e) { /* handled by interceptor */ }
  finally { loading.value = false }
}
</script>

<style scoped>
.login-container {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  position: relative;
  overflow: hidden;
}

.login-bg {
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

.login-card {
  width: 400px;
  padding: 40px;
  background: linear-gradient(165deg, var(--bg-surface-hover, rgba(26,26,26,0.8)) 0%, var(--bg-surface, rgba(13,13,13,0.7)) 100%);
  backdrop-filter: blur(30px);
  -webkit-backdrop-filter: blur(30px);
  border-radius: var(--radius-xl, 20px);
  border: 1px solid var(--border-secondary, var(--tint-08));
  box-shadow: 0 24px 64px rgba(0, 0, 0, 0.55), 0 0 0 1px rgba(var(--accent-blue-rgb, 79,142,255), 0.06);
  position: relative;
  z-index: 1;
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

  /* 顶部内侧柔光：从顶部微光向下弥散 */
  &::after {
    content: '';
    position: absolute;
    top: -90px;
    left: 50%;
    transform: translateX(-50%);
    width: 420px;
    height: 160px;
    background: radial-gradient(closest-side, rgba(var(--accent-blue-rgb, 79,142,255), 0.14), transparent 70%);
    pointer-events: none;
    z-index: 0;
  }
}

.login-logo {
  text-align: center;
  margin-bottom: 20px;
  color: var(--text-on-accent, #e8e8f0);
  position: relative;
  z-index: 1;
}

.login-logo svg {
  filter: drop-shadow(0 8px 24px rgba(var(--accent-blue-rgb, 79,142,255), 0.35));
}

.login-title {
  text-align: center;
  font-size: 26px;
  font-weight: 700;
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
  margin-bottom: 6px;
  position: relative;
  z-index: 1;
}

.login-subtitle {
  text-align: center;
  color: var(--text-secondary, #8b8b9e);
  margin-bottom: 32px;
  font-size: 14px;
}

.login-options {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16px;
}

.forgot-link {
  font-size: 13px;
}

.login-footer {
  text-align: center;
  color: var(--text-secondary, #8b8b9e);
  font-size: 14px;
  margin-top: 8px;
}

.login-back {
  text-align: center;
  margin-top: 12px;
  font-size: 13px;
}

/* 响应式 */
@media (max-width: 480px) {
  .login-card {
    width: min(400px, 90vw);
    padding: 24px;
  }
}
</style>