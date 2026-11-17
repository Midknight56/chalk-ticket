// T-20: every part of a garment has an anchor or is a row under the drawing; left anchors mirror the right.
import { describe, expect, it } from 'vitest';
import garments from '../rules/garments.json';
import map from '../garments/anchors.json';
import { markersFor } from './garmentMap';

const G = garments.garments as Record<string, { parts: string[] }>;
const A = map.anchors as Record<string, Record<string, { x?: number; y?: number; left?: { x: number; y: number }; right?: { x: number; y: number } }>>;

describe('garment map', () => {
  it('every left anchor has x over 100 and its right twin is 200 - x', () => {
    for (const [d, parts] of Object.entries(A)) for (const [p, a] of Object.entries(parts)) {
      if (!a.left) continue;
      expect(a.left.x, `${d} ${p}`).toBeGreaterThan(100);
      expect(a.right!.x, `${d} ${p}`).toBe(200 - a.left.x);
      expect(a.right!.y).toBe(a.left.y);
    }
  });
  it('every part of each garment has an anchor or a row', () => {
    for (const [g, { parts }] of Object.entries(G)) for (const part of parts) {
      const m = markersFor(g, [{ id: 'x', part, side: 'both', red: false }]);
      expect(m.points.length + m.rows.length, `${g} ${part}`).toBeGreaterThan(0);
    }
  });
  it('a both line lights both anchors; a left line only the wearer\'s left', () => {
    expect(markersFor('trousers', [{ id: 'a', part: 'leg_hem', side: 'both', red: false }]).points.map((p) => p.x)).toEqual([134, 66]);
    expect(markersFor('trousers', [{ id: 'a', part: 'leg_hem', side: 'left', red: false }]).points.map((p) => p.x)).toEqual([134]);
  });
  it('a must part with no side lights both with red pins', () => {
    const m = markersFor('trousers', [{ id: 'a', part: 'knee', side: 'none', red: false }]);
    expect(m.points.map((p) => [p.x, p.kind])).toEqual([[130, 'red'], [70, 'red']]);
  });
  it('other has no markers, only rows', () => {
    const m = markersFor('other', [{ id: 'a', part: 'waist', side: 'none', red: false }]);
    expect(m.points).toEqual([]);
    expect(m.rows.map((r) => r.part)).toEqual(['waist']);
    expect(m.drawing).toBe('tag');
  });
});
