// Sync: device records go up to shops/{uid}/..., only the keys the rules allow, dates as timestamps,
// never customers, the shop before anything else, and a waiting count while writes are not yet saved.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { createSync, toCloud, type Remote } from '../../src/data/sync';

const NOW = '2026-11-17T16:00:00.000Z';
function fakeRemote(hold = false) {
  const docs = new Map<string, Record<string, unknown>>();
  const order: string[] = [];
  const waiting: (() => void)[] = [];
  const r: Remote = {
    async set(path, data) {
      order.push(`set ${path}`);
      if (hold) await new Promise<void>((res) => waiting.push(res));
      docs.set(path, data);
    },
    async remove(path) { order.push(`del ${path}`); docs.delete(path); },
  };
  return { r, docs, order, release: () => waiting.splice(0).forEach((f) => f()) };
}
async function setup() {
  let k = 0;
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  return { repo, work };
}
const flush = () => new Promise((r) => setTimeout(r, 0));

describe('sync', () => {
  it('pushes the shop first, then tickets, and never the customer record', async () => {
    const { repo, work } = await setup();
    const tk = await work.newTicket({ garment: 'trousers', label: 'Navy', dueDate: '2026-11-20', rush: false, customer: { name: 'Ana Ruiz', phone: '555 0100' } });
    const f = fakeRemote();
    const s = createSync(repo, f.r, 'uid1');
    await s.pushAll();
    expect(f.order[0]).toBe('set shops/uid1');
    expect(f.docs.has(`shops/uid1/tickets/${tk.id}`)).toBe(true);
    expect([...f.docs.keys()].some((p) => p.includes('customer'))).toBe(false);
    expect(JSON.stringify([...f.docs.values()])).not.toContain('Ana Ruiz');
  });

  it('sends only keys the rules allow', async () => {
    const { repo } = await setup();
    const f = fakeRemote();
    await createSync(repo, f.r, 'uid1').pushAll();
    const shop = f.docs.get('shops/uid1')!;
    expect(Object.keys(shop).sort()).toEqual(['createdAt', 'currency', 'deleting', 'deviceOnly', 'printName', 'rushPct', 'schemaVersion', 'secondReader', 'shareUsage', 'shopId', 'shopName', 'taxPct', 'unit', 'updatedAt']);
  });

  it('turns date text into timestamps, and leaves nested text alone', () => {
    const stamp = (iso: string) => ({ ts: iso });
    const out = toCloud('fitting', { id: 'x', createdAt: NOW, updatedAt: NOW, confirmedAt: NOW, secondReader: { status: 'off', at: NOW }, extra: 1 }, stamp);
    expect(out.createdAt).toEqual({ ts: NOW });
    expect(out.confirmedAt).toEqual({ ts: NOW });
    expect((out.secondReader as { at: string }).at).toBe(NOW);
    expect('extra' in out).toBe(false);
  });

  it('after the first push, only a changed record goes up; a removed price row is deleted', async () => {
    const { repo, work } = await setup();
    const f = fakeRemote();
    const s = createSync(repo, f.r, 'uid1');
    s.start();
    const row = await work.savePrice({ label: 'Hem', garment: 'any', part: 'hem', op: 'shorten', priceMinor: 1500, chargeScope: 'whole_garment' });
    await flush(); await flush();
    f.order.length = 0;
    await work.updateShop({ shopName: 'Ruiz Alterations' });
    await flush(); await flush();
    expect(f.order).toEqual(['set shops/uid1']);
    f.order.length = 0;
    await repo.deletePriceRow(row.id);
    await flush(); await flush();
    expect(f.order).toEqual([`del shops/uid1/priceRows/${row.id}`]);
    s.stop();
  });

  it('counts writes waiting for signal, then all saved', async () => {
    const { repo, work } = await setup();
    await work.newTicket({ garment: 'skirt', label: '', dueDate: '2026-11-20', rush: false });
    const f = fakeRemote(true);
    const states: string[] = [];
    const s = createSync(repo, f.r, 'uid1', (c) => states.push(c.kind === 'waiting' ? `waiting ${c.n}` : c.kind));
    const done = s.pushAll();
    await flush();
    expect(states.at(-1)).toBe('waiting 1');
    f.release(); await flush(); f.release(); await flush();
    await done;
    expect(states.at(-1)).toBe('allSaved');
  });
  it('a refused write does not stop later syncs, and the refused record goes up again next time', async () => {
    const { repo, work } = await setup();
    const f = fakeRemote();
    let refuse = true;
    const base = f.r.set.bind(f.r);
    f.r.set = async (path, data) => { if (refuse && path.includes('/tickets/')) { refuse = false; throw new Error('permission-denied'); } return base(path, data); };
    const chips: import('../../src/app/app').SyncChip[] = [];
    const s = createSync(repo, f.r, 'uid1', (chip) => chips.push(chip));
    const tk = await work.newTicket({ garment: 'skirt', label: '', dueDate: '2026-11-20', rush: false });
    await s.pushAll().catch(() => undefined);
    expect(f.docs.has(`shops/uid1/tickets/${tk.id}`)).toBe(false);
    expect(chips.at(-1)).toEqual({ kind: 'waiting', n: 1 });
    await work.updateShop({ shopName: 'Ruiz Alterations' });
    await s.pushAll().catch(() => undefined);
    expect(f.docs.get('shops/uid1')?.shopName).toBe('Ruiz Alterations');
    expect(f.docs.has(`shops/uid1/tickets/${tk.id}`)).toBe(true);
    expect(s.pending()).toBe(0);
    expect(chips.at(-1)).toEqual({ kind: 'allSaved' });
  });
});
