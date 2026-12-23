/**
 * 后端服务器地址解析工具
 *
 * 支持两种运行模式：
 * - Web 模式（VITE_API_BASE 为空）：所有接口走相对路径 /api、/uploads（由 nginx 或开发代理转发）
 * - APK 模式（VITE_API_BASE 指向后端服务器，如 http://192.168.1.100:8080）：接口与图片指向该绝对地址
 */

/** 后端服务基础地址（构建时注入，尾部无斜杠），为空表示同源相对路径 */
export const API_BASE = (import.meta.env.VITE_API_BASE || '').replace(/\/+$/, '')

/**
 * 将后端返回的相对路径（如 /uploads/xxx.png）解析为可访问的完整地址
 * @param {string} path - 相对路径或绝对地址
 * @returns {string} 可直接用于 img 的地址
 */
export function resolveUrl(path) {
  if (!path) return path
  // 已是绝对地址或本地数据，直接返回
  if (/^https?:\/\//i.test(path) || path.startsWith('data:')) return path
  if (!API_BASE) return path
  return `${API_BASE}${path.startsWith('/') ? path : '/' + path}`
}