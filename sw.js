// Offline cache for the app shell. Bump VERSION (with APP_VERSION in index.html) on every release.
const VERSION='daily-test-1.25.0';
const FILES=['./','index.html','manifest.webmanifest','pdf.min.js','pdf.worker.min.js','icon-192.png','icon-512.png','icon-maskable-512.png','builtin/mole-concept.pdf','builtin/some-basic-concepts.pdf','builtin/vectors.pdf','builtin/vectors-questions.pdf'];
self.addEventListener('install',e=>{e.waitUntil(caches.open(VERSION).then(c=>c.addAll(FILES.map(f=>new Request(f,{cache:'reload'})))).then(()=>self.skipWaiting()))});
self.addEventListener('activate',e=>{e.waitUntil(caches.keys().then(k=>Promise.all(k.filter(x=>x.startsWith('daily-test-')&&x!==VERSION).map(x=>caches.delete(x)))).then(()=>self.clients.claim()))});
self.addEventListener('fetch',e=>{
  if(e.request.method!=='GET')return;
  if(new URL(e.request.url).pathname.includes('/notes/'))return; // the Notes app (notes/) has its own service worker and cache
  // Page: always ask the server first (revalidating the browser cache) so updates show up at once; offline → cached copy.
  if(e.request.mode==='navigate'){e.respondWith(fetch(e.request.url,{cache:'no-cache',credentials:'same-origin'}).then(r=>{const c=r.clone();caches.open(VERSION).then(x=>x.put('index.html',c));return r}).catch(()=>caches.match('index.html')));return}
  e.respondWith(caches.match(e.request).then(r=>r||fetch(e.request)));
});
