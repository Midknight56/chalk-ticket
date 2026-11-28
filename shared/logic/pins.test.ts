// T-08 to T-12 and R-01 to R-12 (spec 6f, 16.A1b, 16.A1 step 10). Fixture: shared/fixtures/pins.json.
import { describe, expect, it } from 'vitest';
import fx from '../fixtures/pins.json';
import { pinsFor, asymDigest, negatedFor, type PinInput } from './pins';
import { splitClauses } from './chunk';
import { sha256Hex } from './digest';
import type { Fitting, Line } from './types';

type RawLine = Partial<Line> & { id: string; quote: string; noPlace?: boolean; occurrence?: number };
type RawFitting = Omit<Fitting, 'lines'> & { lines: RawLine[]; remarkClauses?: string[] };

function build(f: RawFitting): { fitting: Fitting; clauses: PinInput['clauses'] } {
  const note = f.noteText;
  const clauses = splitClauses(note).map((k, i) => ({
    id: `c${i}`, start: k.start, end: k.end,
    decision: (f.remarkClauses ?? []).includes(k.text) ? 'remark' as const : 'pending' as const,
  }));
  const lines = f.lines.map((r) => {
    const { noPlace, occurrence, ...rest } = r;
    let quoteStart = note.indexOf(r.quote);
    for (let k = 0; k < (occurrence ?? 0); k++) quoteStart = note.indexOf(r.quote, quoteStart + 1);
    const quoteEnd = quoteStart + r.quote.length;
    const sourceClauseIds = noPlace ? [] : clauses.filter((c) => c.start < quoteEnd && quoteStart < c.end).map((c) => c.id);
    return { status: 'proposed', origin: 'device', quoteStart, quoteEnd, sourceClauseIds, ...rest } as Line;
  });
  const asymOk = (f.asymOk ?? []).map((a) => (a.startsWith('@asym:') ? sha256Hex(a.slice(6)) : a));
  return { fitting: { ...f, lines, asymOk } as Fitting, clauses };
}

describe('pinsFor', () => {
  for (const c of fx.cases) {
    it(c.name, () => {
      const earlier = (c.earlier as unknown as RawFitting[]).map((f) => build(f).fitting);
      const { fitting, clauses } = build(c.current as unknown as RawFitting);
      const r = pinsFor({ fitting, earlier, clauses, ticket: c.ticket as PinInput['ticket'], shopUnit: c.shopUnit as 'cm' | 'in' });
      const got = Object.fromEntries(fitting.lines.map((l) => [l.id, (r.lines[l.id] ?? []).map((p) => p.rule)]));
      expect(got).toEqual('expectDistinctWords' in c ? c.expectDistinctWords : c.expect);
      const boxed = Object.keys(r.clauses).map((id) => {
        const k = clauses.find((x) => x.id === id)!;
        return fitting.noteText.slice(k.start, k.end);
      });
      expect(boxed).toEqual(c.boxed);
      for (const [lineId, vars] of Object.entries((c as { vars?: Record<string, Record<string, string>> }).vars ?? {})) {
        expect(r.lines[lineId][0].vars).toMatchObject(vars);
      }
      for (const [lineId, answers] of Object.entries((c as { answers?: Record<string, string[]> }).answers ?? {})) {
        expect(r.lines[lineId][0].answers).toEqual(answers);
      }
    });
  }
  it('keeps one choice for repeated words and keeps the index of different words', () => {
    const c = fx.cases.find((x) => x.name === 'R24: quote at two places')!;
    const { fitting, clauses } = build({
      ...c.current as unknown as RawFitting,
      noteText: 'Hem 2 cm. Hem 2 cm. Lining hem 2 cm',
    });
    const pins = pinsFor({ fitting, earlier: [], clauses, ticket: { garment: 'skirt', allowances: [] }, shopUnit: 'cm' });
    const choice = pins.lines.a.find((p) => p.rule === 'R24')!;
    expect(choice.answers).toEqual(['place:0', 'place:2']);
    expect(choice.answers.map((id) => choice.vars[id])).toEqual(['Hem 2 cm.', 'Lining hem 2 cm']);
  });
  it('counts red pins and blocks confirm', () => {
    const c = fx.cases.find((x) => x.name.startsWith('R2 and R3'))!;
    const { fitting, clauses } = build(c.current as unknown as RawFitting);
    const r = pinsFor({ fitting, earlier: [], clauses, ticket: c.ticket as PinInput['ticket'], shopUnit: 'cm' });
    expect(r.red).toBe(2);
    expect(r.canConfirm).toBe(false);
  });
  it('the asym digest is SHA-256 of part|family|left|right', () => {
    expect(asymDigest('leg_hem', 'LENGTH', -15000000, -20000000)).toBe(sha256Hex('leg_hem|LENGTH|-15000000|-20000000'));
  });
});

describe('D10: a negation word counts only in its own piece and for the part it names', () => {
  const seat = { quote: 'take in seat 1 cm', part: 'seat' as const };
  const sleeve = { quote: 'sleeves up 1.5 both', part: 'sleeve_hem' as const };
  it('a piece that names another part does not negate the line', () => {
    expect(negatedFor(sleeve, 'sleeves up 1.5 both, keep buttons')).toBe(false);
    expect(negatedFor(sleeve, 'shorten sleeves 2 cm, do not touch the cuffs')).toBe(false);
    expect(negatedFor(seat, 'take in seat 1 cm and keep the waistband')).toBe(false);
  });
  it('a piece that names this part, or no part, or the quote itself, still negates', () => {
    expect(negatedFor(sleeve, 'sleeves up 1.5 both, keep the sleeves as they are')).toBe(true);
    expect(negatedFor(seat, 'take in seat 1 cm, but not yet')).toBe(true);
    expect(negatedFor({ quote: 'do not shorten the right sleeve', part: 'sleeve_hem' }, 'do not shorten the right sleeve')).toBe(true);
  });
});
