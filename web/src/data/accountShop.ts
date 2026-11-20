// Link Google and the "This account has a shop" choice (spec S15, line 3497).
// The link answers linked, cancelled, in use or failed. In use: the Google account already has its own shop, so the
// person picks "Open it" (that shop loads; this device's tickets go to an archive file, never deleted) or "Move
// tickets" (a count first; then only ticket ids the account does not have are added, and a ticket on both sides keeps
// every fitting and version by id, as 16.A9). Signing in to the other account leaves the guest sign in for good, so
// nothing switches until the person picks, and a cancel at the count changes nothing.
import { noteBad } from './badRecords';
import { signal } from '@preact/signals';
import type { Repo } from './repo';
import type { FittingRec, PriceRow, Shop, Ticket, VersionRec } from './types';

export type LinkAnswer = { kind: 'linked' } | { kind: 'blocked' } | { kind: 'cancelled' } | { kind: 'failed' } | { kind: 'inUse'; credential: unknown };
export type LinkView = { kind: 'idle' } | { kind: 'busy' } | { kind: 'done' } | { kind: 'blocked' } | { kind: 'cancelled' } | { kind: 'failed' } | { kind: 'inUse' } | { kind: 'movePreview'; n: number } | { kind: 'openFailed' };

export interface ShopTree {
  shop: Shop | null;
  tickets: Ticket[];
  fittings: Record<string, FittingRec[]>;
  versions: Record<string, VersionRec[]>;
  priceRows: PriceRow[];
}

export interface LinkDeps {
  repo: Repo;
  linkGoogle(): Promise<LinkAnswer>;
  /** Reads the other account's shop without leaving this sign in. Null when the sign in or the read fails. */
  peekTree(credential: unknown): Promise<ShopTree | null>;
  /** Signs in as the other account. Its user id, or null when that failed. */
  signInWith(credential: unknown): Promise<string | null>;
  /** Keeps this device's tickets as a file before they leave the screen. */
  archive(json: string): Promise<void>;
  stopSync(): void;
  startSync(uid: string): void;
  count(name: 'link_start' | 'link_end' | 'link_fail'): void;
}

const TIME_KEYS = new Set(['createdAt', 'updatedAt', 'pickedUpAt', 'readAt', 'confirmedAt', 'customerAgreedAt', 'approvedAt']);

/** A record read from Firestore as the device store keeps it: top level times back to ISO text. */
export function fromCloud<T = Record<string, unknown>>(rec: Record<string, unknown>): T {
  const out: Record<string, unknown> = {};
  for (const [k, v] of Object.entries(rec)) {
    const d = v as { toDate?: () => Date } | null;
    out[k] = TIME_KEYS.has(k) && d && typeof d.toDate === 'function' ? d.toDate().toISOString() : v;
  }
  return out as T;
}

/** This device's shop, tickets, fittings, versions and prices (customers never leave the device). */
export function localTree(repo: Repo): ShopTree {
  const tickets = repo.tickets();
  return {
    shop: repo.shop(),
    tickets,
    fittings: Object.fromEntries(tickets.map((t) => [t.id, repo.fittings(t.id)])),
    versions: Object.fromEntries(tickets.map((t) => [t.id, repo.versions(t.id)])),
    priceRows: repo.priceRows(),
  };
}

/** How "Search all tickets" reads the account: its tickets, then the fittings and versions of a ticket. */
export interface AccountReader {
  tickets(): Promise<Ticket[]>;
  fittings(ticketId: string): Promise<FittingRec[]>;
  versions(ticketId: string): Promise<VersionRec[]>;
}

/** "Search all tickets" with signal: adds the account's tickets that match and are not on this device. Returns the count. */
export async function addMissing(repo: Repo, search: string, read: AccountReader): Promise<number> {
  const q = search.trim().toLowerCase();
  if (!q) return 0;
  const found = (await read.tickets()).filter((t) => !repo.ticket(t.id)
    && (t.number.toLowerCase().includes(q) || t.label.toLowerCase().includes(q) || t.garment.includes(q)));
  const tree: ShopTree = { shop: null, tickets: found, fittings: {}, versions: {}, priceRows: [] };
  for (const t of found) { tree.fittings[t.id] = await read.fittings(t.id); tree.versions[t.id] = await read.versions(t.id); }
  await addTree(repo, tree);
  return found.filter((t) => repo.ticket(t.id)).length;
}

/** Adds the tree's records the device does not have; a ticket summary in both takes the account's copy. */
async function addTree(repo: Repo, tree: ShopTree) {
  // C9 (spec C 3655): a record the store refuses for its schema stays out and is listed for "Cannot open this record".
  const keep = async (path: string, value: unknown, f: () => Promise<void>) => { try { await f(); } catch (e) { noteBad(path, value, e); } };
  if (tree.shop) await keep('shop', tree.shop, () => repo.saveShop(tree.shop!));
  for (const t of tree.tickets) {
    await keep(`ticket/${t.id}`, t, () => repo.saveTicket(t));
    if (!repo.ticket(t.id)) continue;
    const haveF = new Set(repo.fittings(t.id).map((f) => f.id));
    for (const f of tree.fittings[t.id] ?? []) if (!haveF.has(f.id)) await keep(`fitting/${t.id}/${f.id}`, f, () => repo.saveFitting(t.id, f));
    const haveV = new Set(repo.versions(t.id).map((v) => v.id));
    for (const v of tree.versions[t.id] ?? []) if (!haveV.has(v.id)) await keep(`version/${t.id}/${v.id}`, v, () => repo.addVersion(t.id, v));
  }
  const haveP = new Set(repo.priceRows().map((p) => p.id));
  for (const p of tree.priceRows) if (!haveP.has(p.id)) await keep(`price/${p.id}`, p, () => repo.savePriceRow(p));
}

export function createLinkFlow(d: LinkDeps) {
  const view = signal<LinkView>({ kind: 'idle' });
  let credential: unknown = null;

  /** Reads the other shop first, then signs in to it; null (and nothing changed here) when either fails. */
  async function switchTo(): Promise<{ uid: string; tree: ShopTree } | null> {
    const tree = await d.peekTree(credential).catch(() => null);
    const uid = tree ? await d.signInWith(credential).catch(() => null) : null;
    if (!uid || !tree) { view.value = { kind: 'openFailed' }; d.count('link_fail'); return null; }
    return { uid, tree };
  }

  /** Keeps this device's tickets as a file first: if that fails, nothing switches. */
  async function archived(): Promise<boolean> {
    try { await d.archive(JSON.stringify(localTree(d.repo))); return true; } catch { view.value = { kind: 'openFailed' }; d.count('link_fail'); return false; }
  }

  async function openIt() {
    view.value = { kind: 'busy' };
    if (!(await archived())) return;
    const s = await switchTo();
    if (!s) return;
    d.stopSync();
    for (const t of d.repo.tickets()) await d.repo.deleteTicket(t.id);
    for (const p of d.repo.priceRows()) await d.repo.deletePriceRow(p.id);
    await addTree(d.repo, s.tree);
    d.startSync(s.uid);
    view.value = { kind: 'done' };
    d.count('link_end');
  }

  return {
    view,
    async link() {
      d.count('link_start');
      view.value = { kind: 'busy' };
      const r = await d.linkGoogle().catch((): LinkAnswer => ({ kind: 'failed' }));
      if (r.kind === 'linked') { view.value = { kind: 'done' }; d.count('link_end'); return; }
      if (r.kind === 'inUse') { credential = r.credential; view.value = { kind: 'inUse' }; return; }
      d.count('link_fail');
      // blocked: the browser refused or shut the Google window at once (a pop-up blocker, 20 Nov).
      view.value = r.kind === 'cancelled' || r.kind === 'blocked' ? { kind: r.kind } : { kind: 'failed' };
    },
    /** "Open it": that shop loads; this device's tickets are kept as an archive file. */
    openIt,
    /** "Use an existing shop": the same Google step; when that account has a shop, it opens. */
    async useExisting() {
      await this.link();
      if (view.value.kind === 'inUse') await openIt();
    },
    /** "Move tickets": the count first, before anything switches. */
    move() { view.value = { kind: 'movePreview', n: d.repo.tickets().length }; },
    /** Cancel at the count: back to the choice, nothing changed. */
    keep() { view.value = { kind: 'inUse' }; },
    async confirmMove() {
      view.value = { kind: 'busy' };
      if (!(await archived())) return;
      const s = await switchTo();
      if (!s) return;
      d.stopSync();
      await addTree(d.repo, s.tree);
      d.startSync(s.uid);
      view.value = { kind: 'done' };
      d.count('link_end');
    },
  };
}
export type LinkFlow = ReturnType<typeof createLinkFlow>;
