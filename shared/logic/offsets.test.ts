// R-26 (spec C 16.A17): a quote that starts after an emoji and has combining accents gets the same UTF-16 offsets on
// every platform, and the highlighted words are the quote. Fixture: shared/fixtures/offsets.json (Android OffsetsTest.kt).
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/offsets.json';
import { checkRead, type WireLine } from './check';
import { normalizeNote, splitClauses } from './chunk';

let n = 0;
const newId = () => String(++n).padStart(26, '0');

describe('R-26 quote offsets after emoji and combining accents', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const note = normalizeNote(c.note);
      const clauses = splitClauses(note).map((k, i) => ({ ...k, id: `c${i}` }));
      const r = checkRead({ answer: c.answer as WireLine[], chunk: { text: note, start: 0 }, note, clauses, garment: c.garment as never, origin: 'device', newId });
      expect(r.dropped.length).toBe(c.dropped);
      expect(r.lines.map((l) => ({ quote: l.quote, quoteStart: l.quoteStart, quoteEnd: l.quoteEnd }))).toEqual(c.expect);
      for (const l of r.lines) expect(note.slice(l.quoteStart, l.quoteEnd)).toBe(l.quote);
    });
  }
});
