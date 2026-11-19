// The customer copy's fixed instructions (16.A6): a code built table in English, Spanish or French.
// The model only adds a short explanation beside it; a failed explanation never hides these rows.
import es from '@shared/rules/strings.es.json';
import fr from '@shared/rules/strings.fr.json';
import parts from '@shared/rules/parts.json';
import ops from '@shared/rules/ops.json';
import S from '@shared/rules/strings.en.json';
import { amountText } from '@shared/logic/units';
import { dueText } from '../ui/format';

export type Lang = 'en' | 'es' | 'fr';
export interface CopyLine { part: string; side: string; op: string; kind: string; nm?: number; unit?: 'cm' | 'in'; cut?: string; sentence: string }
interface Dict { fields: Record<string, string>; parts: Record<string, string>; ops: Record<string, string>; sides: Record<string, string>; fixed: Record<string, string>; reviewed?: boolean; date?: string; weekdays?: string[]; months?: string[] }

const EN: Dict = {
  fields: { part: 'Part', action: 'Work', side: 'Side', amount: 'Amount', change: 'Change', finished: 'Finished' },
  parts: Object.fromEntries(Object.entries(parts.parts).map(([k, v]) => [k, (v as { shown: string }).shown])),
  ops: Object.fromEntries(Object.entries(ops.ops).map(([k, v]) => [k, (v as { shown: string }).shown])),
  sides: { left: (S as Record<string, string>)['side.left'], right: (S as Record<string, string>)['side.right'], both: (S as Record<string, string>)['side.both'], none: '' },
  fixed: Object.fromEntries(Object.entries(S).filter(([k]) => k.startsWith('fixed.')).map(([k, v]) => [k.slice(6), v as string])),
};
export const DICT: Record<Lang, Dict> = { en: EN, es: es as unknown as Dict, fr: fr as unknown as Dict };

/**
 * The due date in the copy's language: the short weekday, the day and the short month from the language's own lists
 * ("jue, 19 nov", "jeu. 19 nov."), as the iPhone writes it; the same on Android (CopyDict.date). English keeps the app's
 * date ("Thu 19 Nov"). The lists hold what the language's own date format writes (a test checks every day of 2026).
 */
export function copyDate(iso: string, lang: Lang): string {
  const d = DICT[lang];
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso);
  if (lang === 'en' || !d.date || !d.months || !d.weekdays || !m) return dueText(iso);
  const day = new Date(Date.UTC(Number(m[1]), Number(m[2]) - 1, Number(m[3]))).getUTCDay(); // 0 is Sunday
  return d.date.replace('{weekday}', d.weekdays[(day + 6) % 7]).replace('{d}', String(Number(m[3]))).replace('{month}', d.months[Number(m[2]) - 1] ?? '');
}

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
