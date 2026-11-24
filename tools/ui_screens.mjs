// Pictures of every route of the web app on the redesign tokens (24 Nov 2026): 390 light, and 320 wide with text at 200% dark.
// Usage: node tools/ui_screens.mjs [--skip <route name>]...   writes docs/receipts/ui-overhaul/web-<route>-<row>.png
// Headless and muted. Builds the test build (fake model), starts its own preview server on a free port, and stops it.
import { execSync } from 'node:child_process';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { kitGateFolder } from './find-kit.mjs';

const root = resolve(import.meta.dirname, '..');
const argv = process.argv.slice(2);
const skip = argv.flatMap((a, i) => (a === '--skip' ? [argv[i + 1]] : []));
const out = join(root, 'docs/receipts/ui-overhaul');
mkdirSync(out, { recursive: true });
const ROWS = [
  { id: '390-light', scheme: 'light', w: 390, h: 844, text: 1 },
  { id: '320-200-dark', scheme: 'dark', w: 320, h: 568, text: 2 },
];

function bigText(scale) {
  const els = [...document.querySelectorAll('body *')];
  const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
  els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i] * scale}px`, 'important'); });
}

const gates = kitGateFolder(root);
const { loadChromium, runStep, startServer, stopServer, slug } = await import(pathToFileURL(join(gates, '_browser.mjs')).href);
const cfg = JSON.parse(readFileSync(join(root, 'layout.routes.json'), 'utf8'));
const routes = cfg.routes.filter((r) => !skip.includes(r.name));
const { chromium, error } = loadChromium(join(root, 'web'));
if (error) throw new Error(error);
execSync('npm --prefix web run build:test', { cwd: root, stdio: 'ignore', windowsHide: true });
const server = await startServer('npm --prefix web run preview:test -- --port {port} --strictPort', 'http://127.0.0.1:{port}', root);
const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
try {
  for (const route of routes) {
    for (const row of ROWS) {
      const ctx = await browser.newContext({ viewport: { width: row.w, height: row.h }, deviceScaleFactor: 1, colorScheme: row.scheme, serviceWorkers: 'block' });
      const page = await ctx.newPage();
      try {
        await page.goto(server.url + route.path);
        await page.waitForSelector(route.waitFor ?? cfg.waitFor ?? 'main', { timeout: 15_000 });
        for (const step of route.steps ?? []) await runStep(page, step);
        await page.waitForTimeout(route.settleMs ?? cfg.settleMs ?? 400);
        if (row.text !== 1) await page.evaluate(bigText, row.text);
        await page.evaluate(() => window.scrollTo(0, 0));
        // The whole screen in one picture: the window grows to the page, so a pinned bar sits at its foot.
        const tall = await page.evaluate(() => document.documentElement.scrollHeight);
        if (tall > row.h) { await page.setViewportSize({ width: row.w, height: Math.min(tall, 6000) }); await page.waitForTimeout(300); }
        const file = join(out, `web-${slug(route.name)}-${row.id}.png`);
        writeFileSync(file, await page.screenshot());
        console.log(file);
      } catch (e) {
        console.log(`${route.name} ${row.id}: could not shoot: ${String(e.message).split('\n')[0]}`);
      } finally { await ctx.close(); }
    }
  }
} finally {
  await browser.close();
  stopServer(server);
}
