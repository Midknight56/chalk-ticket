import { describe, expect, it } from 'vitest';
import { checkPrices, priceBlocks, numbersIn } from './priceList';

let n = 0;
const newId = () => `01JD${String(++n).padStart(22, '0')}`;
const BLOCK = `ALTERATIONS 2026
Hem trousers ........ $15
Dress hem 30.00
Take in waist (any garment) 20 / rush 30
Open Mon to Fri 9 to 5`;

describe('price list import (C6, spec 5f)', () => {
  it('cuts the text at line ends into blocks of at most 4000 characters', () => {
    const text = Array.from({ length: 300 }, (_, i) => `Service number ${i} costs ${i + 1}`).join('\n');
    const blocks = priceBlocks(text);
    expect(blocks.length).toBeGreaterThan(1);
    expect(blocks.every((b) => b.length <= 4000)).toBe(true);
    expect(blocks.join('\n')).toBe(text);
  });
  it('reads money numbers without signs or thousands marks', () => {
    expect(numbersIn('Coat lining $1,250.50 or 300')).toEqual([1250.5, 300]);
  });
  it('keeps grounded rows, drops an invented quote and a price not in its quote, and turns price into minor units', () => {
    const r = checkPrices({
      rows: [
        { label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers ........ $15' },
        { label: 'Dress hem', garment: 'dress', part: 'hem', op: 'shorten', price: 30, quote: 'dress hem 30.00' },
        { label: 'Zip', garment: 'any', part: 'any', op: 'replace', price: 12, quote: 'Replace zip 12' },
        { label: 'Wrong price', garment: 'dress', part: 'hem', op: 'shorten', price: 99, quote: 'Dress hem 30.00' },
      ],
    }, { block: BLOCK, digits: 2, newId });
    expect(r.rows.map((x) => [x.label, x.priceMinor])).toEqual([['Hem trousers', 1500], ['Dress hem', 3000]]);
    expect(r.dropped).toBe(2);
  });
  it('a quote with two numbers gets Check price; the same job at two prices gets Two prices', () => {
    const r = checkPrices({
      rows: [
        { label: 'Take in waist', garment: 'any', part: 'waist', op: 'take_in', price: 20, quote: 'Take in waist (any garment) 20 / rush 30' },
        { label: 'Take in waist rush', garment: 'any', part: 'waist', op: 'take_in', price: 30, quote: 'Take in waist (any garment) 20 / rush 30' },
      ],
    }, { block: BLOCK, digits: 2, newId });
    expect(r.rows).toHaveLength(2);
    expect(r.rows.every((x) => x.pins.includes('check') && x.pins.includes('twoPrices'))).toBe(true);
  });
  it('cuts a long label at a word end; an empty label takes the quote', () => {
    const r = checkPrices({
      rows: [
        { label: 'A very long label that goes on and on past the sixty character limit for sure', garment: 'any', part: 'any', op: 'other', price: 15, quote: 'Hem trousers ........ $15' },
        { label: '  ', garment: 'dress', part: 'hem', op: 'shorten', price: 30, quote: 'Dress hem 30.00' },
      ],
    }, { block: BLOCK, digits: 2, newId });
    expect(r.rows[0].label.length).toBeLessThanOrEqual(60);
    expect(r.rows[0].label.endsWith(' ')).toBe(false);
    expect('A very long label that goes on and on past the sixty character limit'.startsWith(r.rows[0].label)).toBe(true);
    expect(r.rows[1].label).toBe('Dress hem 30.00');
  });
  it('a zero yen price has no minor digits', () => {
    const r = checkPrices({ rows: [{ label: 'Hem', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 1500, quote: 'Hem 1500' }] }, { block: 'Hem 1500', digits: 0, newId });
    expect(r.rows[0].priceMinor).toBe(1500);
  });
});
