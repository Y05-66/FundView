/**
 * 数据格式化工具模块
 *
 * 提供基金数据的统一格式化方法，包括收益率、百分比、金额的展示，
 * 以及涨跌颜色类名、风险等级标签、基金评级等辅助映射。
 */

/**
 * 格式化收益率（带正号），例如 +3.25%、-1.50%
 * @param {number|string|null} val - 收益率数值
 * @returns {string} 格式化后的收益率文本，无效值返回 '-'
 */
function formatReturn(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return '-'
  const prefix = num > 0 ? '+' : ''
  return prefix + num.toFixed(2) + '%'
}

/**
 * 格式化百分比（不带正号），例如 3.25%、-1.50%
 * @param {number|string|null} val - 百分比数值
 * @returns {string} 格式化后的百分比文本，无效值返回 '-'
 */
function formatPercent(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return '-'
  return num.toFixed(2) + '%'
}

/**
 * 格式化金额（保留两位小数），例如 1.25、0.98
 * @param {number|string|null} val - 金额数值
 * @returns {string} 格式化后的金额文本，无效值返回 '-'
 */
function formatMoney(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return '-'
  return num.toFixed(2)
}

/**
 * 格式化涨跌幅（带正号），与 formatReturn 逻辑相同，用于指数涨跌显示
 * @param {number|string|null} val - 涨跌幅数值
 * @returns {string} 格式化后的涨跌幅文本，无效值返回 '-'
 */
function formatChange(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return '-'
  const prefix = num > 0 ? '+' : ''
  return prefix + num.toFixed(2) + '%'
}

/**
 * 格式化涨跌额（带正号，不带百分号），例如 +0.05、-0.12
 * @param {number|string|null} val - 涨跌额数值
 * @returns {string} 格式化后的涨跌额文本，无效值返回 '-'
 */
function formatAmt(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return '-'
  const prefix = num > 0 ? '+' : ''
  return prefix + num.toFixed(2)
}

/**
 * 根据数值正负返回对应的涨跌 CSS 类名
 * @param {number|string|null} val - 数值
 * @returns {string} 'text-rise'（涨）/ 'text-fall'（跌）/ 'text-flat'（平或无效）
 */
function getReturnClass(val) {
  if (val === null || val === undefined || val === '') return 'text-flat'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return 'text-flat'
  if (num > 0) return 'text-rise'
  if (num < 0) return 'text-fall'
  return 'text-flat'
}

/**
 * 获取风险等级的中文标签
 * @param {number} level - 风险等级 1-5
 * @returns {string} 中文标签，如 '保守型 R1'、'激进型 R5'，无效值返回 '-'
 */
function getRiskLabel(level) {
  const labels = {
    1: '保守型 R1',
    2: '稳健型 R2',
    3: '平衡型 R3',
    4: '进取型 R4',
    5: '激进型 R5'
  }
  return labels[level] || '-'
}

/**
 * 获取风险等级对应的 Element Plus Tag 类型
 * @param {number} level - 风险等级 1-5
 * @returns {string} Tag 类型：'info'/'success'/''/'warning'/'danger'
 */
function getRiskTag(level) {
  const tags = { 1: 'info', 2: 'success', 3: '', 4: 'warning', 5: 'danger' }
  return tags[level] || ''
}

/**
 * 获取基金评级对应的 CSS 类名
 * @param {string} grade - 评级字符串（AAA/AA/A/BBB/BB/B）
 * @returns {string} CSS 类名，如 'grade-aaa'，无评级返回空字符串
 */
function getGradeClass(grade) {
  if (!grade) return ''
  const g = grade.toUpperCase()
  if (g === 'AAA') return 'grade-aaa'
  if (g === 'AA') return 'grade-aa'
  if (g === 'A') return 'grade-a'
  if (g === 'BBB') return 'grade-bbb'
  if (g === 'BB') return 'grade-bb'
  return 'grade-b'
}

/**
 * 获取基金评级的中文描述
 * @param {string} grade - 评级字符串（AAA/AA/A/BBB/BB/B）
 * @returns {string} 评级描述文本，无评级返回空字符串
 */
function getGradeDesc(grade) {
  if (!grade) return ''
  const descs = {
    'AAA': '优秀基金，各项指标均表现突出',
    'AA': '优良基金，大部分指标表现优秀',
    'A': '良好基金，整体表现较好',
    'BBB': '中等基金，表现一般',
    'BB': '偏弱基金，部分指标欠佳',
    'B': '较差基金，多数指标表现不佳'
  }
  return descs[grade.toUpperCase()] || ''
}

/**
 * 格式化净资产/份额（自动转换亿元/万），例如 12.35亿、5680.23万、3200.00
 * @param {number|string|null} val - 净资产数值（单位：元）
 * @returns {string} 格式化后的文本，无效值返回 '-'
 */
function formatNetAsset(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num) || !isFinite(num)) return '-'
  if (num >= 100000000) return (num / 100000000).toFixed(2) + '亿'
  if (num >= 10000) return (num / 10000).toFixed(2) + '万'
  return num.toFixed(2)
}

/**
 * 获取基金类型的中文名称
 * @param {number} type - 基金类型编号（1=股票型, 2=混合型, 3=债券型, 4=货币型, 5=另类投资, 6=FOF, 7=QDII, 8=美股基金）
 * @returns {string} 中文类型名称，未知类型返回 '其他'
 */
function getFundTypeName(type) {
  const names = {
    1: '股票型', 2: '混合型', 3: '债券型', 4: '货币型',
    5: '另类投资', 6: 'FOF', 7: 'QDII', 8: '美股基金'
  }
  return names[type] || '其他'
}

module.exports = {
  formatReturn, formatPercent, formatMoney, formatChange, formatAmt,
  getReturnClass, getRiskLabel, getRiskTag, getGradeClass, getGradeDesc,
  formatNetAsset, getFundTypeName
}
