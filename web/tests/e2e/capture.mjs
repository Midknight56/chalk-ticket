// Captures every route of layout.routes.json at phone and desktop size, from the test build (fixed records, a fake
// model). Headless, muted, port 4177, a fresh browser profile per picture. Writes captures/web/<size>/<nn>-<route>.png.
// Run from web/: npm run build:test && node tests/e2e/capture.mjs [--only <route name>]
import { spawn, spawnSync } from 'node:child_process';
import { mkdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';

holdIfGameUp('capture'); // opens a browser: not while a game is up (exit 3)

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = join(HERE, '..', '..', '..');
const OUT = join(ROOT, 'captures', 'web');
const PORT = 4177;
const BASE = `http://127.0.0.1:${PORT}`;
const SIZES = [
  { name: 'phone', width: 412, height: 915, mobile: true, scale: 2 },
  { name: 'desktop', width: 1280, height: 800, mobile: false, scale: 1 },
];
const cfg = JSON.parse(readFileSync(join(ROOT, 'layout.routes.json'), 'utf8'));
const only = process.argv.includes('--only') ? process.argv[process.argv.indexOf('--only') + 1] : null;
const slug = (s) => s.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

async function step(page, s) {
  if (s.click) await page.click(s.click);
  else if (s.fill) await page.fill(s.fill[0], s.fill[1]);
  else if (s.press) await page.keyboard.press(s.press);
  else if (s.waitFor) await page.waitForSelector(s.waitFor, { timeout: 15_000 });
  else if (s.wait) await page.waitForTimeout(s.wait);
  else if (s.eval) await page.evaluate(s.eval);
}

const server = spawn(`npx --no-install vite preview --mode testbuild --host 127.0.0.1 --port ${PORT} --strictPort`, { cwd: join(ROOT, 'web'), shell: true, windowsHide: true, stdio: 'ignore' });
const stop = () => { try { spawnSync(`taskkill /pid ${server.pid} /T /F`, { shell: true, stdio: 'ignore' }); } catch { /* gone */ } };
let shots = 0, failed = 0;
try {
  for (let i = 0; i < 60; i++) { try { if ((await fetch(BASE)).ok) break; } catch { /* not yet */ } await new Promise((r) => setTimeout(r, 500)); }
  const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
  for (const size of SIZES) {
    mkdirSync(join(OUT, size.name), { recursive: true });
    for (const [i, route] of cfg.routes.entries()) {
      if (only && route.name !== only) continue;
      const context = await browser.newContext({ viewport: { width: size.width, height: size.height }, isMobile: size.mobile, hasTouch: size.mobile, deviceScaleFactor: size.scale, reducedMotion: 'reduce' });
      const page = await context.newPage();
      const file = join(OUT, size.name, `${String(i + 1).padStart(2, '0')}-${slug(route.name)}.png`);
      try {
        await page.goto(BASE + route.path, { waitUntil: 'load', timeout: 30_000 });
        await page.waitForSelector(route.waitFor ?? cfg.waitFor, { timeout: 15_000 });
        for (const s of route.steps ?? []) await step(page, s);
        await page.evaluate(() => document.fonts?.ready);
        await page.waitForTimeout(cfg.settleMs ?? 400);
        await page.screenshot({ path: file, fullPage: false });
        shots++;
      } catch (e) {
        failed++;
        console.log(`FAIL ${route.name} @ ${size.name}: ${String(e.message).split('\n')[0]}`);
      }
      await context.close();
    }
  }
  await browser.close();
} finally { stop(); }
console.log(`captures: ${shots} pictures, ${failed} failed, in ${OUT}`);
process.exit(failed ? 1 : 0);
