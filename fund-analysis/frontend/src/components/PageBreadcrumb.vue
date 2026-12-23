<!--
  面包屑导航组件

  根据路由 meta.parent 自动生成面包屑路径。
  用法：<PageBreadcrumb />
-->
<template>
  <div v-if="breadcrumbs.length > 1" class="page-breadcrumb">
    <span
      v-for="(crumb, index) in breadcrumbs"
      :key="crumb.name"
      class="breadcrumb-item"
    >
      <router-link
        v-if="index < breadcrumbs.length - 1 && crumb.to"
        :to="crumb.to"
        class="breadcrumb-link"
      >{{ crumb.title }}</router-link>
      <span v-else class="breadcrumb-current">{{ crumb.title }}</span>
      <span v-if="index < breadcrumbs.length - 1" class="breadcrumb-sep">/</span>
    </span>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const route = useRoute()
const router = useRouter()

// 计算面包屑路径：父级路由（来自 meta.parent）+ 当前路由
const breadcrumbs = computed(() => {
  const crumbs = []
  const currentRoute = route

  // 如果有 parent meta，构建父级面包屑
  if (currentRoute.meta?.parent) {
    // 按路由名查找父级路由定义
    const parentRoute = router.getRoutes().find(r => r.name === currentRoute.meta.parent)
    if (parentRoute) {
      // 从当前路由参数中提取父级路由需要的参数
      const parentPath = parentRoute.path.replace(/:(\w+)/g, (_, param) => {
        return currentRoute.params[param] || `:${param}`
      })
      // 父级为可点击链接，可跳回父页面
      crumbs.push({
        name: parentRoute.name,
        title: parentRoute.meta?.title || parentRoute.name,
        to: parentPath
      })
    }
  }

  // 当前页面：无链接，仅展示文字
  crumbs.push({
    name: currentRoute.name,
    title: currentRoute.meta?.title || currentRoute.name,
    to: null
  })

  return crumbs
})
</script>

<style scoped>
.page-breadcrumb {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 16px;
  font-size: 13px;
}

.breadcrumb-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.breadcrumb-link {
  color: var(--text-secondary, #8b8b9e);
  text-decoration: none;
  transition: color 0.2s;
}
.breadcrumb-link:hover {
  color: var(--primary-color, #4f8eff);
}

.breadcrumb-current {
  color: var(--text-primary, #e8e8f0);
}

.breadcrumb-sep {
  color: var(--text-tertiary, #555);
  margin: 0 2px;
}
</style>