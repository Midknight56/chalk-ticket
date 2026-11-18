// What the web app sends to Firestore, one record of every kind, saved as shared/fixtures/sync-payloads/web.json:
// the record sync (data/sync.ts), a usage month (cloudDocs.usageFields) and Delete my data (cloudDocs.eraseAccount).
// tests/rules/sync-payloads.test.ts replays it through the emulator with firebase/firestore.rules. After a change to
// what the app writes: run this test with UPDATE_SYNC_PAYLOADS=1, then npm run test:rules, then commit the file.
import { describe, expect, it } from 'vitest';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { Timestamp, deleteDoc, doc, increment, serverTimestamp, setDoc, updateDoc } from 'firebase/firestore';
import { createMemoryStore } from '@kit/index';
import { syncPayloadsFile, type FirestoreFns, type SyncOp } from '@kit/testing';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { createSync, type Remote } from '../../src/data/sync';
import { eraseAccount, usageFields } from '../../src/data/cloudDocs';

const saved = resolve(import.meta.dirname, '../../../shared/fixtures/sync-payloads/web.json');
const fs = { doc, setDoc, updateDoc, deleteDoc, Timestamp, serverTimestamp, increment } as unknown as FirestoreFns;
const UID = 'uid-test';
const NOW = new Date('2026-11-17T21:00:00.000Z');

function kind(path: string): string {
  if (path.startsWith('accountDeletions/')) return 'account-deletion';
  const p = path.slice(`shops/${UID}`.length).split('/').filter(Boolean);
  if (p.length === 0) return 'shop';
  if (p[0] === 'tickets') return p.length === 2 ? 'ticket' : p[2] === 'fittings' ? 'fitting' : 'version';
  return p[0] === 'priceRows' ? 'price' : p[0]!;
}

describe('sync payloads (web)', () => {
  it('the saved file is what the web app writes now', async () => {
    let n = 0;
    let k = 0;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => NOW, newId: () => `01JD${String(++n).padStart(22, '0')}`, pickNumber: () => (k++ * 7) % 31 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    await work.savePrice({ label: 'Hem', garment: 'trousers', part: 'leg_hem', op: 'shorten', priceMinor: 1500, chargeScope: 'each_side' });
    let t = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    let f = work.newFitting(t, 'Shorten left leg 2 cm.');
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end });
    await work.confirm(t, f);
    t = repo.ticket(t.id)!;
    await work.setCut(t, work.stateLines(t.id)[0]!, 'turn_up');
    t = repo.ticket(t.id)!;
    await work.approve(t, work.approvalDraft(t), { agreed: true });

    const writes: { kind: string; path: string; op: SyncOp; data?: unknown }[] = [];
    // What firebase.ts hands to setDoc and deleteDoc for each record (its Remote), in order.
    const remote: Remote = {
      async set(path, data) { writes.push({ kind: kind(path), path, op: 'set', data }); },
      async remove(path) { writes.push({ kind: kind(path), path, op: 'delete' }); },
    };
    await createSync(repo, remote, UID, undefined, (iso: string) => Timestamp.fromDate(new Date(iso))).pushAll();
    const month = `shops/${UID}/usage/2026-11`;
    writes.push({ kind: 'usage', path: month, op: 'merge', data: usageFields('2026-11', { ticket_new_end: 1, approve_end: 1 }, increment) });
    // Delete my data against an account that holds what was written above: lists come from what is there now.
    const there = new Set<string>();
    for (const w of writes) if (w.op === 'delete') there.delete(w.path); else there.add(w.path);
    const put = (op: SyncOp, path: string, data?: Record<string, unknown>) => {
      writes.push({ kind: kind(path), path, op, ...(data ? { data } : {}) });
      if (op === 'delete') there.delete(path); else there.add(path);
    };
    let phase: string | null = null;
    await eraseAccount({
      list: async (c) => [...there].filter((p) => p.startsWith(`${c}/`) && !p.slice(c.length + 1).includes('/')).map((p) => p.slice(c.length + 1)),
      set: async (p, d) => put('set', p, d),
      update: async (p, d) => put('update', p, d),
      remove: async (p) => put('delete', p),
      deleteUser: async () => {},
      now: () => Timestamp.fromDate(NOW),
    }, repo, UID, { get: () => phase, put: (v) => { phase = v; } });
    expect([...there].filter((p) => p.startsWith(`shops/${UID}`))).toEqual([]);

    expect(new Set(writes.map((w) => w.kind))).toEqual(new Set(['shop', 'ticket', 'fitting', 'version', 'price', 'usage', 'account-deletion']));
    const text = syncPayloadsFile('chalk-ticket', 'web', writes, UID, fs);
    if (process.env.UPDATE_SYNC_PAYLOADS === '1') {
      mkdirSync(dirname(saved), { recursive: true });
      writeFileSync(saved, text);
    }
    expect(existsSync(saved), `${saved} does not exist. Run this test once with UPDATE_SYNC_PAYLOADS=1.`).toBe(true);
    expect(readFileSync(saved, 'utf8').replace(/\r\n/g, '\n'), 'run this test with UPDATE_SYNC_PAYLOADS=1, then npm run test:rules, and commit').toBe(text);
  });
});
