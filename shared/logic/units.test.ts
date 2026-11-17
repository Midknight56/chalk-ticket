// T-01, T-02, R-28, R-29, R-30 (spec 6b, 16.A5). Fixture: shared/fixtures/units.json (the same cases for Kotlin and Swift).
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/units.json';
import {
  nmOf, showNm, parseNumbers, unitAfter, sideIn, parseAmountField, parsePriceField,
} from './units';

describe('nm conversion (T-01)', () => {
  for (const c of fx.nm) {
    it(`${c.text} ${c.unit} = ${c.nm}`, () => {
      const r = parseAmountField(c.text);
      expect(r.ok).toBe(true);
      if (!r.ok) return;
      const n = nmOf(r.value, c.unit as 'cm' | 'in');
      expect(n.nm).toBe(c.nm);
      expect(n.exact).toBe(c.exact ?? true);
    });
  }
  it('1 in equals 2.54 cm', () => {
    const a = parseAmountField('1'); const b = parseAmountField('2.54');
    if (!a.ok || !b.ok) throw new Error('parse');
    expect(nmOf(a.value, 'in').nm).toBe(nmOf(b.value, 'cm').nm);
  });
});

describe('display (T-02, R-29)', () => {
  for (const c of fx.show) {
    it(`${c.nm} nm in ${c.unit} shows ${c.text}`, () => {
      const s = showNm(c.nm, c.unit as 'cm' | 'in');
      expect(s.text).toBe(c.text);
      expect(s.approx).toBe(c.approx);
    });
  }
  it('never shows a positive value as zero', () => {
    for (const nm of [1, 10000, 49999]) {
      expect(showNm(nm, 'cm').text).not.toBe('0');
      expect(showNm(nm, 'in').text).not.toBe('0');
    }
  });
});

describe('parseNumbers', () => {
  for (const c of fx.parseNumbers) {
    it(JSON.stringify(c.text), () => {
      const got = parseNumbers(c.text).map((n) => ({ value: n.value, ambiguous: n.ambiguous }));
      expect(got).toEqual(c.expect);
    });
  }
  it('keeps offsets into the text', () => {
    const [a, b] = parseNumbers('left 1 1/2 and 2');
    expect([a.start, a.end, b.start, b.end]).toEqual([5, 10, 15, 16]);
  });
});

describe('unitAfter and sideIn', () => {
  for (const c of fx.unitAfter) {
    it(`unit in ${JSON.stringify(c.text)}`, () => {
      const nums = parseNumbers(c.text);
      expect(unitAfter(c.text, nums[0].end)).toBe(c.unit);
    });
  }
  for (const c of fx.sideIn) {
    it(`side of ${JSON.stringify(c.text)}`, () => expect(sideIn(c.text)).toBe(c.side));
  }
});

describe('amount field (16.A5, R-30)', () => {
  for (const c of fx.field) {
    it(JSON.stringify(c.text), () => {
      const r = parseAmountField(c.text);
      expect(r.ok).toBe(c.ok);
      if (r.ok && c.ok) expect(r.value.num / r.value.den).toBeCloseTo(c.value!, 9);
    });
  }
  it('500 in and 500 cm are valid, 500.0001 is not', () => {
    expect(parseAmountField('500').ok).toBe(true);
    expect(parseAmountField('500.0001').ok).toBe(false);
  });
});

describe('price field (16.A5)', () => {
  for (const c of fx.price) {
    it(`${c.text} in ${c.currency}`, () => {
      const r = parsePriceField(c.text, c.digits);
      expect(r.ok).toBe(c.ok);
      if (r.ok) expect(r.minor).toBe(c.minor);
    });
  }
});
