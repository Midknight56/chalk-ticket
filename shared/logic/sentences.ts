// The ticket's words in English, built by code (spec 6m). Never from a model.
import parts from '../rules/parts.json';
import en from '../rules/strings.en.json';
import type { StateLine } from './state';
import { showNm, type Unit } from './units';

const S = en as Record<string, string>;
const P = parts.parts as Record<string, { shown: string; plural: string | null }>;

/** Fills {name} and the one and many form {name|one|many} ("one" when the value is 1). */
export function fill(template: string, vars: Record<string, string | number>): string {
  return template
    .replace(/\{(\w+)\|([^|{}]*)\|([^|{}]*)\}/g, (m, k, one, many) => (k in vars ? (Number(vars[k]) === 1 ? one : many) : m))
    .replace(/\{(\w+)\}/g, (m, k) => (k in vars ? String(vars[k]) : m));
}

export function whereOf(part: string, side: string): string {
  const p = P[part];
  if (side === 'left' || side === 'right') return `${side} ${p.shown}`;
  if (side === 'both' && p.plural) return fill(S['sentence.both'], { plural: p.plural });
  return p.shown;
}

export function amountOf(nm: number, unit: Unit): string {
  const s = showNm(nm, unit);
  const about = s.approx && !s.text.startsWith('less') ? S['sentence.about'] : '';
  return `${about}${s.text} ${unit}`;
}

export function sentenceFor(l: Pick<StateLine, 'part' | 'side' | 'op' | 'kind' | 'nm' | 'unit' | 'remark'>): string {
  const where = whereOf(l.part, l.side);
  const amount = l.nm !== undefined && l.unit !== 'none' ? amountOf(l.nm, l.unit) : '';
  let key: string;
  if (l.kind === 'finished') key = 'sentence.finished';
  else if (l.op === 'move' && amount) key = 'sentence.moveBy';
  else key = `sentence.${l.op}`;
  // "Shorten the both leg hems" is not English: "the" is dropped before "both" (my choice, the 6m table is silent).
  const template = l.side === 'both' && where !== P[l.part].shown ? S[key].replace('the {where}', '{where}') : S[key];
  const text = fill(template, { where, amount });
  return l.remark ? `${text} (${l.remark})` : text;
}
