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
      pins: nums.length > 1 ? ['check'] : [],
    });
  }
  const job = (r: PriceCandidate) => `${r.garment}|${r.part}|${r.op}`;
  for (const r of rows) {
    if (rows.some((x) => x !== r && job(x) === job(r) && x.priceMinor !== r.priceMinor)) r.pins.push('twoPrices');
  }
  return { rows, dropped };
}
