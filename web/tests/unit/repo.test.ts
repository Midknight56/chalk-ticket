// The device store: the guard runs on every write (T-15), versions are create only, a confirmed fitting never
// changes, customers stay in the device store, and records survive a reload.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo, GuardError } from '../../src/data/repo';
import type { FittingRec, Shop, Ticket, VersionRec } from '../../src/data/types';

const T = '2026-11-17T21:00:00.000Z';
const ID = (n: number) => `01JD${String(n).padStart(22, '0')}`;
const shop: Shop = {
  schemaVersion: 1, shopId: ID(1), shopName: 'Seam Room', unit: 'cm', currency: 'USD', taxPct: 8, rushPct: 25,
  deviceOnly: false, secondReader: true, shareUsage: false, printName: true, deleting: false, createdAt: T, updatedAt: T,
};
const ticket: Ticket = {
  schemaVersion: 1, id: ID(10), number: 'K7M2', garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false,
  state: 'draft', fittingCount: 0, currentVersion: 0, approvedFittingSeq: 0, stale: false, openPins: 0, remarks: [],
  allowances: [], cutChoices: [], createdAt: T, updatedAt: T, createdOn: 'web',
};
const fitting: FittingRec = {
  schemaVersion: 1, id: ID(20), seq: 1, noteText: 'shorten hem 2 cm', readBy: 'manual', status: 'draft', lines: [],
  remarks: [], dropped: [], removedKeys: [], asymOk: [], secondReader: { status: 'off', diffs: [] },
  review: { noteDigest: 'a'.repeat(64), clauses: [] }, createdOn: 'web', createdAt: T, updatedAt: T,
};
const version: VersionRec = {
  schemaVersion: 1, id: ID(30), n: 1, fittingId: ID(20), fittingSeq: 1, lines: [], remarks: [], currency: 'USD', taxPct: 8,
  rushPct: 25, subtotalMinor: 0, rushMinor: 0, taxMinor: 0, totalMinor: 0, secondReader: 'off', code: 'A1F3',
  ticketSnapshot: { number: 'K7M2', garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false, shopName: 'Seam Room' },
  approvalDigest: 'b'.repeat(64), approvedAt: T, approvedOn: 'web',
};

describe('device store', () => {
  it('saves and reloads every record kind', async () => {
    const kv = createMemoryStore();
    const a = await createRepo(kv);
    await a.saveShop(shop);
    await a.saveTicket(ticket);
    await a.saveFitting(ticket.id, fitting);
    await a.addVersion(ticket.id, version);
    await a.saveCustomer({ id: ID(40), name: 'Ana', createdAt: T, updatedAt: T });
    const b = await createRepo(kv);
    expect(b.shop()).toEqual(shop);
    expect(b.tickets()).toEqual([ticket]);
    expect(b.fittings(ticket.id)).toEqual([fitting]);
    expect(b.versions(ticket.id)).toEqual([version]);
    expect(b.customers().map((c) => c.name)).toEqual(['Ana']);
  });
  it('refuses a record the schema refuses, and stores nothing', async () => {
    const r = await createRepo(createMemoryStore());
    await expect(r.saveTicket({ ...ticket, label: 'x'.repeat(61) })).rejects.toBeInstanceOf(GuardError);
    await expect(r.saveShop({ ...shop, ownerName: 'Ana' } as unknown as Shop)).rejects.toBeInstanceOf(GuardError);
    expect(r.tickets()).toEqual([]);
    expect(r.shop()).toBeNull();
  });
  it('a version is create only', async () => {
    const r = await createRepo(createMemoryStore());
    await r.saveTicket(ticket);
    await r.addVersion(ticket.id, version);
    await expect(r.addVersion(ticket.id, { ...version, totalMinor: 5 })).rejects.toThrow(/never changes/);
  });
  it('a confirmed fitting never changes', async () => {
    const r = await createRepo(createMemoryStore());
    await r.saveTicket(ticket);
    await r.saveFitting(ticket.id, { ...fitting, status: 'confirmed', confirmedAt: T });
    await expect(r.saveFitting(ticket.id, { ...fitting, noteText: 'x' })).rejects.toThrow(/never changes/);
  });
  it('a confirmed fitting takes only the second reader result', async () => {
    const r = await createRepo(createMemoryStore());
    await r.saveTicket(ticket);
    const c = { ...fitting, status: 'confirmed' as const, confirmedAt: T };
    await r.saveFitting(ticket.id, c);
    await r.saveFitting(ticket.id, { ...c, secondReader: { status: 'agreed', model: 'gemini-4-hydrogen', at: T, diffs: [] }, updatedAt: T });
    expect(r.fittings(ticket.id)[0].secondReader.status).toBe('agreed');
    await expect(r.saveFitting(ticket.id, { ...c, secondReader: { status: 'agreed', diffs: [] }, noteText: 'x' })).rejects.toThrow(/never changes/);
  });
  it('tells listeners after each write', async () => {
    const r = await createRepo(createMemoryStore());
    let n = 0;
    const off = r.subscribe(() => { n++; });
    await r.saveTicket(ticket);
    off();
    await r.saveTicket({ ...ticket, label: 'Grey suit' });
    expect(n).toBe(1);
  });
  it('a fitting needs its ticket', async () => {
    const r = await createRepo(createMemoryStore());
    await expect(r.saveFitting(ticket.id, fitting)).rejects.toThrow(/no ticket/);
  });
});
