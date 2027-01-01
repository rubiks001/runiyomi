// Without internet, a visit gets offline.html instead of the browser's error. Everything else always comes from the network,
// so nobody sees an old version of the site. Only the files that page needs are kept.
const NAME = "offline-e34c3f1e1e";
const FILES = ["/offline", "/style.css", "/dark-room.js", "/cube.js", "/icon.svg", "/fonts/archivo.woff2"];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(NAME).then((cache) => cache.addAll(FILES.map((file) => new Request(file, { cache: "reload" })))).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (event) => {
  event.waitUntil(caches.keys().then((names) => Promise.all(names.filter((name) => name !== NAME).map((name) => caches.delete(name)))).then(() => self.clients.claim()));
});

self.addEventListener("fetch", (event) => {
  const { request } = event, { origin, pathname } = new URL(request.url);
  if (request.method !== "GET" || origin !== location.origin || pathname.startsWith("/downloads/")) return;
  const kept = request.mode === "navigate" ? "/offline" : FILES.includes(pathname) ? pathname : null;
  if (kept) event.respondWith(fetch(request).catch(() => caches.match(kept).then((answer) => answer ?? Response.error())));
});
