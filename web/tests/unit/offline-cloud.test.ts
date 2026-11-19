// With no signal, a cloud job waits for signal at once: no cloud call, so no App Check token fetch that hangs on
// reCAPTCHA for about 40 s before it fails.
import { describe, expect, it, vi } from 'vitest';

async function rig(answer: 'send' | 'not_now' = 'send') {
  const { createFakeBackend } = await import('@kit/testing');
  const { createMemoryStore } = await import('@kit/index');
  const { createRepo } = await import('../../src/data/repo');
  const { createWork } = await import('../../src/data/work');
  const { makeApp } = await import('../../src/app/app');
  const { startAi } = await import('../../src/ai/setup');
  localStorage.clear();
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 3 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const app = makeApp(repo, work, { online: true });
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  // A cloud call that never answers stands in for App Check waiting on reCAPTCHA with no signal.
  backend.answer(/./, [{ hang: true }, { hang: true }, { hang: true }, { hang: true }]);
  const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: undefined });
  await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
  let asked = 0;
  app.consent.subscribe((c) => { if (c) { asked++; c.answer(answer); } });
  app.online.value = false;
  return { app, work, backend, hooks: setup.hooks, asked: () => asked };
}

describe('no signal: a cloud job waits at once', () => {
  it('a note read with no device model goes in the read queue with no cloud call', async () => {
    const { work, backend, hooks } = await rig();
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
    const f = work.newFitting(tk, 'Take in waist 2 cm.');
    await work.saveFitting(tk, f);
    hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expect(hooks.error(f.id)).toBe('s6.waitingCloud'), { timeout: 1000 });
    // Each entry keeps the draft's handVersion, so a read the tailor got ahead of is superseded (spec C 3747).
    expect(JSON.parse(localStorage.getItem('chalk-ticket.readQueue') ?? '[]')).toEqual([[tk.id, f.id, expect.any(String)]]);
    expect(backend.calls).toHaveLength(0);
  });

  it('a price list waits for signal with no cloud call', async () => {
    const { backend, hooks } = await rig();
    const r = await Promise.race([hooks.readPrices!('Hem trousers $15'), new Promise<'hung'>((ok) => setTimeout(() => ok('hung'), 1000))]);
    expect(r).not.toBe('hung');
    expect(r).toMatchObject({ waiting: true, rows: [] });
    expect(backend.calls).toHaveLength(0);
  });

  it('a customer copy with no device model needs signal, with no cloud call', async () => {
    const { backend, hooks } = await rig();
    const r = await Promise.race([hooks.makeCopy!(['Take in waist 2 cm.'], 'es'), new Promise<'hung'>((ok) => setTimeout(() => ok('hung'), 1000))]);
    expect(r).toEqual({ status: 'needsSignal' });
    expect(backend.calls).toHaveLength(0);
  });
});

describe('a queued cloud job needs a yes when it runs (kit 882ee5a)', () => {
  it('a queued read asks again when signal returns, and "Not now" sends nothing', async () => {
    const { app, work, backend, hooks, asked } = await rig('not_now');
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
    const f = work.newFitting(tk, 'Take in waist 2 cm.');
    await work.saveFitting(tk, f);
    hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expect(hooks.error(f.id)).toBe('s6.waitingCloud'), { timeout: 1000 });
    const before = asked();
    app.online.value = true;
    await vi.waitFor(() => expect(asked()).toBe(before + 1), { timeout: 1000 });
    await new Promise((r) => setTimeout(r, 50));
    expect(backend.calls).toHaveLength(0);
  });
});
