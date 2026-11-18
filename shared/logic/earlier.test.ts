import { describe, expect, it } from 'vitest';
import fixture from '../fixtures/earlier.json';
import limits from '../rules/limits.json';
import { earlierText, type EarlierLine } from './earlier';
import type { Unit } from './units';

describe('earlier lines (spec line 1315)', () => {
  it('caps are 4 small and 12 whole', () => {
    expect([limits.earlierSmall, limits.earlierWhole]).toEqual([4, 12]);
  });
  for (const c of fixture.cases) {
    it(c.name, () => {
      expect(earlierText(c.lines as EarlierLine[], c.chunk, c.cap, c.unit as Unit)).toBe(c.want);
    });
  }
});
