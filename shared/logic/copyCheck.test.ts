import { describe, expect, it } from 'vitest';
import { checkCopy, foldSentences } from './copyCheck';

describe('customer copy check (C7, spec 5g)', () => {
  const en = ['Shorten the left leg hem by 2 cm.', 'Take in the waist by 1.5 cm.'];
  it('passes a faithful translation; a decimal comma counts as a point', () => {
    expect(checkCopy(en, ['Acortar el bajo izquierdo 2 cm.', 'Estrechar la cintura 1,5 cm.'])).toEqual({ ok: true });
  });
  it('fails a wrong count, a changed number, a lost unit, or an empty sentence', () => {
    expect(checkCopy(en, ['Acortar 2 cm.'])).toMatchObject({ ok: false, reason: 'count' });
    expect(checkCopy(en, ['Acortar el bajo izquierdo 3 cm.', 'Estrechar la cintura 1,5 cm.'])).toMatchObject({ ok: false, reason: 'numbers' });
    expect(checkCopy(en, ['Acortar el bajo izquierdo 2.', 'Estrechar la cintura 1,5 cm.'])).toMatchObject({ ok: false, reason: 'unit' });
    expect(checkCopy(en, ['  ', 'Estrechar la cintura 1,5 cm.'])).toMatchObject({ ok: false, reason: 'empty' });
  });
  it('folds sentences into calls of at most n', () => {
    const s = Array.from({ length: 14 }, (_, i) => `S${i}`);
    expect(foldSentences(s, 6).map((x) => x.length)).toEqual([6, 6, 2]);
    expect(foldSentences(s, 1)).toHaveLength(14);
  });
});
