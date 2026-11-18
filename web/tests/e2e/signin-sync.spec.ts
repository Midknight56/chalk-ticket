// A new shop signs in quietly (anonymous), and its shop and tickets reach shops/{uid} in Firestore.
// With no signal the sync chip counts what waits; when signal returns the chip says All saved.
import { expect, test, type Page } from '@playwright/test';

const FS = 'http://127.0.0.1:8083/v1/projects/demo-chalk-ticket/databases/(default)/documents';
const read = async (path: string) => {
  const r = await fetch(`${FS}/${path}`, { headers: { Authorization: 'Bearer owner' } });
  return { status: r.status, body: (await r.json()) as { fields?: Record<string, { stringValue?: string }> } };
};

export async function firstRun(page: Page) {
  await page.goto('/');
  await page.getByRole('button', { name: 'Skip' }).click();
  await page.getByRole('button', { name: 'cm', exact: true }).click();
  await page.getByRole('button', { name: 'Start' }).click();
  await page.getByRole('button', { name: 'Done' }).click();
  await expect(page.getByText('No tickets yet. Start with the garment on your table.')).toBeVisible();
}

test('anonymous sign in, then the shop and a ticket sync, and the chip follows the signal', async ({ page, context }) => {
  await firstRun(page);
  const uid = await page.waitForFunction(() => (globalThis as { __chalkUid?: string }).__chalkUid).then((h) => h.jsonValue());
  expect(uid).toMatch(/^\w{20,}$/);
  await expect.poll(async () => (await read(`shops/${uid}`)).status, { timeout: 15_000 }).toBe(200);
  await expect(page.getByTestId('sync-chip')).toHaveText('All saved');

  await context.setOffline(true);
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: 'Trousers' }).click();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.getByRole('button', { name: /Back|Queue/ }).first().click().catch(() => undefined);
  await page.goto('/#/queue');
  await expect(page.getByTestId('sync-chip')).toContainText('waiting for signal');

  await context.setOffline(false);
  await expect(page.getByTestId('sync-chip')).toHaveText('All saved', { timeout: 20_000 });
  const list = await fetch(`${FS}/shops/${uid}/tickets`, { headers: { Authorization: 'Bearer owner' } }).then((r) => r.json()) as { documents?: unknown[] };
  expect(list.documents?.length).toBe(1);
});
