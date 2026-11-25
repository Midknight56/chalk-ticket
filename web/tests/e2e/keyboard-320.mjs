// A 320 x 568 phone with all text at 200% and the keyboard open (260 px, as the reach check: 308 left). On every screen
// and sheet with a text field, each field with focus shows whole with nothing on top of it, and each main or delete
// button can be brought into view, whole and uncovered. Then the control: with the bars forced to stay on screen, the
// same check must find them over a field or a button.
//
// Usage: node web/tests/e2e/keyboard-320.mjs [--only <route name>] [--no-build]   (or npm --prefix web run keyboard320)
// Exit: 0 pass, 1 fail, 2 setup error, 3 not run (free memory under 8 GB). Headless and muted.
import { execSync } from 'node:child_process';
import { mkdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';
import { loadChromium, runStep, startServer, stopServer, waitForMemory, slug } from '../../../tools/gates/_browser.mjs';

const root = resolve(import.meta.dirname, '..', '..', '..');
const argv = process.argv.slice(2);
const only = argv.includes('--only') ? argv[argv.indexOf('--only') + 1] : null;
const W = 320, H = 568, KEYBOARD = 260;
const TYPED = ':is(textarea, input:not([type=checkbox], [type=radio], [type=file], [type=hidden], [type=date], [type=range])):not([readonly], [disabled]):visible';
const BUTTONS = '.btn.main:visible, .btn.danger:visible';
/** Forced on for the control: the bars that a short screen lets scroll away are pinned again. */
const PINNED = '.top { position: sticky !important; top: 0 !important; } .nav { position: fixed !important; bottom: 0 !important; } .bottom-bar { position: fixed !important; bottom: 0 !important; left: 0; right: 0; }';
const button = (name) => `role=button[name="${name}"] >> nth=0`;
/** A sheet with fields that the screen list does not open. */
const EXTRA = [
  { name: 'sheet: ticket customer', path: '/', steps: [{ eval: "window.__chalkSeed('ticket')" }, { waitFor: '[data-testid=garment-map]' }, { click: button('More actions') }, { click: button('Customer') }, { waitFor: '[role=dialog] input' }] },
  { name: 'sheet: edit customer', path: '/', steps: [{ eval: "window.__chalkSeed('customers')" }, { click: button('Edit') }, { waitFor: '[role=dialog] input' }] },
];
/** The screens known to have a text field: finding none on one of these is a fault in the walk, not a pass. */
const WITH_FIELDS = [
  'queue, open tickets', 'queue, no signal', 'queue, ready filter', 'new ticket', 'new ticket, garment picked', 'new ticket, customer sheet', 'edit ticket', 'note', 'note, no signal', 'review, line editor', 'pickup', 'history', 'history, empty', 'prices, add sheet', 'prices, paste sheet', 'settings', 'sheet: ticket customer', 'sheet: edit customer',
];
const CONTROL = ['queue, open tickets', 'new ticket', 'note', 'pickup', 'prices, add sheet', 'settings'];

function bigText() {
  const els = [...document.querySelectorAll('body *')];
  const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
  els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i] * 2}px`, 'important'); });
}

/** Where an element is and what covers it: it shows whole when it fits the screen, and points near its edges give it. */
const seen = (el) => el.evaluate((node) => {
  const r = node.getBoundingClientRect();
  const x = Math.min(innerWidth - 2, Math.max(1, r.left + r.width / 2));
  const top = Math.max(r.top, 0), bottom = Math.min(r.bottom, innerHeight);
  const need = r.height <= innerHeight ? r.height : 44;
  const covered = bottom - top < need - 1 || r.left < -0.5 || r.right > innerWidth + 0.5
    ? [`only ${Math.round(bottom - top)} of its ${Math.round(r.height)} px on the screen (left ${Math.round(r.left)}, right ${Math.round(r.right)})`]
    : [top + 4, (top + bottom) / 2, bottom - 4].flatMap((y) => {
      const hit = document.elementFromPoint(x, y);
      return hit && (node === hit || node.contains(hit)) ? [] : [`${Math.round(y)}: ${hit ? hit.getAttribute('class') || hit.tagName : 'nothing'}`];
    });
  return { top: Math.round(r.top), bottom: Math.round(r.bottom), screen: innerHeight, covered };
});

async function check(page, name, shots) {
  const sheet = page.locator('[role=dialog]:visible');
  const area = (await sheet.count()) ? sheet.last() : page.locator('body');
  const fields = area.locator(TYPED);
  const count = await fields.count();
  if (!count) return { count, mains: 0, faults: [] };
  await page.evaluate(bigText);
  await page.waitForTimeout(300);
  const faults = [];
  for (let i = 0; i < count; i++) {
    const field = fields.nth(i);
    await page.setViewportSize({ width: W, height: H });
    await field.focus();
    await page.setViewportSize({ width: W, height: H - KEYBOARD });
    await page.waitForTimeout(200);
    // The browser brings the field with focus into view, no further than it must.
    await field.evaluate((el) => el.scrollIntoView({ block: 'nearest' }));
    await page.waitForTimeout(200);
    const label = await field.evaluate((el) => el.labels?.[0]?.textContent?.trim().slice(0, 40) || el.getAttribute('aria-label') || el.id || el.tagName);
    const f = await seen(field);
    if (f.covered.length) faults.push(`field "${label}" ${f.top} to ${f.bottom} of ${f.screen}: ${f.covered.join(', ')}`);
    if (shots && i === 0) await page.screenshot({ path: join(shots, `${slug(name)}.png`) });
  }
  const buttons = area.locator(BUTTONS);
  const mains = await buttons.count();
  for (let i = 0; i < mains; i++) {
    const b = buttons.nth(i);
    await b.evaluate((el) => el.scrollIntoView({ block: 'nearest' }));
    await page.waitForTimeout(150);
    const s = await seen(b);
    if (s.covered.length) faults.push(`button "${(await b.textContent())?.trim()}" ${s.top} to ${s.bottom} of ${s.screen}: ${s.covered.join(', ')}`);
    if (shots && i === mains - 1) await page.screenshot({ path: join(shots, `${slug(name)}-button.png`) });
  }
  return { count, mains, faults };
}

async function main() {
  holdIfGameUp('keyboard_320');
  if (process.exitCode) return;
  const notRun = await waitForMemory('keyboard_320', 8, 10);
  if (notRun) { console.log(notRun); process.exitCode = 3; return; }
  const cfg = JSON.parse(readFileSync(join(root, 'layout.routes.json'), 'utf8'));
  const routes = [...cfg.routes, ...EXTRA].filter((r) => !only || r.name === only);
  const { chromium, error } = loadChromium(join(root, 'web'));
  if (error) { console.log(`keyboard_320: SETUP ERROR: ${error}`); process.exitCode = 2; return; }
  if (!argv.includes('--no-build')) execSync('npm --prefix web run build:test', { cwd: root, stdio: 'ignore', windowsHide: true });
  const shots = process.env.SHOT_DIR ?? join(root, 'web', 'test-results', 'keyboard-320');
  mkdirSync(shots, { recursive: true });
  const server = await startServer('npm --prefix web run preview:test -- --host 127.0.0.1 --port {port} --strictPort', 'http://127.0.0.1:{port}', root);
  const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
  const fails = [];
  const withField = [];
  /** Opens one screen in a fresh page and runs the check on it; [pinned] forces the bars for the control. */
  async function run(route, pinned) {
    const ctx = await browser.newContext({ viewport: { width: W, height: H }, deviceScaleFactor: 1, isMobile: true, hasTouch: true });
    const page = await ctx.newPage();
    try {
      await page.goto(server.url + route.path);
      await page.waitForSelector(route.waitFor ?? cfg.waitFor ?? 'main', { timeout: 15_000 });
      for (const step of route.steps ?? []) await runStep(page, step);
      await page.waitForTimeout(route.settleMs ?? cfg.settleMs ?? 300);
      if (pinned) await page.addStyleTag({ content: PINNED });
      return await check(page, route.name, pinned ? null : shots);
    } finally { await ctx.close(); }
  }
  try {
    for (const route of routes) {
      try {
        const r = await run(route, false);
        if (WITH_FIELDS.includes(route.name) && !r.count) fails.push(`${route.name}: no text field found`);
        if (!r.count) continue;
        withField.push(route.name);
        console.log(`KB ${route.name}: ${r.count} fields, ${r.mains} main or delete buttons`);
        for (const f of r.faults) fails.push(`${route.name}: ${f}`);
      } catch (e) {
        fails.push(`${route.name}: could not open: ${String(e.message).split('\n')[0]}`);
      }
    }
    if (!only) {
      for (const name of WITH_FIELDS) if (!withField.includes(name) && !fails.some((f) => f.startsWith(`${name}:`))) fails.push(`${name}: listed as having a field, not walked`);
      let found = 0;
      for (const name of CONTROL) {
        const r = await run(routes.find((x) => x.name === name), true);
        if (r.faults.length) { found++; console.log(`KB control ${name}: ${r.faults[0]}`); }
      }
      console.log(`KB control: ${found} of ${CONTROL.length} screens with a field fail with the bars pinned`);
      if (CONTROL.length && !found) fails.push('control: the pinned bars were not found over any field or button, so the check proves nothing');
    }
  } finally {
    await browser.close();
    stopServer(server);
  }
  if (fails.length) {
    process.exitCode = 1;
    console.log(`keyboard_320: FAIL (${fails.length})`);
    for (const f of fails) console.log(`  ${f}`);
  } else console.log(`keyboard_320: PASS (${withField.length} screens and sheets with a field, 320 x ${H}, text 200%, ${KEYBOARD} px keyboard)`);
}

await main();
