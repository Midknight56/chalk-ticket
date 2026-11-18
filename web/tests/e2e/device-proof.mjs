// Web on-device proof: real Chrome with no automation flags, on the side display (x -2000), muted,
// in the separate test profile. Walks the judge steps on the built app (vite preview on 4171), taps Get the model,
// waits for the download, turns the network off, reads a note and checks every line's chip says "On this device".
// Pictures go to captures/web/device-proof. Stops only the Chrome it started, by process id.
import { spawn, spawnSync } from 'node:child_process';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { chromium } from '@playwright/test';

const CHROME = process.env.CHROME ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const PORT = 4178;
const APP = process.env.APP ?? 'http://127.0.0.1:4171/';
const OUT = join(import.meta.dirname, '..', '..', '..', 'captures', 'web', 'device-proof');
const WAIT_MIN = Number(process.env.WAIT_MIN ?? 45);
mkdirSync(OUT, { recursive: true });
const log = (...a) => console.log(new Date().toLocaleTimeString('en-US'), ...a);

const child = spawn(CHROME, [
  `--user-data-dir=${process.env.NANO_PROFILE}`, `--remote-debugging-port=${PORT}`, '--mute-audio',
  '--window-position=-2000,40', '--window-size=1100,950', '--no-first-run', '--no-default-browser-check', 'about:blank',
], { stdio: 'ignore' });
log('chrome pid', child.pid);
const stop = () => spawnSync('taskkill', ['/PID', String(child.pid), '/T', '/F'], { stdio: 'ignore' });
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
    try { browser = await chromium.connectOverCDP(`http://127.0.0.1:${PORT}`); } catch { await new Promise((r) => setTimeout(r, 500)); }
  }
  if (!browser) throw new Error('could not join Chrome');
  const ctx = browser.contexts()[0];
  page = ctx.pages()[0] ?? await ctx.newPage();
  log('chrome', browser.version());
  await page.goto(APP);
  await page.waitForLoadState('networkidle');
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
  await page.getByRole('textbox').first().fill('Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.');
  await shot('note-offline');
  await tap('Read note');
  const t0 = Date.now();
  await page.getByText('On this device', { exact: true }).first().waitFor({ timeout: 180_000 });
  await page.waitForFunction(() => !document.body.innerText.includes('Reading part'), null, { timeout: 180_000 });
  log('read took', Math.round((Date.now() - t0) / 1000), 's');
  await page.waitForTimeout(1000);
  await shot('review-offline-on-device');
  const chips = await page.locator('[data-testid="source-chip"], .chip').allInnerTexts();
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
  process.exitCode = 1;
} finally { stop(); }
