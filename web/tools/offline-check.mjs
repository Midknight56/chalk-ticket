// Offline reload check (spec 16.A15 "Offline app reload"): serves the test build, loads it once with signal, then with
// no signal reloads it and opens a # route. Each load must come from the service worker and draw the app with its own
// fonts. Headless, muted, one browser; stops only its own server. Run after `npm run build:test`:
//   node tools/offline-check.mjs
import { createRequire } from 'node:module';
import { resolve } from 'node:path';
import { spawn, spawnSync } from 'node:child_process';

const web = resolve(import.meta.dirname, '..');
const { chromium } = createRequire(resolve(web, 'package.json'))('playwright');
// A port nobody listens on.
const used = spawnSync('netstat', ['-ano'], { encoding: 'utf8', windowsHide: true }).stdout ?? '';
let port = 4600 + Math.floor(Math.random() * 300);
while (used.includes(`:${port} `)) port++;
const base = `http://127.0.0.1:${port}`;
const server = spawn('npm', ['run', 'preview:test', '--', '--port', String(port), '--strictPort'], { cwd: web, shell: true, stdio: 'ignore', windowsHide: true });
const fail = (m) => { throw new Error(m); };
let code = 0;
try {
  for (let i = 0; i < 60; i++) { try { if ((await fetch(base)).ok) break; } catch { /* not up yet */ } await new Promise((r) => setTimeout(r, 500)); }
  const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
  const ctx = await browser.newContext({ viewport: { width: 375, height: 667 } });
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  page.on('requestfailed', (r) => errors.push(`request failed: ${r.url()} ${r.failure()?.errorText}`));

  await page.goto(base + '/');
  await page.waitForSelector('main');
  if (!/chalk/i.test(await page.title())) fail(`not Chalk Ticket on port ${port}`);
  const ok = await page.evaluate(async () => {
    await navigator.serviceWorker.ready;
    for (let i = 0; i < 40 && !navigator.serviceWorker.controller; i++) await new Promise((r) => setTimeout(r, 250));
    return !!navigator.serviceWorker.controller;
  });
  if (!ok) fail('the service worker never took control');
  const saved = await page.evaluate(async () => (await (await caches.open((await caches.keys())[0])).keys()).length);

  await ctx.setOffline(true);
  for (const path of ['/', '/#/settings']) {
    let resp = await page.goto(base + path);
    if (resp === null) resp = await page.reload(); // a # change keeps the page: reload it
    if (!resp?.fromServiceWorker()) fail(`${path}: not answered by the service worker`);
    await page.waitForSelector('main h1', { timeout: 10_000 });
    const fonts = await page.evaluate(async () => { await document.fonts.ready; return [...document.fonts].filter((f) => f.status === 'loaded').length; });
    if (fonts < 1) fail(`${path}: no font loaded offline`);
    console.log(`offline ${path}: drawn, ${fonts} fonts`);
  }
  if (errors.length) fail(errors.join('; '));
  console.log(`offline-check: PASS (${saved} files saved, 2 loads with no signal)`);
  await browser.close();
} catch (e) {
  console.log(`offline-check: FAIL ${e.message}`);
  code = 1;
} finally {
  spawnSync('taskkill', ['/pid', String(server.pid), '/T', '/F'], { stdio: 'ignore', windowsHide: true });
}
process.exit(code);
