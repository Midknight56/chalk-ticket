// One time live check (not part of the e2e run): the dev build with .env.local signs in anonymously on the live
// project and the server accepts the shop write under the deployed rules. Headless and muted. Port 4173.
import { spawn, spawnSync } from 'node:child_process';
import { chromium } from '@playwright/test';
import { holdIfGameUp } from '../../../tools/gates/_common.mjs';

holdIfGameUp('live-signin'); // opens a browser: not while a game is up (exit 3)

const PORT = 4173;
const vite = spawn(`npx --no-install vite --port ${PORT} --strictPort --host 127.0.0.1`, { shell: true, stdio: 'ignore' });
const stop = () => { try { spawnSync(`taskkill /pid ${vite.pid} /T /F`, { shell: true, stdio: 'ignore' }); } catch { /* gone */ } };
try {
  for (let i = 0; i < 60; i++) { try { if ((await fetch(`http://127.0.0.1:${PORT}`)).ok) break; } catch { /* not yet */ } await new Promise((r) => setTimeout(r, 500)); }
  const browser = await chromium.launch({ headless: true, args: ['--mute-audio'] });
  const page = await browser.newPage({ viewport: { width: 412, height: 915 } });
  const errors = [];
  page.on('console', (m) => { if (m.type() === 'error' || /permission|denied|app ?check/i.test(m.text())) errors.push(m.text().replace(/[0-9a-f]{8}-[0-9a-f-]{27}/gi, '<masked>').slice(0, 200)); });
  await page.goto(`http://127.0.0.1:${PORT}/`);
  await page.getByRole('button', { name: 'Skip' }).click();
  await page.getByRole('button', { name: 'cm', exact: true }).click();
  await page.getByRole('button', { name: 'Start' }).click();
  await page.getByRole('button', { name: 'Done' }).click();
  const uid = await page.waitForFunction(() => globalThis.__chalkUid, null, { timeout: 20000 }).then((h) => h.jsonValue());
  await page.getByTestId('sync-chip').filter({ hasText: 'All saved' }).waitFor({ timeout: 20000 });
  console.log('live uid length', String(uid).length, '| chip: All saved');
  console.log('console notes:', errors.length ? errors : 'none');
  await browser.close();
} finally { stop(); }
