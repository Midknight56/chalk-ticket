// The two web writes that sit outside the record sync: usage counts (4h) and Delete my data (16.A8). firebase.ts sends
// them; tests save them for the rules replay (shared/fixtures/sync-payloads/web.json).
import type { Repo } from './repo';

/** A month's usage counts, merged into shops/{uid}/usage/{month}: each count goes up with increment. */
export function usageFields(month: string, incs: Record<string, number>, increment: (n: number) => unknown): Record<string, unknown> {
  return { schemaVersion: 1, month, platform: 'web', counts: Object.fromEntries(Object.entries(incs).map(([k, n]) => [k, increment(n)])) };
}

export interface EraseStep { op: 'set' | 'update' | 'delete'; path: string; data?: Record<string, unknown> }

/**
 * Delete my data, one write at a time and in this order: the marker (deleting), every fitting, version and ticket,
 * every price row, every usage month, the shop, then the marker (deleted). A generator, so `now` is read when each
 * step is sent: finishedAt is the time the last delete went through.
 */
export function* eraseSteps(repo: Repo, uid: string, usageIds: string[], now: () => unknown): Generator<EraseStep> {
  const base = `shops/${uid}`;
  yield { op: 'set', path: `accountDeletions/${uid}`, data: { schemaVersion: 1, state: 'deleting', startedAt: now() } };
  for (const tk of repo.tickets()) {
    for (const f of repo.fittings(tk.id)) yield { op: 'delete', path: `${base}/tickets/${tk.id}/fittings/${f.id}` };
    for (const v of repo.versions(tk.id)) yield { op: 'delete', path: `${base}/tickets/${tk.id}/versions/${v.id}` };
    yield { op: 'delete', path: `${base}/tickets/${tk.id}` };
  }
  for (const p of repo.priceRows()) yield { op: 'delete', path: `${base}/priceRows/${p.id}` };
  for (const m of usageIds) yield { op: 'delete', path: `${base}/usage/${m}` };
  yield { op: 'delete', path: base };
  yield { op: 'update', path: `accountDeletions/${uid}`, data: { state: 'deleted', finishedAt: now() } };
}
