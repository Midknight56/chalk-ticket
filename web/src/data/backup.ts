// The backup file (spec 4g): one JSON file. Customers only when the box is ticked. Merge: newer record wins,
// versions are create only, an invalid record is counted and skipped.
import { guard } from './schemas';
import type { Repo } from './repo';
import type { Customer, FittingRec, PriceRow, Shop, Ticket, VersionRec } from './types';

export interface Backup {
  schemaVersion: 1; app: 'chalk-ticket'; exportedAt: string; includesCustomers: boolean; shop: Shop;
  tickets: { ticket: Ticket; fittings: FittingRec[]; versions: VersionRec[] }[]; priceRows: PriceRow[]; customers: Customer[];
}
export interface MergeCounts { added: number; same: number; conflict: number; invalid: number }
export const MAX_BACKUP_BYTES = 50 * 1024 * 1024;

export function makeBackup(repo: Repo, includeCustomers: boolean, now: string): Backup {
  const shop = repo.shop();
  if (!shop) throw new Error('no shop');
  return {
    schemaVersion: 1, app: 'chalk-ticket', exportedAt: now, includesCustomers: includeCustomers, shop,
    // R-18 (spec 4147): a standard backup holds no customer link either, only the work.
    tickets: repo.tickets().map((ticket) => ({ ticket: includeCustomers ? ticket : withoutLink(ticket), fittings: repo.fittings(ticket.id), versions: repo.versions(ticket.id) })),
    priceRows: repo.priceRows(), customers: includeCustomers ? repo.customers() : [],
  };
}

/** Reads a file's text; returns the backup or the reason it cannot be used. */
export function readBackup(text: string): { ok: true; backup: Backup } | { ok: false; reason: 'too_big' | 'not_json' | 'mismatch' } {
  if (text.length > MAX_BACKUP_BYTES) return { ok: false, reason: 'too_big' };
  let v: unknown;
  try { v = JSON.parse(text); } catch { return { ok: false, reason: 'not_json' }; }
  const head = v as Partial<Backup>;
  if (!head || head.app !== 'chalk-ticket' || head.schemaVersion !== 1 || !Array.isArray(head.tickets)) return { ok: false, reason: 'mismatch' };
  return { ok: true, backup: v as Backup };
}

/** "42 tickets, 3 newer on this device". */
export function summary(repo: Repo, b: Backup): { n: number; newer: number } {
  let newer = 0;
  for (const x of b.tickets) { const mine = repo.ticket(x.ticket?.id); if (mine && mine.updatedAt > x.ticket.updatedAt) newer++; }
  return { n: b.tickets.length, newer };
}

const ok = (schema: string, v: unknown) => guard.check(schema, v).ok;

function withoutLink(t: Ticket): Ticket {
  const { customerRef: _drop, ...rest } = t;
  return rest;
}

export async function mergeBackup(repo: Repo, b: Backup): Promise<MergeCounts> {
  const c: MergeCounts = { added: 0, same: 0, conflict: 0, invalid: 0 };
  if (!repo.shop() && ok('shop.schema.json', b.shop)) await repo.saveShop(b.shop);
  for (const x of b.tickets) {
    if (!ok('ticket.schema.json', x.ticket)) { c.invalid++; continue; }
    const mine = repo.ticket(x.ticket.id);
    // R-18: a file with no customers has no links, so this device keeps its own link on that ticket.
    const theirs: Ticket = !b.includesCustomers && mine?.customerRef ? { ...withoutLink(x.ticket), customerRef: mine.customerRef } : x.ticket;
    if (!mine) { await repo.saveTicket(theirs); c.added++; }
    else if (b.includesCustomers ? JSON.stringify(mine) === JSON.stringify(x.ticket) : JSON.stringify(withoutLink(mine)) === JSON.stringify(withoutLink(x.ticket))) c.same++;
    else if (theirs.updatedAt > mine.updatedAt) { await repo.saveTicket(theirs); c.added++; }
    else c.conflict++;
    for (const f of x.fittings ?? []) {
      if (!ok('fitting.schema.json', f)) { c.invalid++; continue; }
      const old = repo.fittings(x.ticket.id).find((y) => y.id === f.id);
      if (!old || (old.status === 'draft' && f.updatedAt > old.updatedAt)) await repo.saveFitting(x.ticket.id, f);
    }
    for (const v of x.versions ?? []) {
      if (!ok('version.schema.json', v)) { c.invalid++; continue; }
      if (!repo.versions(x.ticket.id).some((y) => y.id === v.id)) await repo.addVersion(x.ticket.id, v);
    }
  }
  for (const p of b.priceRows ?? []) {
    if (!ok('price-row.schema.json', p)) { c.invalid++; continue; }
    const old = repo.priceRows().find((y) => y.id === p.id);
    if (!old || p.updatedAt > old.updatedAt) await repo.savePriceRow(p);
  }
  for (const cu of b.includesCustomers ? b.customers ?? [] : []) {
    if (!ok('customer.schema.json', cu)) { c.invalid++; continue; }
    const old = repo.customer(cu.id);
    if (!old || cu.updatedAt > old.updatedAt) await repo.saveCustomer(cu);
  }
  return c;
}
