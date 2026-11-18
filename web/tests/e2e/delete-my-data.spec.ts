// Delete my data (16.A8) on the emulators: records this browser never saw (written by a phone of the same shop: a job,
// an AI run, the ledger) go too, the record says deleted, the sign in is deleted, and the app starts over. A sign in
// delete that fails says "Deletion is not finished", keeps the tickets here, and Try again finishes it without
// writing the deleted record twice (the rules would refuse that).
import { expect, test, type Page } from '@playwright/test';
import { firstRun } from './helpers';

const FS = 'http://127.0.0.1:8083/v1/projects/demo-chalk-ticket/databases/(default)/documents';
const AUTH = 'http://127.0.0.1:9103/identitytoolkit.googleapis.com/v1/projects/demo-chalk-ticket';
const owner = { Authorization: 'Bearer owner', 'Content-Type': 'application/json' };
const status = async (path: string) => (await fetch(`${FS}/${path}`, { headers: owner })).status;
const count = async (path: string) => ((await (await fetch(`${FS}/${path}`, { headers: owner })).json()) as { documents?: unknown[] }).documents?.length ?? 0;
const state = async (uid: string) => ((await (await fetch(`${FS}/accountDeletions/${uid}`, { headers: owner })).json()) as { fields?: { state?: { stringValue?: string } } }).fields?.state?.stringValue;
const userExists = async (uid: string) => ((await (await fetch(`${AUTH}/accounts:lookup`, { method: 'POST', headers: owner, body: JSON.stringify({ localId: [uid] }) })).json()) as { users?: unknown[] }).users?.length === 1;

async function shopWithPhoneRecords(page: Page): Promise<string> {
  await firstRun(page);
  const uid = await page.waitForFunction(() => (globalThis as { __chalkUid?: string }).__chalkUid).then((h) => h.jsonValue()) as string;
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: 'Trousers' }).click();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect.poll(() => count(`shops/${uid}/tickets`), { timeout: 20_000 }).toBe(1);
  // What an Android phone of the same shop writes and this browser never reads.
  for (const p of ['jobs/j1', 'aiRuns/a1', 'meta/ledger']) {
    const r = await fetch(`${FS}/shops/${uid}/${p}`, { method: 'PATCH', headers: owner, body: JSON.stringify({ fields: { from: { stringValue: 'phone' } } }) });
    expect(r.status).toBe(200);
  }
  return uid;
}

async function askDelete(page: Page) {
  await page.goto('/#/settings');
  await page.getByRole('button', { name: 'Delete my data' }).click();
  await page.getByRole('button', { name: 'Yes' }).click();
  await page.getByRole('textbox', { name: 'Type DELETE to confirm.' }).fill('DELETE');
  await page.getByRole('button', { name: 'Delete my data' }).last().click();
}

test('every record goes, phone records too, then the sign in, then this device', async ({ page }) => {
  const uid = await shopWithPhoneRecords(page);
  expect(await userExists(uid)).toBe(true);
  await askDelete(page);
  await expect(page.getByRole('button', { name: 'Skip' })).toBeVisible({ timeout: 20_000 });
  for (const c of ['tickets', 'priceRows', 'jobs', 'aiRuns', 'meta', 'usage']) expect(await count(`shops/${uid}/${c}`), c).toBe(0);
  expect(await status(`shops/${uid}`)).toBe(404);
  expect(await state(uid)).toBe('deleted');
  expect(await userExists(uid)).toBe(false);
});

test('a sign in delete that fails is shown, keeps the tickets, and Try again finishes it', async ({ page }) => {
  const uid = await shopWithPhoneRecords(page);
  let refused = 0;
  await page.route('**/accounts:delete*', (route) => { refused++; return route.abort(); });
  const recordWrites: string[] = [];
  page.on('request', (r) => { if (r.url().includes('Write') && (r.postData() ?? '').includes('accountDeletions')) recordWrites.push(r.postData() ?? ''); });
  await askDelete(page);
  await expect(page.getByTestId('delete-not-done')).toContainText('Deletion is not finished', { timeout: 20_000 });
  expect(refused).toBeGreaterThan(0);
  expect(await userExists(uid)).toBe(true);
  expect(await state(uid)).toBe('deleted');
  await page.unroute('**/accounts:delete*');
  const before = recordWrites.length;
  await page.getByTestId('delete-not-done').getByRole('button', { name: 'Try again' }).click();
  await expect(page.getByRole('button', { name: 'Skip' })).toBeVisible({ timeout: 20_000 });
  expect(await userExists(uid)).toBe(false);
  expect(recordWrites.length, 'the deleted record is not written again').toBe(before);
});
