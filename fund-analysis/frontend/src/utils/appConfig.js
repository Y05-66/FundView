/**
 * 应用业务配置共享模块
 *
 * <p>统一从后端公开接口 /admin/config/** 动态加载业务展示配置
 * （用户风险偏好等级、排行类型名称、筛选器风险选项、节假日数据），
 * 前端代码中不写死任何业务映射数据。</p>
 */
import { ref } from 'vue'
import api from '@/api'

/** 用户风险偏好等级列表 [{ level, label, tag }]，配置加载完成后填充 */
const userRiskLevels = ref([])
/** 排行类型公开名称映射 { typeCode: displayName } */
const rankingTypeNames = ref({})
/** 基金筛选器风险等级选项映射 { value: label } */
const screenerRiskOptions = ref({})

/** 是否已完成加载（即使配置为空也置 true，保证幂等） */
let loaded = false
/** 加载标志，避免并发重复请求 */
let loadingPromise = null

/**
 * 加载业务展示配置（幂等，多次调用仅发起一次请求）
 * 各配置独立容错，单个接口失败不影响其他配置。
 */
export function loadAppConfig() {
  if (loaded) return Promise.resolve()
  if (loadingPromise) return loadingPromise
  const riskLevelsReq = api.get('/admin/config/user-risk-levels')
    .catch(() => [])
  const typeNamesReq = api.get('/admin/config/ranking-type-names')
    .catch(() => ({}))
  const riskOptionsReq = api.get('/admin/config/screener-risk-options')
    .catch(() => ({}))
  loadingPromise = Promise.all([riskLevelsReq, typeNamesReq, riskOptionsReq])
    .then(([levels, typeNames, riskOptions]) => {
      userRiskLevels.value = (levels || []).map(item => ({
        level: item.level,
        label: item.label,
        tag: item.tag
      }))
      rankingTypeNames.value = typeNames || {}
      screenerRiskOptions.value = riskOptions || {}
      loaded = true
    })
    .finally(() => {
      loadingPromise = null
    })
  return loadingPromise
}

/**
 * 根据风险等级码获取展示名称
 * @param {number|string} level - 风险等级码（1-5）
 * @returns {string} 等级展示名称
 */
export function getRiskLevelLabel(level) {
  if (level == null || level === '') return ''
  const target = typeof level === 'number' ? level : Number(level)
  const item = userRiskLevels.value.find(r => Number(r.level) === target)
  return item ? item.label : ''
}

/**
 * 根据风险等级码获取标签样式
 * @param {number|string} level - 风险等级码（1-5）
 * @returns {string} Element Plus tag 类型（info/success/warning/danger）
 */
export function getRiskLevelTag(level) {
  if (level == null || level === '') return ''
  const target = typeof level === 'number' ? level : Number(level)
  const item = userRiskLevels.value.find(r => Number(r.level) === target)
  return item ? item.tag || '' : ''
}

/**
 * 根据排行类型码获取展示名称
 * @param {string} type - 排行类型码（hot/return1w/return1m/return1y/scale/fee）
 * @returns {string} 排行类型展示名称
 */
export function getRankingTypeName(type) {
  if (!type) return ''
  return rankingTypeNames.value[type] || ''
}

/**
 * 根据筛选器风险价值获取展示名称
 * @param {string} value - 风险价值（low/medium/high）
 * @returns {string} 风险等级展示名称
 */
export function getScreenerRiskLabel(value) {
  if (value == null) return ''
  return screenerRiskOptions.value[value] || ''
}

export { userRiskLevels, rankingTypeNames, screenerRiskOptions }