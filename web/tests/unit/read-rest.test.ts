// Spec 6c step 4: in small shape at most 12 chunks are read in one go; if more remain, S6 shows "Read the rest", which
// reads the next 12. Boundary (T-03): 25 one word sentences give 13 chunks: 12 read, "Read the rest" shown.
import { describe, expect, it, vi } from 'vitest';
import { smallChunks } from '@shared/logic/chunk';
import limits from '@shared/rules/limits.json';
import type { FakeDeviceState } from '@kit/testing';

const NOTE = Array.from({ length: 25 }, () => 'Hem.').join(' ');
const EMPTY = JSON.stringify({ lines: [] });

async function rig(device: FakeDeviceState = 'available') {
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
  backend.setDeviceState(device);
  backend.answer(/./, Array.from({ length: 40 }, () => ({ text: EMPTY, source: 'device' as const })));
  const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: backend.languageModel as never });
  await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
  void setup.gate.refresh();
  await vi.waitFor(() => expect(setup.gate.current().kind).toBe('available'), { timeout: 3000 });
  app.consent.subscribe((c) => c?.answer('send'));
  const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
  const f = work.newFitting(tk, NOTE);
  await work.saveFitting(tk, f);
  return { app, repo, backend, hooks: setup.hooks, tk, f };
}

describe('Read the rest (spec 6c)', () => {
  it('25 one word sentences are 13 chunks and the cap is 12', () => {
    expect(smallChunks(NOTE)).toHaveLength(13);
    expect(limits.chunksPerRead).toBe(12);
  });

  it('a read stops after 12 chunks and offers the rest; "Read the rest" reads the 13th and the offer goes', async () => {
    const { backend, hooks, tk, f } = await rig();
    hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expect(hooks.rest?.(f.id)).toBe(true), { timeout: 3000 });
    expect(backend.calls).toHaveLength(12);
    expect(hooks.progress(f.id)).toBeNull();
    hooks.readRest?.(tk.id, f.id);
    await vi.waitFor(() => expect(hooks.rest?.(f.id)).toBe(false), { timeout: 3000 });
    expect(backend.calls).toHaveLength(13);
    expect(backend.calls[12].prompt).toContain('Hem.');
  });

  it('the offer stays after a reload of the page', async () => {
    const first = await rig();
    first.hooks.startRead(first.tk.id, first.f.id);
    await vi.waitFor(() => expect(first.hooks.rest?.(first.f.id)).toBe(true), { timeout: 3000 });
    const saved = localStorage.getItem('chalk-ticket.readRest');
    expect(JSON.parse(saved ?? '{}')).toEqual({ [first.f.id]: 12 });
  });

  it('a short note offers no rest', async () => {
    const s = await rig();
    const g = s.app.work.newFitting(s.tk, 'Take in waist 2 cm.');
    await s.app.work.saveFitting(s.tk, g);
    s.hooks.startRead(s.tk.id, g.id);
    await vi.waitFor(() => expect(s.backend.calls.length).toBeGreaterThan(0), { timeout: 3000 });
    await vi.waitFor(() => expect(s.hooks.progress(g.id)).toBeNull(), { timeout: 3000 });
    expect(s.hooks.rest?.(g.id)).toBe(false);
  });
});

describe('S6 Read the rest', () => {
  it('shows the button only while more remain, and a tap reads the next chunks', async () => {
    const { boot } = await import('./helpers');
    const { t } = await import('../../src/strings');
    const { fireEvent, screen } = await import('@testing-library/preact');
    const { act } = await import('preact/test-utils');
    let ids = { tk: '', f: '' };
    const b = await boot('/queue', async (work) => {
      const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
      const f = work.newFitting(tk, NOTE);
      await work.saveFitting(tk, f);
      ids = { tk: tk.id, f: f.id };
    });
    let more = true;
    const asked: string[] = [];
    b.app.ai.value = { startRead() {}, async queueRead() {}, progress: () => null, stop() {}, download() {},
      rest: () => more, readRest(_t: string, f: string) { asked.push(f); more = false; } } as never;
    await act(async () => { b.app.go(`/t/${ids.tk}/review/${ids.f}`); });
    await act(async () => { fireEvent.click(screen.getByRole('button', { name: t('s6.readRest') })); });
    expect(asked).toEqual([ids.f]);
    await act(async () => { b.app.go(`/t/${ids.tk}`); });
    await act(async () => { b.app.go(`/t/${ids.tk}/review/${ids.f}`); });
    expect(screen.queryByRole('button', { name: t('s6.readRest') })).toBeNull();
  });
});
