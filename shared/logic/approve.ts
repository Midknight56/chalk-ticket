// Approval checks: R13 (stale), R14 (cut or turn up) and the fork check of 16.A9.
// Parent links decide order. A device clock never picks the winning instruction.
import { sha256Hex } from './digest';
import { effectiveBasis, keysOf } from './state';
import type { Line } from './types';

export interface Linked { id: string; basedOn?: string; mergedFrom?: string[] }
export interface ForkResult {
  forked: boolean;
  /** Records no other record builds on or merged. One head = one chain. */
  heads: string[];
  /** For each head: its chain from the head back to the first record. */
  branches: Record<string, string[]>;
  /** The newest record every branch shares, or null when the branches share none. */
  base: string | null;
}

export function findForks(records: Linked[]): ForkResult {
  const byId = new Map(records.map((r) => [r.id, r]));
  const used = new Set<string>();
  for (const r of records) {
    if (r.basedOn) used.add(r.basedOn);
    for (const m of r.mergedFrom ?? []) used.add(m);
  }
  const heads = records.filter((r) => !used.has(r.id)).map((r) => r.id);
  const branches: Record<string, string[]> = {};
  for (const h of heads) {
    const chain: string[] = [];
    const seen = new Set<string>();
    let at: Linked | undefined = byId.get(h);
    while (at && !seen.has(at.id)) { seen.add(at.id); chain.push(at.id); at = at.basedOn ? byId.get(at.basedOn) : undefined; }
    branches[h] = chain;
  }
  let base: string | null = null;
  if (heads.length > 1) {
    const [first, ...rest] = heads.map((h) => branches[h]);
    base = first.find((id) => rest.every((c) => c.includes(id))) ?? null;
  }
  return { forked: heads.length > 1, heads, branches, base };
}

export interface CutChoice { key: string; choice: 'cut' | 'turn_up'; nm: number; instructionDigest: string }

/** The instruction a cut choice was made for. A new amount needs a new choice. */
export const cutDigest = (key: string, op: string, nm: number) => sha256Hex(`${key}|${op}|${nm}`);

/** R14: the keys of shorten state lines that still need "Cut" or "Turn up, keep cloth". */
export function cutsNeeded(stateLines: Line[], choices: CutChoice[]): string[] {
  const out: string[] = [];
  for (const l of stateLines) {
    if (l.op !== 'shorten' || effectiveBasis(l) === 'finished' || l.nm === undefined) continue;
    for (const k of keysOf(l)) {
      const ok = choices.some((c) => c.key === k && c.nm === l.nm && c.instructionDigest === cutDigest(k, l.op, l.nm!));
      if (!ok) out.push(k);
    }
  }
  return out;
}

/** R13: a fitting confirmed after the approved one makes the approval stale. */
export function isStale(approvedFittingSeq: number, fittings: { seq: number; status: 'draft' | 'confirmed' }[]): boolean {
  return approvedFittingSeq > 0 && fittings.some((f) => f.status === 'confirmed' && f.seq > approvedFittingSeq);
}
