// One time live check (not in the e2e run): the dev build on the live project reads one note in the cloud.
// Headless, muted, port 4174. Prints the model's answer source and the lines, never a token.
import { spawn, spawnSync } from 'node:child_process';
import { chromium } from '@playwright/test';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';

holdIfGameUp('live-read'); // opens a browser: not while a game is up (exit 3)

const PORT = 4174;
const NOTE = 'Take in waist 2 cm. Shorten left leg 3 cm.';
const vite = spawn(`npx --no-install vite --port ${PORT} --strictPort --host 127.0.0.1`, { shell: true, stdio: 'ignore' });
const stop = () => { try { spawnSync(`taskkill /pid ${vite.pid} /T /F`, { shell: true, stdio: 'ignore' }); } catch { /* gone */ } };
const mask = (s) => s.replace(/[0-9a-f]{8}-[0-9a-f-]{27}/gi, '<masked>').slice(0, 400);
try {
  for (let i = 0; i < 60; i++) { try { if ((await fetch(`http://127.0.0.1:${PORT}`)).ok) break; } catch { /* not yet */ } await new Promise((r) => setTimeout(r, 500)); }
  const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
  const page = await browser.newPage({ viewport: { width: 412, height: 915 } });
  const notes = [];
  page.on('console', (m) => { if (m.type() === 'error' || m.type() === 'warning') notes.push(mask(m.text())); });
  page.on('response', async (r) => {
    if (/firebasevertexai|generativelanguage|aiplatform|firebaseml/.test(r.url())) notes.push(`AI HTTP ${r.status()} ${r.url().split('?')[0].slice(0, 140)}`); if (r.status() >= 400) notes.push(mask(await r.text().catch(() => '')));
  });
  await page.goto(`http://127.0.0.1:${PORT}/`);
  await page.getByRole('button', { name: 'Skip' }).click();
  await page.getByRole('button', { name: 'cm', exact: true }).click();
  await page.getByRole('button', { name: 'Start' }).click();
  await page.getByRole('button', { name: 'Done' }).click();
  await page.waitForFunction(() => globalThis.__chalkUid, null, { timeout: 20000 });
  await page.getByTestId('model-chip').filter({ hasText: /cloud/i }).waitFor({ timeout: 20000 }).catch(() => notes.push('model chip never said cloud'));
  console.log('model chip:', await page.getByTestId('model-chip').innerText());
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: 'Trousers' }).click();
  await page.getByRole('button', { name: 'Save and write the note' }).click();
  await page.getByRole('textbox', { name: 'Fitting 1' }).fill(NOTE);
  await page.getByRole('button', { name: 'Read note' }).click();
  await page.getByRole('button', { name: 'Send', exact: true }).click({ timeout: 20000 });
  const done = await Promise.race([
    page.getByTestId('line-card').first().waitFor({ timeout: 60000 }).then(() => 'lines'),
    page.getByTestId('read-error').waitFor({ timeout: 60000 }).then(() => 'error'),
  ]).catch(() => 'timeout');
  console.log('result:', done);
  if (done === 'lines') {
    for (const c of await page.getByTestId('line-card').all()) console.log('  line:', (await c.innerText()).replace(/\s+/g, ' ').slice(0, 120));
    console.log('footer:', await page.getByTestId('footer').innerText());
  }
  if (done === 'error') console.log('read error:', await page.getByTestId('read-error').innerText());
  console.log('notes:', notes.length ? notes : 'none');
  await browser.close();
} finally { stop(); }
