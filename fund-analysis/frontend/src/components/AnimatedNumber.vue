<!--
  AnimatedNumber - 数字滚动动画组件

  用于涨幅榜、基金详情等场景的数值展示：
  - 数值变化时从 0 平滑滚动到目标值（缓动 ease-out）
  - 支持自定义动画时长、小数位数、前后缀文本
  - colorize 开启后按正负自动套用涨红跌绿样式
-->
<template>
  <span class="animated-number" :class="colorClass">{{ displayValue }}</span>
</template>

<script setup>
import { ref, watch, onUnmounted } from 'vue'

/**
 * 组件属性定义
 * @prop {number|string} value 目标显示值，变化时触发动画
 * @prop {number} duration 动画时长（毫秒），默认 500
 * @prop {number} decimals 保留的小数位数，默认 2
 * @prop {string} prefix 数字前缀文本
 * @prop {string} suffix 数字后缀文本
 * @prop {boolean} colorize 是否按正负自动着色（涨红跌绿），默认开启
 */
const props = defineProps({
  value: { type: [Number, String], default: 0 },
  duration: { type: Number, default: 500 },
  decimals: { type: Number, default: 2 },
  prefix: { type: String, default: '' },
  suffix: { type: String, default: '' },
  colorize: { type: Boolean, default: true }
})

// 当前展示的文本（带动画渐变）
const displayValue = ref('')
// 涨跌着色样式类名：正数 text-rise，负数 text-fall
const colorClass = ref('')
// requestAnimationFrame 节流句柄，用于中断上一段动画
let animationId = null

/**
 * 执行从 start 到 end 的数字滚动动画
 * @param {number} start 起始值
 * @param {number} end 目标值
 * @param {number} duration 动画时长（毫秒）
 */
function animateValue(start, end, duration) {
  // 若上一段动画未结束，先取消，避免同帧多段动画叠加抖动
  if (animationId != null) {
    cancelAnimationFrame(animationId)
    animationId = null
  }

  const startTime = performance.now()
  const diff = end - start

  function update(currentTime) {
    const elapsed = currentTime - startTime
    const progress = Math.min(elapsed / duration, 1)

    // 缓动函数（ease-out）：前期快、后期慢，滚动观感更自然
    const eased = 1 - Math.pow(1 - progress, 3)
    const current = start + diff * eased

    displayValue.value = props.prefix + current.toFixed(props.decimals) + props.suffix

    // 动画未完成则继续下一帧；完成时清空句柄
    if (progress < 1) {
      animationId = requestAnimationFrame(update)
    } else {
      animationId = null
    }
  }

  animationId = requestAnimationFrame(update)
}

/**
 * 根据最新值触发滚动动画并更新涨跌着色
 * @param {number|string} val 新显示值
 */
function updateDisplay(val) {
  const num = Number(val) || 0
  animateValue(0, num, props.duration)

  if (props.colorize) {
    colorClass.value = num >= 0 ? 'text-rise' : 'text-fall'
  }
}

// 监听 value 变化触发动画；immediate 保证初始渲染也生效
watch(() => props.value, (newVal) => {
  updateDisplay(newVal)
}, { immediate: true })

// 组件卸载时取消动画，防止泄漏与无效回调
onUnmounted(() => {
  if (animationId != null) {
    cancelAnimationFrame(animationId)
    animationId = null
  }
})
</script>

<style scoped>
.animated-number {
  font-family: 'SF Mono', 'Fira Code', monospace;
  transition: color 0.3s ease;
}
</style>