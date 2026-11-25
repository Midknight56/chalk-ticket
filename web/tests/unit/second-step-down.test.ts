// The second reader is a different cloud model from the first reader. When that model is busy or too slow, the read
// moves to the next model on the second chain (never the first reader's model) in the same call. Before, a busy
// gemini-4-hydrogen left the second reading "waiting", and it was tried again only when the signal came back.
import { describe, expect, it, vi } from 'vitest';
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

const LIVE = 'gemini-4-hydrogen';
/** The second reader value that names the first reader's model as the last resort. */
const LAST_RESORT = 'gemini-4-hydrogen,gemini-3.5-flash-lite';

async function rig(second = LIVE) {
  const backend = createFakeBackend();
  backend.setDeviceState('unavailable');
  // The live Remote Config values (24 Nov 2026).
  const config = withChains(createKitConfig({
    defaults: { cloud_enabled: true, model_read_cloud: 'gemini-3.5-flash-lite', model_second_reader: second,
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
  // Live, 25 Nov 2026: gemini-4-hydrogen answered in 7.0, 7.5 and 8.6 s, or not at all (nothing after 90 and 150 s).
  // The next model is asked after 20 s, while the tailor is still on Approve, not after a minute and a half.
  it('a gemini-4-hydrogen that does not answer is left after 20 seconds', async () => {
    const { backend, router, f } = await rig();
    backend.answer('Take in waist', [{ hang: true }, { text: SAME, source: 'cloud' }]);
    vi.useFakeTimers();
    try {
      const pending = secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
      await vi.advanceTimersByTimeAsync(19_000);
      expect(backend.calls.map((c) => c.cloudModel)).toEqual(['gemini-4-hydrogen']);
      await vi.advanceTimersByTimeAsync(1_500);
      expect(backend.calls.map((c) => c.cloudModel)).toEqual(['gemini-4-hydrogen', 'gemini-3.8-flash']);
      expect(await pending).toMatchObject({ status: 'agreed', model: 'gemini-3.8-flash' });
    } finally { vi.useRealTimers(); }
  });
  it('with both models silent the reading stays waiting after 40 seconds', async () => {
    const { backend, router, f } = await rig();
    backend.answer('Take in waist', [{ hang: true }, { hang: true }]);
    vi.useFakeTimers();
    try {
      let done: unknown = null;
      const pending = secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW })
        .then((r) => { done = r; return r; });
      await vi.advanceTimersByTimeAsync(41_000);
      expect(done).toMatchObject({ status: 'waiting' });
      await pending;
    } finally { vi.useRealTimers(); }
  });
});

// Hydrogen's free limit is about 20 a day, so the judges can use it up. When model_second_reader also names the first
// reader's model, that model is the last resort: asked only after every other one, and the app says it is a repeat.
describe('the last resort of the second chain', () => {
  const quota = { error: { status: 429, message: 'quota' } };
  const order = ['gemini-4-hydrogen', 'gemini-3.8-flash', 'gemini-3.5-flash-lite'];
  it('with both other models out of their free limit the first reader model reads again, and says so', async () => {
    const { backend, router, f } = await rig(LAST_RESORT);
    backend.answer('Take in waist', [quota, quota, { text: SAME, source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
    expect(backend.calls.map((c) => c.cloudModel)).toEqual(order);
    expect(sr).toMatchObject({ status: 'agreed', model: 'gemini-3.5-flash-lite', sameModel: true });
  });
  it('with both other models silent it answers after 40 seconds', async () => {
    const { backend, router, f } = await rig(LAST_RESORT);
    backend.answer('Take in waist', [{ hang: true }, { hang: true }, { text: SAME, source: 'cloud' }]);
    vi.useFakeTimers();
    try {
      const pending = secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
      await vi.advanceTimersByTimeAsync(41_000);
      expect(backend.calls.map((c) => c.cloudModel)).toEqual(order);
      expect(await pending).toMatchObject({ status: 'agreed', sameModel: true });
    } finally { vi.useRealTimers(); }
  });
  it('a first model that answers is not called a repeat', async () => {
    const { backend, router, f } = await rig(LAST_RESORT);
    backend.answer('Take in waist', [{ text: SAME, source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
    expect(backend.calls.map((c) => c.cloudModel)).toEqual(['gemini-4-hydrogen']);
    expect(sr.sameModel).toBeUndefined();
  });
  it('with the value as it is now the first reader model is never asked', async () => {
    const { backend, router, f } = await rig();
    backend.answer('Take in waist', [quota, quota, { text: SAME, source: 'cloud' }]);
    const sr = await secondRead(router, { f, garment: 'trousers', earlier: [], unit: 'cm', firstModel: 'gemini-3.5-flash-lite', newId, now: NOW });
    expect(backend.calls.map((c) => c.cloudModel)).toEqual(order.slice(0, 2));
    expect(sr.status).toBe('waiting');
  });
});
