// T-04 to T-06 (spec 6d) with 16.A1 steps 4 to 7. Fixture: shared/fixtures/check.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/check.json';
import symbolSpaces from '../fixtures/check-symbol-spaces.json';
import { checkRead, type WireLine } from './check';
import { normalizeNote, splitClauses } from './chunk';

let n = 0;
const newId = () => String(++n).padStart(26, '0');

describe('checkRead', () => {
  for (const c of [
    { name: 'trousers hem maps to leg hem', garment: 'trousers', part: 'hem', expected: 'leg_hem' },
    { name: 'jeans hem maps to leg hem', garment: 'jeans', part: 'hem', expected: 'leg_hem' },
    { name: 'skirt keeps hem', garment: 'skirt', part: 'hem', expected: 'hem' },
    { name: 'skirt keeps model leg hem', garment: 'skirt', part: 'leg_hem', expected: 'leg_hem' },
    { name: 'jacket keeps hem', garment: 'jacket', part: 'hem', expected: 'hem' },
    { name: 'other keeps hem', garment: 'other', part: 'hem', expected: 'hem' },
  ]) {
    it(c.name, () => {
      const note = 'Hem trousers 2 cm';
      const r = checkRead({
        answer: [{ part: c.part, op: 'shorten', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: note }],
        chunk: { text: note, start: 0 }, note, clauses: [{ id: 'c0', start: 0, end: note.length }],
        garment: c.garment as never, origin: 'device', newId,
      });
      expect(r.lines[0].part).toBe(c.expected);
    });
  }
  for (const c of [...fx.cases, ...symbolSpaces.cases]) {
    it(c.name, () => {
      const note = normalizeNote(c.note);
      const clauses = splitClauses(note).map((k, i) => ({ ...k, id: `c${i}` }));
      const r = checkRead({
        answer: c.answer as WireLine[], chunk: { text: note, start: 0 }, note, clauses,
        garment: c.garment as never, origin: 'device', newId,
      });
      expect(r.dropped.length).toBe(c.dropped);
      expect(r.lines.length).toBe(c.expect.length);
      c.expect.forEach((e, i) => {
        const line = r.lines[i] as unknown as Record<string, unknown>;
        for (const [k, v] of Object.entries(e)) {
          if (k === 'places') expect(r.places[line.id as string]).toBe(v);
          else if (k === 'sourceClauseIds') expect((line.sourceClauseIds as string[]).length).toBe(v);
          else if (v === null) expect(line[k]).toBeUndefined();
          else expect(line[k]).toEqual(v);
        }
        expect(line.status).toBe('proposed');
        expect(line.origin).toBe('device');
      });
    });
  }
  it('the stored quote is the note text between the offsets', () => {
    const note = 'Shorten LEFT leg 1.5 cm';
    const r = checkRead({
      answer: [{ part: 'leg_hem', op: 'shorten', side: 'left', amount: 1.5, unit: 'cm', basis: 'unstated', quote: 'shorten left leg 1.5 cm.' }],
      chunk: { text: note, start: 0 }, note, clauses: [{ id: 'c0', start: 0, end: note.length }], garment: 'trousers', origin: 'cloud', newId,
    });
    const l = r.lines[0];
    expect(note.slice(l.quoteStart, l.quoteEnd)).toBe(l.quote);
    expect(l.quote).toBe('Shorten LEFT leg 1.5 cm');
    expect(l.sourceClauseIds).toEqual(['c0']);
  });
  it('offsets count from the chunk start in the note', () => {
    const note = 'Waist 2 cm. Hem 1 cm';
    const r = checkRead({
      answer: [{ part: 'hem', op: 'shorten', side: 'none', amount: 1, unit: 'cm', basis: 'unstated', quote: 'Hem 1 cm' }],
      chunk: { text: note.slice(12), start: 12 }, note, clauses: [{ id: 'c0', start: 0, end: 11 }, { id: 'c1', start: 12, end: 20 }],
      garment: 'skirt', origin: 'device', newId,
    });
    expect([r.lines[0].quoteStart, r.lines[0].quoteEnd]).toEqual([12, 20]);
    expect(r.lines[0].sourceClauseIds).toEqual(['c1']);
  });
  it('an empty quote is dropped', () => {
    const r = checkRead({
      answer: [{ part: 'hem', op: 'shorten', side: 'none', unit: 'none', basis: 'unstated', quote: ' .,' }],
      chunk: { text: 'hem', start: 0 }, note: 'hem', clauses: [], garment: 'skirt', origin: 'device', newId,
    });
    expect(r.lines).toEqual([]);
    expect(r.dropped[0].reason).toBe('bad_shape');
  });
  it('an inexact fraction asks for "Use this value"', () => {
    const note = 'take in waist 1/3 cm';
    const r = checkRead({
      answer: [{ part: 'waist', op: 'take_in', side: 'none', amount: 0.333, unit: 'cm', basis: 'unstated', quote: note }],
      chunk: { text: note, start: 0 }, note, clauses: [], garment: 'trousers', origin: 'device', newId,
    });
    expect(r.lines[0].nm).toBe(3333333);
    expect(r.lines[0].valueConfirmed).toBe(false);
  });
});
