// While a note is being read, Review lines shows the reading line only: no part of the note is called unread before the
// model has had its turn. Bad paths: a read that is stopped, fails or runs out of time shows every unread part at once.
import { expect, test, type Page } from '@playwright/test';
import { firstRun } from './helpers';

const NOTE = 'Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.';
type Step = { hang: true } | { error: { status: number; message: string } };

/** A new ticket whose note the scripted model on this device reads with the given steps. */
async function readOnDevice(page: Page, steps: Step[]) {
  await firstRun(page);
  await page.evaluate(async (s) => {
    const g = globalThis as unknown as { __fakeModel: { setDeviceState(x: string): void; answer(q: string, a: unknown[]): void }; __chalkGate: { refresh(): Promise<unknown> } };
    g.__fakeModel.setDeviceState('available');
    g.__fakeModel.answer('Take in waist 2 cm', s);
    await g.__chalkGate.refresh();
  }, steps);
  await page.goto('/#/queue');
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: 'Trousers' }).click();
  await page.getByRole('button', { name: 'Save and write the note' }).click();
  await page.getByRole('textbox', { name: 'Fitting 1' }).fill(NOTE);
  await expect(page.getByText('This device will read it.')).toBeVisible();
  await page.getByRole('button', { name: 'Read note' }).click();
}

/** The three parts of the note stand as unread, with their count. */
async function unreadShows(page: Page) {
  await expect(page.getByTestId('boxed')).toHaveCount(3);
  await expect(page.getByText('Not all of this was read.')).toHaveCount(3);
  await expect(page.getByTestId('footer')).toHaveText('0 lines. 3 pins left. 0 dropped.');
  await expect(page.getByTestId('note').locator('.box')).not.toHaveCount(0);
}

async function readingOnly(page: Page) {
  await expect(page.getByText('Reading part 1 of 1')).toBeVisible();
  await expect(page.getByTestId('boxed')).toHaveCount(0);
  await expect(page.getByText('Not all of this was read.')).toHaveCount(0);
  await expect(page.getByText(/pins? left/)).toHaveCount(0);
  await expect(page.getByTestId('note').locator('.box')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Confirm lines' })).toBeDisabled();
}

test('during a read no part is called unread; Stop shows every unread part at once', async ({ page }) => {
  await readOnDevice(page, [{ hang: true }]);
  await readingOnly(page);
  await page.getByRole('button', { name: 'Stop reading' }).click();
  await expect(page.getByText('Reading part 1 of 1')).toHaveCount(0);
  await unreadShows(page);
});

test('a read that fails shows every unread part at once', async ({ page }) => {
  await readOnDevice(page, [{ error: { status: 403, message: 'denied' } }, { error: { status: 403, message: 'denied' } }]);
  await expect(page.getByTestId('read-error')).toBeVisible({ timeout: 15_000 });
  await unreadShows(page);
});

test('a read that runs out of time shows every unread part at once', async ({ page }) => {
  await page.clock.install();
  await readOnDevice(page, [{ hang: true }]);
  await readingOnly(page);
  await page.clock.fastForward('02:00');
  await expect(page.getByTestId('read-error')).toBeVisible({ timeout: 15_000 });
  await unreadShows(page);
});
