// Prices (spec 6g with 16.A5). Whole minor units; percentages as integer thousandths.
import limits from '../rules/limits.json';
import type { Garment, Op, Part, Side } from './types';

export interface PriceRow {
  id: string; label?: string; garment: Garment | 'any'; part: Part | 'any'; op: Op; priceMinor: number;
  currency?: string; chargeScope: 'each_side' | 'both' | 'whole_garment'; updatedAt?: string;
}
export type Match = { kind: 'row'; row: PriceRow } | { kind: 'choose'; rows: PriceRow[] } | { kind: 'none' };

/** Best row for a line: exact garment scores 2, exact part 1; equal best rows ask the tailor (16.A5). */
export function matchRow(rows: PriceRow[], garment: Garment, part: Part, op: Op): Match {
  const scored = rows
    .filter((r) => r.op === op && (r.garment === garment || r.garment === 'any') && (r.part === part || r.part === 'any'))
    .map((r) => ({ r, s: (r.garment === garment ? 2 : 0) + (r.part === part ? 1 : 0) }));
  if (!scored.length) return { kind: 'none' };
  const best = Math.max(...scored.map((x) => x.s));
  const top = scored.filter((x) => x.s === best).map((x) => x.r);
  return top.length === 1 ? { kind: 'row', row: top[0] } : { kind: 'choose', rows: top };
}

/** A both sides line is priced twice unless the row says `both` or `whole_garment`. */
export function linePrice(side: Side, row: Pick<PriceRow, 'priceMinor' | 'chargeScope'>): number {
  return side === 'both' && row.chargeScope === 'each_side' ? row.priceMinor * 2 : row.priceMinor;
}

export function halfUp(x: number, pct: number): number {
  const milli = BigInt(Math.round(pct * 1000));
  return Number((BigInt(x) * milli + 50000n) / 100000n);
}

export interface Totals { subtotalMinor: number; rushMinor: number; taxMinor: number; totalMinor: number; capOk: boolean }

export function totals(subtotal: number, o: { rush: boolean; rushPct: number; taxPct: number }): Totals {
  const rushMinor = o.rush ? halfUp(subtotal, o.rushPct) : 0;
  const taxMinor = halfUp(subtotal + rushMinor, o.taxPct);
  const totalMinor = subtotal + rushMinor + taxMinor;
  const c = limits.maxMinor;
  const capOk = subtotal <= c.subtotal && rushMinor <= c.rush && taxMinor <= c.tax && totalMinor <= c.total;
  return { subtotalMinor: subtotal, rushMinor, taxMinor, totalMinor, capOk };
}

/** Decimal digits of a currency from the platform's own data, 2 when unknown (6g step 2). */
export function currencyDigits(code: string): number {
  try {
    return new Intl.NumberFormat('en', { style: 'currency', currency: code }).resolvedOptions().maximumFractionDigits ?? 2;
  } catch {
    return 2;
  }
}

export function formatMoney(minor: number, currency: string, locale?: string): string {
  const d = currencyDigits(currency);
  try {
    return new Intl.NumberFormat(locale, { style: 'currency', currency, minimumFractionDigits: d, maximumFractionDigits: d }).format(minor / 10 ** d);
  } catch {
    return `${(minor / 10 ** d).toFixed(d)} ${currency}`;
  }
}
