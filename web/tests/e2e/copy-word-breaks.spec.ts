// The Android copy table broke "izquierdo" inside the word at 390 dp (25 Nov). On the web copy, in Spanish and French
// with 200% text, every word wraps whole: no word is split over two lines, and none runs past its cell or the screen.
import { expect, test, type Page } from '@playwright/test';

/** Each element's own text size doubled, as Android's largest text does to px sizes (as reach-320). */
async function largest(page: Page) {
  await page.evaluate(async () => {
    await document.fonts.ready;
    const els = [...document.querySelectorAll('body *')] as HTMLElement[];
    const sizes = els.map((el) => parseFloat(getComputedStyle(el).fontSize));
    els.forEach((el, i) => { if (sizes[i]) el.style.setProperty('font-size', `${sizes[i]! * 2}px`, 'important'); });
    window.dispatchEvent(new Event('resize'));
  });
  await page.waitForTimeout(300);
}

const brokenWords = (page: Page) => page.getByTestId('copy').evaluate((copy) => {
  const out: string[] = [];
  const width = document.documentElement.clientWidth;
  const walk = document.createTreeWalker(copy, NodeFilter.SHOW_TEXT);
  for (let node = walk.nextNode() as Text | null; node; node = walk.nextNode() as Text | null) {
    for (const m of node.data.matchAll(/[\p{L}\p{N}]+/gu)) {
      const range = document.createRange();
      range.setStart(node, m.index!); range.setEnd(node, m.index! + m[0].length);
      const rects = [...range.getClientRects()].filter((r) => r.width > 0);
      if (!rects.length) continue;
      if (new Set(rects.map((r) => Math.round(r.top))).size > 1) out.push(`broken "${m[0]}"`);
      const cell = node.parentElement!.closest('td, th, p, h2')?.getBoundingClientRect();
      if (rects.some((r) => r.right > Math.min(width, cell?.right ?? width) + 1)) out.push(`past its cell "${m[0]}"`);
    }
  }
  return [...new Set(out)];
});

for (const width of [320, 390]) {
  for (const [lang, name, word] of [['es', 'Español', /izquierd/i], ['fr', 'Français', /gauche/i]] as const) {
    test(`the ${lang} customer copy breaks no word at ${width} px, 200% text`, async ({ page }) => {
      await page.setViewportSize({ width, height: 700 });
      await page.goto('/');
      await page.locator('.top h1').waitFor();
      await page.evaluate(() => (window as never as { __chalkSeed(n: string): Promise<unknown> }).__chalkSeed('copy'));
      await page.getByRole('button', { name, exact: true }).click();
      await expect(page.getByTestId('copy')).toContainText(word);
      await largest(page);
      await page.getByTestId('copy').screenshot({ path: `test-results/copy-words/${lang}-${width}.png` });
      expect(await brokenWords(page)).toEqual([]);
    });
  }
}
