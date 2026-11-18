// Rows for S8: the state after one fitting against the state after another, by key.
import { computeState, type StateLine } from '@shared/logic/state';
import { amountText } from '@shared/logic/units';
import { sentenceFor, whereOf } from '@shared/logic/sentences';
import { fill } from '@shared/logic/sentences';
import S from '@shared/rules/strings.en.json';
import type { Fitting } from '@shared/logic/types';
import type { Unit } from '@shared/logic/units';

export interface CompareRow { key: string; kind: 'changed' | 'new' | 'carried' | 'dropped'; where: string; before: string; after: string; lineId?: string }

function show(l: StateLine, shopUnit: Unit): string {
  if (l.nm === undefined || l.unit === 'none') return sentenceFor(l);
  const own = amountText(l.nm, l.unit);
  return l.unit === shopUnit ? own : `${own} (${amountText(l.nm, shopUnit)})`;
}

export function compareRows(fittings: Fitting[], fromSeq: number, toSeq: number, shopUnit: Unit): CompareRow[] {
  const [lo, hi] = fromSeq <= toSeq ? [fromSeq, toSeq] : [toSeq, fromSeq];
  const a = computeState(fittings, { shopUnit, uptoSeq: lo }).lines;
  const b = computeState(fittings, { shopUnit, uptoSeq: hi }).lines;
  const id = (l: StateLine) => `${l.keys.join(',')}`;
  const before = new Map(a.map((l) => [id(l), l]));
  const after = new Map(b.map((l) => [id(l), l]));
  const rows: CompareRow[] = [];
  for (const [k, l] of after) {
    const o = before.get(k);
    const where = `${l.op.replace('_', ' ')} · ${whereOf(l.part, l.side)}`;
    if (!o) rows.push({ key: k, kind: 'new', where, before: '', after: show(l, shopUnit), lineId: l.sourceLineIds[0] });
    else if (o.nm !== l.nm || o.op !== l.op || o.unit !== l.unit) {
      const old = show(o, shopUnit);
      rows.push({ key: k, kind: 'changed', where, before: old, after: fill((S as Record<string, string>)['s8.changedRow'], { old, new: show(l, shopUnit) }), lineId: l.sourceLineIds[0] });
    } else rows.push({ key: k, kind: 'carried', where, before: show(o, shopUnit), after: show(l, shopUnit), lineId: l.sourceLineIds[0] });
  }
  for (const [k, o] of before) if (!after.has(k)) rows.push({ key: k, kind: 'dropped', where: `${o.op.replace('_', ' ')} · ${whereOf(o.part, o.side)}`, before: show(o, shopUnit), after: '', lineId: o.sourceLineIds[0] });
  return rows;
}
