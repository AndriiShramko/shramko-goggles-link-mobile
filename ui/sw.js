/* Shramko Goggles Link Mobile: the service worker of the prototype UI (AGPL-3.0-or-later).
 * It caches only the files of ui/ so the page opens offline after the first visit. It never asks another host:
 * every request that is not a GET of one of the files below goes through untouched. Bump GGL_SW_VERSION when the
 * files change, so visitors get the new cache on their next visit. The prototype streams nothing. */
'use strict';
var GGL_SW_VERSION = 'ggl-mobile-ui-v1';
var GGL_SW_FILES = [
  './',
  './index.html',
  './styles.css',
  './app.js',
  './manifest.webmanifest',
  './ecosystem.json',
  './i18n/en.json',
  './i18n/pl.json',
  './i18n/uk.json',
  './i18n/ru.json'
];
var GGL_SW_PATHS = GGL_SW_FILES.map(function (file) { return new URL(file, self.location.href).pathname; });

self.addEventListener('install', function (event) {
  event.waitUntil(
    caches.open(GGL_SW_VERSION).then(function (cache) { return cache.addAll(GGL_SW_FILES); })
      .then(function () { return self.skipWaiting(); })
  );
});

self.addEventListener('activate', function (event) {
  event.waitUntil(
    caches.keys().then(function (keys) {
      return Promise.all(keys.filter(function (key) { return key !== GGL_SW_VERSION; })
        .map(function (key) { return caches.delete(key); }));
    }).then(function () { return self.clients.claim(); })
  );
});

self.addEventListener('fetch', function (event) {
  var request = event.request;
  if (request.method !== 'GET') { return; }
  var url = new URL(request.url);
  if (url.origin !== self.location.origin) { return; }   // never touch another host
  if (GGL_SW_PATHS.indexOf(url.pathname) < 0) { return; }   // only the files of ui/
  event.respondWith(
    caches.match(request, {ignoreSearch: true}).then(function (hit) {
      return hit || fetch(request);
    })
  );
});