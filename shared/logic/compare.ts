// Second reader compare (spec 16.A3). A is the first reading, B the second reader's. Compared per expanded key on
// operation, signed amount, unit, basis, extent, measurement scope and presence of an amount.
import ops from '../rules/ops.json';
import { effectiveBasis, keysOf, parseKey } from './state';
import type { Line } from './types';

export type DiffKind = 'extra' | 'missing' | 'meaning' | 'incomplete' | 'amount' | 'unit';
export interface Diff {
  id: string;
  kind: DiffKind;
  key: string;
  quote: string;
  aLineId: string | null;
  bLineId: string | null;
  /** The second reader's line, for "extra" and the other kinds where B has one. */
  candidate?: Line;
  kept: boolean;
}
export interface CompareResult { status: 'agreed' | 'differs' | 'failed'; diffs: Diff[] }

const NEEDS = Object.fromEntries(Object.entries(ops.ops as Record<string, { needsAmount: boolean }>).map(([k, v]) => [k, v.needsAmount]));
const live = (l: Line) => l.status !== 'rejected';
const norm = (s?: string) => (s ?? '').trim().toLowerCase();
const hasAmount = (l: Line) => l.amount !== undefined && l.unit !== 'none';

function classify(a: Line, b: Line): DiffKind | null {
  if (a.op !== b.op) return 'meaning';
  if (effectiveBasis(a) !== effectiveBasis(b)) return 'meaning';
  if (norm(a.extent) !== norm(b.extent) || norm(a.measurementScope) !== norm(b.measurementScope)) return 'meaning';
  const needs = (NEEDS[a.op] ?? false) && effectiveBasis(a) !== 'same_as_before';
  const ha = hasAmount(a), hb = hasAmount(b);
  if (!ha || !hb) return (needs || ha !== hb) ? 'incomplete' : null;
  if (a.nm === b.nm) return null;
  return a.amount === b.amount && a.unit !== b.unit ? 'unit' : 'amount';
}

function keyMap(lines: Line[]): Map<string, Line> {
  const m = new Map<string, Line>();
  for (const l of lines) for (const k of keysOf(l)) if (!m.has(k)) m.set(k, l);
  return m;
}

/** A finished key and a change key at the same place: the basis is opposite. */
function partner(key: string, other: Map<string, Line>, used: Set<string>): string | undefined {
  const { part, side, tail } = parseKey(key);
  const measured = ['LENGTH', 'WIDTH', 'TAPER'];
  for (const k of other.keys()) {
    if (used.has(k)) continue;
    const o = parseKey(k);
    if (o.part !== part || o.side !== side) continue;
    if ((tail === 'finished' && measured.includes(o.tail)) || (o.tail === 'finished' && measured.includes(tail))) return k;
  }
  return undefined;
}

export function compareReadings(a: Line[], b: Line[] | null, newId: () => string): CompareResult {
  if (b === null) return { status: 'failed', diffs: [] };
  const A = keyMap(a.filter(live)), B = keyMap(b.filter(live));
  const out: Diff[] = [];
  const seen = new Set<string>();
  const usedB = new Set<string>(), usedA = new Set<string>();
  const push = (kind: DiffKind, key: string, la: Line | null, lb: Line | null) => {
    const sig = `${kind}|${la?.id ?? ''}|${lb?.id ?? ''}`;
    if (seen.has(sig)) return;
    seen.add(sig);
    out.push({
      id: newId(), kind, key, quote: (lb ?? la)!.quote, aLineId: la?.id ?? null, bLineId: lb?.id ?? null,
      ...(lb ? { candidate: lb } : {}), kept: false,
    });
  };
  for (const [k, la] of A) {
    const lb = B.get(k);
    if (lb) {
      usedA.add(k); usedB.add(k);
      const kind = classify(la, lb);
      if (kind) push(kind, k, la, lb);
      continue;
    }
    const p = partner(k, B, usedB);
    usedA.add(k);
    if (p) { usedB.add(p); push('meaning', k, la, B.get(p)!); } else push('missing', k, la, null);
  }
  for (const [k, lb] of B) {
    if (usedB.has(k)) continue;
    usedB.add(k);
    push('extra', k, null, lb);
  }
  return { status: out.length ? 'differs' : 'agreed', diffs: out };
}

/** "Keep mine" on one difference. Returns new objects; the input is not changed. */
export function keepDiff(diffs: Diff[], id: string): Diff[] {
  return diffs.map((d) => (d.id === id ? { ...d, kept: true } : d));
}

/** The overall kept value is derived from every difference. */
export const allKept = (diffs: Diff[]) => diffs.every((d) => d.kept);
