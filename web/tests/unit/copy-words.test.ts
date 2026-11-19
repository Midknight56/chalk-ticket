// The Spanish and French customer copy table never shows an English word: every part, work and side has its own word,
// so the table never falls back to the English key. A both sides line "by 1 cm" is the case the iPhone demo got wrong.
import { describe, expect, it } from 'vitest';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import { copyRows, DICT, type CopyLine } from '../../src/data/copy';

const ENGLISH = /\b(both|by|of|the|left|right|cancel|shorten|lengthen|take in|let out)\b/i;

describe.each(['es', 'fr'] as const)('the %s customer copy table', (lang) => {
  it('has a word for every part, work and side', () => {
    const d = DICT[lang];
    expect(Object.keys(parts.parts).filter((k) => !d.parts[k])).toEqual([]);
    expect(Object.keys(ops.ops).filter((k) => !d.ops[k])).toEqual([]);
    expect(['left', 'right', 'both'].filter((k) => !d.sides[k])).toEqual([]);
  });
  it('a both sides line by 1 cm shows no English word and no key, for every part and work', () => {
    const lines: CopyLine[] = Object.keys(parts.parts).flatMap((part) => Object.keys(ops.ops).map((op) => (
      { part, op, side: 'both', kind: 'change', nm: 10_000_000, unit: 'cm', sentence: '' } as CopyLine)));
    const bad = copyRows(lines, lang).map((r) => [r.part, r.op, r.side, r.amount].join(' | ')).filter((s) => ENGLISH.test(s) || /_/.test(s));
    expect(bad).toEqual([]);
  });
});
