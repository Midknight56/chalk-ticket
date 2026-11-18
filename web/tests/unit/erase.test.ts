// Delete my data (16.A8), the cloud side: the same steps as Android (CoreActs.deleteMyDataRaw). Every collection is
// listed from the server, every collection the apps write goes, a read checks nothing is left under the shop, the
// record says deleted, and only then the sign in goes. A stop throws, so the screen can say "Deletion is not
// finished" and try again; the next try goes on from the saved step and never writes the deleted record twice
// (the rules allow that change once).
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { eraseAccount, type EraseCloud, type EraseSaved } from '../../src/data/cloudDocs';

const UID = 'uid-test';
const B = `shops/${UID}`;

/** An account as the server holds it, written by this browser and by an Android phone of the same shop. */
function account(extra: string[] = []) {
  const docs = new Map<string, Record<string, unknown>>();
  for (const p of [B, `${B}/tickets/t1`, `${B}/tickets/t1/fittings/f1`, `${B}/tickets/t1/versions/v1`, `${B}/priceRows/p1`, `${B}/usage/2026-11`,
    `${B}/jobs/j1`, `${B}/aiRuns/a1`, `${B}/meta/ledger`, ...extra]) docs.set(p, {});
  const log: string[] = [];
  let userDeleted = false;
  const refuse = new Set<string>();
  const hideOnce = new Set<string>();
  let refuseUser = false;
  const cloud: EraseCloud = {
    async list(c) {
      const ids = [...docs.keys()].filter((p) => p.startsWith(`${c}/`) && !p.slice(c.length + 1).includes('/'));
      const shown = ids.filter((p) => !hideOnce.has(p));
      ids.forEach((p) => hideOnce.delete(p));
      return shown.map((p) => p.slice(c.length + 1));
    },
    async set(p, d) { if (refuse.has(p)) throw new Error('permission-denied'); docs.set(p, d); log.push(`set ${p}`); },
    async update(p, d) { if (refuse.has(p)) throw new Error('permission-denied'); docs.set(p, { ...docs.get(p), ...d }); log.push(`update ${p}`); },
    async remove(p) { docs.delete(p); log.push(`delete ${p}`); },
    async deleteUser() { if (refuseUser) throw new Error('auth/requires-recent-login'); userDeleted = true; log.push('deleteUser'); },
    now: () => 'T',
  };
  let phase: string | null = null;
  const saved: EraseSaved = { get: () => phase, put: (v) => { phase = v; } };
  return { docs, log, cloud, saved, refuse, hideOnce, setRefuseUser: (v: boolean) => { refuseUser = v; }, deleted: () => userDeleted };
}

const left = (docs: Map<string, unknown>) => [...docs.keys()].filter((p) => p.startsWith(B));

describe('Delete my data, cloud side (web)', () => {
  it('lists from the server, deletes every collection the apps write, then the record says deleted, then the sign in', async () => {
    const a = account();
    const repo = await createRepo(createMemoryStore()); // this browser's copy is empty: the records came from a phone
    await eraseAccount(a.cloud, repo, UID, a.saved);
    expect(left(a.docs)).toEqual([]);
    expect(a.log[0]).toBe(`set accountDeletions/${UID}`);
    expect(a.log.slice(-2)).toEqual([`update accountDeletions/${UID}`, 'deleteUser']);
    expect(a.log.indexOf(`delete ${B}/tickets/t1/fittings/f1`)).toBeLessThan(a.log.indexOf(`delete ${B}/tickets/t1`));
    expect(a.log.indexOf(`delete ${B}`)).toBeGreaterThan(a.log.indexOf(`delete ${B}/meta/ledger`));
    expect(a.saved.get()).toBeNull();
  });

  it('a record the listing missed stops it before the sign in goes; the next try takes it', async () => {
    const a = account();
    const repo = await createRepo(createMemoryStore());
    a.hideOnce.add(`${B}/tickets/t1`);
    await expect(eraseAccount(a.cloud, repo, UID, a.saved)).rejects.toThrow();
    expect(a.deleted()).toBe(false);
    expect(a.log).not.toContain(`update accountDeletions/${UID}`);
    await eraseAccount(a.cloud, repo, UID, a.saved);
    expect(left(a.docs)).toEqual([]);
    expect(a.deleted()).toBe(true);
    expect(a.log.filter((l) => l === `set accountDeletions/${UID}`)).toHaveLength(1);
  });

  it('a refused sign in delete stops it; the next try deletes only the sign in and never rewrites the record', async () => {
    const a = account();
    const repo = await createRepo(createMemoryStore());
    a.setRefuseUser(true);
    await expect(eraseAccount(a.cloud, repo, UID, a.saved)).rejects.toThrow();
    expect(a.docs.get(`accountDeletions/${UID}`)).toMatchObject({ state: 'deleted' });
    a.setRefuseUser(false);
    const before = a.log.length;
    await eraseAccount(a.cloud, repo, UID, a.saved);
    expect(a.log.slice(before).filter((l) => l.includes('accountDeletions'))).toEqual([]);
    expect(a.deleted()).toBe(true);
  });

  it('a refused deleted record stops it before the sign in goes', async () => {
    const a = account();
    const repo = await createRepo(createMemoryStore());
    await a.cloud.set(`accountDeletions/${UID}`, { state: 'deleting' });
    a.saved.put('marked:T');
    a.refuse.add(`accountDeletions/${UID}`);
    await expect(eraseAccount(a.cloud, repo, UID, a.saved)).rejects.toThrow();
    expect(a.deleted()).toBe(false);
  });
});
