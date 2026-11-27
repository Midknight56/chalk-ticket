// The judge's happy path and the bad paths, end to end on the test build (scripted model, Auth and Firestore
// emulators). Happy: first run, a ticket, the g01 note read in the cloud after What goes up, both pins answered,
// Confirm lines, Approve with a held press, Print, a second fitting whose unit change is pinned. Bad: no model and no
// signal, a read that waits for signal, a refused read, a quota answer, a red pin that blocks Confirm lines.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { expect, test, type Page } from '@playwright/test';
import { firstRun } from './helpers';

const FIX = join(import.meta.dirname, '..', '..', '..', 'shared', 'fixtures', 'model-answers');
const wire = (id: string, i: number) => JSON.stringify({ lines: JSON.parse(readFileSync(join(FIX, `${id}.json`), 'utf8')).fittings[i].lines });
const G01 = 'Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.';
const G02 = 'Waist now 1 in total. Left hem as before.';

type Fake = { answer(m: string, s: unknown[]): void; setDeviceState(s: string): void };
const fake = (page: Page, fn: string, ...args: unknown[]) => page.evaluate(([f, a]) => {
  const m = (globalThis as unknown as { __fakeModel: Fake }).__fakeModel;
  return (m[f as keyof Fake] as (...x: unknown[]) => void)(...(a as unknown[]));
}, [fn, args] as const);

/** S17 shows before every cloud send (a read, the second reader, the price list). It waits for the sheet and sends. */
async function send(page: Page) {
  await expect(page.getByRole('dialog', { name: 'What goes up' })).toBeVisible({ timeout: 15_000 });
  await page.getByRole('button', { name: 'Send', exact: true }).click();
  await expect(page.getByRole('dialog', { name: 'What goes up' })).toHaveCount(0);
}

async function newTicketNote(page: Page, note: string) {
  await page.goto('/#/queue');
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: 'Trousers' }).click();
  await page.getByRole('button', { name: 'Save and write the note' }).click();
  await page.getByRole('textbox', { name: 'Fitting 1' }).fill(note); // by name: the new ticket screen has a text box too
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => { (globalThis as { __printed?: number }).__printed = 0; window.print = () => { (globalThis as { __printed?: number }).__printed!++; }; });
});

test('happy path: read, answer both pins, confirm, approve, print, then a second fitting pins the unit change', async ({ page }) => {
  await firstRun(page);
  await fake(page, 'setDeviceState', 'unavailable');
  await fake(page, 'answer', 'Take in waist 2 cm', [{ text: wire('g01', 0), source: 'cloud' }, { text: wire('g01', 0), source: 'cloud' }]);
  await newTicketNote(page, G01);
  await expect(page.getByText('The cloud will read it.')).toBeVisible();
  await page.getByRole('button', { name: 'See what goes up.' }).click();
  const firstPreview = await page.getByTestId('payload').textContent();
  expect(firstPreview).toContain(G01);
  await expect(page.getByRole('button', { name: 'Send', exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(page.getByRole('textbox', { name: 'Fitting 1' })).toHaveValue(G01);
  await page.getByRole('button', { name: 'Read note' }).click();
  await expect(page.getByTestId('payload')).toHaveText(firstPreview!);
  await send(page);

  await expect(page.getByText('In the cloud', { exact: true })).toHaveCount(3, { timeout: 15_000 });
  const confirm = page.getByRole('button', { name: 'Confirm lines' });
  await expect(confirm).toBeDisabled();
  await expect(page.getByText('Left 1.5 cm, right 2 cm. On purpose?').first()).toBeVisible();
  await page.getByRole('button', { name: 'Yes', exact: true }).first().click();
  await expect(page.getByText('Check what should be done.')).toBeVisible();
  await page.getByRole('button', { name: 'Shorten', exact: true }).first().click();
  await expect(confirm).toBeEnabled();
  await confirm.click();
  // The second reader checks the confirmed lines: S17 asks again (spec S17), then Approve is free.
  await send(page);

  await page.getByRole('button', { name: 'Approve', exact: true }).click();
  const cut = page.getByRole('button', { name: 'Cut', exact: true });
  const hold = page.getByRole('button', { name: 'Hold to approve' });
  await expect(cut).toHaveCount(2);
  await cut.first().click();
  await expect(hold).toBeDisabled();
  await cut.nth(1).click();
  await expect(hold).toBeEnabled();
  await hold.hover(); // scrolls it into view and puts the pointer on it
  await page.mouse.down();
  await page.waitForTimeout(1800);
  await page.mouse.up();
  await expect(page.getByRole('button', { name: 'Print', exact: true }).first()).toBeVisible({ timeout: 10_000 });
  await page.getByRole('button', { name: 'Print', exact: true }).first().click();
  expect(await page.evaluate(() => (globalThis as { __printed?: number }).__printed)).toBe(1);

  // JUDGES.md step 8: the second fitting's unit change is pinned, and the op it does not say is asked.
  const tid = /#\/t\/([^/]+)/.exec(page.url())?.[1];
  await page.goto(`/#/t/${tid}`);
  await fake(page, 'answer', 'Waist now 1 in total', [{ text: wire('g02', 1), source: 'cloud' }]);
  await page.getByRole('button', { name: 'New fitting' }).click();
  await page.getByRole('textbox', { name: 'Fitting 2' }).fill(G02);
  await page.getByRole('button', { name: 'See what goes up.' }).click();
  await expect(page.getByTestId('payload')).toContainText(G02);
  await expect(page.getByTestId('payload')).not.toContainText(G01);
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await page.getByRole('button', { name: 'Read note' }).click();
  await send(page);
  await expect(page.getByText(/^Last time: 2 cm\. Now: 1 in/)).toBeVisible({ timeout: 15_000 });
  await expect(page.getByText('Check what should be done.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Confirm lines' })).toBeDisabled();
  // Every write the flow made is confirmed by the database: the sync chip clears.
  await expect(page.getByTestId('sync-chip')).toHaveText('All saved', { timeout: 20_000 });
});

test('bad paths: no model and no signal, a read that waits for signal, a refused read, a quota answer', async ({ page, context }) => {
  await firstRun(page);
  // Signed in before the signal drops: this test is about the queued read; signin-sync.spec.ts covers a sign in cut short.
  await page.waitForFunction(() => (globalThis as { __chalkUid?: string }).__chalkUid, null, { timeout: 15_000 });
  await fake(page, 'setDeviceState', 'unavailable');

  // No model and no signal: the note is kept and read when signal returns.
  await context.setOffline(true);
  await newTicketNote(page, G01);
  await expect(page.getByText('No model and no signal. Add lines by hand.')).toBeVisible();
  await page.getByRole('button', { name: 'Save. Read when signal returns' }).click();
  await fake(page, 'answer', 'Take in waist 2 cm', [{ text: wire('g01', 0), source: 'cloud' }]);
  await context.setOffline(false);
  await send(page);
  await expect.poll(async () => page.evaluate(() => (globalThis as unknown as { __fakeModel: { calls: unknown[] } }).__fakeModel.calls.length), { timeout: 20_000 }).toBeGreaterThan(0);

  // A refused read (a 403) says the cloud could not read it; never "Nothing was read".
  await fake(page, 'answer', 'Shorten both legs 9 cm', [{ error: { status: 403, message: 'denied' } }, { error: { status: 403, message: 'denied' } }]);
  await newTicketNote(page, 'Shorten both legs 9 cm.');
  await page.getByRole('button', { name: 'Read note' }).click();
  await send(page);
  await expect(page.getByTestId('read-error')).toHaveText('This note could not be read. Try again, or add lines by hand.', { timeout: 15_000 });
  await expect(page.getByText(/Nothing was read/)).toHaveCount(0);

  // A quota answer (429) says it waits for the cloud.
  await fake(page, 'answer', 'Let out seat 1 cm', Array.from({ length: 6 }, () => ({ error: { status: 429, message: 'quota', quotaWindow: 'minute' } })));
  await newTicketNote(page, 'Let out seat 1 cm.');
  await page.getByRole('button', { name: 'Read note' }).click();
  await send(page);
  await expect(page.getByTestId('read-error')).toHaveText('Waiting for the cloud', { timeout: 20_000 });
  // Online again after the queued read: nothing is left waiting.
  await expect(page.getByTestId('sync-chip')).toHaveText('All saved', { timeout: 20_000 });
});
