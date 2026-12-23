/**
 * 基金类型共享模块
 *
 * <p>统一从后端公开接口 /admin/categories 动态加载基金类型映射，
 * 供自选、列表、筛选、资产配置等页面共享，代码中不写死任何类型名称。</p>
 */
import { ref } from 'vue'
import api from '@/api'

/** 基金类型列表 [{ code, name, description, riskLevel }]，加载完成后填充 */
const fundTypes = ref([])

/** 加载标志，避免并发重复请求 */
let loadingPromise = null

/**
 * 加载基金类型列表（幂等，多次调用仅发起一次请求）
 */
export function loadFundTypes() {
  if (fundTypes.value.length) return Promise.resolve(fundTypes.value)
  if (loadingPromise) return loadingPromise
  loadingPromise = api.get('/admin/categories')
    .then(list => {
      fundTypes.value = (list || []).map(item => ({
        code: item.code,
        name: item.name,
        description: item.description,
        riskLevel: item.riskLevel
      }))
      return fundTypes.value
    })
    .finally(() => {
      loadingPromise = null
    })
  return loadingPromise
}

/**
 * 根据类型码获取类型名称
 */
function getFundTypeName(code) {
  if (code == null || code === '') return ''
  const target = typeof code === 'number' ? code : Number(code)
  const item = fundTypes.value.find(t => t.code === target)
  return item ? item.name : ''
}

export { facetFundTypes, fundTypes, getFundTypeName }

/** 便捷方法：返回 [ { value, label } ] 选项数组（供下拉/复选组件使用） */
function facetFundTypes() {
  return fundTypes.value.map(t => ({ value: t.code, label: t.name }))
}