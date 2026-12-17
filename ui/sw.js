/* Shramko Goggles Link Mobile: the service worker of the prototype UI (AGPL-3.0-or-later).
 * It caches only the files of ui/ so the page opens offline after the first visit. It never asks another host:
 * every request that is not a GET of one of the files below goes through untouched. The prototype streams nothing.
 *
 * Freshness: the page itself (index.html, ./) goes to the network first and falls back to the cache only offline;
 * every other file is answered from the cache at once and refreshed from the network behind it
 * (stale-while-revalidate), so a returning visitor gets the new files on the next load even when nobody bumped
 * GGL_SW_VERSION. Still bump it when the list below changes: the new worker then drops the old cache. */
'use strict';
var GGL_SW_VERSION = 'ggl-mobile-ui-v3';
var GGL_SW_FILES = [
  './',
  './index.html',
  './styles.css',
  './app.js',
  './manifest.webmanifest',
  './app-icon.svg',
  './ecosystem.json',
  './i18n/en.json',
  './i18n/pl.json',
  './i18n/uk.json',
  './i18n/ru.json',
  './i18n/zh.json'
];
var GGL_SW_PATHS = GGL_SW_FILES.map(function (file) { return new URL(file, self.location.href).pathname; });
var GGL_SW_PAGES = [new URL('./', self.location.href).pathname, new URL('./index.html', self.location.href).pathname];

self.addEventListener('install', function (event) {
  event.waitUntil(
    caches.open(GGL_SW_VERSION).then(function (cache) { return cache.addAll(GGL_SW_FILES); })
      .then(function () { return self.skipWaiting(); })
  );
});

self.addEventListener('activate', function (event) {
  event.waitUntil(
    caches.keys().then(function (keys) {
      return Promise.all(keys.filter(function (key) { return key.indexOf('ggl-mobile-ui-') === 0 && key !== GGL_SW_VERSION; })
        .map(function (key) { return caches.delete(key); }));
    }).then(function () { return self.clients.claim(); })
  );
});

// Fetch from the network and keep a good same-origin answer in the cache under the path without the query
// (?lang=, ?audit= must not grow the cache). Resolves once the copy is stored (so waitUntil covers the write);
// rejects when the network is down.
function gglRefresh(request, key) {
  return fetch(request).then(function (response) {
    if (!response || !response.ok || response.type !== 'basic') { return response; }
    var copy = response.clone();
    return caches.open(GGL_SW_VERSION)
      .then(function (cache) { return cache.put(key, copy); })
      .then(function () { return response; }, function () { return response; });
  });
}

self.addEventListener('fetch', function (event) {
  var request = event.request;
  if (request.method !== 'GET') { return; }
  var url = new URL(request.url);
  if (url.origin !== self.location.origin) { return; }   // never touch another host
  if (GGL_SW_PATHS.indexOf(url.pathname) < 0) { return; }   // only the files of ui/
  var key = url.origin + url.pathname;
  var cached = caches.match(key);

  if (request.mode === 'navigate' || GGL_SW_PAGES.indexOf(url.pathname) >= 0) {
    // The page: network first, the cached copy only when offline.
    event.respondWith(gglRefresh(request, key).catch(function () {
      return cached.then(function (hit) { return hit || Response.error(); });
    }));
    return;
  }

  // Everything else: the cached copy now, a fresh one in the cache for the next load.
  var fresh = gglRefresh(request, key);
  event.waitUntil(fresh.catch(function () { /* offline: keep the cached copy */ }));
  event.respondWith(cached.then(function (hit) { return hit || fresh; }));
});
