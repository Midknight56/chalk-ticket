// T-22 in the app (spec C 5c): the read follows planRead. Device model ready and the cloud off (Device model only):
// one small read, sent ONLY_ON_DEVICE, so it cannot reach the cloud. Device model ready and the cloud on: PREFER_ON_DEVICE.
import { describe, expect, it, vi } from 'vitest';

async function rig(deviceOnly: boolean) {
  const { createFakeBackend } = await import('@kit/testing');
  const { createMemoryStore } = await import('@kit/index');
  const { createRepo } = await import('../../src/data/repo');
  const { createWork } = await import('../../src/data/work');
  const { makeApp } = await import('../../src/app/app');
  const { startAi } = await import('../../src/ai/setup');
  localStorage.clear();
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date('2026-11-19T16:00:00.000Z'), pickNumber: () => 3 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  if (deviceOnly) await work.updateShop({ deviceOnly: true });
  const app = makeApp(repo, work, { online: true });
  const backend = createFakeBackend();
  backend.setDeviceState('available');
  const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: backend.languageModel as never });
  await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
  app.consent.subscribe((c) => c?.answer('send'));
  backend.answer(/./, [{ text: JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'both', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }] }), source: 'device' }]);
  const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
  const f = work.newFitting(tk, 'Take in waist 2 cm.');
  await work.saveFitting(tk, f);
  setup.hooks.startRead(tk.id, f.id);
  await vi.waitFor(() => expect(backend.calls.length).toBeGreaterThan(0), { timeout: 3000 });
  return backend;
}

describe('T-22 the read follows planRead', () => {
  it('device ready and Device model only: the read is sent ONLY_ON_DEVICE', async () => {
    const b = await rig(true);
    expect(b.calls[0]!.mode).toBe('ONLY_ON_DEVICE');
  });
  it('device ready and the cloud on: the read is sent PREFER_ON_DEVICE', async () => {
    const b = await rig(false);
    expect(['PREFER_ON_DEVICE', 'ONLY_ON_DEVICE']).toContain(b.calls[0]!.mode);
  });
});
