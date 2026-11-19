// Customer copy check (spec 5g, checkCopy): same count, the same numbers, every cm and in kept, no empty sentence,
// and (R-33) every left and right kept, never swapped.
import en from '../rules/strings.en.json';
import es from '../rules/strings.es.json';
import fr from '../rules/strings.fr.json';

export type CopyCheck = { ok: true } | { ok: false; reason: 'count' | 'numbers' | 'unit' | 'empty' | 'side' };

const escape = (s: string) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const TABLES: Record<string, { sides: Record<string, string> }> = { es, fr };
/**
 * R-33 (spec 4162): the side words of a copy language, from the shared tables ("sides"), as patterns that also take
 * the feminine form (izquierdo, izquierda; droit, droite). Keyed by the English word.
 */
function copySides(lang: string): [RegExp, RegExp][] {
  const there = TABLES[lang]?.sides;
  if (!there) return [];
  return (['left', 'right'] as const).map((k) => {
    const word = there[k]!.toLowerCase();
    const stem = word.length > 4 && /[oa]$/.test(word) ? word.slice(0, -1) : word;
    const english = (en as Record<string, string>)[`side.${k}`]!.toLowerCase();
    return [new RegExp(`(?<!\\p{L})${escape(english)}(?!\\p{L})`, 'giu'), new RegExp(`(?<!\\p{L})${escape(stem)}\\p{L}*`, 'giu')];
  });
}
const count = (re: RegExp, s: string) => [...s.matchAll(re)].length;

const nums = (s: string) => (s.match(/\d+(?:[.,]\d+)?/g) ?? []).map((m) => Number(m.replace(',', '.'))).sort((a, b) => a - b);
// A unit is cm or in right after a number, so the word "in" in "take in" is not one.
const units = (s: string) => [...s.matchAll(/\d\s*(cm|in)(?![\p{L}])/gu)].map((m) => m[1]);

export function checkCopy(sent: string[], got: string[], lang?: string): CopyCheck {
  const sides = lang ? copySides(lang) : [];
  if (got.length !== sent.length) return { ok: false, reason: 'count' };
  for (let i = 0; i < sent.length; i++) {
    if (!got[i]?.trim()) return { ok: false, reason: 'empty' };
    if (JSON.stringify(nums(sent[i])) !== JSON.stringify(nums(got[i]))) return { ok: false, reason: 'numbers' };
    const have = units(got[i]);
    for (const u of units(sent[i])) {
      const at = have.indexOf(u);
      if (at < 0) return { ok: false, reason: 'unit' };
      have.splice(at, 1);
    }
    // R-33: each left and right of the English sentence is in the copy, the same number of times, never swapped.
    for (const [english, there] of sides) if (count(there, got[i]) !== count(english, sent[i])) return { ok: false, reason: 'side' };
  }
  return { ok: true };
}

/** At most n sentences a call: 6 for a cloud call, 1 for a device call (16.A6). */
export function foldSentences(s: string[], n: number): string[][] {
  const out: string[][] = [];
  for (let i = 0; i < s.length; i += n) out.push(s.slice(i, i + n));
  return out;
}
