// Spec C 3747 and S14 jobs (4048): a read that waited for signal must not land on a draft the tailor changed in the
// meantime. If the draft was edited or confirmed since the read was queued, the read is superseded: its lines stay off
// the draft, any answer waits for "Use new lines", and S14 lists it on its own with "Review returned lines".
import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/preact';
import { t } from '../../src/strings';

const NOTE = 'Take in waist 2 cm.';
const ANSWER = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }] });

async function rig() {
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
  backend.answer(/./, Array.from({ length: 4 }, () => ({ text: ANSWER, source: 'cloud' as const })));
  const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: undefined });
  await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
  // Each yes may first run a step (the tailor's edit while the read is out), then says Send.
  let beforeSend: (() => Promise<void>) | null = null;
  app.consent.subscribe((c) => { if (!c) return; const step = beforeSend; beforeSend = null; void (step ? step() : Promise.resolve()).then(() => c.answer('send')); });
  const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
  const f = work.newFitting(tk, NOTE);
  await work.saveFitting(tk, f);
  // No signal: the read is queued.
  app.online.value = false;
  setup.hooks.startRead(tk.id, f.id);
  await vi.waitFor(() => expect(setup.hooks.error(f.id)).toBe('s6.waitingCloud'), { timeout: 1000 });
  const latest = () => repo.fittings(tk.id).find((x) => x.id === f.id)!;
  const byHand = async () => {
    const c = latest().review.clauses[0];
    await work.saveFitting(tk, work.putLine(latest(), { part: 'waist', op: 'take_in', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c.start, quoteEnd: c.end }));
  };
  return { app, work, backend, hooks: setup.hooks, tk, f, latest, byHand, setBeforeSend: (s: () => Promise<void>) => { beforeSend = s; } };
}

describe('a queued read after the draft changed (spec C 3747)', () => {
  it('a line added by hand while the read waits: it reads once, is superseded, and its lines wait apart from the draft', async () => {
    const { app, backend, hooks, f, latest, byHand } = await rig();
    await byHand();
    app.online.value = true;
    await vi.waitFor(() => expect(hooks.superseded!().map((s) => s.fittingId)).toEqual([f.id]), { timeout: 1000 });
    expect(backend.calls).toHaveLength(1);
    expect(latest().lines.map((l) => l.origin)).toEqual(['manual']);
    expect(hooks.proposal!(f.id)).toEqual({ lines: 1 });
    expect(hooks.superseded!()[0].returned).toBe(true);
    expect(JSON.parse(localStorage.getItem('chalk-ticket.readQueue') ?? '[]')).toEqual([]);
  });

  it('a draft confirmed while the read waits: superseded, nothing sent', async () => {
    const { app, work, backend, hooks, tk, f, latest, byHand } = await rig();
    await byHand();
    await work.confirm(tk, latest());
    app.online.value = true;
    await vi.waitFor(() => expect(hooks.superseded!().map((s) => s.fittingId)).toEqual([f.id]), { timeout: 1000 });
    expect(backend.calls).toHaveLength(0);
  });

  it('a line added by hand while the answer is on its way: the answer waits for "Use new lines", the draft keeps only the tailor\'s line', async () => {
    const { app, backend, hooks, f, latest, byHand, setBeforeSend } = await rig();
    setBeforeSend(byHand);
    app.online.value = true;
    await vi.waitFor(() => expect(hooks.superseded!().map((s) => s.fittingId)).toEqual([f.id]), { timeout: 1000 });
    expect(backend.calls.length).toBeGreaterThan(0);
    expect(latest().lines.map((l) => l.origin)).toEqual(['manual']);
    expect(hooks.proposal!(f.id)).toEqual({ lines: 1 });
    expect(hooks.superseded!()[0].returned).toBe(true);
  });

  it('no change while the read waits: the lines go on the draft as before, nothing is superseded', async () => {
    const { app, hooks, latest } = await rig();
    app.online.value = true;
    await vi.waitFor(() => expect(latest().lines).toHaveLength(1), { timeout: 1000 });
    expect(latest().lines[0].origin).toBe('cloud');
    expect(hooks.superseded!()).toEqual([]);
  });

  it('S14 lists a superseded read on its own, with "Review returned lines" when an answer came back, and Remove', async () => {
    const { app, hooks, tk, f, byHand, setBeforeSend } = await rig();
    setBeforeSend(byHand);
    app.online.value = true;
    await vi.waitFor(() => expect(hooks.superseded!()).toHaveLength(1), { timeout: 1000 });
    const { S14Ledger } = await import('../../src/screens/S14Ledger');
    render(<S14Ledger />);
    expect(screen.getByText(t('s14.superseded'))).toBeTruthy();
    screen.getByText(t('s14.reviewReturned')).click();
    expect(app.route.value).toBe(`/t/${tk.id}/review/${f.id}`);
    screen.getByText(t('common.remove')).click();
    await vi.waitFor(() => expect(hooks.superseded!()).toEqual([]));
  });
});
