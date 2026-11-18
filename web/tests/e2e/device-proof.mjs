// Web on-device proof: real Chrome through the kit's chrome_side launcher (headless, no window, muted), in the
// separate test profile, with the focus log running the whole time (0 lines with this Chrome in front is the bar). Walks the judge steps on the built app (vite preview on 4171), taps Get the model,
// waits for the download, turns the network off, reads a note and checks every line's chip says "On this device".
// Pictures and the focus log go to captures/web/device-proof. Stops only the Chrome it started.
import { spawn } from 'node:child_process';
import { mkdirSync, readFileSync, writeFileSync, existsSync, rmSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { chromium } from '@playwright/test';
import { startSideChrome } from '../../../tools/gates/chrome_side.mjs';

const PORT = 4178;
const GATES = join(import.meta.dirname, '..', '..', '..', 'tools', 'gates');
const APP = process.env.APP ?? 'http://127.0.0.1:4171/';
const OUT = join(import.meta.dirname, '..', '..', '..', 'captures', 'web', 'device-proof');
const WAIT_MIN = Number(process.env.WAIT_MIN ?? 45);
mkdirSync(OUT, { recursive: true });
const log = (...a) => console.log(new Date().toLocaleTimeString('en-US'), ...a);

// The raw focus log names the owner's open windows, so it stays out of the repo; only the count is kept.
const FOCUS = join(tmpdir(), 'chalk-device-proof-focus.txt');
const STOPFILE = join(tmpdir(), 'chalk-device-proof-focus-stop.txt');
rmSync(STOPFILE, { force: true });
rmSync(FOCUS, { force: true });
const logger = spawn('powershell.exe', ['-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', join(GATES, 'focus_log.ps1'),
  '-Out', FOCUS, '-Seconds', String(WAIT_MIN * 60 + 600), '-StopFile', STOPFILE], { stdio: 'ignore', windowsHide: true });
await new Promise((r) => setTimeout(r, 1500));
const side = await startSideChrome({ profile: process.env.NANO_PROFILE, port: PORT, width: 1100, height: 950, name: 'device-proof' });
log('chrome_side started (headless)');
let stopped = false;
const stop = async () => {
  if (stopped) return; stopped = true;
  await side.stop();
  writeFileSync(STOPFILE, 'stop');
  for (let i = 0; i < 20 && logger.exitCode === null; i++) await new Promise((r) => setTimeout(r, 250));
  const lines = existsSync(FOCUS) ? readFileSync(FOCUS, 'utf8').split('\n').map((l) => l.trim()).filter(Boolean) : [];
  const chrome = lines.filter((l) => /\|chrome\|/i.test(l));
  const summary = `focus log: ${lines.length} lines (every 250 ms and on each change), ${chrome.length} with Chrome in front`;
  log(summary);
  writeFileSync(join(OUT, 'focus-summary.txt'), `${new Date().toISOString()} ${summary}
`);
  if (chrome.length) { log('FOCUS TAKEN'); process.exitCode = 1; }
};
let n = 0;
let page;
const shot = async (name) => { const p = join(OUT, `${String(++n).padStart(2, '0')}-${name}.png`); await page.screenshot({ path: p }); log('picture', p); };
async function tap(name) {
  for (const role of ['button', 'radio', 'link', 'tab', 'option']) {
    const el = page.getByRole(role, { name, exact: true });
    if (await el.count()) { await el.first().click(); return; }
  }
  await page.getByText(name, { exact: true }).first().click();
}

try {
  let browser;
  for (let i = 0; i < 40 && !browser; i++) {
    try { browser = await chromium.connectOverCDP(side.cdp); } catch { await new Promise((r) => setTimeout(r, 500)); }
  }
  if (!browser) throw new Error('could not join Chrome');
  const ctx = browser.contexts()[0];
  page = ctx.pages()[0] ?? await ctx.newPage();
  page.on('console', (m) => { if (m.type() === 'error' || m.type() === 'warning') log('console', m.type(), m.text().slice(0, 400)); });
  page.on('pageerror', (e) => log('pageerror', e.message.slice(0, 400)));
  log('chrome', browser.version());
  await page.goto(APP);
  await page.locator('main, button').first().waitFor({ timeout: 30_000 }); // the app keeps a live database link, so the network never goes quiet
  // First run, if this profile has not done it yet.
  if (await page.getByRole('button', { name: 'Skip', exact: true }).count()) {
    await tap('Skip');
    await tap('cm');
    await tap('Start');
  }
  await page.goto(APP + '#/model');
  await page.waitForTimeout(2000);
  await shot('model-before');
  const avail = () => page.evaluate(() => globalThis.LanguageModel?.availability().catch((e) => 'err ' + e.message) ?? 'no LanguageModel');
  let a = await avail();
  log('availability', a);
  if (a === 'downloadable' || a === 'downloading') {
    await tap('Get the model');
    log('tapped Get the model');
  }
  const until = Date.now() + WAIT_MIN * 60_000;
  let last = '';
  while (a !== 'available' && Date.now() < until) {
    await page.waitForTimeout(20_000);
    a = await avail();
    const text = (await page.locator('main, body').first().innerText()).match(/\d+\s?%/)?.[0] ?? '';
    if (a + text !== last) { log('availability', a, text); last = a + text; }
    if (n < 3 && a === 'downloading') await shot('model-downloading');
  }
  if (a !== 'available') throw new Error(`model not available after ${WAIT_MIN} min: ${a}`);
  await page.reload();
  await page.waitForTimeout(3000);
  await shot('model-ready');

  // Network off, then the judge steps 4 to 6.
  await ctx.setOffline(true);
  log('network off; navigator.onLine =', await page.evaluate(() => navigator.onLine));
  await page.goto(APP + '#/queue');
  await page.waitForTimeout(1500);
  await tap('New ticket');
  await tap('Trousers');
  await tap('Save and write the note');
  await page.waitForTimeout(1000);
  await page.getByRole('textbox', { name: 'Fitting 1' }).fill('Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.');
  await shot('note-offline');
  await tap('Read note');
  const t0 = Date.now();
  await page.locator('.page .chip.device, [data-testid="read-error"]').first().waitFor({ timeout: 180_000 });
  if (await page.getByTestId('read-error').count()) throw new Error('read error: ' + await page.getByTestId('read-error').innerText());
  await page.waitForFunction(() => !document.body.innerText.includes('Reading part'), null, { timeout: 180_000 });
  log('read took', Math.round((Date.now() - t0) / 1000), 's');
  await page.waitForTimeout(1000);
  await shot('review-offline-on-device');
  // Line labels only: the top bar's model chip ("On this device ready") is not a line.
  if (await page.getByTestId('read-error').count()) throw new Error('read error: ' + await page.getByTestId('read-error').innerText());
  const chips = await page.locator('.page .chip.device, .page .chip.cloud').allInnerTexts();
  const cloud = chips.filter((c) => /In the cloud/.test(c)).length;
  const device = chips.filter((c) => /On this device/.test(c)).length;
  log(`chips: ${device} On this device, ${cloud} In the cloud; online = ${await page.evaluate(() => navigator.onLine)}`);
  if (!device || cloud) throw new Error('a line was not read on this device');
  await page.locator('body').evaluate((b) => b.scrollTo(0, b.scrollHeight));
  await shot('review-offline-lines');
  log('PROOF OK');
  await browser.close().catch(() => undefined);
} catch (e) {
  log('FAILED', e.message);
  if (page) await shot('failed').catch(() => undefined);
  // The model call ledger (16.A3): source, mode and failure of each call, newest last.
  if (page) log('ledger', await page.evaluate(() => Object.keys(localStorage).filter((k) => k.includes('ledger')).map((k) => k + '=' + localStorage.getItem(k)).join(' | ').slice(-2500)).catch((x) => x.message));
  process.exitCode = 1;
} finally { await stop(); }
