// Writes dist/sw.js after the build: the service worker that saves every built file (app code, fonts, rule tables,
// schemas, templates and garment drawings are all in the bundle) so a reload works with no signal (spec 16.A15,
// "Offline app reload"). The cache is named for a hash of the files, so a new build is a new version.
// An update waits: it turns on only when the page sends SKIP_WAITING ("Update after saving", spec 16.A15 "App update").
import { createHash } from 'node:crypto';
import { readdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { join, relative } from 'node:path';

/** The worker's text for these built files (paths relative to the site root). */
export function swSource(files, version) {
  const urls = ['/', ...files.map((f) => '/' + f.replace(/\\/g, '/'))];
  return `// Built by sw-plugin.mjs. Do not edit.
const CACHE = ${JSON.stringify('chalk-' + version)};
const FILES = ${JSON.stringify(urls)};

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(FILES)));
});

self.addEventListener('activate', (e) => {
  e.waitUntil((async () => {
    for (const k of await caches.keys()) if (k !== CACHE && k.startsWith('chalk-')) await caches.delete(k);
    await self.clients.claim();
  })());
});

self.addEventListener('message', (e) => {
  if (e.data && e.data.type === 'SKIP_WAITING') self.skipWaiting();
});

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;
  if (req.mode === 'navigate') {
    const page = url.pathname === '/privacy' || url.pathname === '/privacy.html' ? '/privacy.html' : '/index.html';
    e.respondWith(fetch(req).catch(() => caches.match(page, { cacheName: CACHE, ignoreVary: true })));
    return;
  }
  e.respondWith(caches.match(req, { cacheName: CACHE, ignoreVary: true }).then((hit) => hit || fetch(req)));
});
`;
}

function walk(dir) {
  const out = [];
  for (const n of readdirSync(dir)) {
    const p = join(dir, n);
    if (statSync(p).isDirectory()) out.push(...walk(p));
    else out.push(p);
  }
  return out;
}

export function swPlugin() {
  let outDir = 'dist';
  return {
    name: 'chalk-sw',
    apply: 'build',
    configResolved(c) { outDir = c.build.outDir.startsWith('/') || /^[A-Za-z]:/.test(c.build.outDir) ? c.build.outDir : join(c.root, c.build.outDir); },
    closeBundle() {
      const files = walk(outDir).map((p) => relative(outDir, p).replace(/\\/g, '/')).filter((f) => f !== 'sw.js').sort();
      const h = createHash('sha256');
      for (const f of files) { h.update(f); h.update(readFileSync(join(outDir, f))); }
      writeFileSync(join(outDir, 'sw.js'), swSource(files, h.digest('hex').slice(0, 16)));
    },
  };
}
