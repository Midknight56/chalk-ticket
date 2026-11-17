// The current state of a ticket (spec 6e with 16.A2). Code works it out from the confirmed fittings in seq order.
import enums from '../rules/enums.json';
import limits from '../rules/limits.json';
import ops from '../rules/ops.json';
import parts from '../rules/parts.json';
import type { Basis, Family, Fitting, KeySide, Line, Op, Part, Scope, Side } from './types';
import { showNm, type Unit } from './units';

export type EntryKind = 'change' | 'finished' | 'job';
export interface Entry {
  key: string; part: Part; side: KeySide; family: Family; op: Op; kind: EntryKind;
  signedNm?: number; inputAmount?: number; inputUnit: Unit | 'none'; mixed?: boolean;
  sourceFittingId: string; sourceLineId: string;
  remark?: string; extent?: string; measurementScope?: Scope;
}
export interface StateLine {
  part: Part; side: Side; op: Op; kind: EntryKind;
  nm?: number; unit: Unit | 'none'; text?: string; approx?: boolean;
  keys: string[]; sourceLineIds: string[];
  remark?: string; extent?: string; measurementScope?: Scope;
}
export interface StateIssue { rule: 'R26'; key: string; lineId: string }
export interface State { entries: Map<string, Entry>; lines: StateLine[]; issues: StateIssue[] }

type OpRow = { family: Family; sign: number; needsAmount: boolean };
const OPS = ops.ops as Record<string, OpRow>;
const PARTS = parts.parts as Record<string, { sided: 'never' | 'must' | 'may' }>;

export const familyOf = (op: Op): Family => OPS[op]?.family ?? 'NONE';
export const signOf = (op: Op): number => OPS[op]?.sign ?? 0;
export const sidedOf = (part: Part) => PARTS[part]?.sided ?? 'may';
const MEASURED: Family[] = ['LENGTH', 'WIDTH', 'TAPER'];
export const isMeasured = (f: Family) => MEASURED.includes(f);

/** The key sides a line stands for: `both` is left and right on a part that can have a side (6a). */
export function sidesOf(part: Part, side: Side): KeySide[] {
  if (side === 'both') return sidedOf(part) === 'never' ? ['none'] : ['left', 'right'];
  if (sidedOf(part) === 'never') return ['none'];
  return [side];
}

export function effectiveBasis(l: Pick<Line, 'basis' | 'basisResolved'>): Basis {
  const b = l.basisResolved ?? l.basis;
  return b === 'unstated' ? 'total' : b;
}

/** The keys of a line: part|side|family, part|side|op (JOB) or part|side|finished (6a). */
export function keysOf(l: Pick<Line, 'part' | 'side' | 'op' | 'basis'> & { basisResolved?: Line['basisResolved'] }): string[] {
  const fam = familyOf(l.op);
  if (fam === 'NONE') return [];
  const tail = effectiveBasis(l) === 'finished' ? 'finished' : fam === 'JOB' ? l.op : fam;
  return sidesOf(l.part, l.side).map((s) => `${l.part}|${s}|${tail}`);
}

export function parseKey(key: string): { part: Part; side: KeySide; tail: string } {
  const [part, side, tail] = key.split('|');
  return { part: part as Part, side: side as KeySide, tail };
}

const live = (l: Line) => l.status === 'confirmed' || l.status === 'edited';

export interface StateOptions { shopUnit: Unit; uptoSeq?: number }

/** Applies one fitting's lines to a copy of `entries` (used for Before/After by the pins). */
export function applyFitting(entries: Map<string, Entry>, f: Fitting, shopUnit: Unit, issues: StateIssue[], lineFilter = live): void {
  for (const k of f.removedKeys ?? []) entries.delete(k);
  for (const l of f.lines) {
    if (!lineFilter(l) || l.op === 'cancel') continue;
    const fam = familyOf(l.op);
    const basis = effectiveBasis(l);
    if (basis === 'same_as_before') continue;
    const unit = l.unit === 'none' ? 'none' : l.unit;
    for (const key of keysOf(l)) {
      const { side } = parseKey(key);
      const base = {
        key, part: l.part, side, family: fam, op: l.op, sourceFittingId: f.id, sourceLineId: l.id,
        ...(l.remark ? { remark: l.remark } : {}), ...(l.extent ? { extent: l.extent } : {}),
        ...(l.measurementScope ? { measurementScope: l.measurementScope } : {}),
      };
      if (basis === 'finished') {
        if (l.nm === undefined) continue;
        entries.set(key, { ...base, kind: 'finished', signedNm: l.nm, inputAmount: l.amount, inputUnit: unit as Unit });
        continue;
      }
      if (fam === 'JOB') {
        entries.set(key, { ...base, kind: 'job', inputUnit: unit, ...(l.nm !== undefined ? { signedNm: l.nm, inputAmount: l.amount } : {}) });
        continue;
      }
      if (l.nm === undefined || unit === 'none') continue;
      const delta = signOf(l.op) * l.nm;
      const old = entries.get(key);
      if (basis === 'additional' && old && old.signedNm !== undefined) {
        const sum = old.signedNm + delta;
        const sameUnit = old.inputUnit === unit && !old.mixed;
        entries.set(key, {
          ...base, kind: 'change', signedNm: sum, inputUnit: sameUnit ? unit : shopUnit,
          ...(sameUnit ? {} : { mixed: true }),
          op: opFor(fam, sum),
        });
      } else {
        entries.set(key, { ...base, kind: 'change', signedNm: delta, inputAmount: l.amount, inputUnit: unit });
      }
      const e = entries.get(key)!;
      if (Math.abs(e.signedNm!) > limits.maxNm) issues.push({ rule: 'R26', key, lineId: l.id });
    }
  }
  for (const [k, e] of [...entries]) if (e.kind === 'change' && e.signedNm === 0) entries.delete(k);
}

function opFor(fam: Family, signed: number): Op {
  if (fam === 'LENGTH') return signed < 0 ? 'shorten' : 'lengthen';
  if (fam === 'WIDTH') return signed < 0 ? 'take_in' : 'let_out';
  return 'taper';
}

/** The entries after the confirmed fittings up to `uptoSeq` (all when left out). */
export function entriesAfter(fittings: Fitting[], o: StateOptions, issues: StateIssue[] = []): Map<string, Entry> {
  const entries = new Map<string, Entry>();
  const list = fittings.filter((f) => f.status === 'confirmed' && (o.uptoSeq === undefined || f.seq <= o.uptoSeq))
    .sort((a, b) => a.seq - b.seq);
  for (const f of list) applyFitting(entries, f, o.shopUnit, issues);
  return entries;
}

const SIDE_ORDER: Side[] = ['left', 'right', 'both', 'none'];
const KIND_ORDER = ['LENGTH', 'WIDTH', 'TAPER', 'finished', 'JOB'];

export function linesOf(entries: Map<string, Entry>): StateLine[] {
  const raw: StateLine[] = [...entries.values()].map((e) => {
    const unit = e.inputUnit;
    const line: StateLine = {
      part: e.part, side: e.side, op: e.kind === 'change' ? opFor(e.family, e.signedNm!) : e.op, kind: e.kind, unit,
      keys: [e.key], sourceLineIds: [e.sourceLineId],
      ...(e.remark ? { remark: e.remark } : {}), ...(e.extent ? { extent: e.extent } : {}),
      ...(e.measurementScope ? { measurementScope: e.measurementScope } : {}),
    };
    if (e.signedNm !== undefined && unit !== 'none') {
      const nm = Math.abs(e.signedNm);
      const s = showNm(nm, unit);
      Object.assign(line, { nm, text: s.text, approx: s.approx });
    }
    return line;
  });
  const out: StateLine[] = [];
  const used = new Set<StateLine>();
  for (const l of raw) {
    if (used.has(l)) continue;
    if (l.side === 'left') {
      const twin = raw.find((r) => !used.has(r) && r.side === 'right' && r.part === l.part && r.kind === l.kind && r.op === l.op
        && r.nm === l.nm && r.unit === l.unit && r.remark === l.remark && r.extent === l.extent && r.measurementScope === l.measurementScope
        && kindKey(r) === kindKey(l));
      if (twin) {
        used.add(twin);
        out.push({ ...l, side: 'both', keys: [...l.keys, ...twin.keys], sourceLineIds: [...l.sourceLineIds, ...twin.sourceLineIds] });
        used.add(l);
        continue;
      }
    }
    used.add(l);
    out.push(l);
  }
  const partIdx = (p: Part) => (enums.PARTS as string[]).indexOf(p);
  return out.sort((a, b) => partIdx(a.part) - partIdx(b.part) || SIDE_ORDER.indexOf(a.side) - SIDE_ORDER.indexOf(b.side)
    || KIND_ORDER.indexOf(kindKey(a)) - KIND_ORDER.indexOf(kindKey(b)));
}

function kindKey(l: StateLine): string {
  if (l.kind === 'finished') return 'finished';
  if (l.kind === 'job') return 'JOB';
  return familyOf(l.op);
}

export function computeState(fittings: Fitting[], o: StateOptions): State {
  const issues: StateIssue[] = [];
  const entries = entriesAfter(fittings, o, issues);
  return { entries, lines: linesOf(entries), issues };
}
