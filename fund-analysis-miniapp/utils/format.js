function formatReturn(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num)) return '-'
  const prefix = num > 0 ? '+' : ''
  return prefix + num.toFixed(2) + '%'
}

function formatPercent(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num)) return '-'
  return num.toFixed(2) + '%'
}

function formatMoney(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num)) return '-'
  return num.toFixed(2)
}

function formatChange(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num)) return '-'
  const prefix = num > 0 ? '+' : ''
  return prefix + num.toFixed(2) + '%'
}

function formatAmt(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num)) return '-'
  const prefix = num > 0 ? '+' : ''
  return prefix + num.toFixed(2)
}

function getReturnClass(val) {
  if (val === null || val === undefined || val === '') return 'text-flat'
  const num = parseFloat(val)
  if (isNaN(num)) return 'text-flat'
  if (num > 0) return 'text-rise'
  if (num < 0) return 'text-fall'
  return 'text-flat'
}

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

function getRiskTag(level) {
  const tags = { 1: 'info', 2: 'success', 3: '', 4: 'warning', 5: 'danger' }
  return tags[level] || ''
}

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

function formatNetAsset(val) {
  if (val === null || val === undefined || val === '') return '-'
  const num = parseFloat(val)
  if (isNaN(num)) return '-'
  if (num >= 100000000) return (num / 100000000).toFixed(2) + '亿'
  if (num >= 10000) return (num / 10000).toFixed(2) + '万'
  return num.toFixed(2)
}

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
