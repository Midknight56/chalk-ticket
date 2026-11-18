// Delete my data leaves nothing of the shop in this browser: no records, no payload log or "do not ask" ticks, no
// ledger, no waiting read or price list, no archive, no delete receipt. Every key below is one the app writes
// (src/ai/hooks.ts, src/ai/setup.ts, src/app/firebase.ts).
import { describe, expect, it } from 'vitest';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';

const planted = [
  'chalk-ticket.readQueue',
  'chalk-ticket.priceQueue',
  'chalk-ticket.preview:log',
  'chalk-ticket.preview:noAsk:read_note',
  'chalk-ticket.ledger:entries',
  'chalk-ticket.archive.1794945600000',
  'chalk-ticket.delete.uid-1',
];

function appKeys(): string[] {
  const out: string[] = [];
  for (let i = 0; i < localStorage.length; i++) {
    const k = localStorage.key(i);
    if (k && k.startsWith('chalk-ticket')) out.push(k);
  }
  return out.sort();
}

describe('Delete my data on this device', () => {
  it('leaves no record and no app key in the browser', async () => {
    const b = await boot('/settings', async (work, repo) => { await seed({ work, repo }); });
    for (const k of planted) localStorage.setItem(k, '"x"');
    localStorage.setItem('someone-else', 'kept');
    expect(b.app.repo.tickets().length).toBeGreaterThan(0);

    await b.app.deleteAll();

    expect(b.app.repo.tickets()).toEqual([]);
    expect(b.app.repo.shop()).toBeNull();
    expect(appKeys()).toEqual([]);
    expect(localStorage.getItem('someone-else')).toBe('kept'); // only the app's own keys go
    localStorage.removeItem('someone-else');
  });
});

describe('the Firestore offline cache', () => {
  it('is cleared by the device part of Delete my data', async () => {
    const { wipeThisDevice } = await import('../../src/app/app');
    let cleared = 0;
    await wipeThisDevice({ clear: async () => {} }, localStorage, { clearLocalCache: async () => { cleared++; } });
    expect(cleared).toBe(1);
  });
});

describe('every local storage key the app writes is wiped by Delete my data', () => {
  it('starts with the app prefix', async () => {
    const { readFileSync, readdirSync, statSync } = await import('node:fs');
    const { join } = await import('node:path');
    const { STORAGE_PREFIX } = await import('../../src/app/app');
    const files: string[] = [];
    const walk = (d: string) => { for (const n of readdirSync(d)) { const p = join(d, n); if (statSync(p).isDirectory()) walk(p); else if (/\.tsx?$/.test(n)) files.push(p); } };
    walk(join(__dirname, '../../src'));
    const bad: string[] = [];
    for (const f of files) {
      const text = readFileSync(f, 'utf8');
      for (const m of text.matchAll(/(?:localStorage\.setItem|createLocalStorageStore)\(\s*([`'"])([^`'"]*)/g)) {
        if (!m[2].startsWith(STORAGE_PREFIX)) bad.push(`${f}: ${m[2]}`);
      }
      for (const m of text.matchAll(/const \w+_KEY = '([^']*)'/g)) if (!m[1].startsWith(STORAGE_PREFIX)) bad.push(`${f}: ${m[1]}`);
    }
    expect(files.length).toBeGreaterThan(10);
    expect(bad).toEqual([]);
  });
});
