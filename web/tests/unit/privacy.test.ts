// Usage counts and privacy (spec 4h; the bar lane B set in signed-first 984ced6). PRIVACY.md lists every name; nothing
// is counted outside that table; a count takes no parameter; one write holds whole counts from 0 to 999; nothing that
// is stored or sent holds a time.
import { describe, expect, it } from 'vitest';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import schema from '@shared/schemas/usage-counts.schema.json';
import { createUsage, USAGE_NAMES } from '../../src/data/usage';

const ROOT = join(__dirname, '..', '..', '..');
const SRC = join(ROOT, 'web', 'src');
const tableRows = () => [...readFileSync(join(ROOT, 'PRIVACY.md'), 'utf8').matchAll(/^\| `([a-z0-9_]+)` \|/gm)].map((m) => m[1]);
function files(dir: string): string[] {
  return readdirSync(dir).flatMap((n) => {
    const p = join(dir, n);
    return statSync(p).isDirectory() ? files(p) : /\.tsx?$/.test(n) ? [p] : [];
  });
}
/** Every usage.count(...) call in the app source, with its raw argument text. */
const calls = () => files(SRC).flatMap((f) => [...readFileSync(f, 'utf8').matchAll(/usage\.count\(([^)]*)\)/g)].map((m) => ({ f, arg: m[1].trim() })));
const TIME = /\d{4}-\d{2}-\d{2}T|\d{2}:\d{2}|\b\d{11,}\b/;

function rig(enabled = true) {
  const sent: { month: string; incs: Record<string, number> }[] = [];
  const u = createUsage({ enabled: () => enabled, strict: true, month: () => '2026-11', everyMs: 3_600_000 });
  u.setWriter(async (month, incs) => { sent.push({ month, incs }); });
  return { u, sent };
}

describe('usage counts and privacy', () => {
  it('PRIVACY.md has one row for every usage name and no other row; the schema and the About page agree', () => {
    expect([...USAGE_NAMES].sort()).toEqual(Object.keys(schema.properties).sort());
    expect(USAGE_NAMES).toHaveLength(48);
    expect(tableRows().sort()).toEqual([...USAGE_NAMES].sort());
    expect(readFileSync(join(SRC, 'screens', 'S16About.tsx'), 'utf8')).toContain('USAGE_NAMES');
  });

  it('every name counted in the code is in the table, and every name in the table is counted somewhere', () => {
    const named = calls().map((c) => /^'([a-z0-9_]+)'$/.exec(c.arg)?.[1] ?? `NOT A NAME: ${c.arg} in ${c.f}`);
    const rows = new Set(tableRows());
    expect(named.filter((n) => !rows.has(n))).toEqual([]);
    // R-50 (spec 4179, 16.A15 "Print cancel"): a browser cannot tell a printed page from a cancelled dialog, so web
    // never counts print_end. Android counts it from the print job's outcome. counts-screens.test.tsx checks it stays 0.
    const notOnWeb = new Set(['print_end']);
    expect([...rows].filter((n) => !named.includes(n) && !notOnWeb.has(n))).toEqual([]);
    expect(named.filter((n) => notOnWeb.has(n))).toEqual([]);
  });

  it('a count takes only a fixed name: no parameter, no text, no id, no name of a person', async () => {
    for (const c of calls()) expect(c.arg, c.f).toMatch(/^'[a-z0-9_]+'$/);
    const { u, sent } = rig();
    expect(() => u.count('Avery Stone')).toThrow(/not in the events table/);
    expect(() => (u.count as (n: string, p: object) => void)('tour_start', { name: 'Avery Stone' })).toThrow(/no parameter/);
    u.count('tour_start');
    await u.flush();
    expect(sent).toEqual([{ month: '2026-11', incs: { tour_start: 1 } }]);
  });

  it('one write holds whole counts from 0 to 999, and nothing is counted while Share usage counts is off', async () => {
    const { u, sent } = rig();
    for (let i = 0; i < 5000; i++) u.count('pin_shown');
    await u.flush();
    expect(sent[0].incs.pin_shown).toBe(999);
    for (const n of Object.values(sent[0].incs)) expect(Number.isInteger(n) && n >= 0 && n <= 999).toBe(true);
    const off = rig(false);
    off.u.count('tour_start');
    await off.u.flush();
    expect(off.sent).toEqual([]);
    expect(off.u.pending()).toEqual({});
  });

  it('nothing stored or sent holds a time: the month id only, no clock reading in the counter', async () => {
    const { u, sent } = rig();
    for (const n of USAGE_NAMES) u.count(n);
    await u.flush();
    expect(sent[0].month).toMatch(/^\d{4}-\d{2}$/);
    expect(JSON.stringify(sent[0].incs)).not.toMatch(TIME);
    const code = readFileSync(join(SRC, 'data', 'usage.ts'), 'utf8');
    expect(code).not.toMatch(/Date\.now|toISOString|getTime|performance\.now|localStorage|sessionStorage|indexedDB/);
    const writer = readFileSync(join(SRC, 'app', 'firebase.ts'), 'utf8').match(/setWriter\(([\s\S]*?)\);\n/)?.[1] ?? '';
    expect(writer).toContain('usageFields(month, incs, increment)');
    expect(writer).not.toMatch(/Timestamp|serverTimestamp|Date|At:/);
    // The document itself (data/cloudDocs.ts usageFields): counts with increment, no time.
    const fields = readFileSync(join(SRC, 'data', 'cloudDocs.ts'), 'utf8').match(/export function usageFields[\s\S]*?\n}\n/)?.[0] ?? '';
    expect(fields).toContain('increment(');
    expect(fields).not.toMatch(/Timestamp|serverTimestamp|Date|At:/);
  });
});
