// Numbers and units (spec 6b, 16.A5). Exact integer arithmetic only: amounts are rationals, lengths are whole nm.
import words from '../rules/words.json';
import limits from '../rules/limits.json';

export type Unit = 'cm' | 'in';
export interface Rational { num: number; den: number }
export interface FoundNumber { value: number; num: number; den: number; start: number; end: number; text: string; ambiguous: boolean }

export const NM_PER: Record<Unit, number> = { cm: 10_000_000, in: 25_400_000 };
const NM_PER_SIXTEENTH = 1_587_500;
const NM_PER_HUNDREDTH_CM = 100_000;
const SIGNS: Record<string, number> = words.fractionSigns as Record<string, number>;
const SIGN_CHARS = Object.keys(SIGNS).join('');

function gcd(a: number, b: number): number { while (b) [a, b] = [b, a % b]; return Math.abs(a); }
function reduce(num: number, den: number): Rational { const g = gcd(num, den) || 1; return { num: num / g, den: den / g }; }
function signRational(ch: string): Rational { return reduce(Math.round(SIGNS[ch] * 1000), 1000); }
const isLetter = (c: string | undefined) => !!c && /\p{L}/u.test(c);
const isDigit = (c: string | undefined) => !!c && c >= '0' && c <= '9';

/** Whole nm for an exact amount. `exact` is false when the fraction is not a whole number of nm (it is rounded). */
export function nmOf(value: Rational, unit: Unit): { nm: number; exact: boolean } {
  const total = BigInt(NM_PER[unit]) * BigInt(value.num);
  const den = BigInt(value.den);
  if (total % den === 0n) return { nm: Number(total / den), exact: true };
  return { nm: Number((total * 2n + den) / (2n * den)), exact: false };
}

/** Shows a length. Never shows a positive value as zero (16.A5). */
export function showNm(nm: number, unit: Unit): { text: string; approx: boolean } {
  if (nm <= 0) return { text: '0', approx: false };
  if (unit === 'cm') {
    const h = Math.floor((nm + NM_PER_HUNDREDTH_CM / 2) / NM_PER_HUNDREDTH_CM);
    if (h === 0) return { text: 'less than 0.01', approx: true };
    const whole = Math.floor(h / 100);
    const frac = h % 100;
    const text = frac === 0 ? String(whole) : `${whole}.${String(frac).padStart(2, '0').replace(/0$/, '')}`;
    return { text, approx: h * NM_PER_HUNDREDTH_CM !== nm };
  }
  const s = Math.floor((nm + NM_PER_SIXTEENTH / 2) / NM_PER_SIXTEENTH);
  if (s === 0) return { text: 'less than 1/16', approx: true };
  const whole = Math.floor(s / 16);
  const rem = s % 16;
  let text = String(whole);
  if (rem) {
    const r = reduce(rem, 16);
    text = whole ? `${whole} ${r.num}/${r.den}` : `${r.num}/${r.den}`;
  }
  return { text, approx: s * NM_PER_SIXTEENTH !== nm };
}

/** "2 cm", "1 1/2 in", "about 1/8 in". */
export function amountText(nm: number, unit: Unit): string {
  const s = showNm(nm, unit);
  return `${s.approx && !s.text.startsWith('less') ? 'about ' : ''}${s.text} ${unit}`;
}

const RX = {
  mixed: /(\d+)[ -](\d+)\/(\d+)/y,
  wholeSign: new RegExp(`(\\d+)([${SIGN_CHARS}])`, 'uy'),
  sign: new RegExp(`([${SIGN_CHARS}])`, 'uy'),
  fraction: /(\d+)\/(\d+)/y,
  decimal: /(\d+)(?:[.,](\d+))?/y,
};

function decimalRational(intPart: string, frac: string | undefined): Rational {
  if (!frac) return { num: Number(intPart), den: 1 };
  const den = 10 ** frac.length;
  return reduce(Number(intPart) * den + Number(frac), den);
}

function unitWordAt(text: string, i: number): string | null {
  const lower = text.toLowerCase();
  const all = [...words.unitWords.cm, ...words.unitWords.in].sort((a, b) => b.length - a.length);
  for (const w of all) {
    if (lower.startsWith(w, i)) {
      const after = text[i + w.length];
      if (/^[a-z]/i.test(w) && isLetter(after)) continue;
      return w;
    }
  }
  return null;
}

/** Every number in a text, left to right, no overlaps (6b), with ranges and minus signs marked ambiguous (16.A5). */
export function parseNumbers(text: string): FoundNumber[] {
  const out: FoundNumber[] = [];
  let i = 0;
  while (i < text.length) {
    const c = text[i];
    const startsNumber = isDigit(c) || SIGN_CHARS.includes(c);
    if (!startsNumber) { i++; continue; }
    const prev = text[i - 1];
    if (isLetter(prev) || isDigit(prev) || prev === '.' || prev === ',' || prev === '/') {
      while (i < text.length && /[\p{L}\d.,/]/u.test(text[i])) i++;
      continue;
    }
    let m: RegExpExecArray | null = null;
    let value: Rational | null = null;
    let bad = false;
    for (const kind of ['mixed', 'wholeSign', 'sign', 'fraction', 'decimal'] as const) {
      const rx = RX[kind];
      rx.lastIndex = i;
      m = rx.exec(text);
      if (!m) continue;
      if (kind === 'mixed') { const d = Number(m[3]); if (d === 0) { bad = true; break; } value = reduce(Number(m[1]) * d + Number(m[2]), d); }
      else if (kind === 'wholeSign') { const s = signRational(m[2]); value = reduce(Number(m[1]) * s.den + s.num, s.den); }
      else if (kind === 'sign') value = signRational(m[1]);
      else if (kind === 'fraction') { const d = Number(m[2]); if (d === 0) { bad = true; break; } value = reduce(Number(m[1]), d); }
      else value = decimalRational(m[1], m[2]);
      break;
    }
    if (!m) { i++; continue; }
    const end = i + m[0].length;
    const next = text[end];
    if (bad || (isLetter(next) && !unitWordAt(text, end)) || (isDigit(next)) || ((next === '.' || next === ',' || next === '/') && isDigit(text[end + 1]))) {
      let j = end;
      while (j < text.length && /[\p{L}\d.,/]/u.test(text[j])) j++;
      i = j;
      continue;
    }
    out.push({ value: value!.num / value!.den, num: value!.num, den: value!.den, start: i, end, text: m[0], ambiguous: false });
    i = end;
  }
  for (let k = 0; k < out.length; k++) {
    const n = out[k];
    const before = text.slice(0, n.start);
    if (/(^|[^\d\s])\s*[-−]$/.test(before) || /^[-−]$/.test(before)) n.ambiguous = true;
    if (k > 0) {
      const between = text.slice(out[k - 1].end, n.start);
      if (/^\s*(cm|in)?\s*([-–—]|to|or)\s*$/i.test(between)) { n.ambiguous = true; out[k - 1].ambiguous = true; }
    }
  }
  return out;
}

/** A unit directly after the number, allowing spaces, tabs and a wrapped line. */
export function unitAfter(text: string, numberEnd: number): Unit | 'none' {
  const gap = /^[ \t]*(?:\r?\n[ \t]*)?/.exec(text.slice(numberEnd))![0];
  const w = unitWordAt(text, numberEnd + gap.length);
  if (!w) return 'none';
  return (words.unitWords.cm as string[]).includes(w) ? 'cm' : 'in';
}

function hasWord(lower: string, w: string): boolean {
  const esc = w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  return new RegExp(`(?<![\\p{L}\\d])${esc}(?![\\p{L}\\d])`, 'u').test(lower);
}

/** Side words in a text (6b). */
export function sideIn(text: string): 'left' | 'right' | 'both' | 'none' {
  const lower = text.toLowerCase();
  const both = words.sideWords.both.some((w) => hasWord(lower, w)) || words.sideWords.bothPlurals.some((w) => hasWord(lower, w));
  const left = words.sideWords.left.some((w) => hasWord(lower, w));
  const right = words.sideWords.right.some((w) => hasWord(lower, w));
  if (both || (left && right)) return 'both';
  if (left) return 'left';
  if (right) return 'right';
  return 'none';
}

/**
 * The tailor's side words as written: from the first side word to the last one ("both sides", "Left and Right"), with a
 * following "side" or "sides"; undefined when the text names none. At most 120 characters, the length of a remark.
 */
export function sideWordsAsWritten(text: string): string | undefined {
  const lower = text.toLowerCase();
  const all = [...words.sideWords.both, ...words.sideWords.bothPlurals, ...words.sideWords.left, ...words.sideWords.right];
  let from = -1;
  let to = -1;
  for (const w of all) {
    const esc = w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    for (const m of lower.matchAll(new RegExp(`(?<![\\p{L}\\d])${esc}(?![\\p{L}\\d])`, 'gu'))) {
      if (from < 0 || m.index < from) from = m.index;
      to = Math.max(to, m.index + w.length);
    }
  }
  if (from < 0) return undefined;
  to += /^\s+sides?(?![\p{L}\d])/u.exec(lower.slice(to))?.[0].length ?? 0;
  return text.slice(from, to).slice(0, 120);
}

export { hasWord };

export type FieldResult = { ok: true; value: Rational } | { ok: false; reason: string };

/** A full amount field: exactly one positive token, at most 4 decimals, at most 500 (16.A5). */
export function parseAmountField(raw: string): FieldResult {
  const t = raw.trim();
  if (!t) return { ok: false, reason: 'empty' };
  let m: RegExpMatchArray | null;
  let v: Rational | null = null;
  if ((m = t.match(/^(\d+)[ -](\d+)\/(\d+)$/))) { const d = Number(m[3]); if (!d) return { ok: false, reason: 'zero_den' }; v = reduce(Number(m[1]) * d + Number(m[2]), d); }
  else if ((m = t.match(new RegExp(`^(\\d+)?([${SIGN_CHARS}])$`, 'u')))) { const s = signRational(m[2]); v = reduce(Number(m[1] ?? 0) * s.den + s.num, s.den); }
  else if ((m = t.match(/^(\d+)\/(\d+)$/))) { const d = Number(m[2]); if (!d) return { ok: false, reason: 'zero_den' }; v = reduce(Number(m[1]), d); }
  else if ((m = t.match(/^(\d+)(?:[.,](\d{1,4}))?$/))) v = decimalRational(m[1], m[2]);
  else return { ok: false, reason: 'not_one_number' };
  if (v.num <= 0) return { ok: false, reason: 'not_positive' };
  if (v.num > limits.maxInputAmount * v.den) return { ok: false, reason: 'too_big' };
  return { ok: true, value: v };
}

/** A price typed by the tailor, to whole minor units with decimal digits, never binary floats (16.A5). */
export function parsePriceField(raw: string, digits: number): { ok: true; minor: number } | { ok: false; reason: string } {
  const t = raw.trim();
  let m: RegExpMatchArray | null;
  let intPart: string; let frac = '';
  if ((m = t.match(/^(\d+)$/))) intPart = m[1];
  else if ((m = t.match(/^(\d+)[.,](\d+)$/))) { intPart = m[1]; frac = m[2]; }
  else if ((m = t.match(/^(\d{1,3}(?:,\d{3})+)(?:\.(\d+))?$/))) { intPart = m[1].replace(/,/g, ''); frac = m[2] ?? ''; }
  else return { ok: false, reason: 'format' };
  if (frac.length > digits) return { ok: false, reason: 'too_many_decimals' };
  const minor = Number(intPart) * 10 ** digits + Number((frac + '0'.repeat(digits)).slice(0, digits) || '0');
  if (!Number.isSafeInteger(minor)) return { ok: false, reason: 'too_big' };
  return { ok: true, minor };
}
