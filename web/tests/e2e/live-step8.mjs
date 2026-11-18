// One time live check of docs/JUDGES.md steps 4 to 8 (not in the e2e run): the dev build on the live project, the
// cloud model (headless Chromium has no device model). Fitting 1 is read, its pins answered, confirmed and approved;
// fitting 2 "Waist now 1 in total." must show the unit change pin and "Check what should be done.".
// Headless, muted, port 4175. Prints lines and pins, never a token. Pictures go to the scratch folder in SHOTS.
// BASE=<url> runs the same steps on a deployed build (a Hosting preview) through the kit's headless chrome_side
// with a fresh profile, and also waits for the sync chip to read All saved.
import { spawn, spawnSync } from 'node:child_process';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { chromium } from '@playwright/test';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';
import { startSideChrome } from '../../../tools/gates/chrome_side.mjs';

holdIfGameUp('live-step8'); // opens a browser: not while a game is up (exit 3)

const PORT = 4175;
const SHOTS = process.env.SHOTS;
const REMOTE = process.env.BASE?.replace(/\/$/, '');
const BASE = REMOTE ?? `http://127.0.0.1:${PORT}`;
const vite = REMOTE ? null : spawn(`npx --no-install vite --port ${PORT} --strictPort --host 127.0.0.1`, { shell: true, stdio: 'ignore' });
const side = REMOTE ? await startSideChrome({ profile: mkdtempSync(join(tmpdir(), 'chalk-step8-')), port: 4176, width: 1280, height: 900, name: 'live-step8' }) : null;
const stop = async () => {
  if (vite) { try { spawnSync(`taskkill /pid ${vite.pid} /T /F`, { shell: true, stdio: 'ignore' }); } catch { /* gone */ } }
  if (side) await side.stop();
};
const mask = (s) => s.replace(/[0-9a-f]{8}-[0-9a-f-]{27}/gi, '<masked>').slice(0, 300);
let page;
const notes = [];
const shot = async (n) => { if (SHOTS) await page.screenshot({ path: join(SHOTS, `${n}.png`), fullPage: true }); };
const send = async () => {
  await page.getByRole('dialog', { name: 'What goes up' }).waitFor({ timeout: 20000 });
  await page.getByRole('button', { name: 'Send', exact: true }).click();
};
const readDone = () => Promise.race([
  page.getByTestId('line-card').first().waitFor({ timeout: 90000 }).then(() => 'lines'),
  page.getByTestId('read-error').waitFor({ timeout: 90000 }).then(() => 'error'),
]).catch(() => 'timeout');
const pins = async () => (await page.locator('main').innerText()).split('\n').map((s) => s.trim())
  .filter((s) => /^Last time:|Check what should be done\.|On purpose\?|Not all of this was read\.|Which side\?/.test(s));

try {
  for (let i = 0; i < 60; i++) { try { if ((await fetch(BASE)).ok) break; } catch { /* not yet */ } await new Promise((r) => setTimeout(r, 500)); }
  let browser;
  if (side) {
    for (let i = 0; i < 20 && !browser; i++) { try { browser = await chromium.connectOverCDP(side.cdp); } catch { await new Promise((r) => setTimeout(r, 500)); } }
    const ctx = browser.contexts()[0];
    page = ctx.pages()[0] ?? await ctx.newPage();
  } else {
    browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
    page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
  }
  page.on('console', (m) => { if (m.type() === 'error' || m.type() === 'warning') notes.push(mask(m.text())); });
  await page.goto(`${BASE}/`);
  await page.getByRole('button', { name: 'Skip' }).click();
  await page.getByRole('button', { name: 'cm', exact: true }).click();
  await page.getByRole('button', { name: 'Start' }).click();
  await page.getByRole('button', { name: 'Done' }).click();
  await page.waitForFunction(() => globalThis.__chalkUid, null, { timeout: 20000 });

  // Steps 4 to 6: fitting 1, read in the cloud, both pins answered, confirmed.
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: 'Trousers' }).click();
  await page.getByRole('button', { name: 'Save and write the note' }).click();
  await page.getByRole('textbox', { name: 'Fitting 1' }).fill('Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.');
  await page.getByRole('button', { name: 'Read note' }).click();
  await send();
  console.log('fitting 1 read:', await readDone());
  for (const c of await page.getByTestId('line-card').all()) console.log('  line:', (await c.innerText()).replace(/\s+/g, ' ').slice(0, 110));
  console.log('  pins:', await pins());
  await shot('live-1-review');
  for (const name of ['Yes', 'Shorten']) {
    const b = page.getByRole('button', { name, exact: true }).first();
    if (await b.count()) await b.click();
  }
  const confirm = page.getByRole('button', { name: 'Confirm lines' });
  await confirm.click({ timeout: 10000 }); // waits until the last answer turns it on
  // The second reader asks before it sends (S17); "Not this time" keeps this check to the steps a judge needs.
  await page.getByRole('dialog', { name: 'What goes up' }).waitFor({ timeout: 20000 }).then(() => page.getByRole('button', { name: 'Not this time' }).click()).catch(() => undefined);

  // Step 7: approve with a held press.
  await page.getByRole('button', { name: 'Approve', exact: true }).click();
  const cut = page.getByRole('button', { name: 'Cut', exact: true });
  for (let i = 0; i < await cut.count(); i++) await cut.nth(i).click();
  const hold = page.getByRole('button', { name: 'Hold to approve' });
  await hold.hover(); await page.mouse.down(); await page.waitForTimeout(1800); await page.mouse.up();
  await page.getByRole('button', { name: 'Print', exact: true }).first().waitFor({ timeout: 15000 });
  console.log('approved: yes');

  // Step 8: the second fitting.
  const tid = /#\/t\/([^/]+)/.exec(page.url())?.[1];
  await page.goto(`${BASE}/#/t/${tid}`);
  await page.getByRole('button', { name: 'New fitting' }).click();
  await page.getByRole('textbox', { name: 'Fitting 2' }).fill('Waist now 1 in total.');
  await page.getByRole('button', { name: 'Read note' }).click();
  await send();
  console.log('fitting 2 read:', await readDone());
  for (const c of await page.getByTestId('line-card').all()) console.log('  line:', (await c.innerText()).replace(/\s+/g, ' ').slice(0, 110));
  const p2 = await pins();
  console.log('  pins:', p2);
  await shot('live-2-step8');
  const unit = p2.some((s) => /^Last time: 2 cm\. Now: 1 in/.test(s));
  const check = p2.includes('Check what should be done.');
  console.log(`STEP 8: unit change pin ${unit ? 'yes' : 'NO'}, check pin ${check ? 'yes' : 'NO'}`);
  const chip = page.getByTestId('sync-chip');
  const saved = await chip.filter({ hasText: /^All saved$/ }).waitFor({ timeout: 30000 }).then(() => true).catch(() => false);
  console.log('sync chip:', await chip.innerText());
  console.log('console errors:', notes.length ? notes.slice(0, 5) : 'none');
  await browser.close();
  if (!unit || !check || !saved) process.exitCode = 1;
} catch (e) {
  console.log('FAILED', e.message.split('\n')[0]);
  console.log('console errors:', notes.slice(0, 8));
  await shot('live-failed').catch(() => undefined);
  process.exitCode = 1;
} finally { await stop(); }
