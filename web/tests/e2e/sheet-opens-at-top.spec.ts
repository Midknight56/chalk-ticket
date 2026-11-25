// A long What goes up sheet opens with its title in view and nothing scrolled, so the person reads what goes up from
// the start. A sheet that focused its first button, far down under a long note, opened at its end.
import { expect, test, type Page } from '@playwright/test';
import { firstRun } from './helpers';

const fake = (page: Page, fn: string, ...args: unknown[]) => page.evaluate(([f, a]) => {
  const m = (globalThis as unknown as { __fakeModel: Record<string, (...x: unknown[]) => void> }).__fakeModel;
  return m[f as string](...(a as unknown[]));
}, [fn, args] as const);

for (const width of [320, 390]) {
  test(`What goes up with a long note opens at its top at ${width} px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 640 });
    await firstRun(page);
    await fake(page, 'setDeviceState', 'unavailable');
    await page.goto('/#/queue');
    await page.getByRole('button', { name: 'New ticket' }).click();
    await page.getByRole('button', { name: 'Trousers' }).click();
    await page.getByRole('button', { name: 'Save and write the note' }).click();
    const note = Array.from({ length: 30 }, (_, i) => `Take in waist 2 cm, mark ${i + 1}.`).join('\n');
    await page.getByRole('textbox', { name: 'Fitting 1' }).fill(note);
    await page.getByRole('button', { name: 'Read note' }).click();
    const sheet = page.getByRole('dialog', { name: 'What goes up' });
    await expect(sheet.getByRole('button', { name: 'Send', exact: true })).toBeAttached();
    await page.waitForTimeout(300);
    const where = await sheet.evaluate((el) => {
      const title = el.querySelector('h2')!.getBoundingClientRect();
      const scrolled = [el, ...el.querySelectorAll<HTMLElement>('*')].reduce((n, e) => n + (e as HTMLElement).scrollTop, 0);
      return { titleTop: title.top, titleBottom: title.bottom, innerHeight, scrolled, long: el.scrollHeight > el.clientHeight || [...el.querySelectorAll<HTMLElement>('*')].some((e) => e.scrollHeight > e.clientHeight + 1) };
    });
    // The note is long enough that the sheet has something to scroll past.
    expect(where.long, JSON.stringify(where)).toBe(true);
    expect(where.titleTop, JSON.stringify(where)).toBeGreaterThanOrEqual(0);
    expect(where.titleBottom, JSON.stringify(where)).toBeLessThanOrEqual(where.innerHeight);
    expect(where.scrolled, JSON.stringify(where)).toBe(0);
  });
}
