// The two web writes that sit outside the record sync: usage counts (4h) and Delete my data (16.A8). firebase.ts sends
// them; tests save them for the rules replay (shared/fixtures/sync-payloads/web.json).
import type { Repo } from './repo';

/** A month's usage counts, merged into shops/{uid}/usage/{month}: each count goes up with increment. */
export function usageFields(month: string, incs: Record<string, number>, increment: (n: number) => unknown): Record<string, unknown> {
  return { schemaVersion: 1, month, platform: 'web', counts: Object.fromEntries(Object.entries(incs).map(([k, n]) => [k, increment(n)])) };
}

/** The cloud side of Delete my data. firebase.ts gives Firestore and Auth; tests give a fake. */
export interface EraseCloud {
  /** The ids in one collection, read from the server (never the cache). */
  list(collection: string): Promise<string[]>;
  set(path: string, data: Record<string, unknown>): Promise<void>;
  update(path: string, data: Record<string, unknown>): Promise<void>;
  remove(path: string): Promise<void>;
  /** Deletes the sign in itself. */
  deleteUser(): Promise<void>;
  now(): unknown;
}

/** Where the step a stopped delete reached is kept on this device, so the next try goes on from it. */
export interface EraseSaved { get(): string | null; put(v: string | null): void }

/** Every collection under shops/{uid} that the web or Android app writes. Tickets hold fittings and versions. */
export const SHOP_COLLECTIONS = ['tickets', 'priceRows', 'jobs', 'aiRuns', 'meta', 'usage'] as const;

/**
 * Delete my data, the cloud side, with the same steps as Android (CoreActs.deleteMyDataRaw):
 * 1. The deletion record (deleting), once: after it the rules refuse every shop write from any device.
 * 2. Every fitting and version, then its ticket; then every price row, job, AI run, ledger and usage month; each
 *    collection listed from the server, so records from another device go too. Then the shop.
 * 3. A read from the server that nothing is left under the shop.
 * 4. The record says deleted, once (the rules allow that change once).
 * 5. The sign in.
 * A step that fails throws, and the sign in stays so the next try can still reach the records. The next try goes on
 * from the step kept in [saved]. [_repo] is not read: the server, not this device's copy, says what is there.
 */
export async function eraseAccount(cloud: EraseCloud, _repo: Repo, uid: string, saved: EraseSaved): Promise<void> {
  const base = `shops/${uid}`;
  const record = `accountDeletions/${uid}`;
  if (saved.get() === null) {
    await cloud.set(record, { schemaVersion: 1, state: 'deleting', startedAt: cloud.now() });
    saved.put('marked');
  }
  const finished = saved.get() === 'finished';
  for (const t of await cloud.list(`${base}/tickets`)) {
    for (const sub of ['fittings', 'versions']) {
      for (const id of await cloud.list(`${base}/tickets/${t}/${sub}`)) await cloud.remove(`${base}/tickets/${t}/${sub}/${id}`);
    }
    await cloud.remove(`${base}/tickets/${t}`);
  }
  for (const c of SHOP_COLLECTIONS.slice(1)) {
    for (const id of await cloud.list(`${base}/${c}`)) await cloud.remove(`${base}/${c}/${id}`);
  }
  await cloud.remove(base);
  for (const c of SHOP_COLLECTIONS) {
    if ((await cloud.list(`${base}/${c}`)).length) throw new Error(`erase: ${c} is not empty yet`);
  }
  if (!finished) {
    await cloud.update(record, { state: 'deleted', finishedAt: cloud.now() });
    saved.put('finished');
  }
  await cloud.deleteUser();
  saved.put(null);
}
