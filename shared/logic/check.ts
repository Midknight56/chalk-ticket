// Checking one model answer against the note (spec 6d, 16.A1 steps 3 to 7). The model proposes; code grounds.
import ops from '../rules/ops.json';
import parts from '../rules/parts.json';
import words from '../rules/words.json';
import garments from '../rules/garments.json';
import type { Basis, Clause, Garment, Line, LineUnit, Op, Part, Side } from './types';
import { hasWord, nmOf, parseAmountField, parseNumbers, sideIn, sideWordsAsWritten, unitAfter } from './units';

export interface WireLine { part: string; op: string; side: string; amount?: number; unit: string; basis: string; quote: string }
export interface Dropped { reason: 'quote_not_in_note' | 'bad_shape' | 'duplicate'; quote: string }
export interface CheckInput {
  answer: WireLine[];
  chunk: { text: string; start: number };
  note: string;
  clauses: Clause[];
  garment: Garment;
  origin: 'device' | 'cloud' | 'unknown';
  newId: () => string;
}
export interface CheckResult { lines: Line[]; dropped: Dropped[]; places: Record<string, number> }

type OpRule = { family: string; words: string[] };
const OPS = ops.ops as Record<string, OpRule>;
const SHORTHAND = (ops as { shorthandWords?: string[] }).shorthandWords ?? [];
const PARTS = parts.parts as Record<string, { words: string[] }>;
const LENGTH_PARTS = (parts as { lengthParts?: string[] }).lengthParts ?? [];
const opNamed = (lower: string, op: string) => (OPS[op]?.words ?? []).some((w) => !SHORTHAND.includes(w) && hasWord(lower, w));

const KEEP_OPS = ['cancel', ...((ops as { groundExempt?: string[] }).groundExempt ?? [])];

/** Decision D9: the line's own quote settles the op when the model's op is not named there and exactly one op is.
 *  Never for cancel or other, and never when the quote has a negation word: "Do not shorten" must not become work. */
export function settleOp(op: string, quote: string): string {
  const lower = quote.toLowerCase();
  if (KEEP_OPS.includes(op) || opNamed(lower, op)) return op;
  if ((words.negationWords as string[]).some((w) => hasWord(lower, w))) return op;
  const named = Object.keys(OPS).filter((k) => opNamed(lower, k));
  return named.length === 1 ? named[0] : op;
}

/** Decision D9: when two parts share the quote's word (sleeve), the op's family picks between them, but only for an op
 *  the quote names: a part never follows a guessed op. */
export function settlePart(part: string, op: string, quote: string): string {
  const fam = OPS[op]?.family;
  if (fam !== 'LENGTH' && fam !== 'WIDTH' && fam !== 'TAPER') return part;
  const lower = quote.toLowerCase();
  if (!opNamed(lower, op)) return part;
  const said = (PARTS[part]?.words ?? []).filter((w) => hasWord(lower, w));
  if (!said.length) return part;
  const group = Object.keys(PARTS).filter((k) => k === part || PARTS[k].words.some((w) => said.includes(w)));
  const want = group.filter((k) => LENGTH_PARTS.includes(k) === (fam === 'LENGTH'));
  return want.length === 1 ? want[0] : part;
}

/** Maps a trouser hem to its leg hem when that is the garment's part. */
export function fitToGarment(part: string, garment: Garment): string {
  const garmentParts = (garments.garments as Record<string, { parts: string[] }>)[garment]?.parts ?? [];
  return part === 'hem' && garment !== 'other' && !garmentParts.includes('hem') && garmentParts.includes('leg_hem')
    ? 'leg_hem'
    : part;
}

const CURLY: Record<string, string> = { '‘': "'", '’': "'", '“': '"', '”': '"' };

/** norm(s) of 6d with a map from each normalized position back to the original position. */
export function normWithMap(s: string): { text: string; map: number[] } {
  let text = '';
  const map: number[] = [];
  let inSpace = false;
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (/\s/.test(c)) {
      if (!inSpace) { text += ' '; map.push(i); inSpace = true; }
      continue;
    }
    inSpace = false;
    const lower = (CURLY[c] ?? c).toLowerCase();
    for (const ch of lower) { text += ch; map.push(i); }
  }
  return { text, map };
}

export function normQuote(q: string): string {
  // The note is NFC (normalizeNote); a model may answer with combining accents (NFD), so the quote is NFC too (R-26).
  return normWithMap(q.normalize('NFC')).text.replace(/^[\s.,;:!?]+|[\s.,;:!?]+$/g, '');
}

function allPlaces(hay: string, needle: string): number[] {
  const out: number[] = [];
  for (let i = hay.indexOf(needle); i >= 0; i = hay.indexOf(needle, i + 1)) out.push(i);
  return out;
}

const BASIS_CLASSES = Object.entries(words.basisWords) as [Exclude<Basis, 'unstated'>, string[]][];

/** The basis written in the clause; several classes or none give `unstated` (16.A1 step 7). */
export function basisIn(text: string): Basis {
  const lower = text.toLowerCase();
  const found = BASIS_CLASSES.filter(([, ws]) => ws.some((w) => hasWord(lower, w))).map(([k]) => k);
  return found.length === 1 ? found[0] : 'unstated';
}

export function checkRead(input: CheckInput): CheckResult {
  const { chunk, note } = input;
  const hay = normWithMap(chunk.text);
  const taken = new Map<string, Set<number>>();
  const lines: Line[] = [];
  const dropped: Dropped[] = [];
  const places: Record<string, number> = {};

  for (const w of input.answer) {
    const nq = normQuote(w.quote);
    if (!nq) { dropped.push({ reason: 'bad_shape', quote: w.quote }); continue; }
    const found = allPlaces(hay.text, nq);
    if (!found.length) { dropped.push({ reason: 'quote_not_in_note', quote: w.quote }); continue; }
    const used = taken.get(nq) ?? new Set<number>();
    const at = found.find((p) => !used.has(p)) ?? found[0];
    used.add(at);
    taken.set(nq, used);
    const quoteStart = chunk.start + hay.map[at];
    const quoteEnd = chunk.start + hay.map[at + nq.length - 1] + 1;
    const quote = note.slice(quoteStart, quoteEnd);
    const sourceClauseIds = found.length === 1
      ? input.clauses.filter((c) => c.start < quoteEnd && quoteStart < c.end).map((c) => c.id)
      : [];
    const clauseText = sourceClauseIds.length
      ? input.clauses.filter((c) => sourceClauseIds.includes(c.id)).map((c) => note.slice(c.start, c.end)).join(' ')
      : quote;

    // The model proposes the op and part; the tailor's words settle them where they can (D9).
    const op = settleOp(w.op, quote) as Op;
    const part = fitToGarment(settlePart(w.part, op, quote), input.garment) as Part;
    const sided = (parts.parts as Record<string, { sided: string }>)[part]?.sided ?? 'may';
    let side: Side = 'none';
    if (sided !== 'never') {
      const e = sideIn(quote);
      if (w.side !== 'none' && w.side === e) side = e;
      else if (e !== 'none') side = e;
    }

    const basis = basisIn(clauseText);
    const line: Line = {
      id: input.newId(), part, op, side, unit: 'none', basis,
      quote, quoteStart, quoteEnd, status: 'proposed', origin: input.origin, sourceClauseIds,
    };
    // A part with no side (a waist) drops the side word from the line: the tailor's own words go into the remark.
    if (sided === 'never') {
      const said = sideWordsAsWritten(quote);
      if (said) line.remark = said;
    }
    if (basis !== 'same_as_before') {
      const nums = parseNumbers(quote);
      const distinct = new Set(nums.map((n) => n.value));
      if (nums.length && distinct.size === 1 && !nums.some((n) => n.ambiguous)) {
        const n = nums[0];
        const unit = unitAfter(note, quoteStart + n.end) as LineUnit;
        line.amount = n.value;
        line.inputText = n.text;
        line.unit = unit;
        if (unit !== 'none') {
          const parsed = parseAmountField(n.text);
          if (parsed.ok) {
            const conv = nmOf(parsed.value, unit);
            line.nm = conv.nm;
            if (!conv.exact) line.valueConfirmed = false;
          }
        }
      }
    }

    const dup = lines.find((l) => l.quoteStart === line.quoteStart && l.quoteEnd === line.quoteEnd && l.part === line.part
      && l.op === line.op && l.side === line.side && l.nm === line.nm && l.unit === line.unit && l.basis === line.basis);
    if (dup) { dropped.push({ reason: 'duplicate', quote }); continue; }
    places[line.id] = found.length;
    lines.push(line);
  }
  return { lines, dropped, places };
}
