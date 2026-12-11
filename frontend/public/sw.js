// Minimal, security-first UKHConnect PWA Service Worker.
// Never caches /api/** requests so authenticated sessions, CSRF tokens, and live data stay network-only.

self.addEventListener('install', () => {
  self.skipWaiting()
})

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim())
})

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url)
  if (url.pathname.startsWith('/api/')) {
    return
  }
  event.respondWith(fetch(event.request))
})
