// Ticket numbers (spec 6i): 4 signs from 30, drawn with the secure random source. R17 marks the later duplicate.
import enums from '../rules/enums.json';

export const NUMBER_SIGNS = '0123456789BCDFGHJKMNPQRSTVWXYZ';

function secureIndex(): number {
  const buf = new Uint8Array(1);
  for (;;) {
    globalThis.crypto.getRandomValues(buf);
    if (buf[0] < 240) return buf[0] % 30;
  }
}

/** A number not in `taken` (numbers on tickets in this device's cache). `pick` is for tests. */
export function newNumber(taken: Set<string>, pick: () => number = secureIndex): string {
  for (;;) {
    let n = '';
    for (let i = 0; i < 4; i++) n += NUMBER_SIGNS[pick()];
    if (!taken.has(n)) return n;
  }
}

/** Ids of open tickets that share a number with an earlier open ticket (rule R17 goes on these). */
export function duplicateNumbers(tickets: { id: string; number: string; createdAt: string; state: string }[]): Set<string> {
  const open = tickets.filter((t) => (enums.OPEN_STATES as string[]).includes(t.state))
    .sort((a, b) => (a.createdAt < b.createdAt ? -1 : a.createdAt > b.createdAt ? 1 : a.id < b.id ? -1 : 1));
  const seen = new Set<string>();
  const out = new Set<string>();
  for (const t of open) {
    if (seen.has(t.number)) out.add(t.id);
    seen.add(t.number);
  }
  return out;
}
