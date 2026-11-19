// R-18 (spec 4147): a standard backup (customer box not ticked) leaves out each ticket's customerRef, so the file holds
// no customer record, link, id, name or phone. Opening a standard backup keeps this device's own customer links: a
// newer ticket from the file keeps the device's link, and the same tickets count as same, not conflict. A backup with
// customers keeps the links. The Android twin is in ch-a-r18 (BackupNoCustomerFieldsTest).
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { makeBackup, mergeBackup, readBackup } from '../../src/data/backup';

async function shopWithCustomer() {
  const repo = await createRepo(createMemoryStore());
  let n = 0;
  const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => ++n });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const tk = await work.newTicket({ garment: 'coat', label: 'Grey coat', dueDate: '2026-11-25', rush: false, customer: { name: 'Dana Reyes', phone: '555 0142' } });
  return { repo, work, tk };
}

describe('R-18 a standard backup has no customer link', () => {
  it('the file holds no customerRef, id, name or phone; with customers it keeps them', async () => {
    const { repo, tk } = await shopWithCustomer();
    const ref = repo.ticket(tk.id)!.customerRef!;
    expect(ref).toBeTruthy();
    const plain = JSON.stringify(makeBackup(repo, false, '2026-11-18T10:00:00.000Z'));
    for (const bad of ['customerRef', ref, 'Dana', 'Reyes', '555 0142']) expect(plain, bad).not.toContain(bad);
    const full = makeBackup(repo, true, '2026-11-18T10:00:00.000Z');
    expect(full.tickets[0]!.ticket.customerRef).toBe(ref);
    expect(full.customers.map((c) => c.name)).toEqual(['Dana Reyes']);
  });

  it('opening it keeps the device link: same tickets count as same, a newer ticket keeps the link', async () => {
    const { repo, work, tk } = await shopWithCustomer();
    const ref = repo.ticket(tk.id)!.customerRef!;
    const r = readBackup(JSON.stringify(makeBackup(repo, false, '2026-11-18T10:00:00.000Z')));
    if (!r.ok) throw new Error(r.reason);
    const back = await mergeBackup(repo, r.backup);
    expect(back).toMatchObject({ same: 1, conflict: 0 });
    expect(repo.ticket(tk.id)!.customerRef).toBe(ref);

    // The file's ticket is newer (edited on another device that has no customers): it replaces the summary, keeps the link.
    const newer = structuredClone(r.backup);
    newer.tickets[0]!.ticket = { ...newer.tickets[0]!.ticket, label: 'Grey coat, lined', updatedAt: '2026-11-19T10:00:00.000Z' };
    const c2 = await mergeBackup(repo, newer);
    expect(c2).toMatchObject({ added: 1, conflict: 0 });
    expect(repo.ticket(tk.id)!.label).toBe('Grey coat, lined');
    expect(repo.ticket(tk.id)!.customerRef).toBe(ref);
    void work;
  });
});
