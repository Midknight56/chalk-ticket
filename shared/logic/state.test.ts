// T-07 (spec 6e, 16.A2). Fixture: shared/fixtures/state.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/state.json';
import { computeState, keysOf } from './state';
import type { Fitting } from './types';

const asFittings = (fs: unknown) => fs as Fitting[];

describe('computeState', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const s = computeState(asFittings(c.fittings), { shopUnit: c.shopUnit as 'cm' | 'in' });
      const got = s.lines.map((l) => {
        const o: Record<string, unknown> = { part: l.part, side: l.side, op: l.op, kind: l.kind, unit: l.unit };
        if (l.nm !== undefined) { o.nm = l.nm; o.text = l.text; }
        return o;
      });
      expect(got).toEqual(c.expect);
    });
  }
  it('stops at the given seq', () => {
    const c = fx.cases[0];
    const s = computeState(asFittings(c.fittings), { shopUnit: 'cm', uptoSeq: 1 });
    expect(s.lines[0].nm).toBe(20000000);
  });
  it('keeps the source line of each entry', () => {
    const c = fx.cases[0];
    const s = computeState(asFittings(c.fittings), { shopUnit: 'cm' });
    const e = s.entries.get('waist|none|WIDTH')!;
    expect(e.sourceLineId).toBe('b');
    expect(e.sourceFittingId).toBe('f2');
  });
  it('flags a sum over 500 in (R26) and never clamps it', () => {
    const f = [{ id: 'f1', seq: 1, status: 'confirmed', removedKeys: [], lines: [
      { id: 'a', part: 'hem', op: 'shorten', side: 'none', nm: 12700000000, unit: 'in', basis: 'total', status: 'confirmed' },
      { id: 'b', part: 'hem', op: 'shorten', side: 'none', nm: 25400000, unit: 'in', basis: 'additional', status: 'confirmed' }] }];
    const s = computeState(asFittings(f), { shopUnit: 'in' });
    expect(s.issues).toEqual([{ rule: 'R26', key: 'hem|none|LENGTH', lineId: 'b' }]);
    expect(s.entries.get('hem|none|LENGTH')!.signedNm).toBe(-12725400000);
  });
  it('keysOf expands both only on parts that can have a side', () => {
    expect(keysOf({ part: 'leg_hem', side: 'both', op: 'shorten', basis: 'total' })).toEqual(['leg_hem|left|LENGTH', 'leg_hem|right|LENGTH']);
    expect(keysOf({ part: 'waist', side: 'both', op: 'take_in', basis: 'total' })).toEqual(['waist|none|WIDTH']);
    expect(keysOf({ part: 'zipper', side: 'none', op: 'replace', basis: 'unstated' })).toEqual(['zipper|none|replace']);
    expect(keysOf({ part: 'hem', side: 'none', op: 'shorten', basis: 'finished' })).toEqual(['hem|none|finished']);
  });
});
