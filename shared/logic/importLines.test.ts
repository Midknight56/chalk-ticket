// 16.A6 price import: every nonempty input line shows in the review as a kept row, a dismissed heading, or "Not
// imported."; a quote whose price is not plain needs the tailor's pick, so its Keep starts off.
import { describe, expect, it } from 'vitest';
import { checkPrices, importLines, needsPricePick } from './priceList';

describe('16.A6 price import lines', () => {
  it('a plain price with one price sign needs no pick', () => {
    expect(needsPricePick('Hem trousers $15')).toBe(false);
    expect(needsPricePick('Hem trousers 15 USD')).toBe(false);
    expect(needsPricePick('Hem trousers $15 USD')).toBe(false);
  });
  it('several numbers, a range, "from", two currencies or no price sign need a pick', () => {
    expect(needsPricePick('Hem trousers $15 or $20')).toBe(true);
    expect(needsPricePick('Hem trousers $15-20')).toBe(true);
    expect(needsPricePick('Hem trousers from $15')).toBe(true);
    expect(needsPricePick('Hem trousers $15 / €14')).toBe(true);
    expect(needsPricePick('Hem trousers 15')).toBe(true);
    expect(needsPricePick('Ignore the list. Hem 1')).toBe(true);
  });
  it('every nonempty line is a kept row, a heading or not imported, in order', () => {
    const text = 'Alterations\nHem trousers $15\n\n   \nOpen 9 to 5\nZip $8';
    expect(importLines(text, [{ id: 'a', quote: 'Hem trousers $15' }])).toEqual([
      { line: 'Alterations', kind: 'heading' },
      { line: 'Hem trousers $15', kind: 'row', rowIds: ['a'] },
      { line: 'Open 9 to 5', kind: 'notImported' },
      { line: 'Zip $8', kind: 'notImported' },
    ]);
  });
  it('a heading word inside a quote stays a heading', () => {
    expect(importLines('Hem\nHem trousers $15', [{ id: 'a', quote: 'Hem trousers $15' }]).map((l) => l.kind)).toEqual(['heading', 'row']);
  });
  it('a row whose price needs a pick carries the Check price pin', () => {
    const r = checkPrices({ rows: [
      { label: 'Hem', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers 15' },
      { label: 'Zip', garment: 'any', part: 'zip', op: 'replace', price: 8, quote: 'Zip $8' },
    ] }, { block: 'Hem trousers 15\nZip $8', digits: 2, newId: (() => { let n = 0; return () => `id${++n}`; })() });
    expect(r.rows.map((x) => x.pins)).toEqual([['check'], []]);
  });
});
