// Spec C line 1315: the {EARLIER} block of read.txt. "none", or up to 4 (small shape) or 12 (whole shape) lines of the
// state before this fitting, one per row as `part op side amount unit`, for example `waist take_in none 2 cm`.
// Which ones: first the state lines whose part words (parts.json) appear in the chunk, then the newest others; the
// newest matching ones when more match than the cap. Rows keep state order. Android: Core.earlierLines (same fixture,
// shared/fixtures/earlier.json).
import partsJson from '../rules/parts.json';
import limits from '../rules/limits.json';
import { showNm, type Unit } from './units';

export interface EarlierLine { part: string; op: string; side: string; nm?: number }

export const EARLIER_CAP = { small: limits.earlierSmall, whole: limits.earlierWhole };

const PARTS = (partsJson as { parts: Record<string, { words?: string[] }> }).parts;
const escape = (w: string) => w.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

function mentioned(part: string, chunk: string): boolean {
  const words = PARTS[part]?.words ?? [];
  return words.some((w) => new RegExp(`\\b${escape(w)}\\b`, 'i').test(chunk));
}

export function earlierText(lines: EarlierLine[], chunk: string, cap: number, unit: Unit): string {
  if (!lines.length) return 'none';
  const idx = lines.map((_, i) => i);
  const hits = idx.filter((i) => mentioned(lines[i]!.part, chunk));
  const picked = new Set(hits.slice(-cap));
  for (let i = lines.length - 1; i >= 0 && picked.size < cap; i--) picked.add(i);
  return idx.filter((i) => picked.has(i)).map((i) => {
    const l = lines[i]!;
    const amount = l.nm !== undefined ? `${showNm(l.nm, unit).text} ${unit}` : '';
    return [l.part, l.op, l.side, amount].filter(Boolean).join(' ');
  }).join('\n');
}
