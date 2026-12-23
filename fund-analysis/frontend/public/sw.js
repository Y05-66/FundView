/**
 * FundView Service Worker
 *
 * <p>提供离线缓存和资源预加载功能。</p>
 */

const CACHE_NAME = 'fundview-v3'
const STATIC_ASSETS = [
  '/',
  '/index.html',
  '/manifest.json'
]

// 安装事件：预缓存静态资源
self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return cache.addAll(STATIC_ASSETS)
    })
  )
  self.skipWaiting()
})

// 激活事件：清理旧缓存
self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((cacheNames) => {
      return Promise.all(
        cacheNames
          .filter((name) => name !== CACHE_NAME)
          .map((name) => caches.delete(name))
      )
    })
  )
  self.clients.claim()
})

// 拦截请求：网络优先，缓存备用
self.addEventListener('fetch', (event) => {
  const { request } = event
  const url = new URL(request.url)

  // 只处理同源请求
  if (url.origin !== location.origin) {
    return
  }

  // API请求：只使用网络
  if (url.pathname.startsWith('/api/')) {
    event.respondWith(fetch(request))
    return
  }

  // 静态资源：缓存优先（但排除 /src/ 等无 hash 的开发模块路径，避免驻留旧代码）
  if (isStaticAsset(url.pathname) && !url.pathname.startsWith('/src/')) {
    event.respondWith(
      caches.match(request).then((cached) => {
        if (cached) {
          // 后台更新缓存
          fetch(request).then((response) => {
            if (response.ok) {
              caches.open(CACHE_NAME).then((cache) => {
                cache.put(request, response)
              })
            }
          })
          return cached
        }
        return fetchAndCache(request)
      })
    )
    return
  }

  // 其他请求：网络优先
  event.respondWith(
    fetch(request)
      .then((response) => {
        if (response.ok) {
          const responseClone = response.clone()
          caches.open(CACHE_NAME).then((cache) => {
            cache.put(request, responseClone)
          })
        }
        return response
      })
      .catch(() => {
        return caches.match(request)
      })
  )
})

// 判断是否为静态资源
function isStaticAsset(pathname) {
  return pathname.match(/\.(js|css|png|jpg|jpeg|gif|svg|ico|woff|woff2|ttf|eot)$/)
}

// 获取并缓存
async function fetchAndCache(request) {
  const response = await fetch(request)
  if (response.ok) {
    const responseClone = response.clone()
    const cache = await caches.open(CACHE_NAME)
    cache.put(request, responseClone)
  }
  return response
}