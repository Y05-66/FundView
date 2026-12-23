<!--
  Register - 用户注册页面

  主要功能：
  - 用户注册表单（用户名、密码、确认密码、昵称）
  - 表单验证（用户名/密码格式校验、密码一致性校验）
  - 注册成功后自动登录并跳转到首页
  - 注册失败错误提示
  - 跳转登录页面链接

  路由：/register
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
      <p class="login-subtitle">创建新账户</p>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="0" size="large">
        <el-form-item prop="username">
          <el-input v-model="form.username" placeholder="用户名" :prefix-icon="User" />
        </el-form-item>
        <el-form-item prop="phone">
          <el-input v-model="form.phone" placeholder="手机号" :prefix-icon="Phone" />
        </el-form-item>
        <el-form-item prop="password">
          <el-input v-model="form.password" type="password" placeholder="密码" :prefix-icon="Lock" show-password @input="checkPasswordStrength" />
        </el-form-item>
        <!-- 密码强度指示器 -->
        <div v-if="form.password" class="password-strength">
          <div class="strength-bar">
            <div class="strength-fill" :class="strengthClass" :style="{ width: strengthPercent + '%' }"></div>
          </div>
          <span class="strength-text" :class="strengthClass">{{ strengthText }}</span>
        </div>
        <el-form-item prop="confirmPassword">
          <el-input v-model="form.confirmPassword" type="password" placeholder="确认密码" :prefix-icon="Lock" show-password
            @keyup.enter="handleRegister" />
        </el-form-item>
        <div class="avatar-section">
          <div class="avatar-section-label">选择头像 <span class="avatar-hint">（可选）</span></div>
          <AvatarPicker defer-upload @uploaded="onAvatarSelected" />
        </div>
        <el-checkbox v-model="agreeTerms" class="terms-checkbox">
          我已阅读并同意 <el-link type="primary">服务条款</el-link> 和 <el-link type="primary">隐私政策</el-link>
        </el-checkbox>
        <el-form-item>
          <el-button type="primary" style="width:100%; height: 44px; font-size: 15px; border-radius: 10px;" @click="handleRegister" :loading="loading" :disabled="!agreeTerms">
            注册
          </el-button>
        </el-form-item>
      </el-form>
      <div class="login-footer">
        已有账号？ <el-link type="primary" @click="router.push('/login')">立即登录</el-link>
      </div>
      <div class="login-back">
        <el-link type="info" @click="router.push('/welcome')">返回身份选择</el-link>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { uploadAvatar } from '@/api/user'
import { ElMessage } from 'element-plus'
import { User, Phone, Lock } from '@element-plus/icons-vue'
import AvatarPicker from '@/components/AvatarPicker.vue'

const router = useRouter()
const userStore = useUserStore()
const formRef = ref(null)
const loading = ref(false)
const avatarFile = ref(null)
const agreeTerms = ref(false)
const form = ref({ username: '', phone: '', password: '', confirmPassword: '' })

// 密码强度
const strengthLevel = ref(0)
const strengthText = computed(() => {
  const texts = ['', '弱', '中', '强']
  return texts[strengthLevel.value] || ''
})
const strengthClass = computed(() => {
  const classes = ['', 'strength-weak', 'strength-medium', 'strength-strong']
  return classes[strengthLevel.value] || ''
})
const strengthPercent = computed(() => {
  return (strengthLevel.value / 3) * 100
})

function checkPasswordStrength() {
  const pwd = form.value.password
  if (!pwd) {
    strengthLevel.value = 0
    return
  }

  let score = 0
  // 长度 >= 6
  if (pwd.length >= 6) score++
  // 包含数字和字母
  if (/[0-9]/.test(pwd) && /[a-zA-Z]/.test(pwd)) score++
  // 包含特殊字符或长度 >= 10
  if (/[!@#$%^&*(),.?":{}|<>]/.test(pwd) || pwd.length >= 10) score++

  strengthLevel.value = score
}

const validateConfirm = (rule, value, callback) => {
  if (value !== form.value.password) {
    callback(new Error('两次输入密码不一致'))
  } else {
    callback()
  }
}

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1[3-9]\d{9}$/, message: '手机号格式不正确', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码至少6位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请确认密码', trigger: 'blur' },
    { validator: validateConfirm, trigger: 'blur' }
  ]
}

function onAvatarSelected(url, file) {
  avatarFile.value = file
}

async function handleRegister() {
  await formRef.value.validate()
  loading.value = true
  try {
    await userStore.register({
      username: form.value.username,
      phone: form.value.phone,
      password: form.value.password
    })
    // 注册成功后上传头像
    if (avatarFile.value) {
      await uploadAvatar(avatarFile.value)
      await userStore.fetchProfile()
    }
    ElMessage.success('注册成功')
    router.push('/')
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

  /* 顶部内侧柔光 */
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

.avatar-section {
  margin-bottom: 18px;
  text-align: center;
}

.avatar-section-label {
  font-size: 14px;
  color: var(--text-primary, #e8e8f0);
  margin-bottom: 10px;
  font-weight: 500;
}

.avatar-hint {
  font-size: 12px;
  color: var(--text-secondary, #8b8b9e);
  font-weight: 400;
}

/* 密码强度指示器 */
.password-strength {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: -8px 0 16px;
}

.strength-bar {
  flex: 1;
  height: 4px;
  background: rgba(255, 255, 255, 0.06);
  border-radius: 2px;
  overflow: hidden;
}

.strength-fill {
  height: 100%;
  border-radius: 2px;
  transition: width 0.3s ease, background 0.3s ease;
}

.strength-weak .strength-fill,
.strength-fill.strength-weak {
  background: var(--up-color, #f5484d);
}

.strength-medium .strength-fill,
.strength-fill.strength-medium {
  background: var(--warning-color, #faad14);
}

.strength-strong .strength-fill,
.strength-fill.strength-strong {
  background: var(--down-color, #00c978);
}

.strength-text {
  font-size: 12px;
  font-weight: 500;
  min-width: 20px;
}

.strength-text.strength-weak {
  color: var(--up-color, #f5484d);
}

.strength-text.strength-medium {
  color: var(--warning-color, #faad14);
}

.strength-text.strength-strong {
  color: var(--down-color, #00c978);
}

/* 服务条款 */
.terms-checkbox {
  margin-bottom: 16px;
  font-size: 13px;
  color: var(--text-secondary, #8b8b9e);
}

/* 响应式 */
@media (max-width: 480px) {
  .login-card {
    width: min(400px, 90vw);
    padding: 24px;
  }
}
</style>