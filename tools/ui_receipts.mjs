// Pictures for the redesign (24 Nov 2026): each board screen beside the same screen of the real web app.
// Rows: 390 light, 390 dark, 320 with text at 200% light and dark (the text is doubled as reach-320.mjs does).
// Usage: node tools/ui_receipts.mjs <board file> [--only <nn>]   writes docs/receipts/ui-overhaul/<nn>-<screen>-<row>.png
// Headless and muted. Builds the test build (fake model), starts its own preview server on a free port, and stops it.
import { execSync } from 'node:child_process';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { kitGateFolder } from './find-kit.mjs';

const root = resolve(import.meta.dirname, '..');
const argv = process.argv.slice(2);
const board = argv[0];
if (!board) { console.error('usage: node tools/ui_receipts.mjs <board file> [--only <nn>]'); process.exit(2); }
const only = argv.includes('--only') ? argv[argv.indexOf('--only') + 1] : null;
const out = join(root, 'docs/receipts/ui-overhaul');
mkdirSync(out, { recursive: true });

const ROWS = [
  { id: '390-light', scheme: 'light', w: 390, h: 844, text: 1, board: 'light1' },
  { id: '390-dark', scheme: 'dark', w: 390, h: 844, text: 1, board: 'dark1' },
  { id: '320-200-light', scheme: 'light', w: 320, h: 568, text: 2, board: 'light2' },
  { id: '320-200-dark', scheme: 'dark', w: 320, h: 568, text: 2, board: 'dark2' },
];
// Each board screen and the app route (layout.routes.json) that shows the same screen.
const SCREENS = [
  { n: '01', slug: 'queue', label: '01 Queue', route: 'queue, open tickets' },
  { n: '02', slug: 'note', label: '02 Note', route: 'note' },
  { n: '03', slug: 'review', label: '03 Review', route: 'review, pins open' },
  { n: '04', slug: 'approve', label: '04 Approve', route: 'approve' },
  { n: '05', slug: 'ticket', label: '05 Ticket', route: 'job ticket' },
].filter((s) => !only || s.n === only);

function bigText(scale) {
  const els = [...document.querySelectorAll('body *')];
  const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
  els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i] * scale}px`, 'important'); });
}

const gates = kitGateFolder(root);
const { loadChromium, runStep, startServer, stopServer } = await import(pathToFileURL(join(gates, '_browser.mjs')).href);
const cfg = JSON.parse(readFileSync(join(root, 'layout.routes.json'), 'utf8'));
const { chromium, error } = loadChromium(join(root, 'web'));
if (error) throw new Error(error);
execSync('npm --prefix web run build:test', { cwd: root, stdio: 'ignore', windowsHide: true });
const server = await startServer('npm --prefix web run preview:test -- --port {port} --strictPort', 'http://127.0.0.1:{port}', root);
const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
try {
  // Board pictures: each row is a section named light1, dark1 (390) and light2, dark2 (320, text at 200%).
  const boardShots = {};
  const bp = await browser.newPage({ viewport: { width: 1800, height: 1200 } });
  await bp.goto(pathToFileURL(resolve(board)).href, { waitUntil: 'networkidle' });
  await bp.waitForTimeout(1500);
  for (const s of SCREENS) for (const row of ROWS) {
    boardShots[`${s.slug}-${row.id}`] = await bp.locator(`[data-fit-row="${row.board}"] [data-screen-label="${s.label}"]`).screenshot();
  }
  await bp.close();

  for (const s of SCREENS) {
    const route = cfg.routes.find((r) => r.name === s.route);
    if (!route) throw new Error(`no route ${s.route}`);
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
        // The whole screen in one picture, as the board draws it: the window grows to the page.
        const tall = await page.evaluate(() => document.documentElement.scrollHeight);
        if (tall > row.h) { await page.setViewportSize({ width: row.w, height: Math.min(tall, 6000) }); await page.waitForTimeout(300); }
        await compose(`${s.n}-${s.slug}-${row.id}`, boardShots[`${s.slug}-${row.id}`], await page.screenshot(), row);
      } catch (e) {
        console.log(`${s.slug} ${row.id}: could not shoot: ${String(e.message).split('\n')[0]}`);
      } finally { await ctx.close(); }
    }
  }
} finally {
  await browser.close();
  stopServer(server);
}

async function compose(name, boardPng, appPng, row) {
  const p = await browser.newPage({ viewport: { width: 1000, height: 1000 } });
  const img = (b) => `data:image/png;base64,${b.toString('base64')}`;
  await p.setContent(`<body style="margin:0;padding:16px;background:#fff;font:14px system-ui;display:flex;gap:40px;align-items:flex-start;width:max-content">
    <div><div style="margin:0 0 8px">Board</div><img src="${img(boardPng)}" style="width:${row.w}px"></div>
    <div><div style="margin:0 0 8px">App (Chalk Ticket web, ${row.w} pt${row.text === 2 ? ', text 200%' : ''}, ${row.scheme})</div><img src="${img(appPng)}" style="width:${row.w}px"></div></body>`);
  await p.waitForFunction(() => [...document.images].every((i) => i.complete && i.naturalHeight > 0));
  const tall = await p.evaluate(() => document.documentElement.scrollHeight);
  await p.setViewportSize({ width: 1000, height: tall });
  const file = join(out, `${name}.png`);
  writeFileSync(file, await p.screenshot({ fullPage: true }));
  await p.close();
  console.log(file);
}
