// FM Mesai: yalnızca uygulama kabuğunu (statik dosyalar) önbelleğe alır. Kişisel veri, token veya GitHub API yanıtı ASLA önbelleğe alınmaz.
const SURUM = "fm-web-v1";
const KABUK = ["./", "index.html", "css/uygulama.css", "js/app.js", "js/kripto.js", "js/kurallar.js", "js/github.js", "js/oturum.js", "js/depo.js", "js/rapor.js", "js/kullanicilar.js", "js/ikonlar.js", "config.js", "manifest.webmanifest", "ikon/ikon-192.png", "ikon/ikon-512.png", "ikon/apple-touch-icon.png", "ikon/favicon-64.png"];

self.addEventListener("install", (e) => {
  e.waitUntil(caches.open(SURUM).then((c) => c.addAll(KABUK)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", (e) => {
  e.waitUntil(caches.keys().then((ks) => Promise.all(ks.filter((k) => k !== SURUM).map((k) => caches.delete(k)))).then(() => self.clients.claim()));
});

// Önce ağ (güncel sürüm), ağ yoksa önbellek. Yalnızca aynı kaynaktaki GET istekleri.
self.addEventListener("fetch", (e) => {
  const u = new URL(e.request.url);
  if (e.request.method !== "GET" || u.origin !== self.location.origin) return;
  e.respondWith(
    fetch(e.request).then((y) => {
      if (y.ok) { const kopya = y.clone(); caches.open(SURUM).then((c) => c.put(e.request, kopya)); }
      return y;
    }).catch(() => caches.match(e.request).then((y) => y || caches.match("index.html")))
  );
});
