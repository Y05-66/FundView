/**
 * 同步服务器 IP 到小程序配置
 * 自动获取本机局域网 IP，写入 config/server.json
 * 小程序启动时会读取该配置
 */
const fs = require('fs')
const path = require('path')
const { getLocalIP } = require('./utils/get-ip')

const ip = getLocalIP()
const port = '8080'
const baseUrl = `http://${ip}:${port}/api/v1`

const configDir = path.join(__dirname, 'config')
const configFile = path.join(configDir, 'server.json')

// 确保 config 目录存在
if (!fs.existsSync(configDir)) {
  fs.mkdirSync(configDir, { recursive: true })
}

// 写入配置
const config = { ip, port, baseUrl, updatedAt: new Date().toISOString() }
fs.writeFileSync(configFile, JSON.stringify(config, null, 2), 'utf-8')

console.log(`[sync-server] 本机 IP: ${ip}`)
console.log(`[sync-server] API 地址: ${baseUrl}`)
console.log(`[sync-server] 已写入: ${configFile}`)
