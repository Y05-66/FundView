/**
 * 服务器自动发现工具
 * 在局域网内自动寻找后端服务器
 */

const DEFAULT_PORT = '8080'
const CONNECT_TIMEOUT = 3000

/**
 * 从手机 IP 推算同一网段的服务器地址列表
 */
function getSubnetHosts(phoneIp) {
  if (!phoneIp || !phoneIp.includes('.')) return []

  const parts = phoneIp.split('.')
  const subnet = parts.slice(0, 3).join('.')
  const myLast = parseInt(parts[3])

  // 常见的服务器 IP（优先级从高到低）
  const candidates = [
    `${subnet}.1`,      // 网关/路由器
    `${subnet}.100`,    // 常用静态 IP
    `${subnet}.10`,
    `${subnet}.2`,
    `${subnet}.200`,
    `${subnet}.50`,
    `${subnet}.101`,
    `${subnet}.102`,
    `${subnet}.103`,
    `${subnet}.104`,
    `${subnet}.105`,
  ]

  // 去掉手机自己的 IP
  return candidates.filter(ip => ip !== phoneIp)
}

/**
 * 测试单个 IP 是否能连通后端
 */
function testConnection(ip, port) {
  return new Promise((resolve) => {
    const timer = setTimeout(() => {
      resolve(false)
    }, CONNECT_TIMEOUT)

    wx.request({
      url: `http://${ip}:${port}/api/v1/funds?page=1&size=1`,
      method: 'GET',
      timeout: CONNECT_TIMEOUT,
      success: (res) => {
        clearTimeout(timer)
        resolve(res.statusCode === 200 && res.data && res.data.code === 200)
      },
      fail: () => {
        clearTimeout(timer)
        resolve(false)
      }
    })
  })
}

/**
 * 并发测试多个 IP，返回第一个能连通的
 */
async function findServer(ips, port) {
  // 每 3 个一组并发测试
  for (let i = 0; i < ips.length; i += 3) {
    const batch = ips.slice(i, i + 3)
    const results = await Promise.all(
      batch.map(async (ip) => {
        const ok = await testConnection(ip, port)
        return ok ? ip : null
      })
    )
    const found = results.find(r => r !== null)
    if (found) return found
  }
  return null
}

/**
 * 自动发现服务器
 * @returns {Promise<{ip: string, port: string, baseUrl: string} | null>}
 */
async function autoDiscover() {
  return new Promise((resolve) => {
    wx.getNetworkType({
      success: async (res) => {
        try {
          if (res.networkType === 'none') {
            resolve(null)
            return
          }

          // 获取手机 IP
          let phoneIp = ''

          // 尝试从 WiFi 信息获取 IP
          try {
            const wifiInfo = await new Promise((r) => {
              wx.getConnectedWifi({
                success: (w) => r(w.wifi || {}),
                fail: () => r({})
              })
            })
            // iOS 不一定返回 IP，Android 可能返回
            if (wifiInfo.IP) {
              phoneIp = wifiInfo.IP
            }
          } catch (e) {
            // ignore
          }

          // 如果没获取到 IP，用一种更简单的方式：
          // 直接尝试常见的网段
          const commonSubnets = ['192.168.1', '192.168.0', '192.168.31', '10.0.0', '10.10.10']
          const port = DEFAULT_PORT

          let candidates = []

          if (phoneIp) {
            // 有手机 IP，优先测试同一网段
            candidates = getSubnetHosts(phoneIp)
          }

          // 加上常见网段的网关
          for (const subnet of commonSubnets) {
            const gw = `${subnet}.1`
            if (!candidates.includes(gw)) {
              candidates.push(gw)
            }
          }

          console.log('[Discovery] 尝试发现服务器，候选 IP:', candidates.length, '个')
          const found = await findServer(candidates, port)

          if (found) {
            const baseUrl = `http://${found}:${port}/api/v1`
            console.log('[Discovery] 发现服务器:', baseUrl)
            resolve({ ip: found, port, baseUrl })
          } else {
            console.log('[Discovery] 未发现服务器')
            resolve(null)
          }
        } catch (e) {
          console.error('[Discovery] auto-discover failed:', e)
          resolve(null)
        }
      },
      fail: () => {
        resolve(null)
      }
    })
  })
}

module.exports = { autoDiscover }
