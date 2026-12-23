<!-- 应用根组件：渲染当前路由页面，并在路由切换时播放淡入淡出过渡 -->
<template>
  <router-view v-slot="{ Component }">
    <transition name="fade" mode="out-in">
      <component :is="Component" />
    </transition>
  </router-view>
</template>

<script setup>
import { onMounted } from 'vue'
import { useBackgroundStore } from '@/stores/background'

const bgStore = useBackgroundStore()

// 应用挂载时初始化背景主题（从 localStorage 读取偏好并应用 CSS 变量）
onMounted(() => bgStore.init())
</script>

<style>
/* 字体：优先使用系统字体，Google Fonts 在国内不可用 */
:root {
  --font-sans: -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Helvetica Neue', Helvetica, Arial, sans-serif;
  --font-mono: 'SF Mono', 'Fira Code', 'JetBrains Mono', 'Cascadia Code', Consolas, 'Liberation Mono', Menlo, monospace;
}

* {
  margin: 0;
  padding: 0;
  box-sizing: border-box;
}

html, body {
  height: 100%;
  background: #000;
  background-attachment: fixed;
  color: var(--text-primary, #e8e8f0);
  font-family: var(--font-sans);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
  font-size: 13px;
}

#app {
  height: 100%;
}

/* Page transition */
.fade-enter-active, .fade-leave-active {
  transition: opacity 0.15s ease;
}
.fade-enter-from, .fade-leave-to {
  opacity: 0;
}

/* CSS Variables - defaults (deep-blue theme, overridden by JS on mount) */
:root {
  --bg-primary: #000;
  --bg-card: var(--bg-surface, rgba(13, 13, 13, 0.7));
  --bg-header: var(--bg-header, rgba(8, 8, 8, 0.85));
  --border-color: var(--border-primary, var(--tint-06));
  --border-color-light: var(--border-secondary, var(--tint-10));
  --text-primary: var(--text-primary, #e8e8f0);
  --text-secondary: var(--text-secondary, #8b8b9e);
  --text-muted: var(--text-dim, #555);
  --accent-blue: var(--accent-blue, #4f8eff);
  --accent-purple: var(--accent-purple, #a855f7);
  --accent-gradient: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%));
  --rise-red: var(--up-color, #f5484d);
  --fall-green: var(--down-color, #00c978);
  --shadow-card: 0 1px 3px rgba(0, 0, 0, 0.3), 0 0 0 1px var(--border-primary, var(--tint-03));
  --shadow-card-hover: 0 8px 25px rgba(0, 0, 0, 0.4), 0 0 0 1px var(--border-secondary, var(--tint-06));
  --radius-sm: 4px;
  --radius-md: 6px;
  --radius-lg: 8px;
  --text-on-accent: #e8e8f0;
  --tint-03: rgba(200,200,220,0.03);
  --tint-04: rgba(200,200,220,0.04);
  --tint-05: rgba(200,200,220,0.05);
  --tint-06: rgba(200,200,220,0.06);
  --tint-08: rgba(200,200,220,0.08);
  --tint-10: rgba(200,200,220,0.1);
  --tint-15: rgba(200,200,220,0.15);
  --tint-20: rgba(200,200,220,0.2);
  --scrollbar-thumb: rgba(200,200,220,0.15);
  --scrollbar-hover: rgba(200,200,220,0.3);
}

.text-rise {
  color: var(--up-color, #f5484d) !important;
  font-weight: 600;
}

.text-fall {
  color: var(--down-color, #00c978) !important;
  font-weight: 600;
}

.text-primary {
  color: var(--accent-blue, #4f8eff) !important;
}

/* 全局表格居中样式 */
.el-table .el-table__header th {
  text-align: center !important;
}

.el-table .el-table__body td {
  text-align: center !important;
}

/* Page container */
.page-container {
  max-width: 1400px;
  margin: 0 auto;
  padding: 16px;
}

/* Card base */
.card {
  margin-bottom: 12px;
}

.dark-card {
  background: var(--bg-surface, rgba(13, 13, 13, 0.6));
  backdrop-filter: blur(20px) saturate(1.4);
  -webkit-backdrop-filter: blur(20px) saturate(1.4);
  border: 1px solid var(--border-primary, var(--tint-06));
  border-radius: var(--radius-md, 12px);
  padding: 16px;
  margin-bottom: 12px;
  box-shadow: var(--shadow-card, 0 4px 24px rgba(0, 0, 0, 0.35));
  transition: all 0.25s ease;
}

.dark-card:hover {
  border-color: rgba(var(--accent-blue-rgb, 79,142,255), 0.18);
  box-shadow: var(--shadow-card-hover, 0 10px 36px rgba(0, 0, 0, 0.45));
  transform: translateY(-1px);
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;

  h3 {
    color: var(--text-primary, #e8e8f0);
    margin: 0;
    font-size: 14px;
    font-weight: 600;
  }
}

/* Override Element Plus for dark theme */
.el-card {
  background-color: var(--bg-surface, rgba(13, 13, 13, 0.6)) !important;
  border: 1px solid var(--border-primary, var(--tint-06)) !important;
  color: var(--text-primary, #e8e8f0) !important;
}

.el-table {
  --el-table-bg-color: transparent !important;
  --el-table-tr-bg-color: transparent !important;
  --el-table-header-bg-color: var(--tint-03) !important;
  --el-table-row-hover-bg-color: var(--tint-04) !important;
  --el-table-border-color: var(--border-primary, var(--tint-06)) !important;
}

.el-table th.el-table__cell {
  background-color: var(--tint-03) !important;
  color: var(--text-secondary, #8b8b9e) !important;
  font-weight: 600 !important;
  font-size: 12px !important;
  border-color: var(--border-primary, var(--tint-06)) !important;
  padding: 8px 0 !important;
}

.el-table td.el-table__cell {
  border-color: var(--border-primary, var(--tint-06)) !important;
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 12px !important;
  padding: 6px 0 !important;
}

.el-table--striped .el-table__body tr.el-table__row--striped td.el-table__cell {
  background-color: var(--tint-15) !important;
}

.el-table__body tr:hover > td.el-table__cell {
  background-color: var(--tint-04) !important;
}

.el-descriptions {
  --el-descriptions-item-bordered-label-background: var(--tint-03) !important;
}

.el-descriptions__label {
  color: var(--text-secondary, #8b8b9e) !important;
  background-color: var(--tint-03) !important;
  font-weight: 500 !important;
  font-size: 12px !important;
}

.el-descriptions__content {
  color: var(--text-primary, #e8e8f0) !important;
  background-color: transparent !important;
  font-size: 12px !important;
}

.el-descriptions__body {
  background-color: transparent !important;
}

.el-descriptions--border .el-descriptions__cell {
  border-color: var(--border-primary, var(--tint-06)) !important;
}

.el-pagination {
  --el-pagination-bg-color: transparent;
  --el-pagination-text-color: var(--text-secondary, #8b8b9e);
  --el-pagination-button-bg-color: var(--tint-05);
  --el-pagination-button-disabled-bg-color: transparent;
  --el-pagination-hover-color: var(--accent-blue, #4f8eff);
  font-size: 12px !important;
}

.el-pagination .is-active {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%)) !important;
  color: var(--text-on-accent, #e8e8f0) !important;
  border-radius: 6px !important;
}

.el-input__wrapper {
  background-color: var(--tint-05) !important;
  box-shadow: 0 0 0 1px var(--border-primary, var(--tint-08)) inset !important;
  border-radius: var(--radius-sm) !important;
  transition: all 0.2s ease !important;
}

.el-input__wrapper:hover {
  box-shadow: 0 0 0 1px var(--border-secondary, var(--tint-15)) inset !important;
}

.el-input__wrapper.is-focus {
  box-shadow: 0 0 0 1px var(--accent-blue, #4f8eff) inset !important;
}

.el-input__inner {
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 12px !important;
}

.el-input__inner::placeholder {
  color: var(--text-dim, #555) !important;
  font-size: 12px !important;
}

.el-select .el-input__wrapper {
  background-color: var(--tint-05) !important;
}

.el-select-dropdown {
  background-color: var(--bg-elevated, #141414) !important;
  border-color: var(--border-secondary, var(--tint-08)) !important;
  border-radius: var(--radius-sm) !important;
}

.el-select-dropdown__item {
  color: var(--text-secondary, #8b8b9e) !important;
  font-size: 12px !important;
}

.el-select-dropdown__item.hover, .el-select-dropdown__item:hover {
  background-color: var(--tint-05) !important;
  color: var(--text-primary, #e8e8f0) !important;
}

.el-select-dropdown__item.selected {
  color: var(--accent-blue, #4f8eff) !important;
  font-weight: 600 !important;
}

.el-radio-group {
  background: var(--tint-03);
  border-radius: var(--radius-sm);
  padding: 2px;
}

.el-radio-button__inner {
  background-color: transparent !important;
  color: var(--text-secondary, #8b8b9e) !important;
  border: none !important;
  border-radius: var(--radius-sm) !important;
  font-weight: 500 !important;
  font-size: 12px !important;
  transition: all 0.2s ease !important;
}

.el-radio-button__original-radio:checked + .el-radio-button__inner {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%)) !important;
  color: var(--text-on-accent, #e8e8f0) !important;
  box-shadow: 0 2px 6px rgba(var(--accent-blue-rgb, 79,142,255), 0.3) !important;
}

.el-tag {
  border: none !important;
  border-radius: 3px !important;
  font-weight: 500 !important;
  font-size: 11px !important;
}

.el-tag--info {
  background-color: var(--tint-06) !important;
  color: var(--text-secondary, #8b8b9e) !important;
}

.el-tag--primary {
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.15) !important;
  color: var(--accent-blue, #4f8eff) !important;
}

.el-tag--danger {
  background: rgba(245, 108, 108, 0.15) !important;
  color: #f56c6c !important;
}

.el-tag--warning {
  background: rgba(230, 162, 60, 0.15) !important;
  color: #e6a23c !important;
}

.el-tag--success {
  background: rgba(34, 197, 94, 0.15) !important;
  color: #22c55e !important;
}

.el-empty__description p {
  color: var(--text-dim, #555) !important;
  font-size: 12px !important;
}

.el-menu {
  background-color: transparent !important;
  border-bottom: none !important;
}

.el-menu-item {
  color: var(--text-secondary, #8b8b9e) !important;
  font-weight: 500 !important;
  font-size: 12px !important;
  border-radius: var(--radius-sm) !important;
  margin: 0 2px !important;
  transition: all 0.2s ease !important;
}

.el-menu-item:hover, .el-menu-item.is-active {
  color: var(--text-primary, #e8e8f0) !important;
  background-color: var(--tint-06) !important;
}

.el-page-header {
  background-color: transparent !important;
}

.el-page-header__title, .el-page-header__content {
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 14px !important;
}

.el-loading-mask {
  background-color: rgba(0, 0, 0, 0.7) !important;
  backdrop-filter: blur(2px) !important;
}

.el-progress__text {
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 11px !important;
}

.el-progress-bar__outer {
  background-color: var(--tint-06) !important;
  border-radius: 4px !important;
}

.el-progress-bar__inner {
  border-radius: 4px !important;
}

.el-form-item__label {
  color: var(--text-secondary, #8b8b9e) !important;
  font-weight: 500 !important;
  font-size: 12px !important;
}

.el-dialog {
  background-color: var(--bg-elevated, #141414) !important;
  border: 1px solid var(--border-secondary, var(--tint-08)) !important;
  border-radius: var(--radius-md) !important;
  box-shadow: 0 10px 40px rgba(0, 0, 0, 0.5) !important;
}

.el-dialog__title {
  color: var(--text-primary, #e8e8f0) !important;
  font-weight: 600 !important;
}

.el-dropdown-menu {
  background-color: var(--bg-elevated, #141414) !important;
  border-color: var(--border-secondary, var(--tint-08)) !important;
  border-radius: var(--radius-sm) !important;
  box-shadow: 0 6px 30px rgba(0, 0, 0, 0.5) !important;
}

.el-dropdown-menu__item {
  color: var(--text-secondary, #8b8b9e) !important;
  border-radius: var(--radius-sm) !important;
  margin: 2px 4px !important;
  font-size: 12px !important;
}

.el-dropdown-menu__item:hover {
  background-color: var(--tint-06) !important;
  color: var(--text-primary, #e8e8f0) !important;
}

.el-message-box {
  background-color: var(--bg-elevated, #141414) !important;
  border-color: var(--border-secondary, var(--tint-08)) !important;
  border-radius: var(--radius-md) !important;
}

.el-message-box__title {
  color: var(--text-primary, #e8e8f0) !important;
}

.el-message-box__content {
  color: var(--text-secondary, #8b8b9e) !important;
}

/* 消息提示（toast）暗色适配 */
.el-message {
  background-color: var(--bg-elevated, #141414) !important;
  border: 1px solid var(--border-secondary, var(--tint-10)) !important;
  border-radius: var(--radius-sm, 8px) !important;
  box-shadow: 0 8px 30px rgba(0, 0, 0, 0.5) !important;
  backdrop-filter: blur(12px);
}

.el-message__content {
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 12px !important;
}

.el-message .el-message__icon {
  font-size: 15px !important;
}

/* 气泡提示暗色适配 */
.el-popper.is-light {
  background-color: var(--bg-elevated, #141414) !important;
  border: 1px solid var(--border-secondary, var(--tint-10)) !important;
  border-radius: var(--radius-sm, 8px) !important;
  box-shadow: 0 10px 36px rgba(0, 0, 0, 0.5) !important;
}

.el-popper.is-light .el-popper__arrow::before {
  background-color: var(--bg-elevated, #141414) !important;
  border: 1px solid var(--border-secondary, var(--tint-10)) !important;
}

.el-tooltip__trigger {
  outline: none;
}

.el-popover.el-popper {
  color: var(--text-secondary, #8b8b9e) !important;
  font-size: 12px !important;
}

/* 开关组件 */
.el-switch {
  --el-switch-on-color: var(--accent-blue, #4f8eff);
}

/* 复选框与单选框文字 */
.el-checkbox__label {
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 12px !important;
}

.el-radio__label {
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 12px !important;
}

/* 标签页卡片式切换 */
.el-tabs__item {
  color: var(--text-secondary, #8b8b9e) !important;
  font-size: 12px !important;
  transition: color 0.2s ease !important;
}

.el-tabs__item.is-active {
  color: var(--accent-blue, #4f8eff) !important;
  font-weight: 600 !important;
}

.el-tabs__active-bar {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%)) !important;
  height: 2px !important;
}

.el-tabs__nav-wrap::after {
  background-color: var(--border-primary, var(--tint-06)) !important;
}

/* 抽屉暗色适配 */
.el-drawer {
  background-color: var(--bg-elevated, #141414) !important;
}

.el-drawer__header {
  color: var(--text-primary, #e8e8f0) !important;
  margin-bottom: 8px !important;
}

.el-input-number {
  background-color: transparent !important;
}

.el-input-number .el-input__wrapper {
  background-color: var(--tint-05) !important;
}

.el-button--primary {
  background: var(--accent-gradient, linear-gradient(135deg, #4f8eff 0%, #a855f7 100%)) !important;
  border: none !important;
  font-weight: 500 !important;
  font-size: 12px !important;
  transition: all 0.2s ease !important;
}

.el-button--primary:hover {
  opacity: 0.9 !important;
  box-shadow: 0 3px 10px rgba(var(--accent-blue-rgb, 79,142,255), 0.3) !important;
}

.el-button--default {
  background-color: var(--tint-06) !important;
  border-color: var(--border-secondary, var(--tint-10)) !important;
  color: var(--text-primary, #e8e8f0) !important;
  font-size: 12px !important;
}

.el-button--default:hover {
  background-color: var(--tint-10) !important;
  border-color: var(--border-hover, var(--tint-15)) !important;
  color: var(--accent-blue, #4f8eff) !important;
}

/* Scrollbar */
::-webkit-scrollbar {
  width: 6px;
  height: 6px;
}

::-webkit-scrollbar-track {
  background: transparent;
}

::-webkit-scrollbar-thumb {
  background: var(--scrollbar-thumb);
  border-radius: 3px;
  transition: background 0.2s ease;
}

::-webkit-scrollbar-thumb:hover {
  background: var(--scrollbar-hover);
}

/* 弹窗遮罩：带轻微模糊营造层次 */
.el-overlay {
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
}

/* 全局案 hover 时的数字字体统一 */
.el-table .cell {
  font-variant-numeric: tabular-nums;
}

/* Health grade colors */
.health-grade {
  display: inline-block;
  padding: 3px 10px;
  border-radius: 4px;
  font-weight: 700;
  font-size: 13px;
}

.grade-aaa, .grade-aa {
  background: rgba(var(--down-rgb, 0,201,120), 0.15);
  color: var(--down-color, #00c978);
}

.grade-a {
  background: rgba(var(--accent-blue-rgb, 79,142,255), 0.15);
  color: var(--accent-blue, #4f8eff);
}

.grade-bbb {
  background: rgba(250, 173, 20, 0.15);
  color: #faad14;
}

.grade-bb, .grade-b {
  background: rgba(var(--up-rgb, 245,72,77), 0.15);
  color: var(--up-color, #f5484d);
}
</style>