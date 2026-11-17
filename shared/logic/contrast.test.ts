// T-45 (part): every text and fill pair in each palette is 4.5 to 1 or more.
import { describe, expect, it } from 'vitest';
import tokens from '../rules/tokens.json';
import { PAIRS, contrast } from './contrast';

describe('palette contrast', () => {
  it('the ratio of black on white is 21', () => { expect(contrast('#000000', '#FFFFFF')).toBeCloseTo(21, 5); });
  for (const [name, p] of Object.entries(tokens.palettes)) {
    it(`${name}: every pair is 4.5 or more`, () => {
      const low = PAIRS.map(([t, f]) => [t, f, contrast((p as Record<string, string>)[t], (p as Record<string, string>)[f])] as const)
        .filter(([, , r]) => r < 4.5).map(([t, f, r]) => `${t} on ${f}: ${r.toFixed(2)}`);
      expect(low).toEqual([]);
    });
  }
  it('no colour is grey', () => {
    const grey = (h: string) => { const [r, g, b] = [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16)); return Math.max(r, g, b) - Math.min(r, g, b) < 8 && r > 24 && r < 232; };
    for (const p of Object.values(tokens.palettes)) for (const [k, v] of Object.entries(p)) if (typeof v === 'string' && v.startsWith('#')) expect(grey(v), k).toBe(false);
  });
});
