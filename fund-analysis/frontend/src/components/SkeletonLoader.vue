<!--
  骨架屏加载组件

  功能：
  - 数据加载期间展示占位效果，缓解等待焦虑
  - 支持 table / card / list / chart 四类内置骨架 + 自定义插槽
  - table：表头 + 多行多列表格占位
  - card：卡片头 + 多行文本占位
  - list：头像 + 标题 + 描述占位
  - chart：图表区域 + 坐标轴占位
  - 灵活配置行列数、列宽、默认行宽，可选发光扫描动画

  使用方式：
  <SkeletonLoader type="table" :rows="8" :columns="5" />
  <SkeletonLoader type="card" @...>...</SkeletonLoader>
-->
<template>
  <div class="skeleton-loader" :class="{ 'skeleton-animated': animated }">
    <!-- 表格骨架 -->
    <div v-if="type === 'table'" class="skeleton-table">
      <div class="skeleton-header">
        <div v-for="i in columns" :key="i" class="skeleton-th" :style="{ width: columnWidths[i-1] || 'auto' }"></div>
      </div>
      <div v-for="row in rows" :key="row" class="skeleton-row">
        <div v-for="col in columns" :key="col" class="skeleton-td" :style="{ width: columnWidths[col-1] || 'auto' }">
          <div class="skeleton-cell"></div>
        </div>
      </div>
    </div>

    <!-- 卡片骨架 -->
    <div v-else-if="type === 'card'" class="skeleton-card">
      <div class="skeleton-card-header"></div>
      <div class="skeleton-card-body">
        <div v-for="i in rows" :key="i" class="skeleton-line" :style="{ width: lineWidths[i-1] || '100%' }"></div>
      </div>
    </div>

    <!-- 列表骨架 -->
    <div v-else-if="type === 'list'" class="skeleton-list">
      <div v-for="i in rows" :key="i" class="skeleton-list-item">
        <div class="skeleton-avatar"></div>
        <div class="skeleton-content">
          <div class="skeleton-title"></div>
          <div class="skeleton-desc"></div>
        </div>
      </div>
    </div>

    <!-- 图表骨架 -->
    <div v-else-if="type === 'chart'" class="skeleton-chart">
      <div class="skeleton-chart-area"></div>
      <div class="skeleton-chart-axis"></div>
    </div>

    <!-- 自定义骨架 -->
    <slot v-else></slot>
  </div>
</template>

<script setup>
// 骨架屏类型：table 表格 / card 卡片 / list 列表 / chart 图表 / 其余值走默认插槽自定义
defineProps({
  type: {
    type: String,
    default: 'card',
    validator: (val) => ['table', 'card', 'list', 'chart', 'custom'].includes(val)
  },
  // 行数（table 骨架的数据行数）
  rows: { type: Number, default: 5 },
  // 列数（table 骨架的列数量）
  columns: { type: Number, default: 4 },
  // 每列的宽度数组（下标从0开始，未配置的列自适应）
  columnWidths: { type: Array, default: () => [] },
  // 每行文本的宽度数组（card 骨架使用）
  lineWidths: { type: Array, default: () => ['100%', '80%', '60%', '90%', '70%'] },
  // 是否启用发光扫描动画
  animated: { type: Boolean, default: true }
})
</script>

<style scoped>
.skeleton-loader {
  width: 100%;
}

/* 动画 */
.skeleton-animated .skeleton-th,
.skeleton-animated .skeleton-cell,
.skeleton-animated .skeleton-card-header,
.skeleton-animated .skeleton-line,
.skeleton-animated .skeleton-avatar,
.skeleton-animated .skeleton-title,
.skeleton-animated .skeleton-desc,
.skeleton-animated .skeleton-chart-area,
.skeleton-animated .skeleton-chart-axis {
  background: linear-gradient(
    90deg,
    rgba(255, 255, 255, 0.04) 25%,
    rgba(255, 255, 255, 0.08) 37%,
    rgba(255, 255, 255, 0.04) 63%
  );
  background-size: 200% 100%;
  animation: skeleton-pulse 1.5s ease-in-out infinite;
}

@keyframes skeleton-pulse {
  0% { background-position: 200% 0; }
  100% { background-position: -200% 0; }
}

/* 表格骨架 */
.skeleton-table {
  width: 100%;
}

.skeleton-header {
  display: flex;
  gap: 12px;
  padding: 12px 0;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}

.skeleton-th {
  height: 16px;
  border-radius: 4px;
  flex: 1;
}

.skeleton-row {
  display: flex;
  gap: 12px;
  padding: 16px 0;
  border-bottom: 1px solid rgba(255, 255, 255, 0.03);
}

.skeleton-td {
  flex: 1;
}

.skeleton-cell {
  height: 14px;
  border-radius: 4px;
  width: 80%;
}

/* 卡片骨架 */
.skeleton-card {
  background: rgba(255, 255, 255, 0.02);
  border: 1px solid rgba(255, 255, 255, 0.06);
  border-radius: 12px;
  padding: 20px;
}

.skeleton-card-header {
  height: 20px;
  width: 120px;
  border-radius: 4px;
  margin-bottom: 20px;
}

.skeleton-card-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.skeleton-line {
  height: 14px;
  border-radius: 4px;
}

/* 列表骨架 */
.skeleton-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.skeleton-list-item {
  display: flex;
  gap: 12px;
  align-items: center;
}

.skeleton-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  flex-shrink: 0;
}

.skeleton-content {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.skeleton-title {
  height: 16px;
  width: 60%;
  border-radius: 4px;
}

.skeleton-desc {
  height: 12px;
  width: 80%;
  border-radius: 4px;
}

/* 图表骨架 */
.skeleton-chart {
  position: relative;
  height: 200px;
}

.skeleton-chart-area {
  position: absolute;
  inset: 0;
  border-radius: 8px;
}

.skeleton-chart-axis {
  position: absolute;
  bottom: 0;
  left: 0;
  right: 0;
  height: 1px;
}
</style>