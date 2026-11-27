// At 200% text no word sits off the screen or behind a sideways drag that nothing asks for (a person's walk of the live
// site, 25 Nov): the Model screen's settings address ran off the screen, a queue ticket card squeezed its text until
// "Trousers" was cut, the customer copy and ledger tables hid whole columns, and model and usage count names were cut.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { expect, test, type Page } from '@playwright/test';

const FIX = join(import.meta.dirname, '..', '..', '..', 'shared', 'fixtures', 'model-answers');
const wire = JSON.stringify({ lines: JSON.parse(readFileSync(join(FIX, 'g01.json'), 'utf8')).fittings[0].lines });
const tableWords = (el: Element) => [(el as HTMLElement).innerText,
  ...[...el.querySelectorAll('td')].map((td) => getComputedStyle(td, '::before').content.replace(/^"|"$/g, ''))].join(' ').replace(/\s+/g, ' ');
const seed = (page: Page, screen: string) => page.evaluate((n) => (window as never as { __chalkSeed(n: string): Promise<unknown> }).__chalkSeed(n), screen);
const open = async (page: Page, width: number) => {
  await page.setViewportSize({ width, height: 700 });
  await page.goto('/');
  await page.locator('.top h1').waitFor();
};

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

/** The words that show less than whole: past the screen, or past a box that clips or scrolls them sideways. */
const cutWords = (page: Page, scope: string) => page.evaluate((scope) => {
  const out: string[] = [];
  const width = document.documentElement.clientWidth;
  if (document.documentElement.scrollWidth > width + 1) out.push(`the page scrolls sideways by ${document.documentElement.scrollWidth - width} px`);
  for (const root of document.querySelectorAll(scope)) {
    const walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    for (let node = walk.nextNode() as Text | null; node; node = walk.nextNode() as Text | null) {
      for (const m of node.data.matchAll(/\S+/g)) {
        const range = document.createRange();
        if (node.parentElement?.closest('.sr-only, [aria-hidden=true]')) continue;
        range.setStart(node, m.index!); range.setEnd(node, m.index! + m[0].length);
        const rects = [...range.getClientRects()].filter((r) => r.width > 0);
        for (let box = node.parentElement; box; box = box.parentElement) {
          const edge = box === document.body || box === document.documentElement ? { left: 0, right: width }
            : getComputedStyle(box).overflowX !== 'visible' ? box.getBoundingClientRect() : null;
          if (edge && rects.some((r) => r.right > edge.right + 1 || r.left < edge.left - 1)) { out.push(`cut "${m[0]}"`); break; }
        }
      }
    }
  }
  return [...new Set(out)];
}, scope);

const cloudModels = ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'];

async function checkModelRows(page: Page, names: string[]) {
  for (const name of names) {
    const model = page.getByText(name, { exact: true });
    await expect(model).toBeVisible();
    const layout = await model.evaluate((el) => {
      const box = el.getBoundingClientRect();
      const siblings = [...el.parentElement!.children].filter((other) => other !== el);
      const sharesLine = siblings.some((other) => {
        const sibling = other.getBoundingClientRect();
        return sibling.top < box.bottom && sibling.bottom > box.top;
      });
      const range = document.createRange();
      const node = el.firstChild as Text;
      const splitsWord = [...node.data.matchAll(/[^-]+-?/g)].some(({ 0: word, index }) => {
        range.setStart(node, index!);
        range.setEnd(node, index! + word.length);
        return range.getClientRects().length !== 1;
      });
      return { sharesLine, splitsWord };
    });
    expect(layout, name).toEqual({ sharesLine: false, splitsWord: false });
  }
}

for (const width of [320, 390]) {
  test(`the Model screen shows every word at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 700 });
    await page.goto('/');
    await page.locator('.top h1').waitFor();
    await page.evaluate(() => (window as never as { __chalkSeed(n: string): void }).__chalkSeed('model'));
    await page.getByTestId('gate-state').waitFor();
    await page.evaluate(() => (window as never as { __chalkNoApi(): void }).__chalkNoApi());
    await expect(page.getByText('chrome://settings/help')).toBeVisible();
    await largest(page);
    expect(await cutWords(page, '.page')).toEqual([]);
  });

  test(`a queue ticket card shows every word at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 700 });
    await page.goto('/');
    await page.locator('.top h1').waitFor();
    await page.evaluate(() => (window as never as { __chalkSeed(n: string): void }).__chalkSeed('queue'));
    await expect(page.getByTestId('ticket-card').first()).toBeVisible();
    await expect(page.getByText('Out of date').first()).toBeVisible();
    await largest(page);
    expect(await cutWords(page, '[data-testid=ticket-card]')).toEqual([]);
    // The card's words keep a column wide enough to read: never squeezed to a word on each line beside the status.
    const narrow = await page.locator('[data-testid=ticket-card] .list-main').evaluateAll((els) =>
      els.map((el) => el.getBoundingClientRect().width / parseFloat(getComputedStyle(el).fontSize)).filter((ems) => ems < 5.5));
    expect(narrow, 'text column in ems').toEqual([]);
    // The garment picture stays beside the words, never alone on its own line.
    const alone = await page.locator('[data-testid=ticket-card]').evaluateAll((cards) => cards.filter((c) => {
      const icon = c.querySelector('.list-icon')!.getBoundingClientRect(), main = c.querySelector('.list-main')!.getBoundingClientRect();
      return icon.bottom <= main.top + 1;
    }).length);
    expect(alone, 'cards with the picture on its own line').toBe(0);
  });
  test(`the customer copy shows every column at ${width} px`, async ({ page }) => {
    await open(page, width);
    await seed(page, 'copy');
    const copy = page.getByTestId('copy');
    await expect(copy).toBeVisible();
    await largest(page);
    expect(await cutWords(page, '.page')).toEqual([]);
    // Stacked or not, each line still says what each value is, in the table's own words.
    const shown = await copy.locator('table').first().evaluate(tableWords);
    for (const head of ['Part', 'Work', 'Side', 'Amount']) expect(shown).toContain(head);
    // The printed page keeps the table: its header row is back.
    await page.emulateMedia({ media: 'print' });
    await expect(copy.locator('thead').first()).toBeVisible();
    await page.emulateMedia({ media: 'screen' });
  });

  test(`the ledger shows every column, plain call labels and model names at ${width} px`, async ({ page }) => {
    await open(page, width);
    await seed(page, 'queue');
    await page.evaluate(([text]) => {
      const m = (globalThis as unknown as { __fakeModel: { setDeviceState(s: string): void; answer(q: string, a: unknown[]): void } }).__fakeModel;
      m.setDeviceState('unavailable');
      m.answer('Take in waist 2 cm', [{ text, source: 'cloud' }]);
    }, [wire]);
    await page.goto('/#/queue');
    await page.getByRole('button', { name: 'New ticket' }).click();
    await page.getByRole('button', { name: 'Trousers' }).click();
    await page.getByRole('button', { name: 'Save and write the note' }).click();
    await page.getByRole('textbox', { name: 'Fitting 1' }).fill('Take in waist 2 cm. Shorten left leg 1.5 cm, right leg 2 cm.');
    await page.getByRole('button', { name: 'Read note' }).click();
    await page.getByRole('button', { name: 'Send', exact: true }).click();
    await expect(page.getByTestId('line-card').first()).toBeVisible({ timeout: 20_000 });
    await page.evaluate(() => { location.hash = '#/ledger'; });
    const recent = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Last 20 calls' }) });
    await expect(recent.getByText('Read note', { exact: true }).first()).toBeVisible();
    await expect(recent.getByText(cloudModels[0]!, { exact: true })).toBeVisible();
    await largest(page);
    expect(await cutWords(page, '.page')).toEqual([]);
    if (width === 320) await checkModelRows(page, cloudModels.slice(0, 1));
    const shown = await page.locator('table').first().evaluate(tableWords);
    for (const head of ['On this device', 'In the cloud', 'Waiting']) expect(shown).toContain(head);
  });

  for (const [screen, there] of [['settings', /^gemini-3\.5-flash-lite$/], ['about', /started the tour/i], ['prices', /./]] as const) {
    test(`${screen} shows every word at ${width} px`, async ({ page }) => {
      await open(page, width);
      await seed(page, screen);
      await expect(page.locator('.page').getByText(there).first()).toBeVisible();
      await largest(page);
      expect(await cutWords(page, '.page')).toEqual([]);
      if (screen === 'settings' && width === 320) await checkModelRows(page, cloudModels);
    });
  }
}

test('a table that fits stays a table', async ({ page }) => {
  await open(page, 390);
  await seed(page, 'copy');
  await expect(page.getByTestId('copy').locator('thead').first()).toBeVisible();
});

