// A left or right line takes its own part of the note. Fixture: shared/fixtures/check_legs.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/check_legs.json';
import { checkRead, type WireLine } from './check';
import { normalizeNote, splitClauses } from './chunk';
import { pinsFor } from './pins';

let n = 0;
const newId = () => String(++n).padStart(26, '0');

describe('checkRead, a pair of sides', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const note = normalizeNote(c.note);
      const clauses = splitClauses(note).map((k, i) => ({ ...k, id: `c${i}` }));
      const r = checkRead({
        answer: c.answer as WireLine[], chunk: { text: note, start: 0 }, note, clauses, garment: 'trousers',
        origin: 'device', newId,
      });
      expect(r.dropped.length).toBe(c.dropped);
      expect(r.lines.length).toBe(c.expect.length);
      const pins = pinsFor({
        fitting: { id: 'f1', seq: 1, status: 'draft', noteText: note, lines: r.lines, remarks: [], removedKeys: [], asymOk: [] },
        earlier: [], clauses, ticket: { garment: 'trousers', allowances: [] }, shopUnit: 'cm',
      });
      c.expect.forEach((e, i) => {
        const l = r.lines[i]!;
        // The kept quote is the note's own words.
        expect(note.slice(l.quoteStart, l.quoteEnd)).toBe(l.quote);
        const got: Record<string, unknown> = { ...l, amount: l.amount ?? null,
          asked: (pins.lines[l.id] ?? []).some((p) => p.rule === 'R21') };
        for (const [k, v] of Object.entries(e)) expect([k, got[k]]).toEqual([k, v]);
      });
    });
  }
});
