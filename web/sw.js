const SHELL=['/','/manifest.json','/icon-180.png','/icon-512.png'];
self.addEventListener('install',e=>{self.skipWaiting();e.waitUntil(caches.open('shell').then(c=>c.addAll(SHELL)))});
self.addEventListener('activate',e=>e.waitUntil(self.clients.claim()));
self.addEventListener('fetch',e=>{const u=new URL(e.request.url);if(SHELL.includes(u.pathname))e.respondWith(fetch(e.request).then(r=>r.ok?r:caches.match(u.pathname)).catch(()=>caches.match(u.pathname)))});
