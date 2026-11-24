// The second reader is a different cloud model from the first reader. When that model is busy or too slow, the read
// moves to the next model on the second chain (never the first reader's model) in the same call. Before, a busy
// gemini-4-hydrogen left the second reading "waiting", and it was tried again only when the signal came back.
import { describe, expect, it } from 'vitest';
import { createKitConfig, createRouter, createMemoryStore, createManualSignal, newId } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { guard } from '../../src/data/schemas';
import { FEATURES, secondRead } from '../../src/ai/read';
import { withChains } from '../../src/ai/setup';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';

const NOW = '2026-11-17T16:00:00.000Z';
const wire = (lines: object[]) => JSON.stringify({ lines });
const gate = { current: () => ({ kind: 'no_api' }), refresh: async () => ({ kind: 'no_api' }), get: async () => ({ kind: 'no_api' }), check: async () => ({ kind: 'no_api' }), subscribe: () => () => {} } as never;

async function rig() {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  // The live Remote Config values (24 Nov 2026).
  const config = withChains(createKitConfig({
    defaults: { cloud_enabled: true, model_read_cloud: 'gemini-3.5-flash-lite', model_second_reader: 'gemini-4-hydrogen',
      model_step_down: 'gemini-3.5-flash-lite,gemini-4-hydrogen,gemini-3.8-flash' },
    allowList: ['gemini-3.5-flash-lite', 'gemini-4-hydrogen', 'gemini-3.8-flash'],
    source: { fetchAndActivate: async () => true, getString: () => undefined, hasFetched: () => true },
  }));
  await config.fetch();
  // As the app wires it (setup.ts): the second reader reads the second chain.
  const features = FEATURES.map((f) => (f.id === 'c5_second' ? { ...f, modelListKey: 'second_chain' } : f));
  const router = createRouter({ backend, config, gate, features, guard, signal: createManualSignal(true) });
  let k = 0;
  const repo = await createRepo(createMemoryStore());
  const work = createWork(repo, { now: () => new Date(NOW), pickNumber: () => (k++ * 7) % 31 });
  await work.startShop({ unit: 'cm', currency: 'USD' });
  const tk = await work.newTicket({ garment: 'trousers', label: '', dueDate: '2026-11-20', rush: false });
  const f0 = work.newFitting(tk, 'Take in waist 2 cm.');
  const c0 = f0.review.clauses;
  const f1 = work.putLine(f0, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quoteStart: c0[0].start, quoteEnd: c0[0].end - 1 });
  await work.confirm(tk, f1);
  return { backend, router, f: repo.fittings(tk.id)[0] };
}

const SAME = wire([{ part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'unstated', quote: 'Take in waist 2 cm' }]);

describe('second reader on a busy or slow model', () => {
  it('a busy gemini-4-hydrogen moves the read to gemini-3.8-flash, never the first reader model', async () => {
    const { backend, router, f } = await rig();
    backend.answer('Take in waist', [{ error: { status: 503, message: 'busy' } }, { text: SAME, source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
    expect(backend.calls.map((c) => c.cloudModel)).toEqual(['gemini-4-hydrogen', 'gemini-3.8-flash']);
    expect(sr).toMatchObject({ status: 'agreed', model: 'gemini-3.8-flash' });
  });
  it('a deadline expired answer (504) from gemini-4-hydrogen moves the read to gemini-3.8-flash', async () => {
    const { backend, router, f } = await rig();
    backend.answer('Take in waist', [{ error: { status: 504, message: 'Deadline expired before operation could complete.' } }, { text: SAME, source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
    expect(sr).toMatchObject({ status: 'agreed', model: 'gemini-3.8-flash' });
  });
});
