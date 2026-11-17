// T-13 (prices), T-14 (mask), T-18 (ticket numbers), T-19 (version code), T-24 (sentences), T-25 (dates), 16.A4 digest.
import { describe, expect, it } from 'vitest';
import digestFx from '../fixtures/digest.json';
import vcFx from '../fixtures/version-code.json';
import maskFx from '../fixtures/mask.json';
import priceFx from '../fixtures/prices.json';
import sentFx from '../fixtures/sentences.json';
import { sha256Hex, canonicalJson, versionCode } from './digest';
import { mask } from './mask';
import { newNumber, NUMBER_SIGNS, duplicateNumbers } from './ticketNumber';
import { addDays, defaultDue, isOverdue } from './dates';
import { halfUp, totals, matchRow, linePrice, currencyDigits, type PriceRow } from './price';
import { sentenceFor } from './sentences';
import type { StateLine } from './state';

describe('digest (16.A4)', () => {
  for (const c of digestFx.cases) {
    if ('value' in c) {
      it(`canonical ${c.canonical.slice(0, 30)}`, () => {
        expect(canonicalJson(c.value)).toBe(c.canonical);
        expect(sha256Hex(canonicalJson(c.value))).toBe(c.sha256);
      });
    } else {
      it(`sha256 of ${c.text.length} chars`, () => expect(sha256Hex(c.text!)).toBe(c.sha256));
    }
  }
  it('refuses a number that is not a whole number', () => {
    expect(() => canonicalJson({ a: 1.5 })).toThrow();
  });
});

describe('versionCode (6j, T-19)', () => {
  for (const c of vcFx.cases) it(c.name, () => expect(versionCode(c)).toBe(c.code));
});

describe('mask (6h, T-14)', () => {
  for (const c of maskFx.cases) it(c.text, () => expect(mask(c.text, c.customer)).toBe(c.expect));
  it('the cloud payload holds no part of the customer', () => {
    const out = mask(maskFx.cases[0].text, 'Avery Stone');
    for (const bad of ['Avery', 'Stone', '902', 'avery@']) expect(out).not.toContain(bad);
  });
});

describe('ticket numbers (6i, T-18)', () => {
  it('uses the 30 sign alphabet with no vowels and no L', () => {
    expect(NUMBER_SIGNS).toBe('0123456789BCDFGHJKMNPQRSTVWXYZ');
    expect(NUMBER_SIGNS.length).toBe(30);
    for (let i = 0; i < 200; i++) expect(newNumber(new Set())).toMatch(/^[0-9BCDFGHJKMNPQRSTVWXYZ]{4}$/);
  });
  it('draws again when the number is taken', () => {
    const seq = [0, 0, 0, 0, 0, 0, 0, 1];
    let i = 0;
    const n = newNumber(new Set(['0000']), () => seq[i++]);
    expect(n).toBe('0001');
  });
  it('R17 goes on the ticket made later', () => {
    const d = duplicateNumbers([
      { id: 'a', number: '7K3Q', createdAt: '2026-11-17T10:00:00.000Z', state: 'fitted' },
      { id: 'b', number: '7K3Q', createdAt: '2026-11-17T11:00:00.000Z', state: 'draft' },
      { id: 'c', number: 'B2C9', createdAt: '2026-11-17T12:00:00.000Z', state: 'draft' },
      { id: 'd', number: 'B2C9', createdAt: '2026-11-17T13:00:00.000Z', state: 'picked_up' },
    ]);
    expect([...d]).toEqual(['b']);
  });
});

describe('dates (6n, T-25)', () => {
  it('due defaults to 7 days on', () => {
    expect(defaultDue('2026-11-17')).toBe('2026-11-24');
    expect(addDays('2026-12-28', 7)).toBe('2027-01-04');
    expect(addDays('2028-02-27', 2)).toBe('2028-02-29');
  });
  it('overdue only before today and only open', () => {
    expect(isOverdue('2026-11-17', '2026-11-17', 'fitted')).toBe(false);
    expect(isOverdue('2026-11-16', '2026-11-17', 'fitted')).toBe(true);
    expect(isOverdue('2026-11-16', '2026-11-17', 'picked_up')).toBe(false);
    expect(isOverdue('2026-11-16', '2026-11-17', 'cancelled')).toBe(false);
  });
});

describe('prices (6g, 16.A5, T-13)', () => {
  for (const c of priceFx.halfUp) it(`halfUp ${c.x} at ${c.pct}%`, () => expect(halfUp(c.x, c.pct)).toBe(c.expect));
  for (const c of priceFx.totals) {
    it(`totals rush ${c.rush}`, () => expect(totals(c.subtotal, { rush: c.rush, rushPct: c.rushPct, taxPct: c.taxPct })).toEqual({ ...c.expect, capOk: true }));
  }
  it('flags a total over the cap', () => expect(totals(1_999_999_999, { rush: false, rushPct: 0, taxPct: 10 }).capOk).toBe(false));
  const rows = priceFx.rows as PriceRow[];
  for (const c of priceFx.match) {
    it(`match ${c.garment} ${c.part} ${c.op}`, () => {
      const m = matchRow(rows, c.garment as never, c.part as never, c.op as never);
      if (c.expect === null) expect(m).toEqual({ kind: 'none' });
      else expect(m).toEqual({ kind: 'row', row: rows.find((r) => r.id === c.expect) });
    });
  }
  for (const c of priceFx.choose) {
    it('two equal matches ask for a choice', () => {
      const m = matchRow(c.rows as PriceRow[], c.garment as never, c.part as never, c.op as never);
      expect(m.kind).toBe('choose');
      if (m.kind === 'choose') expect(m.rows.map((r) => r.id)).toEqual(c.expect);
    });
  }
  for (const c of priceFx.linePrice) {
    it(`line price ${c.side} ${c.chargeScope}`, () => expect(linePrice(c.side as never, { priceMinor: c.priceMinor, chargeScope: c.chargeScope } as PriceRow)).toBe(c.expect));
  }
  for (const c of priceFx.digits) it(`digits ${c.currency}`, () => expect(currencyDigits(c.currency)).toBe(c.expect));
});

describe('sentences (6m, T-24)', () => {
  for (const c of sentFx.cases) it(c.expect, () => expect(sentenceFor(c.line as unknown as StateLine)).toBe(c.expect));
});
