// T-33 (spec 9b): no device model and no signal: one job is saved and lines can be added by hand. Signal returns:
// the job runs once, its lines arrive as proposed, and the job is deleted. The Android twin is ReadWhenSignalReturnsTest.
import { describe, expect, it, vi } from 'vitest';
import { t } from '../../src/strings';

const LINES = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'total', quote: 'Take in waist 2 cm' }] });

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
  backend.answer('Take in waist', Array.from({ length: 4 }, () => ({ text: LINES, source: 'cloud' as const })));
  const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: undefined });
  await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
  app.consent.subscribe((c) => { if (c) c.answer('send'); });
  app.online.value = false;
  return { app, work, repo, backend, hooks: setup.hooks };
}

const queue = () => JSON.parse(localStorage.getItem('chalk-ticket.readQueue') ?? '[]');

describe('T-33 no signal, then signal back', () => {
  it('the button word is "Save. Read when signal returns"', () => {
    expect(t('s5.readLater')).toBe('Save. Read when signal returns');
  });

  it('one job is saved and a line goes in by hand; signal back runs it once, its lines offered apart (spec C 3747), the job gone', async () => {
    const { app, work, repo, backend, hooks } = await rig();
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
    let f = work.newFitting(tk, 'Take in waist 2 cm.');
    await work.saveFitting(tk, f);
    hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expect(hooks.error(f.id)).toBe('s6.waitingCloud'), { timeout: 1000 });
    expect(queue()).toEqual([[tk.id, f.id, expect.any(String)]]);
    expect(backend.calls).toHaveLength(0);
    // A line by hand while the job waits.
    const c = f.review.clauses[0]!;
    f = work.putLine(repo.fittings(tk.id).find((x) => x.id === f.id)!, { part: 'leg_hem', op: 'shorten', side: 'left', amount: 1, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.start });
    await work.saveFitting(tk, f);
    expect(repo.fittings(tk.id).find((x) => x.id === f.id)!.lines.some((l) => l.part === 'leg_hem')).toBe(true);

    app.online.value = true;
    app.online.value = false;
    app.online.value = true; // signal that flickers runs the job once
    // Spec C 3747: the draft changed by hand while the read waited, so the answer is offered apart, never on the draft.
    await vi.waitFor(() => expect(hooks.superseded!().map((s) => s.fittingId)).toEqual([f.id]), { timeout: 2000 });
    await new Promise((r) => setTimeout(r, 100));
    const reads = backend.calls.filter((x) => /Take in waist/.test(JSON.stringify(x)));
    expect(reads).toHaveLength(1);
    expect(repo.fittings(tk.id).find((x) => x.id === f.id)!.lines.some((l) => l.part === 'waist')).toBe(false);
    expect(hooks.proposal!(f.id)?.lines).toBeGreaterThan(0);
    expect(hooks.superseded!()[0].returned).toBe(true);
    expect(queue()).toEqual([]);
  });
});
