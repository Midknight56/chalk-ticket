// T-38: the read asks the device first, with the device model ready, but the answer comes from the cloud (the device
// was busy or the part too long for it). The lines say cloud, the fitting readBy cloud, and the S6 chip "In the cloud"
// only, never "On this device". The Android twin is PreferDeviceAnsweredInCloudTest.
import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { t } from '../../src/strings';

const LINES = JSON.stringify({ lines: [{ part: 'leg_hem', op: 'shorten', side: 'left', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Shorten left leg 2 cm' }] });

describe('T-38 a device first read answered in the cloud', () => {
  it('says cloud on its lines, readBy and the S6 chip', async () => {
    const { createFakeBackend } = await import('@kit/testing');
    const { createMemoryStore } = await import('@kit/index');
    const { createRepo } = await import('../../src/data/repo');
    const { createWork } = await import('../../src/data/work');
    const { makeApp } = await import('../../src/app/app');
    const { startAi } = await import('../../src/ai/setup');
    const { Root } = await import('../../src/app/Root');
    localStorage.clear();
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => 4 });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    const app = makeApp(repo, work, { online: true });
    const backend = createFakeBackend();
    backend.setDeviceState('available');
    backend.answer('Shorten left leg', Array.from({ length: 4 }, () => ({ text: LINES, source: 'cloud' as const })));
    const setup = startAi(app, { backend, source: { fetchAndActivate: async () => true, getString: (k: string) => (k === 'cloud_enabled' ? 'true' : undefined), hasFetched: () => true }, languageModel: { availability: async () => 'available', create: async () => ({}) } });
    await vi.waitFor(() => expect(app.cloudAllowed.value).toBe(true));
    await vi.waitFor(() => expect(setup.gate.current().kind).toBe('available'));
    app.consent.subscribe((c) => { if (c) c.answer('send'); });
    const tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    const f = work.newFitting(tk, 'Shorten left leg 2 cm.');
    await work.saveFitting(tk, f);
    setup.hooks.startRead(tk.id, f.id);
    await vi.waitFor(() => expect(repo.fittings(tk.id)[0]!.lines.length).toBe(1), { timeout: 2000 });
    expect(backend.calls[0]?.mode).not.toBe('ONLY_IN_CLOUD'); // the device was asked first
    const read = repo.fittings(tk.id)[0]!;
    expect(read.lines.map((l) => l.origin)).toEqual(['cloud']);
    expect(read.readBy).toBe('cloud');

    window.location.hash = `/t/${tk.id}/review/${f.id}`;
    await act(async () => { render(<Root />); });
    expect(await screen.findByText(t('chip.source.cloud'))).toBeTruthy();
    expect(screen.queryByText(t('chip.source.device'))).toBeNull();
  });
});
