// Checking one model answer against the note (spec 6d, 16.A1 steps 3 to 7). The model proposes; code grounds.
import ops from '../rules/ops.json';
import parts from '../rules/parts.json';
import words from '../rules/words.json';
import garments from '../rules/garments.json';
import type { Basis, Clause, Garment, Line, LineUnit, Op, Part, Side } from './types';
import { hasWord, nmOf, parseAmountField, parseNumbers, sideIn, sideWordsAsWritten, unitAfter, type FoundNumber } from './units';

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

/** Ignore spaces next to symbols while keeping each remaining offset in the original note. */
function foldSymbolSpaces(text: string, positions?: readonly number[]): { text: string; map: number[] } {
  const spaces = new Set(Array.from(text.matchAll(/ (?=[^ \p{L}\p{N}])|(?<=[^ \p{L}\p{N}]) /gu), (m) => m.index));
  let folded = '';
  const map: number[] = [];
  for (let i = 0; i < text.length; i++) {
    if (spaces.has(i)) continue;
    folded += text[i];
    if (positions) map.push(positions[i]);
  }
  return { text: folded, map };
}

function allPlaces(hay: string, needle: string): number[] {
  const out: number[] = [];
  for (let i = hay.indexOf(needle); i >= 0; i = hay.indexOf(needle, i + 1)) out.push(i);
  return out;
}

/** Match a saved quote by the same rules used to ground a model answer. */
export function quotePlaces(note: string, quote: string) {
  const needle = foldSymbolSpaces(normQuote(quote)).text;
  if (!needle) return [];
  const normalized = normWithMap(note);
  const hay = foldSymbolSpaces(normalized.text, normalized.map);
  return allPlaces(hay.text, needle).map((at) => {
    const start = hay.map[at];
    const end = hay.map[at + needle.length - 1] + 1;
    return { start, end, text: note.slice(start, end) };
  });
}

/**
 * A left or right line's own part of a quote, in normalized words, or null to leave the quote as it is. The on device
 * model quotes a pair of sides in two ways that lose one (real answers of 25 Nov 2026 to "Shorten left leg 1.5 cm,
 * right leg 2 cm."): both lines quote the whole phrase, or the right one quotes "Shorten right leg 2 cm.", words the
 * note does not hold. A part is taken only when it names this side and holds one number, the model's own. The part's
 * words, not the model, then say what is done there; where they say nothing, the line is asked about (pin R21).
 */
function sidePart(quote: string, side: string, amount: number | undefined, inNote: boolean): string | null {
  if (side !== 'left' && side !== 'right') return null;
  const holds = (part: string) => {
    const nums = parseNumbers(part);
    return sideIn(part) === side && new Set(nums.map((n) => n.value)).size === 1 && !nums.some((n) => n.ambiguous)
      && (amount === undefined || Math.abs(nums[0].value - amount) < 1e-9);
  };
  if (inNote) {
    if (sideIn(quote) !== 'both') return null;
    const split = quote.split(/[,;]|\.(?!\d)|\band\b/).map(normQuote);
    // Each side needs a part with a number of its own: "shorten left and right leg 2 cm" stays whole.
    const numbered = (s: string) => split.filter((p) => sideIn(p) === s && parseNumbers(p).length);
    if (numbered('left').length !== 1 || numbered('right').length !== 1) return null;
    const part = numbered(side)[0];
    return holds(part) ? part : null;
  }
  // Only a leading action may be taken off, and what stays must start at the side word.
  for (const verb of Object.values(OPS).flatMap((o) => o.words)) {
    if (!quote.startsWith(`${verb} `)) continue;
    const rest = quote.slice(verb.length + 1);
    if ((words.sideWords[side] as string[]).some((w) => rest.startsWith(`${w} `)) && holds(rest)) return rest;
  }
  return null;
}

const BASIS_CLASSES = Object.entries(words.basisWords) as [Exclude<Basis, 'unstated'>, string[]][];
const DAMAGE_REPORT = /\b(?:jammed|stuck|broken|torn|ripped|cracked|frayed)\b/i;
const REPAIR_ACTION = /\b(?:repair|fix|mend|patch|stitch|sew|darn|reattach)\b/i;
const CONTACT_REQUEST = /\b(?:text|call|email|phone|collect|pick[\s-]*up)\b/gi;
const PART_PREFIX = /^(?:(?:the|left|right|both)\s+)+/;
const BETWEEN_AMOUNTS = /^\s*(?:cms?|centimet(?:er|re)s?|in(?:s|ch(?:es)?)?|["\u2033]|'')?\s*(?:total|in all)?\s*(?:[/,;]|or|vs\.?|instead of|to|[-\u2013\u2014])\s*$/i;
const PART_WORDS = Object.values(PARTS).flatMap(({ words }) => words);
// "up", "new" and "drop" are everyday words, so beside a contact request they show no work by themselves.
const WORK_WORDS = Object.values(OPS).flatMap(({ words }) => words)
  .filter((word) => !SHORTHAND.includes(word) && !['up', 'new', 'drop'].includes(word));
const NEGATED_WORK = /^(?:please\s+)?(?:do\s+not|don['\u2019]?t|never|no\s+longer|skip|cancel|hold\s+off)\b(?!\s+(?:only|just)\b)/i;
const CANCELLED_WORK = /\b(?:is|was)\s+cancell?ed\b/i;
const AMOUNT_DOUBT = /\b(?:smudged|illegible|unreadable|unclear|unsure|uncertain|not\s+sure|hard\s+to\s+read)\b/i;
const AMOUNT_DOUBT_NEXT = new RegExp(
  String.raw`^\s*[?!.;,]\s*(?:(?:the\s+)?(?:digits?|number|amount|measurement)\s+(?:(?:is|are|was|were)\s+)?)?${AMOUNT_DOUBT.source}`, 'i',
);
const DAMAGED_NUMBER_TAIL = /^[.,/][\p{L}\d?]/u;

function isNegatedWork(op: Op, clause: string): boolean {
  const pieces = clause.toLowerCase().split(/[,;!?]|\.(?=\s|$)|\bbut\b/).map((p) => p.trim()).filter(Boolean);
  const named = pieces.filter((p) => opNamed(p, op));
  const relevant = named.length ? named : pieces;
  return relevant.length > 0 && relevant.every((p) => NEGATED_WORK.test(p) || CANCELLED_WORK.test(p));
}

function checkedSide(quote: string, clause: string): Side {
  const side = sideIn(quote);
  if (side !== 'both') return side;
  const kept = new Set(Array.from(clause.matchAll(/\b(?:keep|leave)\s+(?:the\s+)?(left|right)\b/gi), (m) => m[1].toLowerCase()));
  if (!kept.size) return side;
  const other = kept.has('left') ? 'right' : 'left';
  return !kept.has(other) && words.sideWords[other].some((word) => hasWord(quote.toLowerCase(), word)) ? other : 'none';
}

function namesNoWork(quote: string, op: Op): boolean {
  const lower = normQuote(quote);
  const partName = lower.replace(PART_PREFIX, '');
  if (PART_WORDS.includes(partName) && !opNamed(lower, op)) return true;
  const request = lower.replace(CONTACT_REQUEST, ' ');
  if (request === lower) return false;
  // A part or a work word beside the request keeps the line for review.
  return !REPAIR_ACTION.test(request) && ![...PART_WORDS, ...WORK_WORDS].some((word) => hasWord(request, word));
}

function differentAmount(note: string, a: FoundNumber, aEnd: number, b: FoundNumber, bEnd: number): boolean {
  const aUnit = unitAfter(note, aEnd);
  const bUnit = unitAfter(note, bEnd);
  if (aUnit === 'none' || bUnit === 'none' || aUnit === bUnit) return a.value !== b.value;
  return nmOf(a, aUnit).nm !== nmOf(b, bUnit).nm;
}

function conflictingAmount(note: string, amounts: FoundNumber[], start: number, end: number): boolean {
  const here = amounts.findIndex((amount) => amount.start === start && amount.end === end);
  if (here < 0) return false;
  // The separator can carry units and "total", but no new work or side.
  return [amounts[here - 1], amounts[here + 1]].some((other) => {
    if (!other) return false;
    const gap = note.slice(Math.min(end, other.end), Math.max(start, other.start));
    // After a comma, a bare number counts something else ("2 cm, 3 buttons").
    if (/[,;]\s*$/.test(gap) && [end, other.end].some((at) => unitAfter(note, at) === 'none')) return false;
    return BETWEEN_AMOUNTS.test(gap) && !DAMAGED_NUMBER_TAIL.test(note.slice(other.end))
      && differentAmount(note, amounts[here], end, other, other.end);
  });
}

/** The basis written in the clause; several classes or none give `unstated` (16.A1 step 7). */
export function basisIn(text: string): Basis {
  const lower = text.toLowerCase();
  const found = BASIS_CLASSES.filter(([, ws]) => ws.some((w) => hasWord(lower, w))).map(([k]) => k);
  return found.length === 1 ? found[0] : 'unstated';
}

export function checkRead(input: CheckInput): CheckResult {
  const { chunk, note } = input;
  const normalized = normWithMap(chunk.text);
  const hay = foldSymbolSpaces(normalized.text, normalized.map);
  const taken = new Map<string, Set<number>>();
  const lines: Line[] = [];
  const dropped: Dropped[] = [];
  const places: Record<string, number> = {};
  const amounts = parseNumbers(note);

  for (const w of input.answer) {
    const nq = normQuote(w.quote);
    if (!nq) { dropped.push({ reason: 'bad_shape', quote: w.quote }); continue; }
    let needle = foldSymbolSpaces(nq).text;
    let found = allPlaces(hay.text, needle);
    const own = sidePart(nq, w.side, w.amount, found.length > 0);
    if (own) {
      const ownNeedle = foldSymbolSpaces(own).text;
      const ownPlaces = allPlaces(hay.text, ownNeedle);
      if (ownPlaces.length) { needle = ownNeedle; found = ownPlaces; }
    }
    if (!found.length) { dropped.push({ reason: 'quote_not_in_note', quote: w.quote }); continue; }
    const used = taken.get(needle) ?? new Set<number>();
    const at = found.find((p) => !used.has(p)) ?? found[0];
    used.add(at);
    taken.set(needle, used);
    const quoteStart = chunk.start + hay.map[at];
    const quoteEnd = chunk.start + hay.map[at + needle.length - 1] + 1;
    const quote = note.slice(quoteStart, quoteEnd);
    const sourceClauseIds = found.length === 1
      ? input.clauses.filter((c) => c.start < quoteEnd && quoteStart < c.end).map((c) => c.id)
      : [];
    const clauseText = sourceClauseIds.length
      ? input.clauses.filter((c) => sourceClauseIds.includes(c.id)).map((c) => note.slice(c.start, c.end)).join(' ')
      : quote;

    // The model proposes the op and part; the tailor's words settle them where they can (D9).
    const op = settleOp(w.op, quote) as Op;
    if (namesNoWork(quote, op)) continue;
    // The editor's explicit cancel operation can drop an earlier plan.
    if (w.op !== 'cancel' && isNegatedWork(op, clauseText)) continue;
    if (op === 'repair' && DAMAGE_REPORT.test(quote) && !REPAIR_ACTION.test(clauseText)) continue;
    const part = fitToGarment(settlePart(w.part, op, quote), input.garment) as Part;
    const sided = (parts.parts as Record<string, { sided: string }>)[part]?.sided ?? 'may';
    const side = sided === 'never' ? 'none' : checkedSide(quote, clauseText);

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
    if (basis !== 'same_as_before' && !AMOUNT_DOUBT.test(clauseText) && !AMOUNT_DOUBT_NEXT.test(note.slice(quoteEnd))) {
      const nums = parseNumbers(quote);
      const distinct = new Set(nums.map((n) => n.value));
      const n = nums[0];
      // The number reader can find a valid prefix in a damaged token such as "2.O".
      if (n && distinct.size === 1 && !nums.some((n) => n.ambiguous) && !DAMAGED_NUMBER_TAIL.test(note.slice(quoteStart + n.end))
        && !conflictingAmount(note, amounts, quoteStart + n.start, quoteStart + n.end)) {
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
