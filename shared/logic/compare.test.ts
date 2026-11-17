// Second reader compare (spec 16.A3). Fixture: shared/fixtures/compare.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/compare.json';
import { compareReadings, allKept, keepDiff } from './compare';
import type { Line } from './types';

const ids = () => { let n = 0; return () => `d${++n}`; };

describe('compareReadings', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const r = compareReadings(c.a as unknown as Line[], c.b as unknown as Line[] | null, ids());
      expect(r.status).toBe(c.status);
      expect(r.diffs.map((d) => ({ kind: d.kind, a: d.aLineId, b: d.bLineId, quote: d.quote }))).toEqual(c.diffs);
      expect(r.diffs.every((d) => d.kept === false)).toBe(true);
      expect(new Set(r.diffs.map((d) => d.id)).size).toBe(r.diffs.length);
    });
  }
  it('extra keeps the suggested line as the candidate', () => {
    const c = fx.cases.find((x) => x.name.startsWith('a key only in B'))!;
    const r = compareReadings(c.a as unknown as Line[], c.b as unknown as Line[], ids());
    expect(r.diffs[0].candidate?.id).toBe('b2');
  });
  it('kept is per difference; the whole is kept only when every one is', () => {
    const c = fx.cases.find((x) => x.name.startsWith('one side differs'))!;
    const two = compareReadings(c.a as unknown as Line[], [...(c.b as unknown as Line[]), { ...(c.b as unknown as Line[])[0], id: 'b3', part: 'waist', op: 'take_in', side: 'none' }], ids());
    expect(two.diffs.length).toBe(2);
    const once = keepDiff(two.diffs, two.diffs[0].id);
    expect(allKept(once)).toBe(false);
    expect(allKept(keepDiff(once, two.diffs[1].id))).toBe(true);
    expect(two.diffs[0].kept).toBe(false);
  });
});
