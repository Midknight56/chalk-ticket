// Sync: the device store is the truth; each changed record is copied to shops/{uid}/... in Firestore.
// Only the keys firestore.rules allows go up, top level dates become timestamps, customers never leave the device.
// Firestore keeps unsent writes in its own offline cache, so a write made with no signal goes up when signal returns.
import type { Repo } from './repo';
import type { SyncChip } from '../app/app';

export interface Remote {
  set(path: string, data: Record<string, unknown>): Promise<void>;
  remove(path: string): Promise<void>;
}
export type Kind = 'shop' | 'ticket' | 'fitting' | 'version' | 'price';

const KEYS: Record<Kind, string[]> = {
  shop: ['schemaVersion', 'shopId', 'shopName', 'unit', 'currency', 'taxPct', 'rushPct', 'deviceOnly', 'secondReader', 'shareUsage', 'printName', 'deleting', 'createdAt', 'updatedAt'],
  ticket: ['schemaVersion', 'id', 'number', 'garment', 'label', 'dueDate', 'rush', 'state', 'fittingCount', 'currentVersion', 'approvedFittingSeq', 'stale', 'openPins', 'remarks', 'allowances', 'cutChoices', 'paidMinor', 'pickedUpAt', 'customerRef', 'previousTicketId', 'workVersionId', 'currentVersionId', 'createdAt', 'updatedAt', 'createdOn'],
  fitting: ['schemaVersion', 'id', 'seq', 'basedOn', 'mergedFrom', 'noteText', 'readBy', 'readAt', 'status', 'lines', 'remarks', 'dropped', 'removedKeys', 'asymOk', 'secondReader', 'review', 'createdOn', 'confirmedAt', 'createdAt', 'updatedAt'],
  version: ['schemaVersion', 'id', 'n', 'fittingId', 'basedOnVersion', 'fittingSeq', 'lines', 'remarks', 'currency', 'taxPct', 'rushPct', 'subtotalMinor', 'rushMinor', 'taxMinor', 'totalMinor', 'customerAgreedAt', 'secondReader', 'code', 'ticketSnapshot', 'approvalDigest', 'approvedAt', 'approvedOn'],
  price: ['schemaVersion', 'id', 'label', 'garment', 'part', 'op', 'priceMinor', 'currency', 'chargeScope', 'quote', 'importId', 'origin', 'createdAt', 'updatedAt'],
};
const TIMES = new Set(['createdAt', 'updatedAt', 'pickedUpAt', 'readAt', 'confirmedAt', 'customerAgreedAt', 'approvedAt']);

/** The record as the rules want it: allowed keys only, no undefined, top level dates through `stamp`. */
export function toCloud(kind: Kind, rec: object, stamp: (iso: string) => unknown): Record<string, unknown> {
  const src = rec as Record<string, unknown>;
  const out: Record<string, unknown> = {};
  for (const k of KEYS[kind]) {
    const v = src[k];
    if (v === undefined) continue;
    out[k] = TIMES.has(k) && typeof v === 'string' ? stamp(v) : v;
  }
  return out;
}

export function createSync(repo: Repo, remote: Remote, uid: string, onChip: (c: SyncChip) => void = () => {}, stamp: (iso: string) => unknown = (x) => x) {
  const sent = new Map<string, string>(); // path -> JSON last sent
  const waiting = new Set<string>();
  let unsub: (() => void) | null = null;
  let running: Promise<void> = Promise.resolve();
  // Spec 16.A15 "Service quota": Firestore's resource-exhausted. Shown until a write goes through; the record stays
  // waiting (a refused write is forgotten, so the next push sends it again).
  let busy = false;

  const chip = () => onChip(busy ? { kind: 'busy' } : waiting.size ? { kind: 'waiting', n: waiting.size } : { kind: 'allSaved' });
  async function track(path: string, write: () => Promise<void>) {
    waiting.add(path);
    chip();
    try {
      await write();
      waiting.delete(path);
      busy = false;
    } catch (e) {
      if ((e as { code?: string } | null)?.code === 'resource-exhausted') busy = true;
      throw e;
    } finally {
      chip();
    }
  }

  function snapshot(): Map<string, [Kind, object]> {
    const m = new Map<string, [Kind, object]>();
    const base = `shops/${uid}`;
    const shop = repo.shop();
    if (shop) m.set(base, ['shop', shop]);
    for (const tk of repo.tickets()) {
      m.set(`${base}/tickets/${tk.id}`, ['ticket', tk]);
      for (const f of repo.fittings(tk.id)) m.set(`${base}/tickets/${tk.id}/fittings/${f.id}`, ['fitting', f]);
      for (const v of repo.versions(tk.id)) m.set(`${base}/tickets/${tk.id}/versions/${v.id}`, ['version', v]);
    }
    for (const p of repo.priceRows()) m.set(`${base}/priceRows/${p.id}`, ['price', p]);
    return m;
  }

  async function pushOnce() {
    const now = snapshot();
    for (const path of waiting) if (!now.has(path) && !sent.has(path)) waiting.delete(path);
    const shopPath = `shops/${uid}`;
    const jobs: Promise<void>[] = [];
    const send = (path: string, kind: Kind, rec: object) => {
      const json = JSON.stringify(rec);
      if (sent.get(path) === json) return null;
      sent.set(path, json);
      // A refused write is forgotten, so the next push sends it again.
      return track(path, async () => {
        try { await remote.set(path, toCloud(kind, rec, stamp)); }
        catch (e) { sent.delete(path); throw e; }
      });
    };
    // The shop goes first: every other write needs it to exist.
    const shop = now.get(shopPath);
    if (shop) { const p = send(shopPath, shop[0], shop[1]); if (p) await p; }
    for (const [path, [kind, rec]] of now) if (path !== shopPath) { const p = send(path, kind, rec); if (p) jobs.push(p); }
    for (const path of [...sent.keys()]) {
      if (!now.has(path)) jobs.push(track(path, async () => { await remote.remove(path); sent.delete(path); }));
    }
    chip();
    const results = await Promise.allSettled(jobs);
    const failure = results.find((result) => result.status === 'rejected');
    if (failure) throw failure.reason;
  }

  return {
    // One refused push must not break the chain: the next push runs whatever the last one did.
    pushAll(): Promise<void> { running = running.catch(() => undefined).then(() => pushOnce()); return running; },
    start() {
      if (unsub) return;
      this.pushAll().catch(() => undefined);
      unsub = repo.subscribe(() => { this.pushAll().catch(() => undefined); });
    },
    stop() { unsub?.(); unsub = null; },
    pending: () => waiting.size,
  };
}
