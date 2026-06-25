<template>
  <span class="animated-number" :class="colorClass">{{ displayValue }}</span>
</template>

<script setup>
import { ref, watch, onMounted, onUnmounted } from 'vue'

const props = defineProps({
  value: { type: [Number, String], default: 0 },
  duration: { type: Number, default: 500 },
  decimals: { type: Number, default: 2 },
  prefix: { type: String, default: '' },
  suffix: { type: String, default: '' },
  colorize: { type: Boolean, default: true }
})

const displayValue = ref('')
const colorClass = ref('')
let animationId = null

function animateValue(start, end, duration) {
  if (animationId != null) {
    cancelAnimationFrame(animationId)
    animationId = null
  }

  const startTime = performance.now()
  const diff = end - start

  function update(currentTime) {
    const elapsed = currentTime - startTime
    const progress = Math.min(elapsed / duration, 1)

    // Easing function (ease-out)
    const eased = 1 - Math.pow(1 - progress, 3)
    const current = start + diff * eased

    displayValue.value = props.prefix + current.toFixed(props.decimals) + props.suffix

    if (progress < 1) {
      animationId = requestAnimationFrame(update)
    } else {
      animationId = null
    }
  }

  animationId = requestAnimationFrame(update)
}

function updateDisplay(val) {
  const num = Number(val) || 0
  animateValue(0, num, props.duration)

  if (props.colorize) {
    colorClass.value = num >= 0 ? 'text-rise' : 'text-fall'
  }
}

watch(() => props.value, (newVal) => {
  updateDisplay(newVal)
}, { immediate: true })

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
