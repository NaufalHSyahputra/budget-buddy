const cacheName = "budgetbuddy-app-v2.1.5";
const bootstrap = [
    "./", "./index.html", "./browser.js", "./receipts.js", "./sync-storage.js", "./manifest.json",
    "./favicon.ico", "./icon-192.png", "./icon-512.png",
    "./sqlite/sql-wasm-browser.js", "./sqlite/sql-wasm-browser.wasm",
];
const shellPaths = [new URL("./", self.registration.scope).pathname, new URL("./index.html", self.registration.scope).pathname];

self.addEventListener("install", (event) => {
    event.waitUntil((async () => {
        const cache = await caches.open(cacheName);
        const response = await fetch("./offline-assets.txt");
        if (!response.ok) throw new Error("Could not load the offline asset list.");
        const assets = (await response.text()).split("\n").filter(Boolean);
        await cache.addAll([...bootstrap, ...assets]);
        await self.skipWaiting();
    })());
});

self.addEventListener("activate", (event) => {
    event.waitUntil((async () => {
        const keys = await caches.keys();
        await Promise.all(keys.filter((key) => key.startsWith("financial-gps-app-") ||
            (key.startsWith("budgetbuddy-app-") && key !== cacheName)).map((key) => caches.delete(key)));
        const cache = await caches.open(cacheName);
        const requests = await cache.keys();
        await Promise.all(requests.filter((request) => {
            const url = new URL(request.url);
            return url.search && shellPaths.includes(url.pathname);
        }).map((request) => cache.delete(request)));
        await self.clients.claim();
    })());
});

self.addEventListener("fetch", (event) => {
    const request = event.request;
    if (request.method === "POST" && request.url === new URL("./share", self.registration.scope).href) {
        event.respondWith((async () => {
            try {
                const form = await request.formData();
                const text = String(form.get("text") || form.get("title") || "").slice(0, 1000);
                const destination = new URL("./", self.registration.scope);
                if (text) destination.hash = "/ingest?source=share_target&rawText=" + encodeURIComponent(text);
                return Response.redirect(destination.href, 303);
            } catch {
                return Response.redirect(self.registration.scope, 303);
            }
        })());
        return;
    }
    if (request.method !== "GET" || new URL(request.url).origin !== location.origin) return;
    event.respondWith(caches.open(cacheName).then(async (cache) => {
        const url = new URL(request.url);
        if (request.mode === "navigate" && shellPaths.includes(url.pathname)) {
            const shell = await cache.match(self.registration.scope);
            if (shell) return shell;
            url.search = "";
            return fetch(url, { referrerPolicy: "no-referrer" });
        }
        const cached = await cache.match(request);
        if (cached) return cached;
        const response = await fetch(request);
        if (response.ok) await cache.put(request, response.clone());
        return response;
    }));
});

self.addEventListener("notificationclick", (event) => {
    event.notification.close();
    event.waitUntil(self.clients.matchAll({ type: "window" }).then((windows) => {
        const app = windows.find((window) => window.url.startsWith(self.registration.scope));
        return app ? app.focus() : self.clients.openWindow(self.registration.scope);
    }));
});
