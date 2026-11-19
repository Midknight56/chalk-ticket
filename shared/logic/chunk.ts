// Cutting the note into sentences, clauses and chunks (spec 6c, 16.A1 steps 1 and 2).
// Offsets are UTF-16 code units, end excluded, in the normalized masked note.
import limits from '../rules/limits.json';
import ops from '../rules/ops.json';
import parts from '../rules/parts.json';
import words from '../rules/words.json';
import { hasWord, parseNumbers } from './units';

export interface Span {
  text: string;
  start: number;
  end: number;
  /** Cut at the 280 character limit with no comma or space to cut at: the reader shows it for manual review (R-40). */
  manualReview?: true;
}

/** CRLF to LF, NFC, trimmed (16.A1 step 1). The result is stored as `noteText`. */
export function normalizeNote(raw: string): string {
  return raw.replace(/\r\n?/g, '\n').normalize('NFC').trim();
}

const isDigit = (c: string | undefined) => !!c && c >= '0' && c <= '9';
const isUpper = (c: string | undefined) => !!c && c !== c.toLowerCase() && c === c.toUpperCase();

function trimSpan(note: string, start: number, end: number): Span | null {
  while (start < end && /\s/.test(note[start])) start++;
  while (end > start && /\s/.test(note[end - 1])) end--;
  return end > start ? { text: note.slice(start, end), start, end } : null;
}

const isHigh = (c: number) => c >= 0xd800 && c <= 0xdbff;
const isLow = (c: number) => c >= 0xdc00 && c <= 0xdfff;

/** A sentence over the clause limit is cut at the last comma or space before it, again and again (6c step 3). */
function cutLong(note: string, s: Span): Span[] {
  const max = limits.clauseMaxChars;
  const out: Span[] = [];
  let start = s.start;
  let forced = false;
  while (s.end - start > max) {
    let cut = -1;
    for (let i = start + max - 1; i > start; i--) if (note[i] === ',' || note[i] === ' ') { cut = i; break; }
    let at = cut > start ? cut + 1 : start + max;
    // Never between the two UTF-16 units of one character (an emoji): step back one unit (R-40).
    if (cut <= start && isHigh(note.charCodeAt(at - 1)) && isLow(note.charCodeAt(at))) at--;
    const piece = trimSpan(note, start, at);
    if (piece) out.push(cut > start ? piece : { ...piece, manualReview: true });
    forced ||= cut <= start;
    start = at;
  }
  const rest = trimSpan(note, start, s.end);
  if (rest) out.push(forced ? { ...rest, manualReview: true } : rest);
  return out;
}

export function splitSentences(note: string): Span[] {
  const out: Span[] = [];
  let start = 0;
  const push = (end: number) => {
    const s = trimSpan(note, start, end);
    if (s) out.push(...cutLong(note, s));
    start = end;
  };
  for (let i = 0; i < note.length; i++) {
    const c = note[i];
    if (c === '\n') { push(i); start = i + 1; continue; }
    if (c === ';' || c === '!' || c === '?') { push(i + 1); continue; }
    if (c === '.') {
      if (isDigit(note[i - 1]) && isDigit(note[i + 1])) continue;
      let j = i + 1;
      while (note[j] === ' ' || note[j] === '\t') j++;
      if (j >= note.length || (j > i + 1 && isUpper(note[j]))) push(i + 1);
    }
  }
  push(note.length);
  return out;
}

const OP_WORDS = Object.values(ops.ops).flatMap((o) => o.words);
const SIDE_WORDS = [...words.sideWords.left, ...words.sideWords.right, ...words.sideWords.both];
const PART_WORDS = Object.values(parts.parts).flatMap((p) => p.words);

function startsNewClause(segment: string): boolean {
  const lower = segment.toLowerCase();
  if (OP_WORDS.some((w) => hasWord(lower, w))) return true;
  if (SIDE_WORDS.some((w) => hasWord(lower, w))) return true;
  return PART_WORDS.some((w) => hasWord(lower, w)) && parseNumbers(segment).length > 0;
}

/** Clauses of one sentence: split at a comma or "and" only before a new op, side, or part with an amount. */
function clausesOf(note: string, s: Span): Span[] {
  const text = s.text;
  const cands: { at: number; after: number }[] = [];
  for (let i = 0; i < text.length; i++) {
    if (text[i] === ',' && !(isDigit(text[i - 1]) && isDigit(text[i + 1]))) cands.push({ at: i + 1, after: i + 1 });
  }
  for (const m of text.matchAll(/(?<![\p{L}\d])and(?![\p{L}\d])/giu)) {
    const before = text.slice(0, m.index).trimEnd().split(/\s+/).pop()?.toLowerCase() ?? '';
    const after = text.slice(m.index + 3).trimStart().split(/[\s,.;]+/)[0]?.toLowerCase() ?? '';
    const sideL = ['left', 'l', 'lt'], sideR = ['right', 'r', 'rt'];
    if ((sideL.includes(before) && sideR.includes(after)) || (sideR.includes(before) && sideL.includes(after))) continue;
    if (/^\d+$/.test(before) && /^\d+\/\d+$/.test(after)) continue;
    cands.push({ at: m.index + 3, after: m.index + 3 });
  }
  cands.sort((a, b) => a.at - b.at);
  const cuts: number[] = [];
  cands.forEach((c, k) => {
    const next = k + 1 < cands.length ? cands[k + 1].at : text.length;
    const segment = text.slice(c.after, next);
    if (segment.trim() && startsNewClause(segment)) cuts.push(c.at);
  });
  const out: Span[] = [];
  let from = 0;
  for (const cut of [...cuts, text.length]) {
    const sp = trimSpan(note, s.start + from, s.start + cut);
    if (sp) out.push(sp);
    from = cut;
  }
  return out;
}

/** R-40 (spec 4169): true when a word over the clause limit had to be cut by force to read the note. */
export function needsManualReview(note: string): boolean {
  return note.trim() !== '' && splitSentences(normalizeNote(note)).some((s) => s.manualReview);
}

export function splitClauses(note: string): Span[] {
  return splitSentences(note).flatMap((s) => clausesOf(note, s));
}

/** Small shape: one sentence, or two in a row when their joined length is within the clause limit (6c step 4). */
export function smallChunks(note: string): Span[] {
  const s = splitSentences(note);
  const out: Span[] = [];
  for (let i = 0; i < s.length; i++) {
    const a = s[i], b = s[i + 1];
    if (b && b.end - a.start <= limits.clauseMaxChars) {
      out.push({ text: note.slice(a.start, b.end), start: a.start, end: b.end });
      i++;
    } else out.push(a);
  }
  return out;
}

/** Whole shape: the whole note as one chunk (6c step 5). */
export function wholeChunk(note: string): Span[] {
  return note ? [{ text: note, start: 0, end: note.length }] : [];
}
