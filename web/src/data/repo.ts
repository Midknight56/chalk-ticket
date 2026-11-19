// The device store. Every record is checked by the schema guard before it is written (T-15). It works with no
// signal and before the first sign in (16.A8); the sync layer copies it to Firestore when it can.
import type { KeyValueStore } from '@kit/index';
import { guard } from './schemas';
import type { Customer, FittingRec, PriceRow, Shop, Ticket, VersionRec } from './types';

export class GuardError extends Error {
  constructor(public schema: string, public errors: { path: string; rule: string; message: string }[]) {
    super(`${schema}: ${errors.map((e) => `${e.path} ${e.message}`).join('; ')}`);
  }
}

export interface Repo {
  /** A write hit the browser's storage quota (spec 16.A15): edits since then live only in memory. */
  storageFull(): boolean;
  /** The last write failed for another reason (spec line 4034): every screen says so until a write works. */
  saveFailed(): boolean;
  shop(): Shop | null;
  tickets(): Ticket[];
  ticket(id: string): Ticket | undefined;
  fittings(ticketId: string): FittingRec[];
  versions(ticketId: string): VersionRec[];
  priceRows(): PriceRow[];
  customers(): Customer[];
  customer(id: string): Customer | undefined;
  saveShop(s: Shop): Promise<void>;
  saveTicket(t: Ticket): Promise<void>;
  saveFitting(ticketId: string, f: FittingRec): Promise<void>;
  addVersion(ticketId: string, v: VersionRec): Promise<void>;
  savePriceRow(p: PriceRow): Promise<void>;
  deletePriceRow(id: string): Promise<void>;
  saveCustomer(c: Customer): Promise<void>;
  deleteCustomer(id: string): Promise<void>;
  deleteTicket(id: string): Promise<void>;
  /** Only a draft: a confirmed fitting never goes. */
  deleteDraftFitting(ticketId: string, id: string): Promise<void>;
  /** Every key this store holds, for backup and delete. */
  clear(): Promise<void>;
  /** A4 (spec 136): reads every saved record again (another tab may have saved some). Skipped while the device is full or a write failed. */
  reload(): Promise<void>;
  /** R-23 (spec 4152): the signed in user these records belong to, or null before the first sign in. */
  owner(): string | null;
  /** Marks the records as [uid]'s without moving anything (a shop opened or moved through Link Google). */
  setOwner(uid: string): Promise<void>;
  /**
   * R-23: called before sync starts for [uid]. Records nobody owns are taken. Another user's records are parked on
   * this device and the screens start empty; [uid]'s own parked records come back. Nothing is synced in between.
   */
  claimFor(uid: string): Promise<'same' | 'taken' | 'switched'>;
  subscribe(cb: () => void): () => void;
}

const K = {
  shop: 'shop',
  ticket: (id: string) => `ticket/${id}`,
  fitting: (t: string, id: string) => `fitting/${t}/${id}`,
  version: (t: string, id: string) => `version/${t}/${id}`,
  price: (id: string) => `price/${id}`,
  customer: (id: string) => `customer/${id}`,
};

function check(schema: string, value: unknown): void {
  const r = guard.check(schema, value);
  if (!r.ok) throw new GuardError(schema, r.errors);
}

const bySeq = (a: { seq: number }, b: { seq: number }) => a.seq - b.seq;

export async function createRepo(kv: KeyValueStore): Promise<Repo> {
  let shop: Shop | null = null;
  const tickets = new Map<string, Ticket>();
  const fittings = new Map<string, Map<string, FittingRec>>();
  const versions = new Map<string, Map<string, VersionRec>>();
  const prices = new Map<string, PriceRow>();
  const customers = new Map<string, Customer>();
  const subs = new Set<() => void>();
  const tell = () => { for (const s of [...subs]) s(); };
  const under = <T>(m: Map<string, Map<string, T>>, t: string) => { let x = m.get(t); if (!x) m.set(t, (x = new Map())); return x; };

  async function readAll() {
    const next = { shop: null as Shop | null, tickets: new Map<string, Ticket>(), fittings: new Map<string, Map<string, FittingRec>>(),
      versions: new Map<string, Map<string, VersionRec>>(), prices: new Map<string, PriceRow>(), customers: new Map<string, Customer>() };
    for (const key of await kv.keys()) {
      const v = await kv.get<never>(key);
      if (v == null) continue;
      const [kind, a, b] = key.split('/');
      if (kind === 'shop') next.shop = v;
      else if (kind === 'ticket') next.tickets.set(a, v);
      else if (kind === 'fitting') under(next.fittings, a).set(b, v);
      else if (kind === 'version') under(next.versions, a).set(b, v);
      else if (kind === 'price') next.prices.set(a, v);
      else if (kind === 'customer') next.customers.set(a, v);
    }
    return next;
  }
  const swap = <K, V>(into: Map<K, V>, from: Map<K, V>) => { into.clear(); for (const [k, v] of from) into.set(k, v); };
  {
    const first = await readAll();
    shop = first.shop; swap(tickets, first.tickets); swap(fittings, first.fittings); swap(versions, first.versions);
    swap(prices, first.prices); swap(customers, first.customers);
  }

  // Spec 16.A15 "Storage quota": a full device keeps the edit in memory (a backup still holds it) and says so.
  // Any other write error still fails the save.
  let full = false;
  let failed = false;
  const put = async (key: string, v: unknown) => {
    try {
      await kv.set(key, structuredClone(v));
      if (failed) { failed = false; tell(); }
    } catch (e) {
      const name = (e as { name?: string } | null)?.name;
      if (name !== 'QuotaExceededError' && name !== 'NS_ERROR_DOM_QUOTA_REACHED') { failed = true; tell(); throw e; }
      full = true;
    }
  };
  const needTicket = (id: string) => { if (!tickets.has(id)) throw new Error(`no ticket ${id}`); };
  // R-23: the owner and each parked user's records live beside the records, under keys the record reader skips.
  const RECORD = new Set(['shop', 'ticket', 'fitting', 'version', 'price', 'customer']);
  let owner = (await kv.get<string>('owner')) ?? null;
  async function refill() {
    const n = await readAll();
    shop = n.shop; swap(tickets, n.tickets); swap(fittings, n.fittings); swap(versions, n.versions);
    swap(prices, n.prices); swap(customers, n.customers);
    tell();
  }

  return {
    storageFull: () => full,
    saveFailed: () => failed,
    shop: () => shop,
    tickets: () => [...tickets.values()],
    ticket: (id) => tickets.get(id),
    fittings: (t) => [...(fittings.get(t)?.values() ?? [])].sort(bySeq),
    versions: (t) => [...(versions.get(t)?.values() ?? [])].sort((a, b) => a.n - b.n),
    priceRows: () => [...prices.values()],
    customers: () => [...customers.values()],
    customer: (id) => customers.get(id),
    async saveShop(s) { check('shop.schema.json', s); await put(K.shop, s); shop = s; tell(); },
    async saveTicket(t) { check('ticket.schema.json', t); await put(K.ticket(t.id), t); tickets.set(t.id, t); tell(); },
    async saveFitting(t, f) {
      needTicket(t);
      check('fitting.schema.json', f);
      const old = fittings.get(t)?.get(f.id);
      // A confirmed fitting never changes, except its second reader result (as firestore.rules).
      const rest = (x: FittingRec) => JSON.stringify({ ...x, secondReader: null, updatedAt: null });
      if (old && old.status === 'confirmed' && rest(old) !== rest(f)) throw new Error(`fitting ${f.id} is confirmed and never changes`);
      await put(K.fitting(t, f.id), f); under(fittings, t).set(f.id, f); tell();
    },
    async addVersion(t, v) {
      needTicket(t);
      check('version.schema.json', v);
      if (versions.get(t)?.has(v.id)) throw new Error(`version ${v.id} never changes`);
      await put(K.version(t, v.id), v); under(versions, t).set(v.id, v); tell();
    },
    async savePriceRow(p) { check('price-row.schema.json', p); await put(K.price(p.id), p); prices.set(p.id, p); tell(); },
    async deletePriceRow(id) { await kv.delete(K.price(id)); prices.delete(id); tell(); },
    async saveCustomer(c) { check('customer.schema.json', c); await put(K.customer(c.id), c); customers.set(c.id, c); tell(); },
    async deleteCustomer(id) { await kv.delete(K.customer(id)); customers.delete(id); tell(); },
    async deleteDraftFitting(t, fid) {
      const f = fittings.get(t)?.get(fid);
      if (!f) return;
      if (f.status === 'confirmed') throw new Error(`fitting ${fid} is confirmed and never changes`);
      await kv.delete(K.fitting(t, fid)); fittings.get(t)!.delete(fid); tell();
    },
    async deleteTicket(id) {
      for (const f of fittings.get(id)?.keys() ?? []) await kv.delete(K.fitting(id, f));
      for (const v of versions.get(id)?.keys() ?? []) await kv.delete(K.version(id, v));
      await kv.delete(K.ticket(id));
      fittings.delete(id); versions.delete(id); tickets.delete(id); tell();
    },
    async reload() {
      // Every save writes the store first, so it holds every edit; except while full (edits live in memory) or after a
      // failed write. Then nothing is read back over them.
      if (full || failed) return;
      await refill();
    },
    owner: () => owner,
    async setOwner(uid) { await kv.set('owner', uid); owner = uid; },
    async claimFor(uid) {
      if (owner === uid) return 'same';
      if (owner === null) { await kv.set('owner', uid); owner = uid; return 'taken'; }
      const mine = (await kv.keys()).filter((k) => RECORD.has(k.split('/')[0]!));
      const box: Record<string, unknown> = {};
      for (const k of mine) box[k] = await kv.get(k);
      await kv.set(`parked/${owner}`, box); // throws before anything moves when the device is full
      for (const k of mine) await kv.delete(k);
      const back = await kv.get<Record<string, unknown>>(`parked/${uid}`);
      if (back) {
        for (const [k, v] of Object.entries(back)) await kv.set(k, v);
        await kv.delete(`parked/${uid}`);
      }
      await kv.set('owner', uid);
      owner = uid;
      await refill();
      return 'switched';
    },
    async clear() {
      for (const k of await kv.keys()) await kv.delete(k);
      owner = null;
      shop = null; tickets.clear(); fittings.clear(); versions.clear(); prices.clear(); customers.clear(); tell();
    },
    subscribe(cb) { subs.add(cb); return () => { subs.delete(cb); }; },
  };
}
