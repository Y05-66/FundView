<template>
  <div
    ref="containerRef"
    class="virtual-list"
    :style="{ height: height + 'px', overflow: 'auto' }"
    @scroll="handleScroll"
  >
    <!-- 占位容器，撑开总高度 -->
    <div class="virtual-list-phantom" :style="{ height: totalHeight + 'px' }"></div>
    <!-- 可见区域列表 -->
    <div class="virtual-list-content" :style="{ transform: `translateY(${offsetY}px)` }">
      <div
        v-for="item in visibleItems"
        :key="getItemKey(item)"
        class="virtual-list-item"
        :style="{ height: itemHeight + 'px' }"
      >
        <slot :item="item" :index="item._index"></slot>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'

const props = defineProps({
  // 列表数据
  items: {
    type: Array,
    required: true
  },
  // 每项高度（固定）
  itemHeight: {
    type: Number,
    default: 50
  },
  // 容器高度
  height: {
    type: Number,
    default: 400
  },
  // 预渲染数量
  buffer: {
    type: Number,
    default: 5
  },
  // 唯一键字段
  keyField: {
    type: String,
    default: 'id'
  }
})

const emit = defineEmits(['scroll-end'])

const containerRef = ref(null)
const scrollTop = ref(0)

// 总高度
const totalHeight = computed(() => {
  return props.items.length * props.itemHeight
})

// 可见数量
const visibleCount = computed(() => {
  return Math.ceil(props.height / props.itemHeight)
})

// 起始索引
const startIndex = computed(() => {
  const start = Math.floor(scrollTop.value / props.itemHeight) - props.buffer
  return Math.max(0, start)
})

// 结束索引
const endIndex = computed(() => {
  const end = startIndex.value + visibleCount.value + props.buffer * 2
  return Math.min(props.items.length, end)
})

// 可见项
const visibleItems = computed(() => {
  return props.items.slice(startIndex.value, endIndex.value).map((item, index) => ({
    ...item,
    _index: startIndex.value + index
  }))
})

// 偏移量
const offsetY = computed(() => {
  return startIndex.value * props.itemHeight
})

// 获取唯一键
function getItemKey(item) {
  return item[props.keyField] || item._index
}

// 滚动处理
function handleScroll(e) {
  scrollTop.value = e.target.scrollTop

  // 检查是否滚动到底部
  const { scrollHeight, clientHeight, scrollTop: st } = e.target
  if (scrollHeight - st - clientHeight < 50) {
    emit('scroll-end')
  }
}

// 滚动到指定索引
function scrollToIndex(index) {
  if (containerRef.value) {
    containerRef.value.scrollTop = index * props.itemHeight
  }
}

// 暴露方法
defineExpose({
  scrollToIndex
})
</script>

<style scoped>
.virtual-list {
  position: relative;
}

.virtual-list-phantom {
  position: absolute;
  left: 0;
  top: 0;
  right: 0;
  z-index: -1;
}

.virtual-list-content {
  position: relative;
  z-index: 1;
}

.virtual-list-item {
  box-sizing: border-box;
}
</style>
