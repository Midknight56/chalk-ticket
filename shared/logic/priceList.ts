// Price list import (spec 5f, C6). The model proposes rows; this code keeps only rows whose quote is in the text
// and whose price is a number written in that quote.
import { normQuote } from './check';
import type { Garment, Op, Part } from './types';

export const BLOCK_MAX = 4000;

/** The pasted text cut at line ends into blocks of at most 4000 characters. A longer single line is cut hard. */
export function priceBlocks(text: string): string[] {
  const out: string[] = [];
  let cur = '';
  for (const raw of text.split('\n')) {
    for (let line = raw; ;) {
      const piece = line.slice(0, BLOCK_MAX);
      const next = cur ? `${cur}\n${piece}` : piece;
      if (next.length <= BLOCK_MAX) cur = next;
      else { out.push(cur); cur = piece; }
      line = line.slice(BLOCK_MAX);
      if (!line) break;
    }
  }
  if (cur || !out.length) out.push(cur);
  return out;
}

/** Every number in a line, with money signs and thousands marks removed. */
export function numbersIn(s: string): number[] {
  return (s.match(/\d[\d,]*(?:\.\d+)?/g) ?? []).map((m) => Number(m.replace(/,(?=\d{3}(\D|$))/g, '').replace(/,/g, '.')));
}

// 16.A6: a price sign is a currency symbol or a currency code.
const SIGN = /[$€£¥₹]/g;
const CODE = /\b(?:USD|EUR|GBP|CAD|AUD|NZD|JMD|MXN|JPY|INR|CHF)\b/gi;

/**
 * 16.A6: a quote whose price is not plain needs the tailor's pick, so its Keep starts off: several numbers, a range,
 * "from", two currencies, or no price sign. A quote holding the number 1 is no proof that 1 is a service price.
 */
export function needsPricePick(quote: string): boolean {
  const signs = new Set(quote.match(SIGN) ?? []);
  const codes = new Set((quote.match(CODE) ?? []).map((c) => c.toUpperCase()));
  if (signs.size > 1 || codes.size > 1) return true;
  if (signs.size + codes.size === 0) return true;
  return numbersIn(quote).length > 1 || /\d\s*(?:-|–|to)\s*\d/i.test(quote) || /\bfrom\b/i.test(quote);
}

/** 16.A6: one nonempty line of the pasted list in the review. */
export type ImportLine = { line: string; kind: 'row'; rowIds: string[] } | { line: string; kind: 'heading' } | { line: string; kind: 'notImported' };

/**
 * 16.A6: every nonempty input line, in order: a kept row (a found row's quote is on it), a dismissed heading (a line
 * with no number), or "Not imported.".
 */
export function importLines(text: string, rows: { id: string; quote: string }[]): ImportLine[] {
  const qs = rows.map((r) => ({ id: r.id, q: normQuote(r.quote) })).filter((r) => r.q);
  const out: ImportLine[] = [];
  for (const raw of text.split('\n')) {
    const line = raw.trim();
    if (!line) continue;
    const n = normQuote(line);
    const digit = /\d/.test(line);
    const ids = qs.filter((r) => n.includes(r.q) || (digit && r.q.includes(n))).map((r) => r.id);
    if (ids.length) out.push({ line, kind: 'row', rowIds: ids });
    else out.push(digit ? { line, kind: 'notImported' } : { line, kind: 'heading' });
  }
  return out;
}

export interface WirePrice { label: string; garment: string; part: string; op: string; price: number; quote: string }
export type PricePin = 'twoPrices' | 'check';
export interface PriceCandidate {
  id: string; label: string; garment: Garment | 'any'; part: Part | 'any'; op: Op; priceMinor: number; quote: string; pins: PricePin[];
}

function shortLabel(label: string, quote: string): string {
  const l = label.trim().replace(/\s+/g, ' ') || quote.trim().replace(/\s+/g, ' ');
  if (l.length <= 60) return l;
  const cut = l.slice(0, 61);
  const end = cut.lastIndexOf(' ');
  return (end > 0 ? cut.slice(0, end) : l.slice(0, 60)).trim();
}

export function checkPrices(answer: { rows: WirePrice[] }, o: { block: string; digits: number; newId: () => string }): { rows: PriceCandidate[]; dropped: number } {
  const hay = normQuote(o.block);
  const rows: PriceCandidate[] = [];
  let dropped = 0;
  for (const w of answer.rows ?? []) {
    const q = normQuote(w.quote ?? '');
    if (!q || !hay.includes(q)) { dropped++; continue; }
    const nums = numbersIn(w.quote);
    if (!nums.some((x) => Math.abs(x - w.price) < 1e-9)) { dropped++; continue; }
    const priceMinor = Math.round(w.price * 10 ** o.digits);
    if (!(priceMinor > 0)) { dropped++; continue; }
    rows.push({
      id: o.newId(), label: shortLabel(w.label ?? '', w.quote), garment: w.garment as PriceCandidate['garment'],
      part: w.part as PriceCandidate['part'], op: w.op as Op, priceMinor, quote: w.quote.trim().slice(0, 280),
      pins: needsPricePick(w.quote) ? ['check'] : [],
    });
  }
  const job = (r: PriceCandidate) => `${r.garment}|${r.part}|${r.op}`;
  for (const r of rows) {
    if (rows.some((x) => x !== r && job(x) === job(r) && x.priceMinor !== r.priceMinor)) r.pins.push('twoPrices');
  }
  return { rows, dropped };
}
