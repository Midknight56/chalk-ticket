// "This account has a shop", end to end on the Auth and Firestore emulators, with no real Google account.
// Account B is made by the app itself: a guest with one Trousers ticket links Google through the emulator's own Google
// page (Add new account). Then a fresh guest presses Link this shop, picks B on that page, and Firebase answers
// credential-already-in-use. The guest chooses Open it or Move tickets, and the test reads B's shop in Firestore.
import { expect, test, type Browser, type Page } from '@playwright/test';
import { firstRun } from './helpers';

const FS = 'http://127.0.0.1:8083/v1/projects/demo-chalk-ticket/databases/(default)/documents';
const owner = { headers: { Authorization: 'Bearer owner' } };
const tickets = async (uid: string) =>
  ((await fetch(`${FS}/shops/${uid}/tickets`, owner).then((r) => r.json())) as { documents?: unknown[] }).documents?.length ?? 0;
const uidOf = (page: Page) => page.evaluate(() => (globalThis as { __chalkUid?: string }).__chalkUid ?? '');

async function newTicket(page: Page, garment: string) {
  await page.goto('/#/queue');
  await page.getByRole('button', { name: 'New ticket' }).click();
  await page.getByRole('button', { name: garment, exact: true }).click();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.goto('/#/queue');
  await expect(page.getByText(garment).first()).toBeVisible();
}

/** Press Link this shop and wait for the emulator's Google page. */
async function openGooglePage(page: Page) {
  await page.goto('/#/settings');
  const popup = page.waitForEvent('popup');
  await page.getByRole('button', { name: 'Link this shop' }).click();
  const pop = await popup;
  await pop.waitForLoadState();
  return pop;
}

/** Account B: a guest shop with one Trousers ticket, linked to a new emulator Google account. */
async function makeAccountB(browser: Browser) {
  const email = `shop-b-${Date.now()}@example.com`;
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  const page = await ctx.newPage();
  await firstRun(page);
  await newTicket(page, 'Trousers');
  await page.waitForFunction(() => (globalThis as { __chalkUid?: string }).__chalkUid);
  const uid = await uidOf(page);
  await expect.poll(() => tickets(uid), { timeout: 20_000 }).toBe(1);
  const pop = await openGooglePage(page);
  await pop.getByRole('button', { name: /Add new account/ }).click();
  await pop.locator('#email-input').fill(email);
  await pop.locator('#display-name-input').fill('Shop B');
  await pop.getByRole('button', { name: /Sign in with Google\.com/ }).click();
  await expect(page.getByText('Done', { exact: true })).toBeVisible({ timeout: 15_000 });
  expect(await uidOf(page)).toBe(uid); // linking keeps the same account and its shop
  await ctx.close();
  return { email, uid };
}

/** A fresh guest with these tickets presses Link this shop and picks account B on the emulator's Google page. */
async function guestPicksB(page: Page, email: string, garments: string[]) {
  await firstRun(page);
  for (const g of garments) await newTicket(page, g);
  await page.waitForFunction(() => (globalThis as { __chalkUid?: string }).__chalkUid);
  const guest = await uidOf(page);
  await expect.poll(() => tickets(guest), { timeout: 20_000 }).toBe(garments.length);
  const pop = await openGooglePage(page);
  await pop.getByText(email).first().click();
  await expect(page.getByText("This account has a shop. Open it, or move this device's tickets into it?")).toBeVisible({ timeout: 15_000 });
  return guest;
}

test.describe('the Google account already has a shop', () => {
  test.beforeEach(() => test.skip(test.info().project.name !== 'desktop', 'one viewport is enough for this flow'));

  test('Open it: this device shows the account shop, the guest tickets are archived, nothing moves', async ({ browser, page }) => {
    const b = await makeAccountB(browser);
    const guest = await guestPicksB(page, b.email, ['Shirt']);
    expect(await uidOf(page)).toBe(guest); // nothing switches before the choice
    expect(await tickets(b.uid)).toBe(1);

    await page.getByRole('button', { name: 'Open it', exact: true }).click();
    await expect.poll(() => uidOf(page), { timeout: 15_000 }).toBe(b.uid);
    await page.goto('/#/queue');
    await expect(page.getByText('Trousers').first()).toBeVisible();
    await expect(page.getByText('Shirt')).toHaveCount(0);
    await expect(page.getByTestId('sync-chip')).toHaveText('All saved', { timeout: 20_000 });
    expect(await tickets(b.uid)).toBe(1); // the account shop is unchanged
    const archive = await page.evaluate(() => Object.keys(localStorage).filter((k) => k.startsWith('chalk-ticket.archive.')).map((k) => localStorage.getItem(k) ?? ''));
    expect(archive).toHaveLength(1);
    expect(archive[0]).toContain('shirt');
  });

  // 20 Nov: the kept guest tickets had no screen. Settings, Older shops lists them, shows them read only, and can put
  // them back; the account keeps its own tickets in Firestore (sync starts fresh, so nothing is removed there).
  test('Older shops: the kept guest shop shows at 320 px and can be put back, and the account keeps its tickets', async ({ browser, page }) => {
    const b = await makeAccountB(browser);
    await guestPicksB(page, b.email, ['Shirt']);
    await page.getByRole('button', { name: 'Open it', exact: true }).click();
    await expect.poll(() => uidOf(page), { timeout: 15_000 }).toBe(b.uid);
    await page.setViewportSize({ width: 320, height: 720 });
    await page.goto('/#/settings');
    await page.getByRole('button', { name: 'Older shops', exact: true }).click();
    await page.getByRole('button', { name: /, 1 ticket$/ }).click();
    const kept = page.locator('[data-older-shop]');
    await expect(kept.getByText(/Shirt/)).toBeVisible();
    await expect(kept.getByText('The shop in use now is saved in Older shops first. Then this one opens, and its tickets go to the account you use now.')).toBeVisible();
    const fit = await kept.evaluate((el) => ({ sw: el.scrollWidth, cw: el.clientWidth, right: el.getBoundingClientRect().right }));
    expect(fit.sw, 'nothing in it runs wider than it').toBeLessThanOrEqual(fit.cw);
    expect(fit.right, 'it stays inside the 320 px screen').toBeLessThanOrEqual(320);
    await kept.screenshot({ path: test.info().outputPath('older-shop-320.png') });
    if (process.env.CAPTURE_DIR) await kept.screenshot({ path: `${process.env.CAPTURE_DIR}/older-shop-320.png` });
    await kept.getByRole('button', { name: 'Use this shop here' }).click();
    await page.goto('/#/queue');
    await expect(page.getByText('Shirt').first()).toBeVisible();
    await expect(page.getByText('Trousers')).toHaveCount(0);
    await expect.poll(() => tickets(b.uid), { timeout: 20_000 }).toBe(2); // Shirt went up; Trousers stays in the account
    const archive = await page.evaluate(() => Object.keys(localStorage).filter((k) => k.startsWith('chalk-ticket.archive.')).map((k) => localStorage.getItem(k) ?? ''));
    expect(archive).toHaveLength(1); // the account shop that was in use, kept first
    expect(archive[0]).toContain('trousers');
  });

  test('Move tickets: the count first, then the guest tickets join the account shop in Firestore', async ({ browser, page }) => {
    const b = await makeAccountB(browser);
    await guestPicksB(page, b.email, ['Shirt', 'Dress']);

    await page.getByRole('button', { name: 'Move tickets', exact: true }).click();
    await expect(page.getByText('2 tickets will move.')).toBeVisible();
    expect(await tickets(b.uid)).toBe(1); // nothing moved before the second press
    await page.getByRole('button', { name: 'Move tickets', exact: true }).click();
    await expect.poll(() => uidOf(page), { timeout: 15_000 }).toBe(b.uid);
    await expect.poll(() => tickets(b.uid), { timeout: 20_000 }).toBe(3);
    await page.goto('/#/queue');
    for (const g of ['Trousers', 'Shirt', 'Dress']) await expect(page.getByText(g).first()).toBeVisible();
    await expect(page.getByTestId('sync-chip')).toHaveText('All saved', { timeout: 20_000 });
  });
});
