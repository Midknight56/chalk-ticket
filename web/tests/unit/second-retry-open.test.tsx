// A second reading left waiting while there is signal (a busy or silent model, a spent free limit) is asked again when
// its ticket opens. Before, it was asked again only when the signal came back.
import { describe, expect, it } from 'vitest';
import { waitFor } from '@testing-library/preact';
import { createKitConfig, createRouter, createManualSignal, createMemoryStore, createPreview, newId } from '@kit/index';
import { createFakeBackend, type FakeStep } from '@kit/testing';
import { boot } from './helpers';
import { guard } from '../../src/data/schemas';
import { FEATURES } from '../../src/ai/read';
import { createAiHooks } from '../../src/ai/hooks';

const gate = { current: () => ({ kind: 'no_api' }), refresh: async () => ({ kind: 'no_api' }), get: async () => ({ kind: 'no_api' }), check: async () => ({ kind: 'no_api' }), subscribe: () => () => {} } as never;
const SAME = JSON.stringify({ lines: [{ part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }] });
const busy: FakeStep = { error: { status: 503, message: 'busy' } };
const good: FakeStep = { text: SAME, source: 'cloud' };
const pause = () => new Promise((ok) => setTimeout(ok, 150));

async function rig(o: { steps: FakeStep[]; cloud?: boolean; answer?: 'send' | 'not_now' }) {
  let tid = '';
  const b = await boot('/queue', async (work, repo) => {
    const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
    const f0 = work.newFitting(tk, 'Take in waist 2 cm.');
    const c0 = f0.review.clauses[0]!;
    await work.saveFitting(tk, work.putLine(f0, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c0.start, quoteEnd: c0.end - 1 }));
    await work.confirm(repo.ticket(tk.id)!, repo.fittings(tk.id)[0]!);
    tid = tk.id;
  });
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  backend.answer('Take in waist', o.steps);
  const config = createKitConfig({
    defaults: { cloud_enabled: true, second_reader_enabled: true, model_second_reader: 'gemini-4-hydrogen' },
    allowList: ['gemini-4-hydrogen'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  });
  await config.fetch();
  const asked = { count: 0 };
  const preview = createPreview({ store: createMemoryStore(), ask: async () => { asked.count++; return o.answer ?? 'send'; } });
  const router = createRouter({ backend, config, gate, features: FEATURES, guard, preview, signal: createManualSignal(true) });
  b.app.cloudAllowed.value = o.cloud ?? true;
  // The app start pass asks once for a waiting reading, when the cloud is already allowed.
  const hooks = createAiHooks(b.app, router, gate, { newId, config });
  b.app.ai.value = hooks;
  const status = () => b.repo.fittings(tid)[0]!.secondReader.status;
  const open = () => { window.location.hash = `/t/${tid}`; };
  return { ...b, backend, asked, status, open };
}

describe('a waiting second reading is asked again when the ticket opens', () => {
  it('asks again on open and takes the answer', async () => {
    const r = await rig({ steps: [busy, good] });
    await waitFor(() => expect(r.backend.calls.length).toBe(1));
    await pause();
    expect(r.status()).toBe('waiting');
    r.open();
    await waitFor(() => expect(r.status()).toBe('agreed'));
    expect(r.backend.calls.length).toBe(2);
  });

  it('asks when the cloud setting arrives while the ticket is open', async () => {
    const r = await rig({ steps: [good], cloud: false });
    r.open();
    await pause();
    expect(r.backend.calls.length).toBe(0);
    r.app.cloudAllowed.value = true;
    await waitFor(() => expect(r.status()).toBe('agreed'));
    expect(r.backend.calls.length).toBe(1);
  });

  it('does not show What goes up again after Not this time', async () => {
    const r = await rig({ steps: [good], answer: 'not_now' });
    await waitFor(() => expect(r.asked.count).toBe(1));
    await pause();
    r.open();
    await pause();
    expect(r.asked.count).toBe(1);
    expect(r.backend.calls.length).toBe(0);
  });

  it('asks nothing for a reading that already came in', async () => {
    const r = await rig({ steps: [good] });
    await waitFor(() => expect(r.status()).toBe('agreed'));
    r.open();
    await pause();
    expect(r.backend.calls.length).toBe(1);
  });
});
