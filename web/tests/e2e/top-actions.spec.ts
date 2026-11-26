// The ticket's More actions button stands on the title's line, not alone on a line under it (25 Nov 2026, film take).
import { expect, test, type Page } from '@playwright/test';

for (const width of [390, 1280]) {
  test(`the ticket's More actions button stands beside the title at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 720 });
    await page.goto('/');
    await page.locator('.top h1').waitFor();
    await page.evaluate(() => (window as never as { __chalkSeed(n: string): Promise<unknown> }).__chalkSeed('ticket'));
    const more = page.getByRole('button', { name: 'More actions', exact: true });
    await expect(more).toBeVisible();
    const title = (await page.locator('.top h1').boundingBox())!;
    const button = (await more.boundingBox())!;
    // The two share a line: the button's middle is within the title's height, to the right of its start.
    const middle = button.y + button.height / 2;
    expect([middle > title.y, middle < title.y + title.height]).toEqual([true, true]);
    expect(button.x).toBeGreaterThan(title.x);
    expect(button.x + button.width).toBeLessThanOrEqual(width);
  });
}

const seed = (page: Page, screen: string) => page.evaluate((n) => (window as never as { __chalkSeed(n: string): Promise<unknown> }).__chalkSeed(n), screen);

// Compare opened from further down the ticket kept that scroll place: its title stood half off the top (film take).
test('Compare opens at its top, with each row named as on Review lines', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 720 });
  await page.goto('/');
  await page.locator('.top h1').waitFor();
  await seed(page, 'ticket');
  const compare = page.getByRole('button', { name: 'Compare', exact: true });
  await compare.scrollIntoViewIfNeeded();
  await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
  expect(await page.evaluate(() => window.scrollY)).toBeGreaterThan(0);
  await compare.click();
  await expect(page.getByTestId('compare-row').first()).toBeVisible();
  expect(await page.evaluate(() => window.scrollY)).toBe(0);
  // "Take in · waist", never "take in · waist".
  for (const name of await page.locator('[data-testid="compare-row"] strong').allInnerTexts()) expect(name).toMatch(/^[A-Z][a-z ]* · /);
});

// A label that starts with a part's name starts with a capital, as "Take in · waist" on Review lines starts with one.
test('the ticket names each part with a capital', async ({ page }) => {
  await page.goto('/');
  await page.locator('.top h1').waitFor();
  await seed(page, 'paper');
  const parts = page.locator('[data-testid="paper"] .part-block h3');
  await expect(parts.first()).toBeVisible();
  for (const name of await parts.allInnerTexts()) expect(name).toMatch(/^[A-Z]/);
});
