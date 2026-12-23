/**
 * 应用入口文件
 *
 * 负责 Vue 应用实例的创建与插件注册：
 * - Pinia：全局状态管理（用户认证、背景主题等）
 * - Vue Router：路由系统（含登录守卫与滚动行为）
 * - Element Plus：UI 组件库（启用中文语言包）
 * - main.scss：全局样式（主题变量、涨跌颜色、页面布局基础样式）
 *
 * 注意：Element Plus 图标不在此全局注册，由各组件按需导入以减小打包体积
 */
import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import zhCn from 'element-plus/dist/locale/zh-cn.mjs'
import App from './App.vue'
import router from './router'
import './assets/main.scss'

// 创建 Vue 根实例并依次注册插件
const app = createApp(App)

app.use(createPinia())
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 挂载到 #app 根节点
app.mount('#app')

// Service Worker 控制：仅生产构建注册离线缓存；开发模式主动注销并清理旧缓存，
// 避免开发期浏览器被 Service Worker 驻留的旧页面快照影响（表现为页面一直不更新/白屏）。
if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    if (import.meta.env.PROD) {
      navigator.serviceWorker.register('/sw.js')
        .then(registration => {
          console.log('[SW] 注册成功:', registration.scope)
        })
        .catch(error => {
          console.log('[SW] 注册失败:', error)
        })
    } else {
      navigator.serviceWorker.getRegistrations().then(registrations => {
        registrations.forEach(registration => registration.unregister())
      })
      if (window.caches && window.caches.keys) {
        window.caches.keys().then(keys => {
          keys.forEach(key => window.caches.delete(key))
        })
      }
      console.log('[SW] 开发模式：已注销 Service Worker 并清理缓存')
    }
  })
}