// One tap on a pin answer (spec 6f). Fixture: shared/fixtures/answers.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/answers.json';
import { applyAnswer, chooseCut } from './answer';
import { cutDigest } from './approve';
import { splitClauses } from './chunk';
import type { Fitting, Line } from './types';

type Raw = Omit<Fitting, 'lines'> & { lines: (Partial<Line> & { id: string; quote: string })[] };

describe('applyAnswer', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const raw = c.fitting as unknown as Raw;
      const note = raw.noteText;
      const clauses = splitClauses(note).map((k, i) => ({ id: `c${i}`, start: k.start, end: k.end }));
      const lines = raw.lines.map((r) => {
        const quoteStart = r.quoteStart ?? note.indexOf(r.quote);
        const quoteEnd = r.quoteEnd ?? quoteStart + r.quote.length;
        const sourceClauseIds = r.sourceClauseIds ?? clauses.filter((k) => k.start < quoteEnd && quoteStart < k.end).map((k) => k.id);
        return { status: 'proposed', origin: 'device', ...r, quoteStart, quoteEnd, sourceClauseIds } as Line;
      });
      const fitting = { ...raw, lines } as Fitting;
      const before = JSON.stringify(fitting);
      const clauseId = c.clauseText ? clauses.find((k) => note.slice(k.start, k.end) === c.clauseText)!.id : undefined;
      let n = 0;
      const r = applyAnswer({ fitting, pin: { ...c.pin, clauseId } as never, answer: c.answer, clauses, newId: () => `n${++n}` });
      expect(JSON.stringify(fitting)).toBe(before);
      const e = c.expect as { ui: string | null; lines: Record<string, Record<string, unknown>>; remarks?: string[]; asymOk?: string[]; removedKeys?: string[]; clauseDecision?: string; absent?: Record<string, string[]> };
      expect(r.ui).toBe(e.ui);
      for (const [id, want] of Object.entries(e.lines)) expect(r.fitting.lines.find((l) => l.id === id)).toMatchObject(want);
      if (e.ui) expect(r.fitting).toEqual(fitting);
      if (e.remarks) expect(r.fitting.remarks).toEqual(e.remarks);
      if (e.asymOk) expect(r.fitting.asymOk).toEqual(e.asymOk);
      if (e.removedKeys) expect(r.fitting.removedKeys).toEqual(e.removedKeys);
      if (e.clauseDecision) expect(r.clauseDecision).toEqual({ clauseId, decision: e.clauseDecision });
      for (const [id, keys] of Object.entries((c as { absent?: Record<string, string[]> }).absent ?? e.absent ?? {})) {
        for (const k of keys) expect(r.fitting.lines.find((l) => l.id === id)).not.toHaveProperty(k);
      }
    });
  }
  it('an unknown answer is refused', () => {
    const f = { id: 'f', seq: 1, status: 'draft', noteText: '', lines: [], remarks: [], removedKeys: [], asymOk: [] } as Fitting;
    expect(() => applyAnswer({ fitting: f, pin: { rule: 'R3', vars: {} }, answer: 'unit_mm', clauses: [], newId: () => 'x' })).toThrow();
  });
  it('asym_yes twice stores the digest once', () => {
    const f = { id: 'f', seq: 1, status: 'draft', noteText: '', lines: [], remarks: [], removedKeys: [], asymOk: ['d'] } as Fitting;
    expect(applyAnswer({ fitting: f, pin: { rule: 'R10', vars: { digest: 'd' } }, answer: 'asym_yes', clauses: [], newId: () => 'x' }).fitting.asymOk).toEqual(['d']);
  });
});

describe('chooseCut (R14)', () => {
  it('stores the choice for this exact instruction, replacing an old one for the key', () => {
    const old = [{ key: 'leg_hem|left|LENGTH', choice: 'turn_up' as const, nm: 10000000, instructionDigest: cutDigest('leg_hem|left|LENGTH', 'shorten', 10000000) }];
    const r = chooseCut(old, 'leg_hem|left|LENGTH', 'shorten', 20000000, 'cut');
    expect(r).toEqual([{ key: 'leg_hem|left|LENGTH', choice: 'cut', nm: 20000000, instructionDigest: cutDigest('leg_hem|left|LENGTH', 'shorten', 20000000) }]);
    expect(old[0].choice).toBe('turn_up');
  });
});
