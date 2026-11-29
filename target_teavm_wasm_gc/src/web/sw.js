/* Castle Client static-asset cache. Surge serves the same files on every visit;
   the service worker keeps the large EPK/Wasm payloads in Cache Storage (the
   web equivalent of a cookie jar for multi-megabyte assets). */
const CACHE = "castle-client-assets-__EAGLER_BUILD_ID__";
// The game requests the big payloads with this exact build-id query; cache the
// same URLs so the preloads and the game's fetches hit the same entries.
const V = "?v=__EAGLER_BUILD_ID__";
const CORE = [
  "index.html",
  "classes.wasm" + V,
  "classes.wasm-runtime.js" + V,
  "worker-bootstrap.js" + V,
  "mesh-worker.wasm" + V,
  "server-worker.wasm" + V,
  "assets.epk" + V,
  "sounds.epk" + V,
  "wispcraft.js",
  "favicon.png",
  "lang/en_us.json"
];

self.addEventListener("install", event => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    for (const path of CORE) {
      try {
        const response = await fetch(path, { cache: "reload" });
        if (response.ok) await cache.put(path, response);
      } catch (ignored) {
        // Optional files (server-worker, sounds) may be absent in lite builds.
      }
    }
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(key => key !== CACHE).map(key => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET" || new URL(request.url).origin !== self.location.origin) {
    return;
  }
  if (request.mode === "navigate") {
    event.respondWith(fetch(request).catch(() => caches.match("index.html")));
    return;
  }
  event.respondWith((async () => {
    const cache = await caches.open(CACHE);
    const hit = await cache.match(request);
    if (hit) return hit;
    try {
      const response = await fetch(request);
      if (response.ok) await cache.put(request, response.clone());
      return response;
    } catch (error) {
      return hit || Response.error();
    }
  })());
});
