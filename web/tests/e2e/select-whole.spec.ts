// At 200% text the chosen value of a drop down list reads whole (kit fix 15). A native list never wraps: a list too
// narrow for its value shows the value in full under it, at the person's own text size (the text is not shrunk).
import { expect, test, type Page } from '@playwright/test';

/** Each element's own text size doubled, as Android's largest text does to px sizes (as reach-320). */
async function largest(page: Page) {
  await page.evaluate(() => {
    const els = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
    els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i]! * 2}px`, 'important'); });
    window.dispatchEvent(new Event('resize'));
  });
  await page.waitForTimeout(250);
}

/** Each drop down on screen whose chosen words show whole nowhere: not in its box and not under it. */
const unread = (page: Page) => page.locator('select').evaluateAll((all) => (all as HTMLSelectElement[]).flatMap((el) => {
  if (!el.getClientRects().length || el.closest('[inert]')) return [];
  const words = el.selectedOptions[0]?.text.trim() ?? '';
  const cs = getComputedStyle(el);
  const ctx = document.createElement('canvas').getContext('2d')!;
  ctx.font = `${cs.fontWeight} ${cs.fontSize} ${cs.fontFamily}`;
  const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
  if (ctx.measureText(words).width <= room + 1) return [];
  const under = el.closest('.select-wrap')?.querySelector('[data-select-whole]') as HTMLElement | null;
  if (under && under.textContent === words && under.getClientRects().length && under.scrollWidth <= under.clientWidth + 1
    && under.getBoundingClientRect().right <= document.documentElement.clientWidth + 1) return [];
  return [`"${words}": ${Math.round(ctx.measureText(words).width)} px in ${Math.round(room)}`];
}));

/** Every choice of every list on screen, one at a time. */
async function everyChoice(page: Page) {
  const found = new Set<string>();
  const lists = page.locator('select:visible');
  const count = await lists.count();
  expect(count, 'lists on this screen').toBeGreaterThan(0);
  for (let i = 0; i < count; i++) {
    const list = lists.nth(i);
    if (await list.evaluate((el) => !!el.closest('[inert]'))) continue;
    const values = await list.evaluate((el) => [...(el as HTMLSelectElement).options].filter((o) => !o.disabled).map((o) => o.value));
    const first = await list.inputValue();
    // The money list holds many currencies of one width: the first few stand for it.
    for (const value of values.slice(0, 12)) {
      // Set and tell the screen's own list only: a change of currency would ask a question over the screen.
      await list.evaluate((el, v) => { (el as HTMLSelectElement).value = v; el.dispatchEvent(new Event('change')); }, value);
      await page.waitForTimeout(40);
      if (await page.getByRole('dialog').count() === 0 || await list.evaluate((el) => !el.closest('[inert]'))) for (const f of await unread(page)) found.add(f);
    }
    if (await list.count()) await list.evaluate((el, v) => { (el as HTMLSelectElement).value = v; }, first).catch(() => undefined);
  }
  return [...found];
}

/** The arrow stays inside the list's own box when the line under it shows. */
const arrowsInBox = (page: Page) => page.locator('.select-wrap:visible').evaluateAll((all) => all.every((wrap) => {
  const box = wrap.querySelector('select')!.getBoundingClientRect();
  const arrow = wrap.querySelector('.icon')!.getBoundingClientRect();
  return arrow.top >= box.top - 1 && arrow.bottom <= box.bottom + 1;
}));

const seed = (page: Page, screen: string) => page.evaluate((n) => (window as never as { __chalkSeed(n: string): Promise<unknown> }).__chalkSeed(n), screen);
const SCREENS: [string, (page: Page) => Promise<void>][] = [
  ['first run', async (page) => { await page.getByRole('button', { name: 'Skip' }).click(); }],
  ['compare', async (page) => { await seed(page, 'compare'); }],
  ['add a price', async (page) => { await seed(page, 'prices'); await page.getByRole('button', { name: 'Add price' }).first().click(); }],
  ['line editor', async (page) => { await seed(page, 'review'); await page.getByRole('button', { name: 'Edit', exact: true }).first().click(); }],
  ['settings', async (page) => { await seed(page, 'settings'); }],
];

for (const width of [320, 390]) {
  for (const [name, open] of SCREENS) {
    test(`the lists on ${name} read whole at ${width} px`, async ({ page }) => {
      await page.setViewportSize({ width, height: 700 });
      await page.goto('/');
      await page.locator('.top h1').waitFor();
      await open(page);
      await expect(page.locator('select:visible').first()).toBeVisible();
      await largest(page);
      expect(await everyChoice(page)).toEqual([]);
      expect(await arrowsInBox(page)).toBe(true);
    });
  }
}

for (const textSize of [100, 200]) {
  test(`Review lines Edit clears the header at 320 px and ${textSize}% text`, async ({ page }) => {
    // Leave enough height for the header to stay pinned at large text.
    await page.setViewportSize({ width: 320, height: textSize === 200 ? 1600 : 1000 });
    await page.goto('/');
    await page.locator('.top h1').waitFor();
    await seed(page, 'review');
    await expect(page.getByRole('heading', { name: 'Review lines' })).toBeVisible();
    await expect(page.getByTestId('sync-chip')).toHaveText('Not saved to your account yet');
    await page.evaluate(() => document.fonts.ready.then(() => undefined));
    if (textSize === 200) await largest(page);

    const edit = page.getByRole('button', { name: 'Edit', exact: true }).first();
    const { editTop, headerBottom } = await edit.evaluate((button) => {
      button.scrollIntoView({ block: 'start' });
      return {
        editTop: button.getBoundingClientRect().top,
        headerBottom: document.querySelector('header.top')!.getBoundingClientRect().bottom,
      };
    });
    expect(editTop, 'Edit starts below the header').toBeGreaterThanOrEqual(headerBottom - 1);
    await expect(edit).toBeInViewport({ ratio: 1 });
  });
}

test('a list that fits shows its words once', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 700 });
  await page.goto('/');
  await page.getByRole('button', { name: 'Skip' }).click();
  await expect(page.locator('select').first()).toBeVisible();
  await expect(page.locator('[data-select-whole]')).toHaveCount(0);
});
