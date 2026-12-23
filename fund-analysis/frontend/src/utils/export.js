/**
 * CSV导出工具模块
 *
 * <p>提供CSV格式数据导出功能，支持自选列表、排行榜等数据的导出。
 * 排行榜类型名称从后端公开配置动态获取，代码中不写死。</p>
 */
import { loadAppConfig, getRankingTypeName } from '@/utils/appConfig'

/**
 * 将数据导出为CSV文件
 *
 * @param {Array<Object>} data - 要导出的数据数组
 * @param {Array<{key: string, label: string}>} columns - 列配置
 * @param {string} filename - 文件名（不含扩展名）
 */
export function exportToCSV(data, columns, filename) {
  if (!data || data.length === 0) {
    return
  }

  // 构建CSV内容
  const header = columns.map(col => `"${col.label}"`).join(',')
  const rows = data.map(row => {
    return columns.map(col => {
      const value = row[col.key]
      if (value == null) return '""'
      // 处理包含逗号或引号的值
      const str = String(value).replace(/"/g, '""')
      return `"${str}"`
    }).join(',')
  })

  const csv = [header, ...rows].join('\n')

  // 添加BOM头以支持中文
  const BOM = '﻿'
  const blob = new Blob([BOM + csv], { type: 'text/csv;charset=utf-8;' })

  // 创建下载链接
  const link = document.createElement('a')
  const url = URL.createObjectURL(blob)
  link.setAttribute('href', url)
  link.setAttribute('download', `${filename}_${new Date().toISOString().split('T')[0]}.csv`)
  link.style.visibility = 'hidden'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

/**
 * 导出自选列表
 *
 * @param {Array} watchlist - 自选基金列表
 * @param {Object} estimates - 估值数据
 */
export function exportWatchlist(watchlist, estimates) {
  const columns = [
    { key: 'fundCode', label: '基金代码' },
    { key: 'fundName', label: '基金名称' },
    { key: 'fundTypeName', label: '基金类型' },
    { key: 'dailyReturn', label: '日涨幅(%)' },
    { key: 'return1w', label: '近1周(%)' },
    { key: 'return1m', label: '近1月(%)' },
    { key: 'return1y', label: '近1年(%)' },
    { key: 'currentNav', label: '最新净值' },
    { key: 'currentValue', label: '当前市值(元)' },
    { key: 'profitLoss', label: '盈亏(元)' },
    { key: 'profitRate', label: '盈亏比例(%)' }
  ]

  const data = watchlist.map(fund => {
    const est = estimates[fund.fundCode] || {}
    return {
      fundCode: fund.fundCode,
      fundName: fund.fundName,
      fundTypeName: fund.fundTypeName || '-',
      dailyReturn: est.dailyReturn || '-',
      return1w: est.return1w || '-',
      return1m: est.return1m || '-',
      return1y: est.return1y || '-',
      currentNav: est.currentNav || '-',
      currentValue: est.currentValue || '-',
      profitLoss: est.profitLoss || '-',
      profitRate: est.profitRate || '-'
    }
  })

  exportToCSV(data, columns, '自选基金列表')
}

/**
 * 导出排行榜
 *
 * @param {Array} rankList - 排行榜数据
 * @param {string} rankType - 排行类型
 */
export async function exportRankings(rankList, rankType) {
  await loadAppConfig()

  const columns = [
    { key: 'rank', label: '排名' },
    { key: 'fundCode', label: '基金代码' },
    { key: 'fundName', label: '基金名称' },
    { key: 'metricValue', label: '指标值' },
    { key: 'return1w', label: '近1周(%)' },
    { key: 'return1m', label: '近1月(%)' },
    { key: 'return1y', label: '近1年(%)' }
  ]

  const data = rankList.map(item => ({
    rank: item.rank,
    fundCode: item.fundCode,
    fundName: item.fundName,
    metricValue: item.metricValue,
    return1w: item.return1w || '-',
    return1m: item.return1m || '-',
    return1y: item.return1y || '-'
  }))

  const typeName = getRankingTypeName(rankType) || rankType
  exportToCSV(data, columns, `基金排行榜_${typeName}`)
}