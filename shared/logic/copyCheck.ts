// Customer copy check (spec 5g, checkCopy): same count, the same numbers, every cm and in kept, no empty sentence.
export type CopyCheck = { ok: true } | { ok: false; reason: 'count' | 'numbers' | 'unit' | 'empty' };

const nums = (s: string) => (s.match(/\d+(?:[.,]\d+)?/g) ?? []).map((m) => Number(m.replace(',', '.'))).sort((a, b) => a - b);
// A unit is cm or in right after a number, so the word "in" in "take in" is not one.
const units = (s: string) => [...s.matchAll(/\d\s*(cm|in)(?![\p{L}])/gu)].map((m) => m[1]);

export function checkCopy(sent: string[], got: string[]): CopyCheck {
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
  }
  return { ok: true };
}

/** At most n sentences a call: 6 for a cloud call, 1 for a device call (16.A6). */
export function foldSentences(s: string[], n: number): string[][] {
  const out: string[][] = [];
  for (let i = 0; i < s.length; i += n) out.push(s.slice(i, i + n));
  return out;
}
