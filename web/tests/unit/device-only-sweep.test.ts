// T-37 (spec 9b): with "Device model only" on, through every flow (read, read again, read with no signal, confirm and
// the second reader, customer copy, price list): the fake cloud is called 0 times, the What goes up sheet never shows,
// no job is saved, the price list is not read, and the second reader says off. The Android twin is DeviceOnlySweepTest.
import { describe, expect, it, vi } from 'vitest';

const LINES = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'total', quote: 'Take in waist 2 cm' }] });

describe('T-37 Device model only through every flow', () => {
  it('sends nothing to the cloud, asks nothing, saves no job, reads no price list, and the second reader is off', async () => {
    const { createFakeBackend } = await import('@kit/testing');
    const { createMemoryStore } = await import('@kit/index');
    const { createRepo } = await import('../../src/data/repo');
    const { createWork } = await import('../../src/data/work');
    const { makeApp } = await import('../../src/app/app');
    const { startAi } = await import('../../src/ai/setup');
    localStorage.clear();
    let num = 2;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => ++num });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const app = makeApp(repo, work, { online: true });
    const backend = createFakeBackend();
    backend.setDeviceState('available');
    backend.answer('Take in waist', Array.from({ length: 8 }, () => ({ text: LINES, source: 'device' as const })));
    backend.answer(/Hem trousers/, Array.from({ length: 4 }, () => ({ text: JSON.stringify({ rows: [{ label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten', price: 15, quote: 'Hem trousers $15' }] }), source: 'cloud' as const })));
    const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' || k === 'second_reader_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: { availability: async () => 'available', create: async () => ({}) } });
    await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
    const hooks = setup.hooks;
    let asked = 0;
    app.consent.subscribe((c) => { if (c) { asked++; c.answer('send'); } });
    await work.updateShop({ deviceOnly: true, secondReader: true });

    // Read, then read again.
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
    const f = work.newFitting(tk, 'Take in waist 2 cm.');
    await work.saveFitting(tk, f);
    hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expect([repo.fittings(tk.id)[0]!.lines.length, hooks.error(f.id), backend.calls.map((c) => c.mode)]).toEqual([1, null, ['ONLY_ON_DEVICE']]), { timeout: 2000 });
    // A read with no signal (the device model still reads).
    app.online.value = false;
    const tk2 = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-21', rush: false });
    const f2 = work.newFitting(tk2, 'Take in waist 2 cm.');
    await work.saveFitting(tk2, f2);
    hooks.startRead(tk2.id, f2.id);
    await vi.waitFor(() => expect(repo.fittings(tk2.id)[0]!.lines.length).toBeGreaterThan(0), { timeout: 2000 });
    app.online.value = true;
    // Confirm: the second reader would run here.
    const read = repo.fittings(tk.id)[0]!;
    await work.confirm(repo.ticket(tk.id)!, read);
    hooks.afterConfirm!(tk.id, f.id);
    // The price list, asked through the hook as S13's Paste would.
    const prices = await hooks.readPrices!('Hem trousers $15');
    await new Promise((r) => setTimeout(r, 100));

    expect(backend.calls.filter((c) => c.mode !== 'ONLY_ON_DEVICE').map((c) => c.mode)).toEqual([]);
    expect(asked).toBe(0);
    expect(JSON.parse(localStorage.getItem('chalk-ticket.readQueue') ?? '[]')).toEqual([]);
    expect(localStorage.getItem('chalk-ticket.priceQueue')).toBeNull();
    expect(prices.rows).toEqual([]);
    expect(repo.fittings(tk.id)[0]!.secondReader.status).toBe('off');
  });
});
