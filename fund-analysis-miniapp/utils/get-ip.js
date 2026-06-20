/**
 * 获取本机局域网 IP 地址
 * 用于小程序开发时自动配置后端地址
 */
const os = require('os')

function getLocalIP() {
  const interfaces = os.networkInterfaces()
  for (const name of Object.keys(interfaces)) {
    for (const iface of interfaces[name]) {
      // 跳过内部地址和非 IPv4
      if (iface.internal || iface.family !== 'IPv4') continue
      // 跳过 VMware 虚拟网卡
      if (name.includes('VMware') || name.includes('VMnet')) continue
      // 跳过 Docker / WSL 虚拟网卡
      if (name.includes('Docker') || name.includes('WSL') || name.includes('vEthernet')) continue
      return iface.address
  }
  }
  // 兜底：返回第一个非内部 IPv4
  for (const name of Object.keys(interfaces)) {
    for (const iface of interfaces[name]) {
      if (!iface.internal && iface.family === 'IPv4') {
        return iface.address
      }
    }
  }
  return '127.0.0.1'
}

// 直接运行时输出 IP
if (require.main === module) {
  const ip = getLocalIP()
  console.log(ip)
}

module.exports = { getLocalIP }
