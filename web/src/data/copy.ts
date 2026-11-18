// The customer copy's fixed instructions (16.A6): a code built table in English, Spanish or French.
// The model only adds a short explanation beside it; a failed explanation never hides these rows.
import es from '@shared/rules/strings.es.json';
import fr from '@shared/rules/strings.fr.json';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import S from '@shared/rules/strings.en.json';
import { amountText } from '@shared/logic/units';

export type Lang = 'en' | 'es' | 'fr';
export interface CopyLine { part: string; side: string; op: string; kind: string; nm?: number; unit?: 'cm' | 'in'; cut?: string; sentence: string }
interface Dict { fields: Record<string, string>; parts: Record<string, string>; ops: Record<string, string>; sides: Record<string, string>; fixed: Record<string, string>; reviewed?: boolean }

const EN: Dict = {
  fields: { part: 'Part', action: 'Work', side: 'Side', amount: 'Amount', change: 'Change', finished: 'Finished' },
  parts: Object.fromEntries(Object.entries(parts.parts).map(([k, v]) => [k, (v as { shown: string }).shown])),
  ops: Object.fromEntries(Object.entries(ops.ops).map(([k, v]) => [k, (v as { shown: string }).shown])),
  sides: { left: (S as Record<string, string>)['side.left'], right: (S as Record<string, string>)['side.right'], both: (S as Record<string, string>)['side.both'], none: '' },
  fixed: Object.fromEntries(Object.entries(S).filter(([k]) => k.startsWith('fixed.')).map(([k, v]) => [k.slice(6), v as string])),
};
export const DICT: Record<Lang, Dict> = { en: EN, es: es as unknown as Dict, fr: fr as unknown as Dict };

export interface CopyRow { part: string; op: string; side: string; amount: string; warning?: string }

export function copyRows(lines: CopyLine[], lang: Lang): CopyRow[] {
  const d = DICT[lang];
  return lines.map((l) => ({
    part: d.parts[l.part] ?? l.part,
    op: l.kind === 'finished' ? d.fields.finished : d.ops[l.op] ?? l.op,
    side: l.side === 'none' ? '' : d.sides[l.side] ?? l.side,
    amount: l.nm !== undefined && l.unit ? amountText(l.nm, l.unit) : '',
    ...(l.cut === 'cut' ? { warning: d.fixed.cut } : l.cut === 'turn_up' ? { warning: d.fixed.turn_up } : {}),
  }));
}
